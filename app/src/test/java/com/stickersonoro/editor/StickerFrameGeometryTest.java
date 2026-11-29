package com.stickersonoro.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class StickerFrameGeometryTest {
    @Test
    public void acceptsOnlyRightAngleRotationBoundaries() {
        assertTrue(StickerFrameGeometry.isValidRotation(0));
        assertTrue(StickerFrameGeometry.isValidRotation(90));
        assertTrue(StickerFrameGeometry.isValidRotation(180));
        assertTrue(StickerFrameGeometry.isValidRotation(270));
        assertFalse(StickerFrameGeometry.isValidRotation(-90));
        assertFalse(StickerFrameGeometry.isValidRotation(360));
        assertFalse(StickerFrameGeometry.isValidRotation(45));
    }

    @Test
    public void quarterTurnsSwapOrientedDimensionsOnce() {
        assertEquals(640, StickerFrameGeometry.orientedWidth(640, 360, 0));
        assertEquals(360, StickerFrameGeometry.orientedHeight(640, 360, 0));
        assertEquals(360, StickerFrameGeometry.orientedWidth(640, 360, 90));
        assertEquals(640, StickerFrameGeometry.orientedHeight(640, 360, 90));
        assertEquals(640, StickerFrameGeometry.orientedWidth(640, 360, 180));
        assertEquals(360, StickerFrameGeometry.orientedHeight(640, 360, 180));
        assertEquals(360, StickerFrameGeometry.orientedWidth(640, 360, 270));
        assertEquals(640, StickerFrameGeometry.orientedHeight(640, 360, 270));
    }

    @Test
    public void fitScaleFitsFullOrientedFrameAtScaleOne() {
        assertEquals(0.8f, StickerFrameGeometry.fitScale(640, 360, 0), 0.00001f);
        assertEquals(0.8f, StickerFrameGeometry.fitScale(640, 360, 90), 0.00001f);
        assertEquals(1.0f, StickerFrameGeometry.fitScale(512, 512, 270), 0.0f);
    }

    @Test
    public void zoomAndPanUseCanvasSideFractions() {
        StickerEditTransform transform = StickerEditTransform.defaults().withScale(2.0f);
        assertEquals(1.6f, StickerFrameGeometry.contentScale(640, 360, 90, transform),
                0.00001f);
        assertEquals(-256.0f, StickerFrameGeometry.panPixels(-0.5f), 0.0f);
        assertEquals(512.0f, StickerFrameGeometry.panPixels(1.0f), 0.0f);
    }

    @Test
    public void rejectsInvalidDimensionsRotationAndPan() {
        assertThrows(IllegalArgumentException.class,
                () -> StickerFrameGeometry.fitScale(0, 10, 0));
        assertThrows(IllegalArgumentException.class,
                () -> StickerFrameGeometry.fitScale(10, 10, 45));
        assertThrows(IllegalArgumentException.class,
                () -> StickerFrameGeometry.panPixels(Float.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> StickerFrameGeometry.panPixels(1.01f));
    }
}
