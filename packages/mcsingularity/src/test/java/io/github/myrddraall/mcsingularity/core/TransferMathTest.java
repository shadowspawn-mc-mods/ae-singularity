package io.github.myrddraall.mcsingularity.core;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TransferMathTest {
    @Test
    void sameSizeIsPureTranslation() {
        var src = PadArea.of(0, 64, 0, Direction.UP, 3);
        var dst = PadArea.of(100, 70, -50, Direction.UP, 3);
        var out = TransferMath.map(new Vec3(0.25, 65.0, 1.75), src, dst);
        assertEquals(new Vec3(100.25, 71.0, -48.25), out);
    }

    @Test
    void scalesProportionallyIntoASmallerArea() {
        var src = new AABB(0, 0, 0, 4, 4, 4);
        var dst = new AABB(10, 10, 10, 12, 12, 12);
        assertEquals(new Vec3(11, 10, 11.5), TransferMath.map(new Vec3(2, 0, 3), src, dst));
    }

    @Test
    void partlyOutsideLandsOnTheEdge() {
        var src = new AABB(0, 0, 0, 1, 2, 1);
        var dst = new AABB(10, 0, 0, 11, 2, 1);
        var to = TransferMath.map(TransferMath.clamp(src, new Vec3(-0.3, 0.5, 0.5)), src, dst);
        assertEquals(10.0, to.x(), 1e-9);
        assertEquals(0.5, to.y(), 1e-9);
        assertEquals(0.5, to.z(), 1e-9);
    }
}
