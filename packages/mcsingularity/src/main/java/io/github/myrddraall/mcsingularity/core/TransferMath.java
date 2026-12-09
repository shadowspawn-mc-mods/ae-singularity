package io.github.myrddraall.mcsingularity.core;

/**
 * Maps a position in the source area to the destination area. The offset inside the source box
 * is scaled proportionally into the destination box. Position only: nothing is ever rotated.
 */
public final class TransferMath {
    private TransferMath() {}

    public static Vec3d map(Vec3d pos, Box src, Box dst) {
        double rx = (pos.x() - src.minX()) / src.sizeX();
        double ry = (pos.y() - src.minY()) / src.sizeY();
        double rz = (pos.z() - src.minZ()) / src.sizeZ();
        return new Vec3d(
                dst.minX() + rx * dst.sizeX(),
                dst.minY() + ry * dst.sizeY(),
                dst.minZ() + rz * dst.sizeZ());
    }
}
