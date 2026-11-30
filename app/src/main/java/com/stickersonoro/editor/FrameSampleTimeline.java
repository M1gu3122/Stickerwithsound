package com.stickersonoro.editor;

import java.util.Iterator;
import java.util.NoSuchElementException;

/** Pure-Java, bounded-rate timeline; timestamps are targets in source-media microseconds. */
public final class FrameSampleTimeline implements Iterable<Long> {
    private final long startUs;
    private final long endUs;
    private final int framesPerSecond;

    public FrameSampleTimeline(FrameSamplingConfig config) {
        if (config == null) throw new IllegalArgumentException("config must not be null");
        startUs = config.getStartUs();
        endUs = config.getEndUs();
        framesPerSecond = config.getFramesPerSecond();
    }

    @Override public Iterator<Long> iterator() {
        return new Iterator<Long>() {
            private long next = startUs;
            private long frameIndex;
            @Override public boolean hasNext() { return next < endUs; }
            @Override public Long next() {
                if (!hasNext()) throw new NoSuchElementException();
                long current = next;
                frameIndex++;
                next = startUs + frameIndex * 1_000_000L / framesPerSecond;
                return current;
            }
        };
    }
}
