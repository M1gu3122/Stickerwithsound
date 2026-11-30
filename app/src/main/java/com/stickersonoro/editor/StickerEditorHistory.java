package com.stickersonoro.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Gestor de historial de transformaciones del editor de stickers (deshacer y rehacer).
 *
 * <p>Clase Java pura sin dependencias del framework Android. Implementa un historial
 * acotado en capacidad que agrupa gestos continuos (arrastre en lienzo, pellizco o deslizadores)
 * en un único paso lógico de deshacer, evitando registrar múltiples eventos intermedios.</p>
 */
public final class StickerEditorHistory {

    /** Capacidad máxima predeterminada del historial de transformaciones. */
    public static final int DEFAULT_MAX_CAPACITY = 30;

    private final int maxCapacity;
    private final ArrayDeque<StickerEditTransform> undoStack;
    private final ArrayDeque<StickerEditTransform> redoStack;

    private StickerEditTransform current;
    private StickerEditTransform gestureBaseline;
    private boolean inGesture;

    /**
     * Crea un nuevo gestor de historial con la capacidad predeterminada y la transformación inicial.
     *
     * @param initial transformación inicial
     * @throws IllegalArgumentException si {@code initial} es nulo
     */
    public StickerEditorHistory(StickerEditTransform initial) {
        this(DEFAULT_MAX_CAPACITY, initial);
    }

