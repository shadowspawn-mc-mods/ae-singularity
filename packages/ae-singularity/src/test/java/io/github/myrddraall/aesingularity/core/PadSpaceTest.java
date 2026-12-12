package io.github.myrddraall.aesingularity.core;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PadSpaceTest {
    /** A stand-in ship: its grid turned 90 degrees about Y (local +X is world +Z), then moved by (100, 64, -50). */
    private static final PadSpace SHIP = new PadSpace() {
        @Override
        public Vec3 toWorld(Vec3 l) {
            return new Vec3(100 - l.z(), 64 + l.y(), -50 + l.x());
        }

        @Override
        public Vec3 toLocal(Vec3 w) {
            return new Vec3(w.z() + 50, w.y() - 64, 100 - w.x());
        }
    };

    private static void assertNear(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x(), actual.x(), 1e-9, "x");
        assertEquals(expected.y(), actual.y(), 1e-9, "y");
        assertEquals(expected.z(), actual.z(), 1e-9, "z");
    }

    @Test
    void worldSpaceChangesNothing() {
        var area = new AABB(0, 1, 0, 3, 4, 3);
        assertSame(area, PadSpace.WORLD.worldBounds(area));
        assertNear(new Vec3(1, 2, 3), PadSpace.WORLD.toWorld(new Vec3(1, 2, 3)));
        // In the world's grid, "touches" is plain hitbox overlap, edges exclusive.
        assertTrue(PadSpace.WORLD.touches(area, new Vec3(3.2, 2, 1), 0.6, 1.8));
        assertFalse(PadSpace.WORLD.touches(area, new Vec3(3.3, 2, 1), 0.6, 1.8));
    }

    @Test
    void conversionsRoundTrip() {
        var p = new Vec3(2.5, 1, 7.25);
        assertNear(p, SHIP.toLocal(SHIP.toWorld(p)));
    }

    @Test
    void worldBoundsEncloseTheTurnedArea() {
        // Local x 0..3, z 0..1 becomes world x 99..100, z -50..-47.
        var w = SHIP.worldBounds(new AABB(0, 1, 0, 3, 2, 1));
        assertEquals(new AABB(99, 65, -50, 100, 66, -47), w);
    }

    @Test
    void touchesTestsInThePadsGrid() {
        var area = new AABB(0, 1, 0, 1, 3, 1); // one block above a pad at the ship's local origin
        var overPad = SHIP.toWorld(new Vec3(0.5, 1.9, 0.5));
        assertTrue(SHIP.touches(area, overPad, 0.6, 1.8));
        var beside = SHIP.toWorld(new Vec3(2.5, 1.9, 0.5));
        assertFalse(SHIP.touches(area, beside, 0.6, 1.8));
    }

    @Test
    void landingSpotIsFoundInTheGridThenConverted() {
        // Ground pad area -> ship pad area: the same spot relative to each pad, in the ship's grid.
        var src = new AABB(10, 65, 10, 11, 66, 11);
        var dst = new AABB(0, 1, 0, 1, 2, 1);
        var from = PadSpace.WORLD.toLocal(new Vec3(10.25, 65, 10.75));
        var landed = SHIP.toWorld(TransferMath.map(from, src, dst));
        assertNear(SHIP.toWorld(new Vec3(0.25, 1, 0.75)), landed);
    }
}
