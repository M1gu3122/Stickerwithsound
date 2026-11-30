package com.stickersonoro.editor.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.io.IOException;
import org.junit.Test;

public final class AnimatedWebpExportCoordinatorTest {
    @Test public void mapsSourceTimesToClipRelativeTimelineStartingAtZero() throws Exception {
        assertEquals(0L, AnimatedWebpExportCoordinator.toClipRelativeTimestampUs(
                1_250_000L, 1_250_000L, 4_000_000L));
        assertEquals(750_000L, AnimatedWebpExportCoordinator.toClipRelativeTimestampUs(
                2_000_000L, 1_250_000L, 4_000_000L));
    }

    @Test(expected = IOException.class)
    public void rejectsSourceTimestampAtExclusiveClipEnd() throws Exception {
        AnimatedWebpExportCoordinator.toClipRelativeTimestampUs(4_000_000L,
                1_250_000L, 4_000_000L);
    }

    @Test public void convertsPackedArgbIntoExplicitRgbaChannelOrder() throws Exception {
        int[] pixels = new int[AnimatedWebpEncoder.WIDTH * AnimatedWebpEncoder.HEIGHT];
        pixels[0] = 0x7F123456;
        byte[] rgba = AnimatedWebpExportCoordinator.toRgbaBytes(pixels);
        assertArrayEquals(new byte[] { 0x12, 0x34, 0x56, 0x7F },
                new byte[] { rgba[0], rgba[1], rgba[2], rgba[3] });
    }
}
