package com.stickersonoro.editor.media.audio;

/** Pure time-window rules shared by the extractor and JVM tests. Times are microseconds. */
public final class AudioClipInterval {
    private final long startUs;
    private final long endUs;

    private AudioClipInterval(long startUs, long endUs) {
        this.startUs = startUs;
        this.endUs = endUs;
    }

    public static AudioClipInterval of(long startUs, long durationUs) {
        if (startUs < 0 || durationUs <= 0 || startUs > Long.MAX_VALUE - durationUs) {
            throw new IllegalArgumentException("Audio interval must be positive and finite");
        }
        return new AudioClipInterval(startUs, startUs + durationUs);
    }

    public long getStartUs() { return startUs; }
    public long getEndUs() { return endUs; }
    public long getDurationUs() { return endUs - startUs; }

    /** Include packets whose presentation timestamp falls inside [start,end). */
    public boolean contains(long presentationTimeUs) {
        return presentationTimeUs >= startUs && presentationTimeUs < endUs;
    }

    /** Packet-boundary offset from requested start; negative means the first packet precedes it. */
    public static long sourceOffsetUs(long firstPacketPtsUs, long requestedStartUs) {
        return firstPacketPtsUs - requestedStartUs;
    }

    /** Nonnegative span covered by packet timestamps, excluding unknown duration of final packet. */
    public static long packetTimestampSpanUs(long firstPacketPtsUs, long lastPacketPtsUs) {
        return Math.max(0L, lastPacketPtsUs - firstPacketPtsUs);
    }
}
