package io.github.myrddraall.mcsingularity.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TransferMathTest {
    @Test
    void sameSizeIsPureTranslation() {
        var src = PadArea.of(0, 64, 0, Face.UP, 3);
        var dst = PadArea.of(100, 70, -50, Face.UP, 3);
        var out = TransferMath.map(new Vec3d(0.25, 65.0, 1.75), src, dst);
        assertEquals(new Vec3d(100.25, 71.0, -48.25), out);
    }

    @Test
    void scalesProportionallyIntoASmallerArea() {
        var src = new Box(0, 0, 0, 4, 4, 4);
        var dst = new Box(10, 10, 10, 12, 12, 12);
        assertEquals(new Vec3d(11, 10, 11.5), TransferMath.map(new Vec3d(2, 0, 3), src, dst));
    }

    @Test
    void partlyOutsideLandsOnTheEdge() {
        var src = new Box(0, 0, 0, 1, 2, 1);
        var dst = new Box(10, 0, 0, 11, 2, 1);
        var to = TransferMath.map(src.clamp(new Vec3d(-0.3, 0.5, 0.5)), src, dst);
        assertEquals(10.0, to.x(), 1e-9);
        assertEquals(0.5, to.y(), 1e-9);
        assertEquals(0.5, to.z(), 1e-9);
    }
}
