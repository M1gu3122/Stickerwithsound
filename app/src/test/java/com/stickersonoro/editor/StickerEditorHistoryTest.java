package com.stickersonoro.editor;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Pruebas unitarias para {@link StickerEditorHistory}.
 *
 * Cubre:
 * 1. Historial básico: navegación deshacer/rehacer, pasos múltiples y preservación de estado.
 * 2. Invalidación de rehacer: inserción de nueva edición tras deshacer descarta el historial futuro.
 * 3. Límites y capacidad acotada: descarte ordenado de los estados más antiguos sin desbordar memoria.
 * 4. Agrupación de gestos: consolidación de múltiples eventos continuos (arrastre, pellizco, deslizador)
 *    en un único paso lógico en la pila de deshacer.
 * 5. Reconstrucción y restauración de estado para recreación de Activity.
 */
public class StickerEditorHistoryTest {

    private final StickerEditTransform t0 = StickerEditTransform.defaults();
    private final StickerEditTransform t1 = t0.withScale(1.5f);
    private final StickerEditTransform t2 = t1.withPan(0.2f, -0.3f);
    private final StickerEditTransform t3 = t2.withShape(StickerEditTransform.Shape.CIRCLE);
    private final StickerEditTransform t4 = t3.withBorderWidthFraction(0.02f);
    private final StickerEditTransform t5 = t4.withBorderColorArgb(0xFFFF1744);

    // =========================================================================
    // 1. Pruebas de historial básico
    // =========================================================================

