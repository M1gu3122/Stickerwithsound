package com.stickersonoro.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class FrameSampleTimelineTest {
    @Test public void emitsOrderedTargetsInsideHalfOpenClipBounds() {
        List<Long> values = new ArrayList<>();
        for (long value : new FrameSampleTimeline(new FrameSamplingConfig(1_000_000,
                2_100_000, 4, 512))) values.add(value);
        assertEquals(java.util.Arrays.asList(1_000_000L, 1_250_000L, 1_500_000L,
                1_750_000L, 2_000_000L), values);
    }

    @Test public void samplesStartButNeverEndWhenClipIsShorterThanFramePeriod() {
        java.util.Iterator<Long> targets = new FrameSampleTimeline(
                new FrameSamplingConfig(8, 9, 30, 64)).iterator();
        assertTrue(targets.hasNext());
        assertEquals(Long.valueOf(8), targets.next());
        assertFalse(targets.hasNext());
    }

    @Test public void emitsExactlyThreeHundredTargetsForTenSecondsAtThirtyFps() {
        int count = 0;
        for (long ignored : new FrameSampleTimeline(new FrameSamplingConfig(0,
                ClipBounds.MAX_CLIP_MS * 1_000L, 30, 512))) {
            count++;
        }
        assertEquals(300, count);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidInterval() { new FrameSamplingConfig(10, 10, 10, 128); }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsClipLongerThanEditorLimit() {
        new FrameSamplingConfig(0, ClipBounds.MAX_CLIP_MS * 1_000L + 1, 10, 128);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnboundedFrameRate() { new FrameSamplingConfig(0, 1_000_000, 31, 128); }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnboundedResolution() { new FrameSamplingConfig(0, 1_000_000, 10, 2049); }

    @Test public void preservesSupportedRightAngleRotationMetadata() throws Exception {
        assertEquals(90, VideoFrameExtractor.parseRotation("90"));
        assertEquals(0, VideoFrameExtractor.parseRotation(null));
    }

    @Test(expected = java.io.IOException.class)
    public void rejectsUnsupportedRotationMetadata() throws Exception {
        VideoFrameExtractor.parseRotation("45");
    }
}
