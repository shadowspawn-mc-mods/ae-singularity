package io.github.myrddraall.mcsingularity.transfer;

import java.util.List;
import java.util.Set;

import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.TransferMath;
import io.github.myrddraall.mcsingularity.core.Vec3d;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;

/**
 * Finds and moves entities between pad areas. Position only: entities keep their own facing.
 * Phase 1 handles same-dimension moves; cross-dimension and passengers are Phase 2.
 */
public final class EntityTransfer {
    private EntityTransfer() {}

    /**
     * Root entities (not passengers, not teleport-sick) touching {@code area}: any part of their
     * hitbox counts, so someone pressing a plate on the pad is found though they are not yet centred.
     */
    public static List<Entity> scan(ServerLevel level, Box area) {
        if (level == null || area == null) {
            return List.of();
        }
        var aabb = new AABB(area.minX(), area.minY(), area.minZ(), area.maxX(), area.maxY(), area.maxZ());
        return level.getEntities((Entity) null, aabb, e -> e.isAlive()
                && !e.isSpectator()
                && !e.isPassenger()
                && !e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                && !TeleportSickness.isTeleportBlocked(e));
    }

    public static void move(List<Entity> entities, Box src, ServerLevel dstLevel, Box dst) {
        if (entities == null || src == null || dstLevel == null || dst == null) {
            return;
        }
        for (var e : entities) {
            if (e == null || !e.isAlive()) {
                continue;
            }
            // An entity only partly over the source lands on the edge of the destination, not past it.
            var from = src.clamp(new Vec3d(e.getX(), e.getY(), e.getZ()));
            var to = TransferMath.map(from, src, dst);
            e.teleportTo(dstLevel, to.x(), to.y(), to.z(), Set.of(), e.getYRot(), e.getXRot());
            e.resetFallDistance();
        }
    }
}
