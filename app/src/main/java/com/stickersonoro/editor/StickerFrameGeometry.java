package com.stickersonoro.editor;

/** Pure-Java calculations shared by frame rendering and geometry tests. */
public final class StickerFrameGeometry {
    public static final int OUTPUT_SIZE = 512;

    private StickerFrameGeometry() { }

    /** Returns whether the rotation is one of the four supported right-angle rotations. */
    public static boolean isValidRotation(int rotationDegrees) {
        return rotationDegrees == 0 || rotationDegrees == 90
                || rotationDegrees == 180 || rotationDegrees == 270;
    }

    public static int orientedWidth(int width, int height, int rotationDegrees) {
        requireDimensionsAndRotation(width, height, rotationDegrees);
        return rotationDegrees == 90 || rotationDegrees == 270 ? height : width;
    }

    public static int orientedHeight(int width, int height, int rotationDegrees) {
        requireDimensionsAndRotation(width, height, rotationDegrees);
        return rotationDegrees == 90 || rotationDegrees == 270 ? width : height;
    }

    /** Uniform scale that fits the entire oriented source into the square output. */
    public static float fitScale(int width, int height, int rotationDegrees) {
        int orientedWidth = orientedWidth(width, height, rotationDegrees);
        int orientedHeight = orientedHeight(width, height, rotationDegrees);
        return Math.min((float) OUTPUT_SIZE / orientedWidth,
                (float) OUTPUT_SIZE / orientedHeight);
    }

    /** Centered source-to-output scale after applying the edit zoom. */
    public static float contentScale(int width, int height, int rotationDegrees,
            StickerEditTransform transform) {
        if (transform == null) {
            throw new IllegalArgumentException("transform must not be null");
        }
        return fitScale(width, height, rotationDegrees) * transform.getScale();
    }

    /** Pan in output pixels; normalized pan values are fractions of the canvas side. */
    public static float panPixels(float normalizedPan) {
        if (!Float.isFinite(normalizedPan) || normalizedPan < -1.0f || normalizedPan > 1.0f) {
            throw new IllegalArgumentException("normalizedPan must be finite and in [-1, 1]");
        }
        return normalizedPan * OUTPUT_SIZE;
    }

    private static void requireDimensionsAndRotation(int width, int height, int rotationDegrees) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("source dimensions must be positive");
        }
        if (!isValidRotation(rotationDegrees)) {
            throw new IllegalArgumentException("rotationDegrees must be 0, 90, 180, or 270");
        }
    }
}
