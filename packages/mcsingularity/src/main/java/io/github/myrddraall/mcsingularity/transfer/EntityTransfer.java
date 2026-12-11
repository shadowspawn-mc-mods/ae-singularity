package io.github.myrddraall.mcsingularity.transfer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.core.TransferMath;
import io.github.myrddraall.mcsingularity.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * Finds and moves entities between pad areas. Position only: entities keep their own facing and
 * speed. Riders go with their vehicle and stay mounted, in the same dimension or across.
 */
public final class EntityTransfer {
    /** Entities no pad ever moves, in addition to {@code c:teleporting_not_supported}. Has the ender dragon. */
    public static final TagKey<EntityType<?>> BLACKLIST = TagKey.create(Registries.ENTITY_TYPE,
            MCSingularity.id("teleport_blacklist"));

    private EntityTransfer() {}

    /** What a scan is for. */
    public enum Kind {
        /** An entity pad: every kind of entity. */
        ENTITY,
        /** A storage-component pad: only dropped items and XP orbs. */
        ITEMS,
        /**
         * A spatial swap: the entities go with their blocks, so item frames and paintings come along, and teleport
         * immunity does not hold anything back (it would be left inside whatever arrives around it).
         */
        SPATIAL
    }

    /** Every entity a plain entity pad would send from {@code area}, with no protection checks. */
    public static List<Entity> scan(ServerLevel level, Box area, PadSpace space) {
        return scan(level, area, space, Kind.ENTITY, Protection.ANYWHERE);
    }

    /**
     * Root entities (not passengers) touching {@code area}, an area in the pad's grid {@code space}: any part of
     * their hitbox counts, so someone pressing a plate on the pad is found though they are not yet centred. Entities
     * are always in world coordinates (Sable keeps them out of ship plots), so each one's position is converted into
     * the pad's grid to test it.
     * <p>
     * Never found: dead entities, spectators, parts of multipart mobs (a dragon's body parts: moving one to another
     * dimension would make a whole new dragon), {@link #BLACKLIST} and {@code c:teleporting_not_supported}, and
     * entities standing where {@code allowed} says the pad's owner may not build. Entity pads also leave item frames,
     * paintings and leash knots on their walls, teleport-immune entities (and vehicles carrying one), and, with
     * {@code playersMustSneak}, players who are not sneaking.
     */
    public static List<Entity> scan(ServerLevel level, Box area, PadSpace space, Kind kind, Predicate<BlockPos> allowed) {
        if (level == null || area == null) {
            return List.of();
        }
        var w = space.worldBounds(area);
        var aabb = new AABB(w.minX(), w.minY(), w.minZ(), w.maxX(), w.maxY(), w.maxZ());
        boolean spatial = kind == Kind.SPATIAL;
        boolean sneak = !spatial && Config.SPEC.isLoaded() && Config.PLAYERS_MUST_SNEAK.get();
        return level.getEntities((Entity) null, aabb, e -> e.isAlive()
                && !(e instanceof PartEntity)
                && (kind != Kind.ITEMS || e instanceof ItemEntity || e instanceof ExperienceOrb)
                && (spatial || !(e instanceof BlockAttachedEntity))
                && space.touches(area, centre(e), e.getBbWidth(), e.getBbHeight())
                && !e.isSpectator()
                && !e.isPassenger()
                && !e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                && !e.getType().is(BLACKLIST)
                && (spatial || !TeleportSickness.isTeleportBlocked(e))
                // A vehicle carrying an immune rider stays put, or the rider would teleport too.
                && (spatial || !hasImmuneRider(e))
                && (!sneak || !hasPlayerNotSneaking(e))
                && allowed.test(e.blockPosition()));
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

    private static boolean hasPlayerNotSneaking(Entity root) {
        if (root instanceof Player p && !p.isShiftKeyDown()) {
            return true;
        }
        for (var rider : root.getIndirectPassengers()) {
            if (rider instanceof Player p && !p.isShiftKeyDown()) {
                return true;
            }
        }
        return false;
    }

    /** Moves the entities with no protection checks at the destination. */
    public static List<Entity> move(List<Entity> entities, Box src, PadSpace srcSpace, ServerLevel dstLevel,
            Box dst, PadSpace dstSpace) {
        return move(entities, src, srcSpace, dstLevel, dst, dstSpace, Protection.ANYWHERE);
    }

    /**
     * Moves each root entity (and its riders) from {@code src} to the matching spot in {@code dst}.
     * Each box is in its own pad's grid: the spot is found there, then converted to world
     * coordinates for the move. Facing is never changed. An entity that would land inside a block is raised or
     * lowered within {@code dst} to the nearest free spot; one with no free spot, or whose spot is outside the
     * world (below or above the build height, above the dimension's logical height such as the Nether roof, or past
     * the world border) or where {@code allowed} refuses it, stays where it is. Sleepers wake first.
     * Returns the entities that arrived, riders included. Across dimensions these are new entity
     * objects (vanilla recreates non-players), so act on the result, not the input.
     */
    public static List<Entity> move(List<Entity> entities, Box src, PadSpace srcSpace, ServerLevel dstLevel,
            Box dst, PadSpace dstSpace, Predicate<BlockPos> allowed) {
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
            var to = landing(e, dstLevel, dst, dstSpace, TransferMath.map(from, src, dst), allowed);
            if (to == null) {
                continue;
            }
            wake(e);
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

    /** Steps tried above and below a blocked landing spot, in blocks. */
    private static final double STEP = 0.5;

    /**
     * Where {@code e} lands, in world coordinates: {@code local} (a point in {@code dst}, in the pad's grid) if it is
     * free, else the nearest free height in {@code dst} on the same column; null if there is none, or the spot is
     * outside the world or refused.
     */
    @Nullable
    private static Vec3d landing(Entity e, ServerLevel level, Box dst, PadSpace space, Vec3d local,
            Predicate<BlockPos> allowed) {
        int steps = (int) Math.ceil(dst.sizeY() / STEP);
        for (int i = 0; i <= 2 * steps; i++) {
            // 0, +1, -1, +2, -2, ... steps from the mapped height
            double dy = (i % 2 == 1 ? 1 : -1) * ((i + 1) / 2) * STEP;
            double y = local.y() + dy;
            if (y < dst.minY() || y >= dst.maxY()) {
                continue;
            }
            var world = space.toWorld(new Vec3d(local.x(), y, local.z()));
            if (!insideWorld(level, world)) {
                continue;
            }
            var box = e.getBoundingBox().move(world.x() - e.getX(), world.y() - e.getY(), world.z() - e.getZ());
            if (e.noPhysics || level.noCollision(e, box)) {
                return allowed.test(BlockPos.containing(world.x(), world.y(), world.z())) ? world : null;
            }
        }
        return null;
    }

    /** Within the build height, below the logical height (the Nether roof) and inside the world border. */
    public static boolean insideWorld(Level level, Vec3d world) {
        int top = level.getMinBuildHeight() + level.dimensionType().logicalHeight();
        return world.y() >= level.getMinBuildHeight() && world.y() < Math.min(top, level.getMaxBuildHeight())
                && level.getWorldBorder().isWithinBounds(world.x(), world.z());
    }

    /** A sleeper leaves its bed first, so the bed is free and it does not snap back to it on waking. */
    private static void wake(Entity e) {
        if (e instanceof ServerPlayer player && player.isSleeping()) {
            player.stopSleepInBed(true, true);
        } else if (e instanceof LivingEntity living && living.isSleeping()) {
            living.stopSleeping();
        }
    }
}
