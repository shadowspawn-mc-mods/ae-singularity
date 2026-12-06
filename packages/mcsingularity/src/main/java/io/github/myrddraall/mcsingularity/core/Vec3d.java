package io.github.myrddraall.mcsingularity.core;

/** Immutable 3D point. Core-side stand-in for Minecraft's Vec3. */
public record Vec3d(double x, double y, double z) {
    public Vec3d add(double dx, double dy, double dz) {
        return new Vec3d(x + dx, y + dy, z + dz);
    }
}
