package io.github.myrddraall.mcsingularity.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SwayMathTest {
    @Test
    void amplitudeGrowsSlowlyThenFaster() {
        double one = SwayMath.amplitude(1, 1.0);
        assertTrue(one > 0);
        assertEquals(one * 4, SwayMath.amplitude(2, 1.0), 1e-9);
        assertEquals(one * 25, SwayMath.amplitude(5, 1.0), 1e-9);
        assertEquals(10.0, SwayMath.amplitude(5, 1.0), 1e-9);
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
}
