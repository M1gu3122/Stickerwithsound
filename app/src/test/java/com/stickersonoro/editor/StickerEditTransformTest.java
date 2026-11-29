package com.stickersonoro.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

/**
 * Comportamiento del estado visual inmutable que comparten el editor y el renderizador.
 *
 * <p>Se comprueba que cada actualización produce una copia independiente, que los límites se
 * aceptan en sus extremos exactos y que cualquier valor fuera de contrato se rechaza en lugar de
 * recortarse en silencio.</p>
 */
public final class StickerEditTransformTest {

    @Test
    public void defaultsDescribeACenteredSquareStickerWithVisibleCornersAndNoBorder() {
        StickerEditTransform defaults = StickerEditTransform.defaults();

        assertEquals(1.0f, defaults.getScale(), 0.0f);
        assertEquals(0.0f, defaults.getPanX(), 0.0f);
        assertEquals(0.0f, defaults.getPanY(), 0.0f);
        assertEquals(StickerEditTransform.Shape.SQUARE, defaults.getShape());
        assertEquals(0.125f, defaults.getCornerRadiusFraction(), 0.0f);
        assertEquals(0.0f, defaults.getBorderWidthFraction(), 0.0f);
        assertEquals(0xFFF4FF85, defaults.getBorderColorArgb());
    }

    @Test
    public void repeatedDefaultsAreEqualAndInterchangeable() {
        StickerEditTransform first = StickerEditTransform.defaults();
        StickerEditTransform second = StickerEditTransform.defaults();

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertEquals(first.withScale(1.0f), second);
    }

    @Test
    public void updatingOneControlLeavesThePreviousTransformUntouched() {
        StickerEditTransform original = StickerEditTransform.defaults()
                .withShape(StickerEditTransform.Shape.ROUNDED);

        StickerEditTransform scaled = original.withScale(2.0f);
        StickerEditTransform panned = original.withPan(0.25f, -0.5f);
        StickerEditTransform bordered = original.withBorderWidthFraction(0.01f);
        StickerEditTransform recolored = original.withBorderColorArgb(0xFF000000);

        assertEquals(1.0f, original.getScale(), 0.0f);
        assertEquals(0.0f, original.getPanX(), 0.0f);
        assertEquals(0.0f, original.getBorderWidthFraction(), 0.0f);
        assertEquals(0xFFF4FF85, original.getBorderColorArgb());

        assertEquals(2.0f, scaled.getScale(), 0.0f);
        assertEquals(1.0f, panned.getScale(), 0.0f);
        assertEquals(0.25f, panned.getPanX(), 0.0f);
        assertEquals(-0.5f, panned.getPanY(), 0.0f);
        assertEquals(0.01f, bordered.getBorderWidthFraction(), 0.0f);
        assertEquals(0xFF000000, recolored.getBorderColorArgb());
        assertEquals(StickerEditTransform.Shape.ROUNDED, scaled.getShape());
        assertEquals(0.125f, bordered.getCornerRadiusFraction(), 0.0f);
    }

    @Test
    public void chainedUpdatesKeepEveryValueTheySet() {
        StickerEditTransform transform = StickerEditTransform.defaults()
                .withScale(2.5f)
                .withPan(-0.4f, 0.6f)
                .withShape(StickerEditTransform.Shape.CIRCLE)
                .withCornerRadiusFraction(0.3f)
                .withBorderWidthFraction(0.02f)
                .withBorderColorArgb(0x80112233);

        assertEquals(2.5f, transform.getScale(), 0.0f);
        assertEquals(-0.4f, transform.getPanX(), 0.0f);
        assertEquals(0.6f, transform.getPanY(), 0.0f);
        assertEquals(StickerEditTransform.Shape.CIRCLE, transform.getShape());
        assertEquals(0.3f, transform.getCornerRadiusFraction(), 0.0f);
        assertEquals(0.02f, transform.getBorderWidthFraction(), 0.0f);
        assertEquals(0x80112233, transform.getBorderColorArgb());
    }

    @Test
    public void exactBoundsAreAccepted() {
        StickerEditTransform atMaximum = StickerEditTransform.defaults()
                .withScale(3.0f)
                .withPan(1.0f, -1.0f)
                .withCornerRadiusFraction(0.5f)
                .withBorderWidthFraction(0.03125f);

        assertEquals(3.0f, atMaximum.getScale(), 0.0f);
        assertEquals(1.0f, atMaximum.getPanX(), 0.0f);
        assertEquals(-1.0f, atMaximum.getPanY(), 0.0f);
        assertEquals(0.5f, atMaximum.getCornerRadiusFraction(), 0.0f);
        assertEquals(0.03125f, atMaximum.getBorderWidthFraction(), 0.0f);

        StickerEditTransform atMinimum = StickerEditTransform.defaults()
                .withScale(1.0f)
                .withPan(-1.0f, 1.0f)
                .withCornerRadiusFraction(0.0f)
                .withBorderWidthFraction(0.0f);

        assertEquals(1.0f, atMinimum.getScale(), 0.0f);
        assertEquals(-1.0f, atMinimum.getPanX(), 0.0f);
        assertEquals(1.0f, atMinimum.getPanY(), 0.0f);
        assertEquals(0.0f, atMinimum.getCornerRadiusFraction(), 0.0f);
        assertEquals(0.0f, atMinimum.getBorderWidthFraction(), 0.0f);
    }

