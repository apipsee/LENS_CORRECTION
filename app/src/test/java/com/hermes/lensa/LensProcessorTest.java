package com.hermes.lensa;

import org.junit.Test;
import static org.junit.Assert.*;

public class LensProcessorTest {
    @Test public void centerIsPreserved() {
        int w = 65, h = 49;
        int[] grid = LensProcessor.solidGrid(w, h);
        int center = grid[(h / 2) * w + w / 2];
        LensProcessor.Result out = LensProcessor.correct(grid, w, h, 220, 1,
                LensProcessor.RECTILINEAR, false);
        assertEquals(center, out.pixels[(out.height / 2) * out.width + out.width / 2]);
    }

    @Test public void cropRemovesInvalidCorners() {
        int w = 160, h = 40;
        LensProcessor.Result out = LensProcessor.correct(LensProcessor.solidGrid(w, h), w, h,
                170, 1, LensProcessor.RECTILINEAR, true);
        assertTrue(out.width < w);
        for (int pixel : out.pixels) assertNotEquals(0xFF09090D, pixel);
    }

    @Test public void noCorrectionPreservesPixels() {
        int w = 32, h = 24;
        int[] grid = LensProcessor.solidGrid(w, h);
        LensProcessor.Result out = LensProcessor.correct(grid, w, h, 180, 0,
                LensProcessor.RECTILINEAR, false);
        assertArrayEquals(grid, out.pixels);
    }

    @Test public void invalidInputsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> LensProcessor.correct(new int[4], 2, 2, 100, 1, 0, false));
    }
}
