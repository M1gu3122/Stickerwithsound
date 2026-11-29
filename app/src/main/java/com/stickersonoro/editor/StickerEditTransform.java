package com.stickersonoro.editor;

import java.util.Objects;

/**
 * Estado visual inmutable de un sticker en edición.
 *
 * <p>Modelo puro de Java, sin dependencias de Android, que comparten los controles del editor y
 * el renderizador de fotogramas: ambos aplican exactamente la misma escala, desplazamiento,
 * forma y borde. Cada actualización devuelve una instancia nueva, de modo que la vista previa,
 * el historial de deshacer/rehacer y la exportación nunca comparten estado mutable.</p>
 *
 * <p>Las fracciones son relativas al lienzo cuadrado de 512 px: un radio de esquina de 0.125
 * equivale a 64 px y un borde de 0.03125 a 16 px. El desplazamiento va de -1 a 1 en fracciones
 * del lado del lienzo, con 0 como centro. La escala 1 muestra el fotograma completo y 3 lo
 * amplía al triple.</p>
 *
 * <p>Todos los valores se validan al construir: los números deben ser finitos y estar dentro de
 * su rango, y la forma no puede ser nula. Un valor fuera de contrato lanza
 * {@link IllegalArgumentException} en lugar de recortarse en silencio, para que el editor no
 * muestre una vista previa distinta del resultado exportado.</p>
 */
public final class StickerEditTransform {

    /** Forma de la máscara aplicada al lienzo. */
    public enum Shape {
        /** Rectángulo completo, sin esquinas recortadas. */
        SQUARE,
        /** Rectángulo con esquinas redondeadas según el radio configurado. */
        ROUNDED,
        /** Máscara circular inscrita en el lienzo. */
        CIRCLE
    }

    private static final float SCALE_MIN = 1.0f;
    private static final float SCALE_MAX = 3.0f;
    private static final float PAN_MIN = -1.0f;
    private static final float PAN_MAX = 1.0f;
    private static final float CORNER_RADIUS_MIN = 0.0f;
    private static final float CORNER_RADIUS_MAX = 0.5f;
    private static final float BORDER_WIDTH_MIN = 0.0f;
    private static final float BORDER_WIDTH_MAX = 0.03125f;

    private static final float DEFAULT_SCALE = 1.0f;
    private static final float DEFAULT_PAN = 0.0f;
    private static final float DEFAULT_CORNER_RADIUS_FRACTION = 0.125f;
    private static final float DEFAULT_BORDER_WIDTH_FRACTION = 0.0f;
    private static final int DEFAULT_BORDER_COLOR_ARGB = 0xFFF4FF85;

    private static final StickerEditTransform DEFAULTS = new StickerEditTransform(
            DEFAULT_SCALE,
            DEFAULT_PAN,
            DEFAULT_PAN,
            Shape.SQUARE,
            DEFAULT_CORNER_RADIUS_FRACTION,
            DEFAULT_BORDER_WIDTH_FRACTION,
            DEFAULT_BORDER_COLOR_ARGB);

    private final float scale;
    private final float panX;
    private final float panY;
    private final Shape shape;
    private final float cornerRadiusFraction;
    private final float borderWidthFraction;
    private final int borderColorArgb;

    private StickerEditTransform(
            float scale,
            float panX,
            float panY,
            Shape shape,
            float cornerRadiusFraction,
            float borderWidthFraction,
            int borderColorArgb) {
        this.scale = requireRange("scale", scale, SCALE_MIN, SCALE_MAX);
        this.panX = requireRange("panX", panX, PAN_MIN, PAN_MAX);
        this.panY = requireRange("panY", panY, PAN_MIN, PAN_MAX);
        if (shape == null) {
            throw new IllegalArgumentException("shape no puede ser null");
        }
        this.shape = shape;
        this.cornerRadiusFraction = requireRange(
                "cornerRadiusFraction", cornerRadiusFraction, CORNER_RADIUS_MIN, CORNER_RADIUS_MAX);
        this.borderWidthFraction = requireRange(
                "borderWidthFraction", borderWidthFraction, BORDER_WIDTH_MIN, BORDER_WIDTH_MAX);
        this.borderColorArgb = borderColorArgb;
    }

    /**
     * Transformación inicial: escala 1, centrada, forma cuadrada y sin borde. Es inmutable, por lo
     * que puede compartirse sin copiarse.
     */
    public static StickerEditTransform defaults() {
        return DEFAULTS;
    }

