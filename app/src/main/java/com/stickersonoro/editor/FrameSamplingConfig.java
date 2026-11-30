package com.stickersonoro.editor;

/** Immutable limits for sequential frame sampling. */
public final class FrameSamplingConfig {
    private final long startUs;
    private final long endUs;
    private final int framesPerSecond;
    private final int maxDimension;

    public FrameSamplingConfig(long startUs, long endUs, int framesPerSecond,
            int maxDimension) {
        if (startUs < 0 || endUs <= startUs) {
            throw new IllegalArgumentException("clip interval must be positive and ordered");
        }
        if (endUs - startUs > ClipBounds.MAX_CLIP_MS * 1_000L) {
            throw new IllegalArgumentException("clip interval exceeds the maximum supported duration");
        }
        if (framesPerSecond < 1 || framesPerSecond > 30) {
            throw new IllegalArgumentException("frame rate must be between 1 and 30 fps");
        }
        if (maxDimension < 1 || maxDimension > 2048) {
            throw new IllegalArgumentException("max dimension must be between 1 and 2048");
        }
        this.startUs = startUs;
        this.endUs = endUs;
        this.framesPerSecond = framesPerSecond;
        this.maxDimension = maxDimension;
    }

    public long getStartUs() { return startUs; }
    public long getEndUs() { return endUs; }
    public int getFramesPerSecond() { return framesPerSecond; }
    public int getMaxDimension() { return maxDimension; }
}
