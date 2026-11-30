package com.stickersonoro.editor;

/**
 * Puente puro de Java para conectar los eventos de control de {@link StickerEditorControlsView}
 * con el estado inmutable {@link StickerEditTransform}.
 *
 * <p>Centraliza la conversión de unidades (dp a fracciones relativas del lienzo de 512 px),
 * el mapeo de formas y las operaciones de encuadre (escala, desplazamiento discreto y gestual)
 * para garantizar coherencia entre la interfaz de usuario y las pruebas unitarias.</p>
 */
public final class EditorTransformBridge {
    public static final float DEFAULT_PAN_STEP = 0.05f;

    private EditorTransformBridge() { }

    /**
     * Mapea el identificador entero de forma de la vista de controles al enum de transformación.
     */
    public static StickerEditTransform.Shape toTransformShape(int shapeType) {
        switch (shapeType) {
            case StickerEditorControlsView.SHAPE_ROUNDED:
                return StickerEditTransform.Shape.ROUNDED;
            case StickerEditorControlsView.SHAPE_CIRCLE:
                return StickerEditTransform.Shape.CIRCLE;
            case StickerEditorControlsView.SHAPE_SQUARE:
            default:
                return StickerEditTransform.Shape.SQUARE;
        }
    }

    /**
     * Convierte el radio de curvatura en dp (0 a 64 dp) a fracción relativa del lienzo (0.0 a 0.125).
     * 64 dp en un lienzo de 512 px equivale exactamente a 0.125f.
     */
    public static float toCornerRadiusFraction(int cornerRadiusDp) {
        int clampedDp = Math.max(StickerEditorControlsView.MIN_CORNER_RADIUS_DP,
                Math.min(StickerEditorControlsView.MAX_CORNER_RADIUS_DP, cornerRadiusDp));
        return (float) clampedDp / (float) StickerFrameGeometry.OUTPUT_SIZE;
    }

    /**
     * Convierte el grosor del borde en dp (0 a 16 dp) a fracción relativa del lienzo (0.0 a 0.03125).
     * 16 dp en un lienzo de 512 px equivale a 0.03125f (16/512).
     */
    public static float toBorderWidthFraction(boolean enabled, int widthDp) {
        if (!enabled) {
            return 0.0f;
        }
        int clampedDp = Math.max(StickerEditorControlsView.MIN_BORDER_WIDTH_DP,
                Math.min(StickerEditorControlsView.MAX_BORDER_WIDTH_DP, widthDp));
        return (float) clampedDp / (float) StickerFrameGeometry.OUTPUT_SIZE;
    }

    /**
     * Aplica un cambio de forma y radio de esquinas devolviendo una nueva transformación.
     */
    public static StickerEditTransform applyShape(StickerEditTransform current, int shapeType, int cornerRadiusDp) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        return base.withShape(toTransformShape(shapeType))
                .withCornerRadiusFraction(toCornerRadiusFraction(cornerRadiusDp));
    }

    /**
     * Aplica un nuevo factor de escala de zoom acotado a [1.0, 3.0].
     */
    public static StickerEditTransform applyZoom(StickerEditTransform current, float zoomScale) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        float clampedScale = Math.max(1.0f, Math.min(3.0f, zoomScale));
        return base.withScale(clampedScale);
    }

    /**
     * Applies the distance ratio from a two-pointer pinch, keeping zoom within [1.0, 3.0].
     */
    public static StickerEditTransform applyPinchZoom(
            StickerEditTransform current, float previousDistance, float currentDistance) {
        if (!Float.isFinite(previousDistance) || previousDistance <= 0.0f
                || !Float.isFinite(currentDistance) || currentDistance <= 0.0f) {
            throw new IllegalArgumentException("Pinch distances must be finite and positive.");
        }
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        return applyZoom(base, base.getScale() * (currentDistance / previousDistance));
    }

    /**
     * Aplica un paso discreto de desplazamiento horizontal o vertical acotado a [-1.0, 1.0].
     */
    public static StickerEditTransform applyPanStep(StickerEditTransform current, int stepX, int stepY, float stepSize) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        float newPanX = Math.max(-1.0f, Math.min(1.0f, base.getPanX() + stepX * stepSize));
        float newPanY = Math.max(-1.0f, Math.min(1.0f, base.getPanY() + stepY * stepSize));
        return base.withPan(newPanX, newPanY);
    }

    /**
     * Aplica un desplazamiento continuo fraccionario (p. ej. desde gestos táctiles de arrastre).
     */
    public static StickerEditTransform applyPanDelta(StickerEditTransform current, float deltaFractionX, float deltaFractionY) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        float newPanX = Math.max(-1.0f, Math.min(1.0f, base.getPanX() + deltaFractionX));
        float newPanY = Math.max(-1.0f, Math.min(1.0f, base.getPanY() + deltaFractionY));
        return base.withPan(newPanX, newPanY);
    }

    /**
     * Restablece el encuadre (escala a 1.0f y desplazamiento a 0, 0) conservando forma y borde.
     */
    public static StickerEditTransform resetFraming(StickerEditTransform current) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        return base.withScale(1.0f).withPan(0.0f, 0.0f);
    }

    /**
     * Aplica la configuración de borde exterior (activación, grosor y color ARGB).
     */
    public static StickerEditTransform applyBorder(StickerEditTransform current, boolean enabled, int widthDp, int color) {
        StickerEditTransform base = current != null ? current : StickerEditTransform.defaults();
        return base.withBorderWidthFraction(toBorderWidthFraction(enabled, widthDp))
                .withBorderColorArgb(color);
    }
}