    /** Factor de ampliación del fotograma dentro del lienzo, de 1 a 3. */
    public float getScale() {
        return scale;
    }

    /** Desplazamiento horizontal en fracciones del lienzo, de -1 a 1; 0 es centrado. */
    public float getPanX() {
        return panX;
    }

    /** Desplazamiento vertical en fracciones del lienzo, de -1 a 1; 0 es centrado. */
    public float getPanY() {
        return panY;
    }

    /** Máscara que recorta el lienzo. */
    public Shape getShape() {
        return shape;
    }

    /** Radio de las esquinas redondeadas en fracciones del lado, de 0 a 0.5. */
    public float getCornerRadiusFraction() {
        return cornerRadiusFraction;
    }

    /** Grosor del borde en fracciones del lado, de 0 a 0.03125 (16 px sobre 512 px). */
    public float getBorderWidthFraction() {
        return borderWidthFraction;
    }

    /** Color del borde en formato ARGB empaquetado, tal como lo consume {@code Paint}. */
    public int getBorderColorArgb() {
        return borderColorArgb;
    }

    /** Devuelve una copia con otra escala; el resto de valores se conserva. */
    public StickerEditTransform withScale(float newScale) {
        return new StickerEditTransform(
                newScale, panX, panY, shape, cornerRadiusFraction, borderWidthFraction,
                borderColorArgb);
    }

    /** Devuelve una copia desplazada; el resto de valores se conserva. */
    public StickerEditTransform withPan(float newPanX, float newPanY) {
        return new StickerEditTransform(
                scale, newPanX, newPanY, shape, cornerRadiusFraction, borderWidthFraction,
                borderColorArgb);
    }

    /** Devuelve una copia con otra forma; el resto de valores se conserva. */
    public StickerEditTransform withShape(Shape newShape) {
        return new StickerEditTransform(
                scale, panX, panY, newShape, cornerRadiusFraction, borderWidthFraction,
                borderColorArgb);
    }

    /** Devuelve una copia con otro radio de esquina; el resto de valores se conserva. */
    public StickerEditTransform withCornerRadiusFraction(float newCornerRadiusFraction) {
        return new StickerEditTransform(
                scale, panX, panY, shape, newCornerRadiusFraction, borderWidthFraction,
                borderColorArgb);
    }

    /** Devuelve una copia con otro grosor de borde; el resto de valores se conserva. */
    public StickerEditTransform withBorderWidthFraction(float newBorderWidthFraction) {
        return new StickerEditTransform(
                scale, panX, panY, shape, cornerRadiusFraction, newBorderWidthFraction,
                borderColorArgb);
    }

    /** Devuelve una copia con otro color de borde; el resto de valores se conserva. */
    public StickerEditTransform withBorderColorArgb(int newBorderColorArgb) {
        return new StickerEditTransform(
                scale, panX, panY, shape, cornerRadiusFraction, borderWidthFraction,
                newBorderColorArgb);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof StickerEditTransform)) {
            return false;
        }
        StickerEditTransform that = (StickerEditTransform) other;
        return Float.compare(scale, that.scale) == 0
                && Float.compare(panX, that.panX) == 0
                && Float.compare(panY, that.panY) == 0
                && shape == that.shape
                && Float.compare(cornerRadiusFraction, that.cornerRadiusFraction) == 0
                && Float.compare(borderWidthFraction, that.borderWidthFraction) == 0
                && borderColorArgb == that.borderColorArgb;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                scale, panX, panY, shape, cornerRadiusFraction, borderWidthFraction,
                borderColorArgb);
    }

    @Override
    public String toString() {
        return "StickerEditTransform{"
                + "scale=" + scale
                + ", panX=" + panX
                + ", panY=" + panY
                + ", shape=" + shape
                + ", cornerRadiusFraction=" + cornerRadiusFraction
                + ", borderWidthFraction=" + borderWidthFraction
                + ", borderColorArgb=0x" + Integer.toHexString(borderColorArgb)
                + "}";
    }

    /**
     * Valida un valor numérico de contrato y normaliza el cero negativo a cero positivo para que
     * {@code -0.0f} y {@code 0.0f} produzcan transformaciones iguales.
     */
    private static float requireRange(String name, float value, float min, float max) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(
                    name + " debe ser un número finito; valor recibido: " + value);
        }
        if (value < min || value > max) {
            throw new IllegalArgumentException(
                    name + " debe estar entre " + min + " y " + max + "; valor recibido: " + value);
        }
        return value == 0.0f ? 0.0f : value;
    }
}
