package com.stickersonoro.editor.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import com.stickersonoro.editor.FrameSamplingConfig;
import com.stickersonoro.editor.StickerEditTransform;
import com.stickersonoro.editor.StickerFrameRenderer;
import com.stickersonoro.editor.VideoFrameExtractor;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Connects the video sampler, shared sticker renderer, and sequential WebP encoder.
 *
 * <p>This pipeline creates a silent visual WebP only. Audio synchronization is outside this
 * visual-only pipeline and remains unverified; this class does not produce or claim native
 * WhatsApp sound stickers.</p>
 */
public final class AnimatedWebpExportCoordinator {
    private AnimatedWebpExportCoordinator() { }

    /**
     * Exports the selected visual clip without retaining more than the current decoded/rendered
     * frame. Returns false if cancelled; the encoder leaves the destination untouched then.
     */
    public static boolean export(Context context, Uri source, FrameSamplingConfig sampling,
            StickerEditTransform transform, Path destination, Cancellation cancellation)
            throws IOException {
        if (context == null || source == null || sampling == null || transform == null
                || destination == null) {
            throw new IllegalArgumentException("context, source, sampling, transform, and destination are required");
        }
        Cancellation cancel = cancellation == null ? () -> false : cancellation;
        long clipStartUs = sampling.getStartUs();
        long clipDurationUs = sampling.getEndUs() - clipStartUs;
        AnimatedWebpEncoder.FrameSourceFactory frames = fps -> {
            FrameSamplingConfig attemptSampling = new FrameSamplingConfig(clipStartUs,
                    sampling.getEndUs(), fps, sampling.getMaxDimension());
            VideoFrameExtractor.FrameCursor cursor = VideoFrameExtractor.open(
                    context, source, attemptSampling, cancel::isCancelled);
            return new AnimatedWebpEncoder.FrameSource() {
                @Override public AnimatedWebpEncoder.Frame next() throws IOException {
                    if (cancel.isCancelled()) throw new ExportCancelledException();
                    VideoFrameExtractor.Frame decoded = cursor.next();
                    if (decoded == null) {
                        if (cancel.isCancelled()) throw new ExportCancelledException();
                        // Release the retriever before the encoder can finish and publish output.
                        cursor.close();
                        return null;
                    }
                    Bitmap rendered = null;
                    try {
                        if (cancel.isCancelled()) throw new ExportCancelledException();
                        long relativeTimestampUs = toClipRelativeTimestampUs(
                                decoded.getSourceTimestampUs(), clipStartUs,
                                sampling.getEndUs());
                        rendered = StickerFrameRenderer.render(decoded.getBitmap(),
                                decoded.getRotationDegrees(), transform);
                        return new AnimatedWebpEncoder.Frame(toRgbaBytes(rendered), relativeTimestampUs);
                    } finally {
                        if (rendered != null && !rendered.isRecycled()) rendered.recycle();
                        Bitmap input = decoded.getBitmap();
                        if (!input.isRecycled()) input.recycle();
                    }
                }
                @Override public void close() throws IOException { cursor.close(); }
            };
        };
        try {
            return new AnimatedWebpEncoder().encode(destination, clipDurationUs, frames,
                    sampling.getFramesPerSecond(), cancel::isCancelled);
        } catch (ExportCancelledException e) {
            if (e.getSuppressed().length != 0) {
                IOException cleanupFailure = new IOException(
                        "Visual WebP export was cancelled but encoder cleanup failed", e);
                for (Throwable suppressed : e.getSuppressed()) {
                    cleanupFailure.addSuppressed(suppressed);
                }
                throw cleanupFailure;
            }
            return false;
        }
    }

    private static final class ExportCancelledException extends IOException {
        private ExportCancelledException() { super("Visual WebP export was cancelled"); }
    }

    static long toClipRelativeTimestampUs(long sourceTimestampUs, long clipStartUs,
            long clipEndUs) throws IOException {
        if (clipStartUs < 0 || clipEndUs <= clipStartUs || sourceTimestampUs < clipStartUs
                || sourceTimestampUs >= clipEndUs) {
            throw new IOException("Sample timestamp is outside the selected clip");
        }
        return sourceTimestampUs - clipStartUs;
    }

    /** Converts Android's packed ARGB pixels explicitly to the encoder's R,G,B,A byte order. */
    static byte[] toRgbaBytes(Bitmap bitmap) throws IOException {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() != AnimatedWebpEncoder.WIDTH
                || bitmap.getHeight() != AnimatedWebpEncoder.HEIGHT) {
            throw new IOException("Rendered sticker frame must be a live 512x512 bitmap");
        }
        int[] argb = new int[AnimatedWebpEncoder.WIDTH * AnimatedWebpEncoder.HEIGHT];
        bitmap.getPixels(argb, 0, AnimatedWebpEncoder.WIDTH, 0, 0,
                AnimatedWebpEncoder.WIDTH, AnimatedWebpEncoder.HEIGHT);
        return toRgbaBytes(argb);
    }

    static byte[] toRgbaBytes(int[] argb) throws IOException {
        if (argb == null || argb.length != AnimatedWebpEncoder.WIDTH * AnimatedWebpEncoder.HEIGHT) {
            throw new IOException("Rendered sticker frame must contain exactly 512x512 pixels");
        }
        byte[] rgba = new byte[AnimatedWebpEncoder.BYTES_PER_FRAME];
        for (int i = 0, p = 0; i < argb.length; i++) {
            int color = argb[i];
            rgba[p++] = (byte) ((color >>> 16) & 0xff);
            rgba[p++] = (byte) ((color >>> 8) & 0xff);
            rgba[p++] = (byte) (color & 0xff);
            rgba[p++] = (byte) ((color >>> 24) & 0xff);
        }
        return rgba;
    }

    public interface Cancellation { boolean isCancelled(); }
}
