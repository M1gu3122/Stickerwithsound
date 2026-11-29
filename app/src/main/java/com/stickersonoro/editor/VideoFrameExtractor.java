package com.stickersonoro.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.io.IOException;

/** Sequential, bounded-memory frame sampler for a content or file URI. */
public final class VideoFrameExtractor {
    private VideoFrameExtractor() { }

    /** A frame's timestamp is its requested source-time target (not a decoder-reported PTS). */
    public static final class Frame {
        private final Bitmap bitmap;
        private final long sourceTimestampUs;
        private final int rotationDegrees;
        private Frame(Bitmap bitmap, long timestampUs, int rotationDegrees) {
            this.bitmap = bitmap;
            this.sourceTimestampUs = timestampUs;
            this.rotationDegrees = rotationDegrees;
        }
        /** The callback owns this bitmap and must recycle it before returning unless copied. */
        public Bitmap getBitmap() { return bitmap; }
        public long getSourceTimestampUs() { return sourceTimestampUs; }
        public int getRotationDegrees() { return rotationDegrees; }
    }

    public interface Cancellation { boolean isCancelled(); }
    public interface Callback {
        /** Called synchronously on the invoking thread; recycle the bitmap before returning. */
        void onFrame(Frame frame) throws IOException;
    }

    /**
     * Samples targets in ascending order without retaining prior frames. The callback runs on
     * the calling thread, so callers should invoke this from a worker executor. Decode failures
     * and callback failures propagate; no frame is fabricated or silently skipped.
     *
     * @return true when all frames were delivered, or false when cancelled. A caller receiving
     *         false must discard any partial output if it requires a complete animation.
     */
    public static boolean extract(Context context, Uri source, FrameSamplingConfig config,
            Cancellation cancellation, Callback callback) throws IOException {
        if (context == null || source == null || config == null || callback == null) {
            throw new IllegalArgumentException("context, source, config, and callback are required");
        }
        Cancellation cancel = cancellation == null ? () -> false : cancellation;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, source);
            int rotation = parseRotation(retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            for (long timestampUs : new FrameSampleTimeline(config)) {
                if (cancel.isCancelled()) return false;
                Bitmap bitmap = retriever.getScaledFrameAtTime(timestampUs,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        config.getMaxDimension(), config.getMaxDimension());
                if (bitmap == null) {
                    throw new IOException("Unable to decode video frame at " + timestampUs + " us");
                }
                boolean delivered = false;
                try {
                    if (cancel.isCancelled()) return false;
                    callback.onFrame(new Frame(bitmap, timestampUs, rotation));
                    delivered = true;
                } finally {
                    // Callback owns successfully delivered bitmaps. On cancellation before
                    // delivery, release the just-decoded bitmap here.
                    if (!delivered && !bitmap.isRecycled()) bitmap.recycle();
                }
            }
            return true;
        } catch (RuntimeException e) {
            throw new IOException("Unable to extract frames from source URI", e);
        } finally {
            retriever.release();
        }
    }

    static int parseRotation(String value) throws IOException {
        if (value == null) return 0;
        try {
            int degrees = Integer.parseInt(value);
            if (!StickerFrameGeometry.isValidRotation(degrees)) {
                throw new IOException("Unsupported video rotation: " + degrees);
            }
            return degrees;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid video rotation metadata", e);
        }
    }
}
