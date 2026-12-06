package io.github.myrddraall.mcsingularity.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PadAreaTest {
    @Test
    void range1OnTopIsTheBlockAbove() {
        var box = PadArea.of(10, 64, 10, Face.UP, 1);
        assertEquals(new Box(10, 65, 10, 11, 66, 11), box);
    }

    @Test
    void range3IsCentredTwoBlocksOut() {
        // round(3/2) = 2, so the centre block is two out from the pad and the cube spans 1..3 out.
        var box = PadArea.of(0, 0, 0, Face.UP, 3);
        assertEquals(new Box(-1, 1, -1, 2, 4, 2), box);
    }

    @Test
    void followsTheFace() {
        var box = PadArea.of(0, 0, 0, Face.NORTH, 1);
        assertEquals(new Box(0, 0, -1, 1, 1, 0), box);
    }

    @Test
    void containsIsMinInclusiveMaxExclusive() {
        var box = new Box(0, 0, 0, 1, 1, 1);
        assertTrue(box.contains(new Vec3d(0, 0, 0)));
        assertTrue(box.contains(new Vec3d(0.99, 0.5, 0.99)));
        assertFalse(box.contains(new Vec3d(1, 0.5, 0.5)));
    }
}
