package com.stickersonoro.editor.media;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Sequential animated WebP encoder. Frames are RGBA byte arrays for a 512x512 canvas and are
 * released to the caller as soon as their native add call completes. This writes a silent visual
 * asset only; associated audio is a separate asset, and synchronization is outside this encoder.
 */
public final class AnimatedWebpEncoder {
    public static final int WIDTH = 512;
    public static final int HEIGHT = 512;
    public static final int BYTES_PER_FRAME = WIDTH * HEIGHT * 4;
    public static final int MIN_FRAME_DURATION_MS = 8;
    public static final int MIN_CLIP_DURATION_MS = MIN_FRAME_DURATION_MS * 2;
    public static final int MAX_CLIP_DURATION_MS = 10_000;
    public static final int MAX_FRAMES = 300;
    public static final int MAX_OUTPUT_BYTES = 500 * 1024;
    /** Upper bound on output copied from native memory; separate from the 500 KiB accepted size. */
    public static final int MAX_NATIVE_RETURN_BYTES = 4 * 1024 * 1024;
    static final int[] QUALITY_ATTEMPTS = { 85, 70, 55, 40 };
    static final int MAX_ATTEMPTS = QUALITY_ATTEMPTS.length + 1;

    private final Backend backend;
    private final TempFileCleanup tempFileCleanup;

    public AnimatedWebpEncoder() { this(new JniBackend(), Files::deleteIfExists); }

    AnimatedWebpEncoder(Backend backend) {
        this(backend, Files::deleteIfExists);
    }

    AnimatedWebpEncoder(Backend backend, TempFileCleanup tempFileCleanup) {
        if (backend == null) throw new IllegalArgumentException("encoder backend is required");
        if (tempFileCleanup == null) throw new IllegalArgumentException("temporary cleanup is required");
        this.backend = backend;
        this.tempFileCleanup = tempFileCleanup;
    }

    /**
     * Reads and encodes one frame at a time. Source timestamps and clip duration are microseconds
     * relative to the start of the clip and must start at zero. WebP stores frame times in whole
     * milliseconds, so source timestamps are rounded to the nearest millisecond at the JNI edge.
     * Returns false when cancelled; the destination is left untouched in that case.
     */
    public boolean encode(Path destination, long clipDurationUs, FrameSource source,
            Cancellation cancellation) throws IOException {
        if (source == null) throw new IllegalArgumentException("frame source is required");
        return encode(destination, clipDurationUs, ignoredFps -> source, 30, 1, cancellation);
    }

    /** Reopens the frame source for every attempt; only the active frame is held in memory. */
    boolean encode(Path destination, long clipDurationUs, FrameSourceFactory sourceFactory,
            int sourceFps, Cancellation cancellation) throws IOException {
        return encode(destination, clipDurationUs, sourceFactory, sourceFps, MAX_ATTEMPTS, cancellation);
    }

    private boolean encode(Path destination, long clipDurationUs, FrameSourceFactory sourceFactory,
            int sourceFps, int maxAttempts, Cancellation cancellation) throws IOException {
        if (destination == null || sourceFactory == null) {
            throw new IllegalArgumentException("destination and frame source factory are required");
        }
        if (sourceFps < 1 || sourceFps > 30) throw new IllegalArgumentException("source FPS must be 1-30");
        int clipDurationMs = validateClipDurationUs(clipDurationUs);
        Cancellation cancel = cancellation == null ? () -> false : cancellation;
        if (cancel.isCancelled()) return false;

        Path output = destination.toAbsolutePath().normalize();
        Path parent = output.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IOException("Output directory does not exist");
        }

        byte[] encoded = null;
        SizeLimitException lastSizeFailure = null;
        int reducedFps = Math.max(1, sourceFps / 2);
        int availableAttempts = reducedFps < sourceFps ? MAX_ATTEMPTS : QUALITY_ATTEMPTS.length;
        int attemptCount = Math.min(availableAttempts, maxAttempts);
        for (int attempt = 0; attempt < attemptCount; attempt++) {
            if (cancel.isCancelled()) return false;
            int quality = QUALITY_ATTEMPTS[Math.min(attempt, QUALITY_ATTEMPTS.length - 1)];
            int fps = attempt < QUALITY_ATTEMPTS.length ? sourceFps : reducedFps;
            try {
                encoded = encodeAttempt(clipDurationUs, clipDurationMs, sourceFactory,
                        quality, fps, cancel);
                break;
            } catch (SizeLimitException oversized) {
                lastSizeFailure = oversized;
            }
        }
        if (cancel.isCancelled()) return false;
        if (encoded == null) {
            throw lastSizeFailure == null
                    ? new SizeLimitException("Animated WebP exceeds the 500 KiB limit; shorten the selected clip")
                    : lastSizeFailure;
        }

