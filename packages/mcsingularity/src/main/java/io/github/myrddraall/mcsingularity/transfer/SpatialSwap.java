package io.github.myrddraall.mcsingularity.transfer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import appeng.api.ids.AETags;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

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

    /** Swaps two cubes, each in its own pad's grid only. */
    public static List<Entity> swap(ServerLevel levelA, BlockPos minA, PadSpace spaceA, ServerLevel levelB,
            BlockPos minB, PadSpace spaceB, int size) {
        return swap(levelA, minA, spaceA, OWN_GRID, levelB, minB, spaceB, OWN_GRID, size, List.of());
    }

    /**
     * Swaps the cube of side {@code size} at {@code minA} in level A with the one at {@code minB} in level B. Each
     * cell finds its block through its side's {@code Cells}, so a pad on a ship reaches the world or another ship.
     * Each block is taken at most once: a cell whose block another cell (on either side) already took stays, and so
     * does its partner cell. Blocks in {@code keep} (the two pads) never move.
     *
     * @return the entities that arrived on either side, with their passengers
     */
    public static List<Entity> swap(ServerLevel levelA, BlockPos minA, PadSpace spaceA, Cells cellsA,
            ServerLevel levelB, BlockPos minB, PadSpace spaceB, Cells cellsB, int size, Collection<Slot> keep) {
        var boxA = box(minA, size);
        var boxB = box(minB, size);
        var entitiesA = EntityTransfer.scan(levelA, boxA, spaceA);
        var entitiesB = EntityTransfer.scan(levelB, boxB, spaceB);
        var taken = new HashSet<Slot>(keep);

        var pairs = new ArrayList<Pair>();
        for (int dx = 0; dx < size; dx++) {
            for (int dy = 0; dy < size; dy++) {
                for (int dz = 0; dz < size; dz++) {
                    var a = cellsA.slot(minA.offset(dx, dy, dz));
                    var b = cellsB.slot(minB.offset(dx, dy, dz));
                    var slotA = new Slot(levelA, a);
                    var slotB = new Slot(levelB, b);
                    if (slotA.equals(slotB) || taken.contains(slotA) || taken.contains(slotB)
                            || !movable(levelA, a) || !movable(levelB, b)) {
                        continue; // both stay
                    }
                    var fromA = capture(levelA, a);
                    var fromB = capture(levelB, b);
                    if (!fromA.isAir() || !fromB.isAir()) {
                        taken.add(slotA);
                        taken.add(slotB);
                        pairs.add(new Pair(a, fromA, b, fromB));
                    }
                }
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
        arrived.addAll(EntityTransfer.move(entitiesA, boxA, spaceA, levelB, boxB, spaceB));
        arrived.addAll(EntityTransfer.move(entitiesB, boxB, spaceB, levelA, boxA, spaceA));
        return arrived;
    }

    /**
     * Not in AE2's spatial blacklist or our own tag, and breakable (no bedrock). Other teleporter pads move with their
     * blocks; the two doing the swap are never in the areas ({@code PadGridService} refuses that as interference).
     */
    public static boolean movable(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        if (state.is(AETags.SPATIAL_BLACKLIST) || state.is(IMMOVABLE) || state.getDestroySpeed(level, pos) < 0) {
            return false;
        }
        return true;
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

    /** With everything in place: fit the block to its new neighbours and tell them it changed. */
    private static void settle(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var fitted = Block.updateFromNeighbourShapes(state, level, pos);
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