    @Test
    public void initialStateHasNoUndoOrRedo() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertEquals(t0, history.getCurrent());
        assertFalse(history.canUndo());
        assertFalse(history.canRedo());
        assertEquals(0, history.getUndoCount());
        assertEquals(0, history.getRedoCount());
        assertEquals(StickerEditorHistory.DEFAULT_MAX_CAPACITY, history.getMaxCapacity());
    }

    @Test
    public void singlePushAndUndoRedoCycle() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertTrue(history.push(t1));
        assertEquals(t1, history.getCurrent());
        assertTrue(history.canUndo());
        assertFalse(history.canRedo());
        assertEquals(1, history.getUndoCount());

        StickerEditTransform undone = history.undo();
        assertEquals(t0, undone);
        assertEquals(t0, history.getCurrent());
        assertFalse(history.canUndo());
        assertTrue(history.canRedo());
        assertEquals(1, history.getRedoCount());

        StickerEditTransform redone = history.redo();
        assertEquals(t1, redone);
        assertEquals(t1, history.getCurrent());
        assertTrue(history.canUndo());
        assertFalse(history.canRedo());
    }

    @Test
    public void multipleStepUndoAndRedo() {
        StickerEditorHistory history = new StickerEditorHistory(t0);
        history.push(t1);
        history.push(t2);
        history.push(t3);

        assertEquals(3, history.getUndoCount());
        assertEquals(t3, history.getCurrent());

        assertEquals(t2, history.undo());
        assertEquals(t1, history.undo());
        assertEquals(t0, history.undo());
        assertFalse(history.canUndo());
        assertEquals(3, history.getRedoCount());

        assertEquals(t1, history.redo());
        assertEquals(t2, history.redo());
        assertEquals(t3, history.redo());
        assertFalse(history.canRedo());
    }

    @Test
    public void pushingIdenticalTransformDoesNotCreateUndoStep() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertFalse(history.push(t0));
        assertEquals(0, history.getUndoCount());
        assertFalse(history.canUndo());

        history.push(t1);
        assertEquals(1, history.getUndoCount());
        assertFalse(history.push(t1));
        assertEquals(1, history.getUndoCount());
    }

    @Test
    public void undoWhenCannotUndoReturnsCurrentState() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertEquals(t0, history.undo());
        assertEquals(t0, history.getCurrent());
    }

    @Test
    public void redoWhenCannotRedoReturnsCurrentState() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertEquals(t0, history.redo());
        assertEquals(t0, history.getCurrent());
    }

    @Test
    public void resetClearsStacksAndSetsNewCurrent() {
        StickerEditorHistory history = new StickerEditorHistory(t0);
        history.push(t1);
        history.push(t2);
        history.undo();

        history.reset(t3);

        assertEquals(t3, history.getCurrent());
        assertFalse(history.canUndo());
        assertFalse(history.canRedo());
        assertEquals(0, history.getUndoCount());
        assertEquals(0, history.getRedoCount());
    }

    @Test
    public void rejectsNullTransformArguments() {
        try {
            new StickerEditorHistory(null);
            fail("Debe rechazar transformación inicial nula");
        } catch (IllegalArgumentException expected) {}

        StickerEditorHistory history = new StickerEditorHistory(t0);
        try {
            history.push(null);
            fail("Debe rechazar transformación nula en push");
        } catch (IllegalArgumentException expected) {}

        try {
            history.updateIntermediate(null);
            fail("Debe rechazar transformación intermedia nula");
        } catch (IllegalArgumentException expected) {}

        try {
            history.reset(null);
            fail("Debe rechazar transformación de reinicio nula");
        } catch (IllegalArgumentException expected) {}
    }

    // =========================================================================
    // 2. Pruebas de invalidación de rehacer (Redo Invalidation)
    // =========================================================================

    @Test
    public void pushingNewTransformAfterUndoInvalidatesRedoStack() {
        StickerEditorHistory history = new StickerEditorHistory(t0);
        history.push(t1);
        history.push(t2);
        history.push(t3);

        // Deshacemos 2 pasos (volvemos a t1; rehacer contendría t2 y t3)
        history.undo(); // vuelve a t2
        history.undo(); // vuelve a t1
        assertTrue(history.canRedo());
        assertEquals(2, history.getRedoCount());

        // Nueva bifurcación de edición: aplicamos t4 directamente desde t1
        assertTrue(history.push(t4));

        // La pila de rehacer debe haber sido purgada
        assertFalse(history.canRedo());
        assertEquals(0, history.getRedoCount());
        assertEquals(t4, history.getCurrent());

        // La pila de deshacer ahora debe ser: [t4, t1, t0]
        assertEquals(2, history.getUndoCount());
        assertEquals(t1, history.undo());
        assertEquals(t0, history.undo());
        assertFalse(history.canUndo());
    }

    // =========================================================================
    // 3. Pruebas de límites de capacidad acotada (Bounds)
    // =========================================================================

    @Test
    public void rejectsInvalidCapacity() {
        try {
            new StickerEditorHistory(0, t0);
            fail("Capacidad 0 debe ser rechazada");
        } catch (IllegalArgumentException expected) {}

        try {
            new StickerEditorHistory(-5, t0);
            fail("Capacidad negativa debe ser rechazada");
        } catch (IllegalArgumentException expected) {}
    }

    @Test
    public void undoStackNeverExceedsMaxCapacityAndEvictsOldest() {
        int capacity = 3;
        StickerEditorHistory history = new StickerEditorHistory(capacity, t0);

        history.push(t1); // Undo contiene [t0]
        history.push(t2); // Undo contiene [t1, t0]
        history.push(t3); // Undo contiene [t2, t1, t0] (capacidad llena)
        assertEquals(3, history.getUndoCount());

        // Al empujar un 4to cambio, el más antiguo (t0) debe ser descartado
        history.push(t4); // Undo contiene [t3, t2, t1]
        assertEquals(capacity, history.getUndoCount());

        // Al empujar un 5to cambio, t1 también debe ser descartado
        history.push(t5); // Undo contiene [t4, t3, t2]
        assertEquals(capacity, history.getUndoCount());

        // Deshacer debe devolver exactamente los 3 estados retenidos
        assertEquals(t4, history.undo());
        assertEquals(t3, history.undo());
        assertEquals(t2, history.undo());
        // No hay más pasos (t1 y t0 fueron descartados por límite)
        assertFalse(history.canUndo());
    }

    @Test
    public void redoStackNeverExceedsMaxCapacity() {
        int capacity = 2;
        StickerEditorHistory history = new StickerEditorHistory(capacity, t0);
        history.push(t1);
        history.push(t2);

        // Deshacemos 2 veces
        history.undo(); // redo: [t2]
        history.undo(); // redo: [t1, t2] (capacidad llena: 2)

        assertEquals(2, history.getRedoCount());
        assertEquals(t1, history.redo());
        assertEquals(t2, history.redo());
        assertFalse(history.canRedo());
    }

    // =========================================================================
    // 4. Pruebas de agrupación de gestos (Gesture Grouping)
    // =========================================================================

    @Test
    public void continuousGestureGroupsManyIntermediateEventsIntoSingleUndoStep() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        // Comienza un gesto (por ejemplo, arrastre en el lienzo o deslizador de zoom)
        history.beginGesture();
        assertTrue(history.isGestureActive());

        // Se generan múltiples eventos intermedios continuos (p. ej. 20 eventos de movimiento)
        for (int i = 1; i <= 20; i++) {
            float scale = 1.0f + (i * 0.05f);
            StickerEditTransform intermediate = t0.withScale(scale);
            history.updateIntermediate(intermediate);

            // Durante el gesto no debe crecer la pila de deshacer
            assertEquals(0, history.getUndoCount());
            assertFalse(history.canUndo());
            assertEquals(intermediate, history.getCurrent());
        }

        StickerEditTransform finalState = t0.withScale(2.0f);
        boolean recorded = history.endGesture(finalState);

        assertTrue(recorded);
        assertFalse(history.isGestureActive());
        // Exactamente UN paso consolidado en la pila de deshacer
        assertEquals(1, history.getUndoCount());
        assertTrue(history.canUndo());
        assertEquals(finalState, history.getCurrent());

        // Deshacer revierte directamente al estado base ANTES de iniciar el gesto
        StickerEditTransform reverted = history.undo();
        assertEquals(t0, reverted);
        assertFalse(history.canUndo());
        assertTrue(history.canRedo());

        // Rehacer restaura el estado final del gesto completo
        StickerEditTransform restored = history.redo();
        assertEquals(finalState, restored);
    }

    @Test
    public void gestureEndingWithBaselineDoesNotCreateUndoStep() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        history.beginGesture();
        history.updateIntermediate(t0.withScale(1.8f));
        history.updateIntermediate(t0.withScale(1.4f));

        // El usuario devuelve el control al valor original antes de soltar
        boolean recorded = history.endGesture(t0);

        assertFalse(recorded);
        assertFalse(history.isGestureActive());
        assertEquals(0, history.getUndoCount());
        assertFalse(history.canUndo());
        assertEquals(t0, history.getCurrent());
    }

    @Test
    public void cancelGestureRestoresBaselineWithoutUndoStep() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        history.beginGesture();
        history.updateIntermediate(t1);
        history.updateIntermediate(t2);
        assertEquals(t2, history.getCurrent());

        history.cancelGesture();

        assertFalse(history.isGestureActive());
        assertEquals(t0, history.getCurrent());
        assertEquals(0, history.getUndoCount());
        assertFalse(history.canUndo());
    }

    @Test
    public void callingUndoDuringActiveGestureCancelsGestureFirst() {
        StickerEditorHistory history = new StickerEditorHistory(t0);
        history.push(t1); // paso previo registrado

        history.beginGesture();
        history.updateIntermediate(t2);
        assertTrue(history.isGestureActive());

        // Si se llama deshacer mientras un gesto estaba activo
        StickerEditTransform undone = history.undo();

        assertFalse(history.isGestureActive());
        assertEquals(t0, undone);
        assertFalse(history.canUndo());
    }

    @Test
    public void callingPushDuringGestureUpdatesCurrentWithoutExtraUndoStep() {
        StickerEditorHistory history = new StickerEditorHistory(t0);
        history.beginGesture();

        assertFalse(history.push(t1));
        assertEquals(t1, history.getCurrent());
        assertEquals(0, history.getUndoCount());
    }

    @Test
    public void callingEndGestureWhenNotInGestureDelegatesToPush() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        assertTrue(history.endGesture(t1));
        assertEquals(1, history.getUndoCount());
        assertEquals(t1, history.getCurrent());
    }

    @Test
    public void mixedDiscreteAndGestureSequenceMaintainsCorrectUndoOrder() {
        StickerEditorHistory history = new StickerEditorHistory(t0);

        // 1. Cambio discreto: selección de forma
        history.push(t1);

        // 2. Gesto continuo: arrastre de zoom con 5 eventos intermedios
        history.beginGesture();
        history.updateIntermediate(t1.withScale(1.6f));
        history.updateIntermediate(t1.withScale(1.7f));
        history.updateIntermediate(t1.withScale(1.8f));
        history.endGesture(t2); // consolida a t2

        // 3. Cambio discreto: activación de borde
        history.push(t3);

        // 4. Gesto continuo: arrastre de lienzo con 3 eventos intermedios
        history.beginGesture();
        history.updateIntermediate(t3.withPan(0.1f, 0.1f));
        history.updateIntermediate(t3.withPan(0.2f, 0.2f));
        history.endGesture(t4); // consolida a t4

        // En total debe haber exactamente 4 pasos de deshacer
        assertEquals(4, history.getUndoCount());
        assertEquals(t4, history.getCurrent());

        // Deshacemos paso a paso
        assertEquals(t3, history.undo());
        assertEquals(t2, history.undo());
        assertEquals(t1, history.undo());
        assertEquals(t0, history.undo());
        assertFalse(history.canUndo());

        // Rehacemos paso a paso
        assertEquals(t1, history.redo());
        assertEquals(t2, history.redo());
        assertEquals(t3, history.redo());
        assertEquals(t4, history.redo());
        assertFalse(history.canRedo());
    }

    @Test
    public void gestureAtMaxCapacityEvictsOldestBaseline() {
        int capacity = 2;
        StickerEditorHistory history = new StickerEditorHistory(capacity, t0);

        history.push(t1); // undo: [t0]
        history.push(t2); // undo: [t1, t0] (capacidad llena)

        // Nuevo gesto que agrega un 3er paso
        history.beginGesture();
        history.updateIntermediate(t3);
        history.endGesture(t4); // undo debe ser [t2, t1], t0 se descarta

        assertEquals(2, history.getUndoCount());
        assertEquals(t2, history.undo());
        assertEquals(t1, history.undo());
        assertFalse(history.canUndo());
    }

    // =========================================================================
    // 5. Pruebas de restauración para recreación de Activity (SavedInstanceState)
    // =========================================================================

    @Test
    public void restoreRebuildsUndoAndRedoStacksAccurately() {
        StickerEditorHistory original = new StickerEditorHistory(10, t0);
        original.push(t1);
        original.push(t2);
        original.push(t3);
        original.undo(); // t3 pasa a redo; current es t2; undo tiene [t1, t0]

        List<StickerEditTransform> undoList = original.getUndoList();
        List<StickerEditTransform> redoList = original.getRedoList();
        StickerEditTransform current = original.getCurrent();

        assertEquals(2, undoList.size());
        assertEquals(1, redoList.size());
        assertEquals(t2, current);

        // Simulamos recreación de Activity
        StickerEditorHistory restored = StickerEditorHistory.restore(10, current, undoList, redoList);

        assertEquals(t2, restored.getCurrent());
        assertEquals(2, restored.getUndoCount());
        assertEquals(1, restored.getRedoCount());

        // Verificamos comportamiento idéntico
        assertEquals(t1, restored.undo());
        assertEquals(t0, restored.undo());
        assertFalse(restored.canUndo());

        assertEquals(t1, restored.redo());
        assertEquals(t2, restored.redo());
        assertEquals(t3, restored.redo());
        assertFalse(restored.canRedo());
    }

    @Test
    public void restoreTruncatesToMaxCapacityIfSavedListExceeds() {
        StickerEditorHistory history = StickerEditorHistory.restore(
                2,
                t3,
                List.of(t2, t1, t0),
                List.of(t4, t5)
        );

        assertEquals(2, history.getUndoCount());
        assertEquals(2, history.getRedoCount());

        assertEquals(t2, history.undo());
        assertEquals(t1, history.undo());
        assertFalse(history.canUndo());
    }
}