        Path temporary = null;
        Throwable primaryFailure = null;
        try {
            if (cancel.isCancelled()) return false;
            String prefix = output.getFileName().toString() + ".";
            if (prefix.length() < 3) prefix = (prefix + "___").substring(0, 3);
            temporary = Files.createTempFile(parent, prefix, ".webp-part");
            try (FileChannel channel = FileChannel.open(temporary,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.wrap(encoded);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            if (cancel.isCancelled()) return false;
            try {
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                throw new IOException("Output storage does not support atomic publication", e);
            }
            temporary = null;
            return true;
        } catch (IOException e) {
            primaryFailure = e;
            throw e;
        } catch (RuntimeException e) {
            IOException wrapped = new IOException("Animated WebP encoding failed: " + safeMessage(e), e);
            primaryFailure = wrapped;
            throw wrapped;
        } catch (Error e) {
            primaryFailure = e;
            throw e;
        } finally {
            if (temporary != null) {
                try {
                    tempFileCleanup.delete(temporary);
                } catch (IOException | RuntimeException e) {
                    IOException deleteFailure = new IOException("Failed to delete temporary WebP output", e);
                    if (primaryFailure != null) primaryFailure.addSuppressed(deleteFailure);
                    else throw deleteFailure;
                }
            }
        }
    }

    private byte[] encodeAttempt(long clipDurationUs, int clipDurationMs,
            FrameSourceFactory sourceFactory, int quality, int fps, Cancellation cancel)
            throws IOException {
        FrameSource source = sourceFactory.open(fps);
        if (source == null) throw new IOException("Unable to reopen video frame source");
        long handle = 0L;
        Throwable primaryFailure = null;
        try (FrameSource closeableSource = source) {
            handle = backend.create(quality);
            int frameCount = 0;
            long previousTimestampUs = -1L;
            int previousTimestampMs = -1;
            Frame frame;
            while (true) {
                if (cancel.isCancelled()) return null;
                frame = closeableSource.next();
                if (frame == null) break;
                int timestampMs = validateFrame(frame, frameCount, previousTimestampUs,
                        previousTimestampMs, clipDurationUs, clipDurationMs);
                if (frameCount == MAX_FRAMES) {
                    throw new IOException("Clip exceeds the 300 frame limit");
                }
                backend.add(handle, frame.rgba, timestampMs);
                previousTimestampUs = frame.timestampUs;
                previousTimestampMs = timestampMs;
                frameCount++;
                // Do not retain source pixel arrays or Bitmaps between callback iterations.
                frame = null;
            }

            validateFrameCount(frameCount);
            validateFinalDuration(previousTimestampUs, previousTimestampMs, clipDurationUs,
                    clipDurationMs);
            if (cancel.isCancelled()) return null;
            byte[] attemptOutput = backend.finish(handle, clipDurationMs);
            if (attemptOutput == null || attemptOutput.length == 0) {
                throw new IOException("Native encoder returned empty output");
            }
            if (attemptOutput.length > MAX_OUTPUT_BYTES) {
                throw new SizeLimitException(
                        "Animated WebP exceeds the 500 KiB limit; shorten the selected clip");
            }
            return cancel.isCancelled() ? null : attemptOutput;
        } catch (IOException e) {
            primaryFailure = e;
            throw e;
        } catch (RuntimeException e) {
            IOException wrapped = new IOException("Animated WebP encoding failed: " + safeMessage(e), e);
            primaryFailure = wrapped;
            throw wrapped;
        } catch (Error e) {
            primaryFailure = e;
            throw e;
        } finally {
            IOException cleanupFailure = null;
            if (handle != 0L) {
                try {
                    backend.destroy(handle);
                } catch (RuntimeException e) {
                    cleanupFailure = new IOException("Failed to release native encoder", e);
                }
            }
            if (cleanupFailure != null) {
                if (primaryFailure != null) primaryFailure.addSuppressed(cleanupFailure);
                else throw cleanupFailure;
            }
        }
    }

    static int validateClipDurationUs(long clipDurationUs) throws IOException {
        if (clipDurationUs < MIN_CLIP_DURATION_MS * 1_000L ||
                clipDurationUs > MAX_CLIP_DURATION_MS * 1_000L) {
            throw new IOException("Animated clip duration must be between 16 ms and 10 seconds");
        }
        return toWebpMilliseconds(clipDurationUs);
    }

    static int toWebpMilliseconds(long timestampUs) {
        return (int) ((timestampUs + 500L) / 1_000L);
    }

    static void validateFrameCount(int count) throws IOException {
        if (count < 2) throw new IOException("At least two frames are required for animation");
        if (count > MAX_FRAMES) throw new IOException("Clip exceeds the 300 frame limit");
    }

    static int validateFrame(Frame frame, int index, long previousTimestampUs,
            int previousTimestampMs, long clipDurationUs, int clipDurationMs) throws IOException {
        if (frame == null || frame.rgba == null || frame.rgba.length != BYTES_PER_FRAME) {
            throw new IOException("Each frame must contain exactly 512x512 RGBA pixels");
        }
        long timestampUs = frame.timestampUs;
        int timestampMs = toWebpMilliseconds(timestampUs);
        if (index == 0 && timestampUs != 0) {
            throw new IOException("The first frame timestamp must be zero");
        }
        if (timestampUs < 0 || timestampUs >= clipDurationUs) {
            throw new IOException("Frame timestamp is outside the selected clip");
        }
        if (index > 0 && (timestampUs - previousTimestampUs < MIN_FRAME_DURATION_MS * 1_000L ||
                timestampMs - previousTimestampMs < MIN_FRAME_DURATION_MS)) {
            throw new IOException("Frame timestamps must increase by at least 8 ms");
        }
        return timestampMs;
    }

    static void validateFinalDuration(long lastTimestampUs, int lastTimestampMs,
            long clipDurationUs, int clipDurationMs) throws IOException {
        if (lastTimestampUs < 0 || clipDurationUs - lastTimestampUs < MIN_FRAME_DURATION_MS * 1_000L ||
                clipDurationMs - lastTimestampMs < MIN_FRAME_DURATION_MS) {
            throw new IOException("The final frame duration must be at least 8 ms");
        }
    }

    private static String safeMessage(RuntimeException error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? "native error" : message;
    }

    public interface FrameSource extends AutoCloseable {
        Frame next() throws IOException;
        @Override default void close() throws IOException { }
    }
    interface FrameSourceFactory { FrameSource open(int framesPerSecond) throws IOException; }
    public interface Cancellation { boolean isCancelled(); }
    interface TempFileCleanup { void delete(Path path) throws IOException; }

    public static final class Frame {
        private final byte[] rgba;
        private final long timestampUs;
        public Frame(byte[] rgba, long timestampUs) {
            this.rgba = rgba;
            this.timestampUs = timestampUs;
        }
        public byte[] getRgba() { return rgba; }
        public long getTimestampUs() { return timestampUs; }
    }

    interface Backend {
        long create(int quality);
        void add(long handle, byte[] rgba, int timestampMs);
        byte[] finish(long handle, int clipDurationMs) throws IOException;
        void destroy(long handle);
    }

    private static final class JniBackend implements Backend {
        static { System.loadLibrary("sticker_webp_encoder"); }
        @Override public long create(int quality) { return nativeCreate(quality); }
        @Override public void add(long handle, byte[] rgba, int timestampMs) {
            nativeAddFrame(handle, rgba, timestampMs);
        }
        @Override public byte[] finish(long handle, int durationMs) {
            return nativeFinish(handle, durationMs);
        }
        @Override public void destroy(long handle) { nativeDestroy(handle); }
    }

    private static native long nativeCreate(int quality);
    private static native void nativeAddFrame(long handle, byte[] rgba, int timestampMs);
    private static native byte[] nativeFinish(long handle, int clipDurationMs);
    private static native void nativeDestroy(long handle);

    public static final class SizeLimitException extends IOException {
        public SizeLimitException(String message) { super(message); }
    }
}
