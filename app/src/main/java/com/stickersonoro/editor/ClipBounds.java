package com.stickersonoro.editor;

/**
 * Ventana de recorte seleccionable sobre un video de origen.
 *
 * <p>Aritmética pura en milisegundos, sin dependencias de Android, compartida por
 * {@link EditorActivity} y sus pruebas unitarias. Centraliza los límites para que la vista
 * previa, los deslizadores y la exportación usen exactamente el mismo intervalo.</p>
 *
 * <p>Contrato: un origen sin duración válida produce una ventana vacía; un origen más corto
 * que {@link #MIN_CLIP_MS} se usa completo; ningún fragmento supera {@link #MAX_CLIP_MS};
 * el inicio nunca es negativo ni deja menos de la duración mínima antes del final.</p>
 */
public final class ClipBounds {
    /** Duración mínima seleccionable, en milisegundos. */
    public static final int MIN_CLIP_MS = 1_000;
    /** Duración máxima seleccionable, en milisegundos. */
    public static final int MAX_CLIP_MS = 10_000;

    private final int durationMs;

    private ClipBounds(int durationMs) {
        this.durationMs = Math.max(0, durationMs);
    }

    /**
     * @param sourceDurationMs duración del video de origen; los valores no positivos se
     *                         tratan como una fuente sin ventana disponible
     */
    public static ClipBounds forDuration(int sourceDurationMs) {
        return new ClipBounds(sourceDurationMs);
    }

    /** Duración del origen ya normalizada (nunca negativa). */
    public int sourceDurationMs() {
        return durationMs;
    }

    /** Duración mínima del fragmento: la constante o el origen completo si es más corto. */
    public int minLengthMs() {
        return Math.min(MIN_CLIP_MS, durationMs);
    }

    /** Inicio máximo que todavía deja un fragmento de duración mínima. */
    public int maxStartMs() {
        return Math.max(0, durationMs - minLengthMs());
    }

    /** Duración máxima posible empezando en {@code startMs}, ya acotada al final del origen. */
    public int maxLengthMs(int startMs) {
        return Math.max(0, Math.min(MAX_CLIP_MS, durationMs - clampStart(startMs)));
    }

    /** Ajusta el inicio solicitado al rango válido del origen. */
    public int clampStart(int requestedStartMs) {
        return Math.max(0, Math.min(requestedStartMs, maxStartMs()));
    }

    /**
     * Ajusta la duración solicitada al rango válido para {@code startMs}. El inicio se acota
     * primero, de modo que el resultado siempre está entre {@link #minLengthMs()} y
     * {@link #maxLengthMs(int)}.
     */
    public int clampLength(int startMs, int requestedLengthMs) {
        int min = minLengthMs();
        int max = Math.max(min, maxLengthMs(startMs));
        return Math.max(min, Math.min(requestedLengthMs, max));
    }
}
