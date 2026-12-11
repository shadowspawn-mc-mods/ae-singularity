package io.github.myrddraall.mcsingularity.transfer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.api.ids.AETags;
import io.github.myrddraall.mcsingularity.MCSingularity;
import dev.ryanhcode.sable.companion.SableCompanion;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.Tags;

/**
 * Swaps two cubes of the same size: blocks with their exact state, block entities with their data, and the entities
 * in them. Each cube is in its own pad's block grid (plot coordinates on a Sable ship), and nothing is rotated.
 * <p>
 * The approach follows AE2's spatial IO, done with ordinary block updates: capture both sides, remove block entities
 * before their blocks so nothing drops, place every block without neighbour updates, load the saved data into the new
 * block entities (as Create does when it puts a contraption down), then update neighbours once everything is in place.
 * Entities move last, through the same position-only transfer as entity mode.
 */
public final class SpatialSwap {
    /** Blocks a spatial swap leaves where they are, in addition to AE2's spatial blacklist. */
    public static final TagKey<Block> IMMOVABLE = TagKey.create(Registries.BLOCK, MCSingularity.id("spatial_immovable"));

    private static final int REMOVE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_MOVE_BY_PISTON;
    private static final int PLACE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON;

    private SpatialSwap() {
    }

    private record Captured(BlockState state, @Nullable CompoundTag data) {
        boolean isAir() {
            return state.isAir() && data == null;
        }
    }

    private record Pair(BlockPos a, Captured fromA, BlockPos b, Captured fromB) {
    }

    /** A block position in one level. */
    public record Slot(ServerLevel level, BlockPos pos) {
    }

    /**
     * Where a cell of a pad's cube finds its block: a block position in the pad's level, in whichever grid holds it
     * (the pad's own, the world's, or another ship's). See {@code ShipReach}.
     */
    @FunctionalInterface
    public interface Cells {
        BlockPos slot(BlockPos cell);
    }

    /** Every cell is its own block: the pad's own grid only. */
    public static final Cells OWN_GRID = cell -> cell;

    /** Whether two same-level cubes overlap, so they cannot be swapped. */
    public static boolean overlaps(BlockPos minA, BlockPos minB, int size) {
        return Math.abs(minA.getX() - minB.getX()) < size && Math.abs(minA.getY() - minB.getY()) < size
                && Math.abs(minA.getZ() - minB.getZ()) < size;
    }

    /** Swaps two cubes, each in its own pad's grid only, with no protection checks. */
    public static List<Entity> swap(ServerLevel levelA, BlockPos minA, PadSpace spaceA, ServerLevel levelB,
            BlockPos minB, PadSpace spaceB, int size) {
        return swap(levelA, minA, spaceA, OWN_GRID, levelB, minB, spaceB, OWN_GRID, size, List.of());
    }

    /** Swaps two cubes with no protection checks. */
    public static List<Entity> swap(ServerLevel levelA, BlockPos minA, PadSpace spaceA, Cells cellsA,
            ServerLevel levelB, BlockPos minB, PadSpace spaceB, Cells cellsB, int size, Collection<Slot> keep) {
        return swap(levelA, minA, spaceA, cellsA, Protection.ANYWHERE, levelB, minB, spaceB, cellsB,
                Protection.ANYWHERE, size, keep);
    }

