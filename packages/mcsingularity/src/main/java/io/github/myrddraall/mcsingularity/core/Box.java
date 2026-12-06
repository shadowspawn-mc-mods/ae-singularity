package io.github.myrddraall.mcsingularity.core;

/** Axis-aligned box in a pad's own block grid. Min inclusive, max exclusive. */
public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    public double sizeX() { return maxX - minX; }
    public double sizeY() { return maxY - minY; }
    public double sizeZ() { return maxZ - minZ; }

    public boolean contains(Vec3d p) {
        return p.x() >= minX && p.x() < maxX
                && p.y() >= minY && p.y() < maxY
                && p.z() >= minZ && p.z() < maxZ;
    }
}
