package io.github.myrddraall.mcsingularity.core;

import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;

/**
 * The area of effect of a pad: a cube with side {@code range}, centred {@code round(range / 2)}
 * blocks out from the pad's face. Same layout as mc-ae-quantum.
 */
public final class PadArea {
    private PadArea() {}

    /** @param padX,padY,padZ block position of the block the pad part sits in */
    public static AABB of(int padX, int padY, int padZ, Direction face, int range) {
        return of(padX, padY, padZ, face, range, 0);
    }

    /** The area pushed {@code distance} more blocks away from the pad face (Wireless Boosters). */
    public static AABB of(int padX, int padY, int padZ, Direction face, int range, int distance) {
        int offset = Math.round(range / 2f) + Math.max(0, distance);
        double cx = padX + face.getStepX() * offset + 0.5;
        double cy = padY + face.getStepY() * offset + 0.5;
        double cz = padZ + face.getStepZ() * offset + 0.5;
        double half = range / 2.0;
        return new AABB(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half);
    }
}
