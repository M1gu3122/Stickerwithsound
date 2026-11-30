package com.stickersonoro.editor.media.audio;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CancellationException;
import java.util.UUID;

/** Copies an encoded audio track from a source URI into an audio-only MP4 clip. */
public final class AudioClipExtractor {
    private AudioClipExtractor() { }

    public interface Cancellation { boolean isCancelled(); }

    /** Metadata describes packet boundaries in the source timeline; final packet duration is unknown. */
    public static final class Result {
        public final File file;
        public final String mimeType;
        public final long requestedStartUs;
        public final long requestedDurationUs;
        public final long sourceOffsetUs;
        public final long packetTimestampSpanUs;
        public final long firstPacketPtsUs;
        public final long lastPacketPtsUs;

        private Result(File file, String mimeType, AudioClipInterval interval,
                long firstPts, long lastPts) {
            this.file = file;
            this.mimeType = mimeType;
            this.requestedStartUs = interval.getStartUs();
            this.requestedDurationUs = interval.getDurationUs();
            this.firstPacketPtsUs = firstPts;
            this.lastPacketPtsUs = lastPts;
            this.sourceOffsetUs = AudioClipInterval.sourceOffsetUs(firstPts, interval.getStartUs());
            this.packetTimestampSpanUs = AudioClipInterval.packetTimestampSpanUs(firstPts, lastPts);
        }
    }

    /**
     * Runs synchronously; call from a worker thread. Encoded packets are copied without decoding.
     * The output MP4 has timestamps rebased to the requested start. Packet granularity means a
     * compressed frame crossing the requested boundary cannot be trimmed sample-exactly.
     */
    public static Result extract(Context context, Uri source, long startUs, long durationUs,
            File destination, Cancellation cancellation) throws IOException {
        if (context == null || source == null || destination == null) {
            throw new IllegalArgumentException("context, source, and destination are required");
        }
        AudioClipInterval interval = AudioClipInterval.of(startUs, durationUs);
        Cancellation cancel = cancellation == null ? () -> false : cancellation;
        File parent = destination.getAbsoluteFile().getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) {
            throw new IOException("Unable to create audio output directory");
        }
        File temp = new File(parent, "sticker-audio-" + UUID.randomUUID() + ".tmp.mp4");

        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        boolean published = false;
        try (ParcelFileDescriptor sourceFd = context.getContentResolver().openFileDescriptor(source, "r")) {
            if (sourceFd == null) throw new IOException("Unable to open audio source");
            extractor.setDataSource(sourceFd.getFileDescriptor());
            int track = findAudioTrack(extractor);
            if (track < 0) throw new IOException("Source has no audio track");
            MediaFormat format = extractor.getTrackFormat(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime == null) throw new IOException("Audio track has no codec format");
            extractor.selectTrack(track);
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            muxer = new MediaMuxer(temp.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int outputTrack = muxer.addTrack(format);
            muxer.start();
            muxerStarted = true;
            ByteBuffer buffer = ByteBuffer.allocateDirect(Math.max(256 * 1024,
                    format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                            ? format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 0));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long firstPts = Long.MIN_VALUE;
            long lastPts = Long.MIN_VALUE;
            while (!cancel.isCancelled()) {
                long pts = extractor.getSampleTime();
                if (pts < 0 || pts >= interval.getEndUs()) break;
                if (interval.contains(pts)) {
                    long sampleSize = extractor.getSampleSize();
                    if (sampleSize < 0) break;
                    if (sampleSize > Integer.MAX_VALUE) {
                        throw new IOException("Audio sample exceeds the maximum supported size");
                    }
                    if (sampleSize > buffer.capacity()) {
                        buffer = ByteBuffer.allocateDirect((int) sampleSize);
                    }
                    buffer.clear();
                    int size = extractor.readSampleData(buffer, 0);
                    if (size < 0) break;
                    int sampleFlags = extractor.getSampleFlags();
                    if ((sampleFlags & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0) {
                        throw new IOException("Encrypted audio packets cannot be copied into a local sticker draft");
                    }
                    if ((sampleFlags & MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
                        throw new IOException("Partial audio packets are not supported by the local clip extractor");
                    }
                    int muxerFlags = (sampleFlags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                            ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    info.set(0, size, pts - interval.getStartUs(), muxerFlags);
                    muxer.writeSampleData(outputTrack, buffer, info);
                    if (firstPts == Long.MIN_VALUE) firstPts = pts;
                    lastPts = pts;
                }
                if (!extractor.advance()) break;
            }
            if (cancel.isCancelled()) throw new CancellationException("Audio extraction cancelled");
            if (firstPts == Long.MIN_VALUE) throw new IOException("No audio packets in selected interval");
            muxer.stop();
            muxerStarted = false;
            muxer.release();
            muxer = null;
            try (FileChannel channel = FileChannel.open(temp.toPath(), java.nio.file.StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            try {
                java.nio.file.Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                throw new IOException("Atomic publication is not supported for audio output", e);
            }
            published = true;
            return new Result(destination, mime, interval, firstPts, lastPts);
        } catch (CancellationException e) {
            throw e;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Unable to extract or write audio clip", e);
        } finally {
            if (muxer != null) {
                try { if (muxerStarted) muxer.stop(); } catch (RuntimeException ignored) { }
                muxer.release();
            }
            extractor.release();
            if (!published && temp.exists() && !temp.delete()) temp.deleteOnExit();
        }
    }

    private static int findAudioTrack(MediaExtractor extractor) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) return i;
        }
        return -1;
    }
}