    /**
     * Crea un nuevo gestor de historial con una capacidad máxima acotada y la transformación inicial.
     *
     * @param maxCapacity límite máximo de pasos en el historial (mínimo 1)
     * @param initial     transformación inicial
     * @throws IllegalArgumentException si {@code maxCapacity < 1} o {@code initial} es nulo
     */
    public StickerEditorHistory(int maxCapacity, StickerEditTransform initial) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("La capacidad máxima debe ser de al menos 1: " + maxCapacity);
        }
        if (initial == null) {
            throw new IllegalArgumentException("La transformación inicial no puede ser null");
        }
        this.maxCapacity = maxCapacity;
        this.current = initial;
        this.undoStack = new ArrayDeque<>(maxCapacity);
        this.redoStack = new ArrayDeque<>(maxCapacity);
        this.inGesture = false;
        this.gestureBaseline = null;
    }

    /**
     * Registra una transformación discreta en el historial.
     *
     * <p>Si hay un gesto interactivo activo, actualiza la transformación intermedia actual sin
     * crear un paso independiente en la pila de deshacer. Si el valor es idéntico al actual,
     * no se registra duplicado. Al registrar un nuevo paso fuera de un gesto, se invalida
     * la pila de rehacer.</p>
     *
     * @param newTransform nueva transformación
     * @return {@code true} si se registró un nuevo paso de deshacer, {@code false} en caso contrario
     * @throws IllegalArgumentException si {@code newTransform} es nulo
     */
    public boolean push(StickerEditTransform newTransform) {
        if (newTransform == null) {
            throw new IllegalArgumentException("La transformación no puede ser null");
        }
        if (inGesture) {
            current = newTransform;
            return false;
        }
        if (newTransform.equals(current)) {
            return false;
        }
        pushBounded(undoStack, current);
        current = newTransform;
        redoStack.clear();
        return true;
    }

    /**
     * Inicia una sesión de gesto compuesto (arrastre táctil, pellizco o ajuste continuo de deslizador).
     *
     * <p>Establece la transformación actual como punto de referencia del gesto. Todas las actualizaciones
     * intermedias posteriores no generarán pasos individuales de deshacer.</p>
     */
    public void beginGesture() {
        if (!inGesture) {
            inGesture = true;
            gestureBaseline = current;
        }
    }

    /**
     * Indica si hay una sesión de gesto interactivo activa.
     */
    public boolean isGestureActive() {
        return inGesture;
    }

    /**
     * Actualiza la transformación intermedia durante un gesto activo.
     *
     * @param intermediate transformación intermedia
     * @throws IllegalArgumentException si {@code intermediate} es nulo
     */
    public void updateIntermediate(StickerEditTransform intermediate) {
        if (intermediate == null) {
            throw new IllegalArgumentException("La transformación intermedia no puede ser null");
        }
        current = intermediate;
    }

    /**
     * Finaliza una sesión de gesto compuesto registrando a lo sumo un paso en el historial.
     *
     * <p>Si el estado final difiere de la referencia inicial del gesto, se consolida exactamente
     * un paso en la pila de deshacer y se invalida la pila de rehacer. Si no hubo cambios o
     * si no había un gesto activo, no se añade ningún paso espurio.</p>
     *
     * @param finalTransform transformación final al soltar o terminar el gesto
     * @return {@code true} si se registró un paso en el historial, {@code false} si no hubo cambio
     */
    public boolean endGesture(StickerEditTransform finalTransform) {
        if (!inGesture) {
            return finalTransform != null && push(finalTransform);
        }
        inGesture = false;
        StickerEditTransform baseline = gestureBaseline;
        gestureBaseline = null;

        StickerEditTransform target = finalTransform != null ? finalTransform : current;
        if (target.equals(baseline)) {
            current = target;
            return false;
        }

        pushBounded(undoStack, baseline);
        current = target;
        redoStack.clear();
        return true;
    }

    /**
     * Cancela el gesto activo restaurando la transformación de referencia previa al gesto.
     */
    public void cancelGesture() {
        if (inGesture) {
            inGesture = false;
            if (gestureBaseline != null) {
                current = gestureBaseline;
                gestureBaseline = null;
            }
        }
    }

    /**
     * Deshace el último cambio registrado.
     *
     * @return la transformación activa tras deshacer
     */
    public StickerEditTransform undo() {
        if (inGesture) {
            cancelGesture();
        }
        if (!canUndo()) {
            return current;
        }
        pushBounded(redoStack, current);
        current = undoStack.pop();
        return current;
    }

    /**
     * Rehace el último cambio deshecho.
     *
     * @return la transformación activa tras rehacer
     */
    public StickerEditTransform redo() {
        if (inGesture) {
            cancelGesture();
        }
        if (!canRedo()) {
            return current;
        }
        pushBounded(undoStack, current);
        current = redoStack.pop();
        return current;
    }

    /**
     * Indica si existen pasos disponibles para deshacer.
     */
    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /**
     * Indica si existen pasos disponibles para rehacer.
     */
    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    /**
     * Retorna la transformación actualmente activa.
     */
    public StickerEditTransform getCurrent() {
        return current;
    }

    /**
     * Retorna la cantidad de pasos disponibles para deshacer.
     */
    public int getUndoCount() {
        return undoStack.size();
    }

    /**
     * Retorna la cantidad de pasos disponibles para rehacer.
     */
    public int getRedoCount() {
        return redoStack.size();
    }

    /**
     * Retorna la capacidad máxima del historial.
     */
    public int getMaxCapacity() {
        return maxCapacity;
    }

    /**
     * Retorna una lista inmutable con las transformaciones de la pila de deshacer, desde la más
     * reciente hasta la más antigua.
     */
    public List<StickerEditTransform> getUndoList() {
        return Collections.unmodifiableList(new ArrayList<>(undoStack));
    }

    /**
     * Retorna una lista inmutable con las transformaciones de la pila de rehacer, desde la más
     * reciente hasta la más antigua.
     */
    public List<StickerEditTransform> getRedoList() {
        return Collections.unmodifiableList(new ArrayList<>(redoStack));
    }

    /**
     * Restablece el historial con una nueva transformación inicial, vaciando las pilas de deshacer y rehacer.
     *
     * @param resetTransform nueva transformación base
     */
    public void reset(StickerEditTransform resetTransform) {
        if (resetTransform == null) {
            throw new IllegalArgumentException("La transformación de reinicio no puede ser null");
        }
        inGesture = false;
        gestureBaseline = null;
        undoStack.clear();
        redoStack.clear();
        current = resetTransform;
    }

    /**
     * Reconstruye un gestor de historial a partir de las listas guardadas (útil para recreación de Activity).
     *
     * @param maxCapacity capacidad máxima
     * @param current     transformación actual
     * @param undoList    lista de deshacer (índice 0 = más reciente)
     * @param redoList    lista de rehacer (índice 0 = más reciente)
     * @return nueva instancia con el historial restaurado
     */
    public static StickerEditorHistory restore(
            int maxCapacity,
            StickerEditTransform current,
            List<StickerEditTransform> undoList,
            List<StickerEditTransform> redoList) {
        if (current == null) {
            throw new IllegalArgumentException("La transformación actual no puede ser null");
        }
        StickerEditorHistory history = new StickerEditorHistory(maxCapacity, current);
        if (undoList != null) {
            int maxElements = Math.min(undoList.size(), maxCapacity);
            // undoList.get(0) es el más reciente; iteramos en reversa para apilarlos correctamente
            for (int i = maxElements - 1; i >= 0; i--) {
                history.undoStack.push(undoList.get(i));
            }
        }
        if (redoList != null) {
            int maxElements = Math.min(redoList.size(), maxCapacity);
            for (int i = maxElements - 1; i >= 0; i--) {
                history.redoStack.push(redoList.get(i));
            }
        }
        return history;
    }

    private void pushBounded(ArrayDeque<StickerEditTransform> stack, StickerEditTransform item) {
        stack.push(item);
        while (stack.size() > maxCapacity) {
            stack.removeLast();
        }
    }
}
