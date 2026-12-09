package io.github.myrddraall.mcsingularity.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SwayMathTest {
    @Test
    void amplitudeGrowsSlowlyThenFaster() {
        double one = SwayMath.amplitude(1, 1.0);
        assertTrue(one > 0);
        assertEquals(one * 2, SwayMath.amplitude(2, 1.0), 1e-9);
        assertEquals(one * 16, SwayMath.amplitude(5, 1.0), 1e-9);
        assertEquals(6.0, SwayMath.amplitude(5, 1.0), 1e-9);
        assertEquals(0.375, SwayMath.amplitude(1, 1.0), 1e-9);
        assertEquals(one * 2, SwayMath.amplitude(1, 2.0), 1e-9);
    }

    @Test
    void offWhenNoLevelOrNoStrength() {
        assertEquals(0, SwayMath.amplitude(0, 1.0));
        assertEquals(0, SwayMath.amplitude(3, 0.0));
        for (double o : SwayMath.offsets(123.4, 0)) {
            assertEquals(0, o, 1e-12);
        }
    }

    @Test
    void offsetsStayWithinAmplitude() {
        double amp = SwayMath.amplitude(5, 1.0);
        for (int t = 0; t < 2000; t++) {
            for (double o : SwayMath.offsets(t * 0.37, amp)) {
                assertTrue(Math.abs(o) <= amp + 1e-9);
            }
        }
    }

    @Test
    void warpDoublesPerLevel() {
        assertEquals(0.05 / 16, SwayMath.warp(1, 1.0), 1e-12);
        assertEquals(0.05, SwayMath.warp(5, 1.0), 1e-12);
        assertEquals(0, SwayMath.warp(5, 0), 1e-12);
        assertEquals(1.0, SwayMath.fovMultiplier(0, 0.1), 1e-12);
    }

    @Test
    void flashFadesInHoldsAndFadesOut() {
        assertEquals(0, SwayMath.flashAlpha(0, 20), 1e-12);
        assertEquals(0.5, SwayMath.flashAlpha(2, 20), 1e-12);
        assertEquals(1, SwayMath.flashAlpha(8, 20), 1e-12);
        assertEquals(0.5, SwayMath.flashAlpha(16, 20), 1e-12);
        assertEquals(0, SwayMath.flashAlpha(20, 20), 1e-12);
        assertEquals(0, SwayMath.flashAlpha(25, 20), 1e-12);
    }
}
