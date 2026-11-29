package com.stickersonoro.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

/**
 * Pruebas unitarias para el puente de transformación del editor.
 */
public final class EditorTransformBridgeTest {

    @Test
    public void toTransformShapeMapsAllControlShapesCorrectly() {
        assertEquals(StickerEditTransform.Shape.SQUARE,
                EditorTransformBridge.toTransformShape(StickerEditorControlsView.SHAPE_SQUARE));
        assertEquals(StickerEditTransform.Shape.ROUNDED,
                EditorTransformBridge.toTransformShape(StickerEditorControlsView.SHAPE_ROUNDED));
        assertEquals(StickerEditTransform.Shape.CIRCLE,
                EditorTransformBridge.toTransformShape(StickerEditorControlsView.SHAPE_CIRCLE));
        assertEquals(StickerEditTransform.Shape.SQUARE,
                EditorTransformBridge.toTransformShape(999));
    }

    @Test
    public void toCornerRadiusFractionMapsAndClampsBounds() {
        assertEquals(0.0f, EditorTransformBridge.toCornerRadiusFraction(0), 0.0001f);
        assertEquals(16.0f / 512.0f, EditorTransformBridge.toCornerRadiusFraction(16), 0.0001f);
        assertEquals(64.0f / 512.0f, EditorTransformBridge.toCornerRadiusFraction(64), 0.0001f);
        assertEquals(0.125f, EditorTransformBridge.toCornerRadiusFraction(64), 0.0001f);

        // Clamping inferior y superior
        assertEquals(0.0f, EditorTransformBridge.toCornerRadiusFraction(-10), 0.0001f);
        assertEquals(0.125f, EditorTransformBridge.toCornerRadiusFraction(200), 0.0001f);
    }

    @Test
    public void toBorderWidthFractionMapsAndClampsBounds() {
        // Desactivado siempre retorna 0.0f
        assertEquals(0.0f, EditorTransformBridge.toBorderWidthFraction(false, 8), 0.0001f);
        assertEquals(0.0f, EditorTransformBridge.toBorderWidthFraction(true, 0), 0.0001f);
        assertEquals(4.0f / 512.0f, EditorTransformBridge.toBorderWidthFraction(true, 4), 0.0001f);
        assertEquals(16.0f / 512.0f, EditorTransformBridge.toBorderWidthFraction(true, 16), 0.0001f);
        assertEquals(0.03125f, EditorTransformBridge.toBorderWidthFraction(true, 16), 0.0001f);

        // Clamping
        assertEquals(0.0f, EditorTransformBridge.toBorderWidthFraction(true, -5), 0.0001f);
        assertEquals(0.03125f, EditorTransformBridge.toBorderWidthFraction(true, 50), 0.0001f);
    }

    @Test
    public void applyShapePreservesOtherFields() {
        StickerEditTransform initial = StickerEditTransform.defaults()
                .withScale(2.0f)
                .withPan(0.3f, -0.2f)
                .withBorderWidthFraction(0.02f)
                .withBorderColorArgb(0xFF00FF00);

        StickerEditTransform updated = EditorTransformBridge.applyShape(
                initial, StickerEditorControlsView.SHAPE_ROUNDED, 32);

        assertEquals(StickerEditTransform.Shape.ROUNDED, updated.getShape());
        assertEquals(32.0f / 512.0f, updated.getCornerRadiusFraction(), 0.0001f);
        assertEquals(2.0f, updated.getScale(), 0.0f);
        assertEquals(0.3f, updated.getPanX(), 0.0f);
        assertEquals(-0.2f, updated.getPanY(), 0.0f);
        assertEquals(0.02f, updated.getBorderWidthFraction(), 0.0f);
        assertEquals(0xFF00FF00, updated.getBorderColorArgb());
    }

    @Test
    public void applyZoomClampsToValidRange() {
        StickerEditTransform initial = StickerEditTransform.defaults();

        StickerEditTransform normal = EditorTransformBridge.applyZoom(initial, 1.8f);
        assertEquals(1.8f, normal.getScale(), 0.0001f);

        StickerEditTransform under = EditorTransformBridge.applyZoom(initial, 0.5f);
        assertEquals(1.0f, under.getScale(), 0.0001f);

        StickerEditTransform over = EditorTransformBridge.applyZoom(initial, 4.5f);
        assertEquals(3.0f, over.getScale(), 0.0001f);
    }