    /**
     * Swaps the cube of side {@code size} at {@code minA} in level A with the one at {@code minB} in level B. Each
     * cell finds its block through its side's {@code Cells}, so a pad on a ship reaches the world or another ship.
     * Each block is taken at most once: a cell whose block another cell (on either side) already took stays, and so
     * does its partner cell. Blocks in {@code keep} (the two pads) never move. A cell whose block either side's
     * owner may not change ({@code allowedA}, {@code allowedB}: claims, spawn protection, the world border) stays,
     * and so does its partner cell; so do the entities standing in it.
     *
     * @return the entities that arrived on either side, with their passengers
     */
    public static List<Entity> swap(ServerLevel levelA, BlockPos minA, PadSpace spaceA, Cells cellsA,
            Predicate<BlockPos> allowedA, ServerLevel levelB, BlockPos minB, PadSpace spaceB, Cells cellsB,
            Predicate<BlockPos> allowedB, int size, Collection<Slot> keep) {
        var boxA = box(minA, size);
        var boxB = box(minB, size);
        var entitiesA = EntityTransfer.scan(levelA, boxA, spaceA, EntityTransfer.Kind.SPATIAL, allowedA);
        var entitiesB = EntityTransfer.scan(levelB, boxB, spaceB, EntityTransfer.Kind.SPATIAL, allowedB);
        var taken = new HashSet<Slot>(keep);

        var cells = new ArrayList<Slot[]>();
        for (int dx = 0; dx < size; dx++) {
            for (int dy = 0; dy < size; dy++) {
                for (int dz = 0; dz < size; dz++) {
                    cells.add(new Slot[] { new Slot(levelA, cellsA.slot(minA.offset(dx, dy, dz))),
                            new Slot(levelB, cellsB.slot(minB.offset(dx, dy, dz))) });
                }
            }
        }
        taken.addAll(controllers(cells));

        var pairs = new ArrayList<Pair>();
        for (var cell : cells) {
            var slotA = cell[0];
            var slotB = cell[1];
            var a = slotA.pos();
            var b = slotB.pos();
            if (slotA.equals(slotB) || taken.contains(slotA) || taken.contains(slotB)
                    || !movable(levelA, a) || !movable(levelB, b)) {
                continue; // both stay
            }
            var fromA = capture(levelA, a);
            var fromB = capture(levelB, b);
            if ((!fromA.isAir() || !fromB.isAir()) && allowedA.test(a) && allowedB.test(b)) {
                taken.add(slotA);
                taken.add(slotB);
                pairs.add(new Pair(a, fromA, b, fromB));
            }
        }

        for (var p : pairs) {
            clear(levelA, p.a());
            clear(levelB, p.b());
        }
        for (var p : pairs) {
            place(levelA, p.a(), p.fromB());
            place(levelB, p.b(), p.fromA());
        }
        for (var p : pairs) {
            settle(levelA, p.a());
            settle(levelB, p.b());
        }

        var arrived = new ArrayList<Entity>();
        arrived.addAll(EntityTransfer.move(entitiesA, boxA, spaceA, levelB, boxB, spaceB, allowedB));
        arrived.addAll(EntityTransfer.move(entitiesB, boxB, spaceB, levelA, boxA, spaceA, allowedA));
        return arrived;
    }

    /**
     * Inside the world (see {@link #insideWorld}), not in AE2's spatial blacklist or our own tag, and breakable (no
     * bedrock). Other teleporter pads move with their blocks; the two doing the swap are never in the areas
     * ({@code PadGridService} refuses that as interference).
     */
    public static boolean movable(ServerLevel level, BlockPos pos) {
        if (!insideWorld(level, pos)) {
            return false;
        }
        var state = level.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        if (state.is(AETags.SPATIAL_BLACKLIST) || state.is(IMMOVABLE) || state.getDestroySpeed(level, pos) < 0) {
            return false;
        }
        return true;
    }

