package io.github.myrddraall.mcsingularity.core;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PadAreaTest {
    @Test
    void range1OnTopIsTheBlockAbove() {
        var box = PadArea.of(10, 64, 10, Direction.UP, 1);
        assertEquals(new AABB(10, 65, 10, 11, 66, 11), box);
    }

    @Test
    void range3IsCentredTwoBlocksOut() {
        // round(3/2) = 2, so the centre block is two out from the pad and the cube spans 1..3 out.
        var box = PadArea.of(0, 0, 0, Direction.UP, 3);
        assertEquals(new AABB(-1, 1, -1, 2, 4, 2), box);
    }

    @Test
    void followsTheFace() {
        var box = PadArea.of(0, 0, 0, Direction.NORTH, 1);
        assertEquals(new AABB(0, 0, -1, 1, 1, 0), box);
    }

    @Test
    void containsIsMinInclusiveMaxExclusive() {
        var box = new AABB(0, 0, 0, 1, 1, 1);
        assertTrue(box.contains(new Vec3(0, 0, 0)));
        assertTrue(box.contains(new Vec3(0.99, 0.5, 0.99)));
        assertFalse(box.contains(new Vec3(1, 0.5, 0.5)));
    }

    @Test
    void boostersPushTheAreaAwayFromTheFace() {
        // 3 boosters: the block above is now 4 above.
        assertEquals(new AABB(0, 4, 0, 1, 5, 1), PadArea.of(0, 0, 0, Direction.UP, 1, 3));
        // A 3-wide area on a north face, 2 boosters: spans 3..5 out instead of 1..3.
        assertEquals(new AABB(-1, -1, -5, 2, 2, -2), PadArea.of(0, 0, 0, Direction.NORTH, 3, 2));
    }
}