    @Test
    public void applyPinchZoomUsesDistanceRatioAndRejectsInvalidDistances() {
        StickerEditTransform initial = StickerEditTransform.defaults().withScale(1.2f);

        StickerEditTransform zoomed = EditorTransformBridge.applyPinchZoom(initial, 100.0f, 150.0f);
        assertEquals(1.8f, zoomed.getScale(), 0.0001f);

        StickerEditTransform capped = EditorTransformBridge.applyPinchZoom(initial, 100.0f, 500.0f);
        assertEquals(3.0f, capped.getScale(), 0.0f);

        StickerEditTransform reduced = EditorTransformBridge.applyPinchZoom(initial, 150.0f, 100.0f);
        assertEquals(1.0f, reduced.getScale(), 0.0f);

        assertThrows(IllegalArgumentException.class,
                () -> EditorTransformBridge.applyPinchZoom(initial, 0.0f, 100.0f));
        assertThrows(IllegalArgumentException.class,
                () -> EditorTransformBridge.applyPinchZoom(initial, 100.0f, Float.NaN));
    }

    @Test
    public void applyPanStepAndDeltaAccumulateAndClamp() {
        StickerEditTransform initial = StickerEditTransform.defaults();

        // Paso discreto
        StickerEditTransform stepRight = EditorTransformBridge.applyPanStep(
                initial, StickerEditorControlsView.PAN_RIGHT, 0, 0.1f);
        assertEquals(0.1f, stepRight.getPanX(), 0.0001f);
        assertEquals(0.0f, stepRight.getPanY(), 0.0001f);

        StickerEditTransform stepUp = EditorTransformBridge.applyPanStep(
                stepRight, 0, StickerEditorControlsView.PAN_UP, 0.15f);
        assertEquals(0.1f, stepUp.getPanX(), 0.0001f);
        assertEquals(-0.15f, stepUp.getPanY(), 0.0001f);

        // Clamping en los extremos
        StickerEditTransform extreme = EditorTransformBridge.applyPanStep(initial, 1, -1, 2.0f);
        assertEquals(1.0f, extreme.getPanX(), 0.0001f);
        assertEquals(-1.0f, extreme.getPanY(), 0.0001f);

        // Desplazamiento continuo (delta)
        StickerEditTransform delta = EditorTransformBridge.applyPanDelta(initial, 0.25f, -0.35f);
        assertEquals(0.25f, delta.getPanX(), 0.0001f);
        assertEquals(-0.35f, delta.getPanY(), 0.0001f);
    }

    @Test
    public void resetFramingResetsScaleAndPanOnly() {
        StickerEditTransform styled = StickerEditTransform.defaults()
                .withShape(StickerEditTransform.Shape.CIRCLE)
                .withScale(2.5f)
                .withPan(0.5f, -0.5f)
                .withBorderWidthFraction(0.015f)
                .withBorderColorArgb(0xFFFF0000);

        StickerEditTransform reset = EditorTransformBridge.resetFraming(styled);

        assertEquals(1.0f, reset.getScale(), 0.0f);
        assertEquals(0.0f, reset.getPanX(), 0.0f);
        assertEquals(0.0f, reset.getPanY(), 0.0f);
        assertEquals(StickerEditTransform.Shape.CIRCLE, reset.getShape());
        assertEquals(0.015f, reset.getBorderWidthFraction(), 0.0f);
        assertEquals(0xFFFF0000, reset.getBorderColorArgb());
    }

    @Test
    public void applyBorderSetsWidthAndColor() {
        StickerEditTransform initial = StickerEditTransform.defaults();

        StickerEditTransform enabled = EditorTransformBridge.applyBorder(
                initial, true, 8, 0xFF00E5FF);
        assertEquals(8.0f / 512.0f, enabled.getBorderWidthFraction(), 0.0001f);
        assertEquals(0xFF00E5FF, enabled.getBorderColorArgb());

        StickerEditTransform disabled = EditorTransformBridge.applyBorder(
                enabled, false, 8, 0xFF00E5FF);
        assertEquals(0.0f, disabled.getBorderWidthFraction(), 0.0f);
    }
}