    /**
     * Whether a block may be placed or taken here: within the build height, and for a place in the world (not on a
     * Sable ship, whose blocks sit in plot chunks far away) also below the dimension's logical height (the Nether
     * roof) and inside the world border. A block sent outside the build height would be lost: the game refuses to
     * place it.
     */
    public static boolean insideWorld(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) {
            return false;
        }
        if (SableCompanion.INSTANCE.getContaining(level, pos) != null) {
            return true;
        }
        return pos.getY() < level.getMinBuildHeight() + level.dimensionType().logicalHeight()
                && level.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * Interference between two cubes in one level, as {@code PadStatus.INTERFERE_*} bits from A's point of view
     * (0: none), found from the blocks their cells resolve to, so it holds for cubes in different grids (a ship's and
     * the world's): the cubes share a block, A's pad is among B's blocks, or B's pad among A's.
     */
    public static int interference(ServerLevel level, BlockPos minA, Cells cellsA, BlockPos padA, BlockPos minB,
            Cells cellsB, BlockPos padB, int size) {
        Set<BlockPos> a = new HashSet<>();
        Set<BlockPos> b = new HashSet<>();
        for (int dx = 0; dx < size; dx++) {
            for (int dy = 0; dy < size; dy++) {
                for (int dz = 0; dz < size; dz++) {
                    a.add(cellsA.slot(minA.offset(dx, dy, dz)).immutable());
                    b.add(cellsB.slot(minB.offset(dx, dy, dz)).immutable());
                }
            }
        }
        int causes = 0;
        if (a.stream().anyMatch(b::contains)) {
            causes |= PadStatus.INTERFERE_OVERLAP;
        }
        if (b.contains(padA)) {
            causes |= PadStatus.INTERFERE_SELF_IN_PARTNER_AREA;
        }
        if (a.contains(padB)) {
            causes |= PadStatus.INTERFERE_PARTNER_IN_SELF_AREA;
        }
        return causes;
    }

    /** How far from the slots to look for contraptions whose controller might be among them. */
    private static final double CONTRAPTION_SEARCH = 48;

    /**
     * The controllers (piston, bearing, pulley...) of assembled Create contraptions near the slots. Moving one away
     * from its contraption makes the contraption delete itself with all its blocks, so they stay. Contraptions are
     * entities that cannot teleport ({@code c:teleporting_not_supported}); a controlled one keeps its controller's
     * position in a {@code controllerPos} field, read by reflection (Create is optional).
     */
    private static List<Slot> controllers(List<Slot[]> cells) {
        var out = new ArrayList<Slot>();
        // One box per level and 1024-block region: a ship's plot is millions of blocks from the world it flies in.
        record Region(ServerLevel level, int x, int z) {
        }
        var bounds = new java.util.HashMap<Region, AABB>();
        for (var cell : cells) {
            for (var slot : cell) {
                var pos = slot.pos();
                bounds.merge(new Region(slot.level(), pos.getX() >> 10, pos.getZ() >> 10), new AABB(pos), AABB::minmax);
            }
        }
        for (var entry : bounds.entrySet()) {
            var level = entry.getKey().level();
            for (var e : level.getEntities((Entity) null, entry.getValue().inflate(CONTRAPTION_SEARCH),
                    e -> e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED))) {
                var pos = controllerPos(e);
                if (pos != null) {
                    out.add(new Slot(level, pos));
                }
            }
        }
        return out;
    }

    @Nullable
    private static BlockPos controllerPos(Entity e) {
        for (Class<?> c = e.getClass(); c != null && c != Entity.class; c = c.getSuperclass()) {
            try {
                var field = c.getDeclaredField("controllerPos");
                field.setAccessible(true);
                return field.get(e) instanceof BlockPos pos ? pos : null;
            } catch (NoSuchFieldException ignored) {
                // not declared here
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return null;
            }
        }
        return null;
    }

    private static Captured capture(ServerLevel level, BlockPos pos) {
        var be = level.getBlockEntity(pos);
        return new Captured(level.getBlockState(pos), be == null ? null : be.saveWithFullMetadata(level.registryAccess()));
    }

    /** Block entity first, so the block's removal finds nothing to drop. */
    private static void clear(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) != null) {
            level.removeBlockEntity(pos);
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), REMOVE);
    }

    private static void place(ServerLevel level, BlockPos pos, Captured what) {
        level.setBlock(pos, what.state(), PLACE);
        if (what.data() == null) {
            return;
        }
        var be = level.getBlockEntity(pos);
        if (be != null) {
            var data = what.data().copy();
            data.putInt("x", pos.getX());
            data.putInt("y", pos.getY());
            data.putInt("z", pos.getZ());
            be.loadWithComponents(data, level.registryAccess());
            be.setChanged();
            level.sendBlockUpdated(pos, what.state(), what.state(), Block.UPDATE_CLIENTS);
        }
    }

    /**
     * With everything in place: fit the block to its new neighbours and tell them it changed. A block that cannot
     * stay without what it hung on (a torch whose wall did not come along) breaks and drops, as it would in play.
     */
    private static void settle(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var fitted = Block.updateFromNeighbourShapes(state, level, pos);
        if (fitted.isAir() && !state.isAir()) {
            level.destroyBlock(pos, true);
            return;
        }
        if (fitted != state) {
            level.setBlock(pos, fitted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            state = fitted;
        }
        state.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        level.updateNeighborsAt(pos, state.getBlock());
    }

    private static Box box(BlockPos min, int size) {
        return new Box(min.getX(), min.getY(), min.getZ(), min.getX() + size, min.getY() + size, min.getZ() + size);
    }
}