    @Test
    public void scaleOutsideOneToThreeIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withScale(0.999f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withScale(3.0001f));
    }

    @Test
    public void panOutsideMinusOneToOneIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withPan(-1.0001f, 0.0f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withPan(0.0f, 1.0001f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withPan(2.0f, 0.0f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withPan(0.0f, -2.0f));
    }

    @Test
    public void cornerRadiusOutsideZeroToHalfIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withCornerRadiusFraction(-0.0001f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withCornerRadiusFraction(0.5001f));
    }

    @Test
    public void borderWidthOutsideZeroToOneThirtySecondIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withBorderWidthFraction(-0.0001f));
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withBorderWidthFraction(0.03126f));
    }

    @Test
    public void nonFiniteNumbersAreRejectedForEveryFloatControl() {
        StickerEditTransform defaults = StickerEditTransform.defaults();
        float[] invalid = {
                Float.NaN,
                Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY,
        };

        for (float value : invalid) {
            assertThrows(IllegalArgumentException.class, () -> defaults.withScale(value));
            assertThrows(IllegalArgumentException.class, () -> defaults.withPan(value, 0.0f));
            assertThrows(IllegalArgumentException.class, () -> defaults.withPan(0.0f, value));
            assertThrows(IllegalArgumentException.class,
                    () -> defaults.withCornerRadiusFraction(value));
            assertThrows(IllegalArgumentException.class,
                    () -> defaults.withBorderWidthFraction(value));
        }
    }

    @Test
    public void nullShapeIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerEditTransform.defaults().withShape(null));
    }

    @Test
    public void negativeZeroBehavesLikeZero() {
        StickerEditTransform zeroRadius = StickerEditTransform.defaults()
                .withCornerRadiusFraction(0.0f);

        assertEquals(StickerEditTransform.defaults(),
                StickerEditTransform.defaults().withPan(-0.0f, -0.0f));
        assertEquals(StickerEditTransform.defaults(),
                StickerEditTransform.defaults().withBorderWidthFraction(-0.0f));
        assertEquals(zeroRadius, zeroRadius.withCornerRadiusFraction(-0.0f));
    }

    @Test
    public void equalValuesMatchRegardlessOfUpdateOrder() {
        StickerEditTransform ascending = StickerEditTransform.defaults()
                .withScale(2.0f)
                .withPan(0.5f, -0.5f)
                .withShape(StickerEditTransform.Shape.ROUNDED)
                .withCornerRadiusFraction(0.2f)
                .withBorderWidthFraction(0.01f)
                .withBorderColorArgb(0xFF00FF00);
        StickerEditTransform descending = StickerEditTransform.defaults()
                .withBorderColorArgb(0xFF00FF00)
                .withBorderWidthFraction(0.01f)
                .withCornerRadiusFraction(0.2f)
                .withShape(StickerEditTransform.Shape.ROUNDED)
                .withPan(0.5f, -0.5f)
                .withScale(2.0f);

        assertEquals(ascending, descending);
        assertEquals(ascending.hashCode(), descending.hashCode());
    }

    @Test
    public void changingAnySingleValueBreaksEquality() {
        StickerEditTransform base = StickerEditTransform.defaults()
                .withScale(2.0f)
                .withPan(0.5f, -0.5f)
                .withShape(StickerEditTransform.Shape.CIRCLE)
                .withCornerRadiusFraction(0.2f)
                .withBorderWidthFraction(0.01f)
                .withBorderColorArgb(0xFF00FF00);

        assertNotEquals(base, base.withScale(2.1f));
        assertNotEquals(base, base.withPan(0.4f, -0.5f));
        assertNotEquals(base, base.withPan(0.5f, -0.4f));
        assertNotEquals(base, base.withShape(StickerEditTransform.Shape.SQUARE));
        assertNotEquals(base, base.withCornerRadiusFraction(0.3f));
        assertNotEquals(base, base.withBorderWidthFraction(0.02f));
        assertNotEquals(base, base.withBorderColorArgb(0xFF00FF01));
        assertNotEquals(base, null);
        assertNotEquals(base, "StickerEditTransform");
    }
}
