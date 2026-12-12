package io.github.myrddraall.mcsingularity.core;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/**
 * Maps a position in the source area to the destination area. The offset inside the source box
 * is scaled proportionally into the destination box. Position only: nothing is ever rotated.
 */
public final class TransferMath {
    private TransferMath() {}

    public static Vec3 map(Vec3 pos, AABB src, AABB dst) {
        double rx = (pos.x() - src.minX) / src.getXsize();
        double ry = (pos.y() - src.minY) / src.getYsize();
        double rz = (pos.z() - src.minZ) / src.getZsize();
        return new Vec3(
                dst.minX + rx * dst.getXsize(),
                dst.minY + ry * dst.getYsize(),
                dst.minZ + rz * dst.getZsize());
    }

    /** The nearest point inside {@code box} to {@code p} (on its faces if {@code p} is outside). */
    public static Vec3 clamp(AABB box, Vec3 p) {
        return new Vec3(Math.clamp(p.x, box.minX, box.maxX), Math.clamp(p.y, box.minY, box.maxY),
                Math.clamp(p.z, box.minZ, box.maxZ));
    }
}
