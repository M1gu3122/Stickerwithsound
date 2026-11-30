package com.stickersonoro.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Renders one decoded frame onto a transparent 512 by 512 sticker canvas. */
public final class StickerFrameRenderer {
    private static final float SIZE = StickerFrameGeometry.OUTPUT_SIZE;

    private StickerFrameRenderer() { }

    /**
     * Returns a new ARGB_8888 bitmap. The input is only read and is never mutated or recycled.
     * rotationDegrees describes the clockwise orientation to apply to the decoded bitmap.
     */
    public static Bitmap render(Bitmap source, int rotationDegrees,
            StickerEditTransform transform) {
        if (source == null) {
            throw new IllegalArgumentException("source bitmap must not be null");
        }
        if (source.isRecycled()) {
            throw new IllegalArgumentException("source bitmap must not be recycled");
        }
        if (source.getWidth() <= 0 || source.getHeight() <= 0) {
            throw new IllegalArgumentException("source bitmap dimensions must be positive");
        }
        if (!StickerFrameGeometry.isValidRotation(rotationDegrees)) {
            throw new IllegalArgumentException("rotationDegrees must be 0, 90, 180, or 270");
        }
        if (transform == null) {
            throw new IllegalArgumentException("transform must not be null");
        }

        Bitmap output = Bitmap.createBitmap(StickerFrameGeometry.OUTPUT_SIZE,
                StickerFrameGeometry.OUTPUT_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(android.graphics.Color.TRANSPARENT,
                android.graphics.PorterDuff.Mode.CLEAR);

        Path clipPath = createShapePath(transform, 0.0f);
        canvas.save();
        canvas.clipPath(clipPath);
        canvas.translate(SIZE / 2.0f
                        + StickerFrameGeometry.panPixels(transform.getPanX()),
                SIZE / 2.0f + StickerFrameGeometry.panPixels(transform.getPanY()));
        float scale = StickerFrameGeometry.contentScale(
                source.getWidth(), source.getHeight(), rotationDegrees, transform);
        canvas.scale(scale, scale);
        canvas.rotate(rotationDegrees);
        float halfWidth = source.getWidth() / 2.0f;
        float halfHeight = source.getHeight() / 2.0f;
        Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        imagePaint.setDither(true);
        canvas.drawBitmap(source, null,
                new RectF(-halfWidth, -halfHeight, halfWidth, halfHeight), imagePaint);
        canvas.restore();

        float borderWidth = transform.getBorderWidthFraction() * SIZE;
        if (borderWidth > 0.0f) {
            float inset = borderWidth / 2.0f;
            Path borderPath = createShapePath(transform, inset);
            Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(borderWidth);
            borderPaint.setColor(transform.getBorderColorArgb());
            borderPaint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(borderPath, borderPaint);
        }
        return output;
    }

    private static Path createShapePath(StickerEditTransform transform, float inset) {
        float left = inset;
        float top = inset;
        float right = SIZE - inset;
        float bottom = SIZE - inset;
        RectF bounds = new RectF(left, top, right, bottom);
        Path path = new Path();
        switch (transform.getShape()) {
            case SQUARE:
                path.addRect(bounds, Path.Direction.CW);
                break;
            case ROUNDED:
                float radius = Math.max(0.0f,
                        transform.getCornerRadiusFraction() * SIZE - inset);
                path.addRoundRect(bounds, radius, radius, Path.Direction.CW);
                break;
            case CIRCLE:
                path.addOval(bounds, Path.Direction.CW);
                break;
            default:
                throw new IllegalArgumentException("Unsupported sticker shape");
        }
        return path;
    }
}
