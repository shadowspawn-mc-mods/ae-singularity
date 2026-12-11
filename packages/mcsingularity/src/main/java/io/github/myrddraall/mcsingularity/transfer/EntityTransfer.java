package io.github.myrddraall.mcsingularity.transfer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.core.TransferMath;
import io.github.myrddraall.mcsingularity.core.Vec3d;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/**
 * Finds and moves entities between pad areas. Position only: entities keep their own facing and
 * speed. Riders go with their vehicle and stay mounted, in the same dimension or across.
 */
public final class EntityTransfer {
    private EntityTransfer() {}

    /**
     * Root entities (not passengers, not teleport-sick) touching {@code area}, an area in the pad's
     * grid {@code space}: any part of their hitbox counts, so someone pressing a plate on the pad is
     * found though they are not yet centred. Entities are always in world coordinates (Sable keeps
     * them out of ship plots), so each one's position is converted into the pad's grid to test it.
     */
    public static List<Entity> scan(ServerLevel level, Box area, PadSpace space) {
        return scan(level, area, space, false);
    }

    /** As {@link #scan(ServerLevel, Box, PadSpace)}; with {@code onlyItems}, only dropped items and XP orbs. */
    public static List<Entity> scan(ServerLevel level, Box area, PadSpace space, boolean onlyItems) {
        if (level == null || area == null) {
            return List.of();
        }
        var w = space.worldBounds(area);
        var aabb = new AABB(w.minX(), w.minY(), w.minZ(), w.maxX(), w.maxY(), w.maxZ());
        return level.getEntities((Entity) null, aabb, e -> e.isAlive()
                && (!onlyItems || e instanceof ItemEntity || e instanceof ExperienceOrb)
                && space.touches(area, centre(e), e.getBbWidth(), e.getBbHeight())
                && !e.isSpectator()
                && !e.isPassenger()
                && !e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                && !TeleportSickness.isTeleportBlocked(e)
                // A vehicle carrying an immune rider stays put, or the rider would teleport too.
                && !hasImmuneRider(e));
    }

    private static Vec3d centre(Entity e) {
        var c = e.getBoundingBox().getCenter();
        return new Vec3d(c.x, c.y, c.z);
    }

    private static boolean hasImmuneRider(Entity vehicle) {
        for (var rider : vehicle.getIndirectPassengers()) {
            if (TeleportSickness.isTeleportBlocked(rider)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Moves each root entity (and its riders) from {@code src} to the matching spot in {@code dst}.
     * Each box is in its own pad's grid: the spot is found there, then converted to world
     * coordinates for the move. Facing is never changed.
     * Returns the entities that arrived, riders included. Across dimensions these are new entity
     * objects (vanilla recreates non-players), so act on the result, not the input.
     */
    public static List<Entity> move(List<Entity> entities, Box src, PadSpace srcSpace, ServerLevel dstLevel,
            Box dst, PadSpace dstSpace) {
        var arrived = new ArrayList<Entity>();
        if (entities == null || src == null || dstLevel == null || dst == null) {
            return arrived;
        }
        for (var e : entities) {
            if (e == null || !e.isAlive()) {
                continue;
            }
            // An entity only partly over the source lands on the edge of the destination, not past it.
            var from = src.clamp(srcSpace.toLocal(new Vec3d(e.getX(), e.getY(), e.getZ())));
            var to = dstSpace.toWorld(TransferMath.map(from, src, dst));
            Entity root;
            if (e.level() == dstLevel) {
                e.teleportTo(dstLevel, to.x(), to.y(), to.z(), Set.of(), e.getYRot(), e.getXRot());
                root = e;
            } else {
                // The 1.21 dimension change: carries riders and remounts them. The portal ticket keeps
                // the arrival chunk loaded for a while after, as vanilla portals do.
                root = e.changeDimension(new DimensionTransition(dstLevel, new Vec3(to.x(), to.y(), to.z()),
                        e.getDeltaMovement(), e.getYRot(), e.getXRot(), DimensionTransition.PLACE_PORTAL_TICKET));
            }
            if (root == null) {
                continue; // refused (e.g. a mod cancelled the dimension change)
            }
            root.resetFallDistance();
            arrived.add(root);
            for (var rider : root.getIndirectPassengers()) {
                rider.resetFallDistance();
                arrived.add(rider);
            }
        }
        return arrived;
    }
}
