package io.github.myrddraall.aesingularity.core;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

/**
 * A pad's block grid: the world's own grid normally, a ship's grid when the pad is on a Sable
 * sub-level. Converts single points between it and world coordinates. Nothing is ever rotated by
 * this: entities keep their facing, blocks stay in their own grid.
 */
public interface PadSpace {
    /** The world's own grid: both conversions return the point unchanged. */
    PadSpace WORLD = new PadSpace() {
        @Override
        public Vec3 toWorld(Vec3 local) {
            return local;
        }

        @Override
        public Vec3 toLocal(Vec3 world) {
            return world;
        }

        @Override
        public boolean isWorld() {
            return true;
        }
    };

    Vec3 toWorld(Vec3 local);

    Vec3 toLocal(Vec3 world);

    default boolean isWorld() {
        return false;
    }

    /** The world-space box enclosing {@code local} (all 8 corners converted). */
    default AABB worldBounds(AABB local) {
        if (isWorld()) {
            return local;
        }
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            var w = toWorld(new Vec3((i & 1) == 0 ? local.minX : local.maxX,
                    (i & 2) == 0 ? local.minY : local.maxY, (i & 4) == 0 ? local.minZ : local.maxZ));
            minX = Math.min(minX, w.x());
            minY = Math.min(minY, w.y());
            minZ = Math.min(minZ, w.z());
            maxX = Math.max(maxX, w.x());
            maxY = Math.max(maxY, w.y());
            maxZ = Math.max(maxZ, w.z());
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Whether an entity whose hitbox centre is at {@code worldCentre} (width and height in blocks)
     * touches {@code area}, an area in this grid. The hitbox is taken as it is in the pad's grid,
     * centred on the converted centre; in the world's own grid that is exactly the hitbox.
     */
    default boolean touches(AABB area, Vec3 worldCentre, double width, double height) {
        var c = toLocal(worldCentre);
        double hw = width / 2, hh = height / 2;
        return c.x() - hw < area.maxX && c.x() + hw > area.minX
                && c.y() - hh < area.maxY && c.y() + hh > area.minY
                && c.z() - hw < area.maxZ && c.z() + hw > area.minZ;
    }
}
