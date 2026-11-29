package com.stickersonoro.editor.media.audio;

import org.junit.Test;

import static org.junit.Assert.*;

public class AudioClipIntervalTest {
    @Test public void rejectsInvalidAndOverflowingIntervals() {
        assertInvalid(-1, 1);
        assertInvalid(0, 0);
        assertInvalid(Long.MAX_VALUE, 1);
    }

    @Test public void intervalIsStartInclusiveAndEndExclusive() {
        AudioClipInterval clip = AudioClipInterval.of(1_000_000, 500_000);
        assertFalse(clip.contains(999_999));
        assertTrue(clip.contains(1_000_000));
        assertTrue(clip.contains(1_499_999));
        assertFalse(clip.contains(1_500_000));
    }

    @Test public void reportsPacketOffsetAndTimestampSpanIncludingNegativePrerollOffset() {
        assertEquals(-21_333, AudioClipInterval.sourceOffsetUs(978_667, 1_000_000));
        assertEquals(42_666, AudioClipInterval.packetTimestampSpanUs(978_667, 1_021_333));
        assertEquals(0, AudioClipInterval.packetTimestampSpanUs(12, 10));
    }

    private static void assertInvalid(long start, long duration) {
        try {
            AudioClipInterval.of(start, duration);
            fail("Expected invalid interval");
        } catch (IllegalArgumentException expected) { }
    }
}
