package io.github.myrddraall.aesingularity.transfer;

import java.lang.reflect.Method;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import io.github.myrddraall.aesingularity.AESingularity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * How a spatial pad's cube cells find their blocks across grids (Sable ships), so a pad on a ship reaches the world
 * and other ships, and a world pad reaches ships passing through its cube. Without Sable every cell is its own block.
 * <p>
 * A cell's block is the first solid one at the cell's centre: the pad's own grid, then the world, then any other ship
 * there. An empty cell is the pad's own grid when it is inside the ship's block bounds (its deck, its hold), else
 * another ship's when it is inside that ship's bounds (so a block sent there joins it), else the world (below a crane
 * arm). Nothing is rotated: only the cell's centre point is converted.
 */
public final class ShipReach {
    private ShipReach() {
    }

    /** The cells of a pad at {@code padPos} (a plot position when the pad is on a ship), resolved fresh each call. */
    public static SpatialSwap.Cells of(ServerLevel level, BlockPos padPos) {
        SubLevelAccess ship = SableCompanion.INSTANCE.getContaining(level, padPos);
        if (ship == null) {
            return cell -> firstSolid(level, cell, null, otherShip(level, Vec3.atCenterOf(cell), null, cell));
        }
        var bounds = plotBounds(ship);
        return cell -> {
            if (bounds != null && bounds.contains(cell.getX(), cell.getY(), cell.getZ())) {
                return firstSolid(level, cell, ship, cell);
            }
            var world = ship.logicalPose().transformPosition(Vec3.atCenterOf(cell));
            return firstSolid(level, cell, ship, otherShip(level, world, ship, BlockPos.containing(world)));
        };
    }

    private static BlockPos firstSolid(ServerLevel level, BlockPos cell, @Nullable SubLevelAccess ship, BlockPos empty) {
        BlockPos hit = SableCompanion.INSTANCE.runIncludingSubLevels(level, (Position) Vec3.atCenterOf(cell), true, ship,
                (sub, pos) -> level.getBlockState(pos).isAir() ? null : pos);
        return hit != null ? hit : empty;
    }

    /**
     * The block of another ship (not {@code own}) whose block bounds hold the world point {@code world}, or
     * {@code fallback}.
     */
    private static BlockPos otherShip(ServerLevel level, Vec3 world, @Nullable SubLevelAccess own, BlockPos fallback) {
        var probe = new BoundingBox3d(world.subtract(0.01, 0.01, 0.01), world.add(0.01, 0.01, 0.01));
        for (var other : SableCompanion.INSTANCE.getAllIntersecting(level, probe)) {
            if (other == own || own != null && other.getUniqueId().equals(own.getUniqueId())) {
                continue;
            }
            var bounds = plotBounds(other);
            var plot = BlockPos.containing(other.logicalPose().transformPositionInverse(world));
            if (bounds != null && bounds.contains(plot.getX(), plot.getY(), plot.getZ())) {
                return plot;
            }
        }
        return fallback;
    }

    private static boolean warned;
    /** Sable's {@code getPlot} and {@code getBoundingBox}, looked up once per class. */
    private static final ClassValue<Optional<Method>> GET_PLOT = publicMethod("getPlot");
    private static final ClassValue<Optional<Method>> GET_BOUNDS = publicMethod("getBoundingBox");

    private static ClassValue<Optional<Method>> publicMethod(String name) {
        return new ClassValue<>() {
            @Override
            protected Optional<Method> computeValue(Class<?> type) {
                try {
                    return Optional.of(type.getMethod(name));
                } catch (NoSuchMethodException e) {
                    return Optional.empty();
                }
            }
        };
    }

    /** The ship's block bounds in its plot (Sable's {@code SubLevel.getPlot().getBoundingBox()}), or null. */
    @Nullable
    private static BoundingBox3ic plotBounds(SubLevelAccess ship) {
        try {
            var plot = GET_PLOT.get(ship.getClass()).orElseThrow().invoke(ship);
            return (BoundingBox3ic) GET_BOUNDS.get(plot.getClass()).orElseThrow().invoke(plot);
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) {
                warned = true;
                AESingularity.LOGGER.warn("Ship reach: no plot bounds from Sable; empty cells go to the world", e);
            }
            return null;
        }
    }
}
