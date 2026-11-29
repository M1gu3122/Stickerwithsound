package com.stickersonoro.editor;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Contrato del cálculo del fragmento seleccionable (inicio y duración) que comparten
 * el editor y sus pruebas. No depende de Android: es aritmética pura sobre milisegundos.
 */
public final class ClipBoundsTest {

    @Test
    public void maxClipLengthIsTenSeconds() {
        assertEquals(10_000, ClipBounds.MAX_CLIP_MS);
    }

    @Test
    public void zeroDurationProducesEmptyWindow() {
        ClipBounds bounds = ClipBounds.forDuration(0);

        assertEquals(0, bounds.minLengthMs());
        assertEquals(0, bounds.maxStartMs());
        assertEquals(0, bounds.maxLengthMs(0));
        assertEquals(0, bounds.clampStart(500));
        assertEquals(0, bounds.clampLength(0, 5_000));
    }

    @Test
    public void negativeDurationIsTreatedAsEmptyWindow() {
        ClipBounds bounds = ClipBounds.forDuration(-4_000);

        assertEquals(0, bounds.minLengthMs());
        assertEquals(0, bounds.maxStartMs());
        assertEquals(0, bounds.maxLengthMs(0));
        assertEquals(0, bounds.clampStart(-1));
        assertEquals(0, bounds.clampLength(-1, 3_000));
    }

    @Test
    public void sourceShorterThanMinimumUsesWholeSource() {
        ClipBounds bounds = ClipBounds.forDuration(800);

        assertEquals(800, bounds.minLengthMs());
        assertEquals(0, bounds.maxStartMs());
        assertEquals(800, bounds.maxLengthMs(0));
        assertEquals(0, bounds.clampStart(300));
        assertEquals(800, bounds.clampLength(0, 300));
        assertEquals(800, bounds.clampLength(0, 9_000));
    }

    @Test
    public void lengthIsCappedAtTenSeconds() {
        ClipBounds bounds = ClipBounds.forDuration(60_000);

        assertEquals(1_000, bounds.minLengthMs());
        assertEquals(59_000, bounds.maxStartMs());
        assertEquals(10_000, bounds.maxLengthMs(0));
        assertEquals(10_000, bounds.clampLength(0, 30_000));
    }

    @Test
    public void exactTenSecondBoundaryIsKept() {
        ClipBounds bounds = ClipBounds.forDuration(12_000);

        assertEquals(10_000, bounds.maxLengthMs(2_000));
        assertEquals(10_000, bounds.clampLength(2_000, 10_000));
    }

    @Test
    public void negativeStartIsClampedToZero() {
        ClipBounds bounds = ClipBounds.forDuration(60_000);

        assertEquals(0, bounds.clampStart(-2_000));
    }

    @Test
    public void startPastTheEndIsClampedToLastPossibleWindow() {
        ClipBounds bounds = ClipBounds.forDuration(60_000);

        assertEquals(59_000, bounds.clampStart(59_001));
        assertEquals(59_000, bounds.clampStart(120_000));
    }

    @Test
    public void startIsClampedBeforeTheEndOfSource() {
        ClipBounds bounds = ClipBounds.forDuration(8_000);

        assertEquals(2_000, bounds.maxLengthMs(6_000));
        assertEquals(2_000, bounds.clampLength(6_000, 5_000));
        assertEquals(8_000, bounds.clampLength(0, 8_000));
    }

    @Test
    public void invalidStartPassedToClampLengthIsClampedFirst() {
        ClipBounds bounds = ClipBounds.forDuration(8_000);

        assertEquals(1_000, bounds.clampLength(99_999, 5_000));
        assertEquals(8_000, bounds.clampLength(-3_000, 8_000));
    }

    @Test
    public void requestedLengthBelowMinimumIsRaisedToMinimum() {
        ClipBounds bounds = ClipBounds.forDuration(20_000);

        assertEquals(1_000, bounds.clampLength(0, 10));
        assertEquals(1_000, bounds.clampLength(0, -5_000));
    }
}
