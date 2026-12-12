package io.github.myrddraall.mcsingularity.gametest;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import appeng.api.ids.AEComponents;
import appeng.api.parts.IPartHost;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import io.github.myrddraall.mcsingularity.transfer.EntityTransfer;
import io.github.myrddraall.mcsingularity.transfer.Protection;
import io.github.myrddraall.mcsingularity.transfer.SpatialSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * What the GameTests build. The usual layout (relative): a creative energy cell at x=0 and glass cable along
 * x=1..10 at y=1, z=2, with pads on top of the cable.
 */
final class Rig {
    private Rig() {
    }

    /** The usual network: a creative energy cell at x=0 and cable along x=1..10, at z=2. */
    static void network(GameTestHelper helper) {
        network(helper, 2, 10);
    }

    /** A creative energy cell at x=0 and cable along x=1..length, at y=1 and the given z. */
    static void network(GameTestHelper helper, int z, int length) {
        helper.setBlock(new BlockPos(0, 1, z), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= length; x++) {
            cable(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z)));
        }
    }

    /** Glass cable at an absolute position. */
    static void cable(ServerLevel level, BlockPos pos) {
        PartHelper.setPart(level, pos, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
    }

    static ItemStack singularity(long freq) {
        var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
        return singularity;
    }

    /** A pad on the usual cable at x; see {@link #pad(ServerLevel, BlockPos, long, ItemLike, boolean)}. */
    static TeleporterPadPart pad(GameTestHelper helper, int x, long freq, @Nullable ItemLike component,
            boolean creative) {
        return pad(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), freq, component, creative);
    }

    /**
     * A pad facing up at an absolute position (on the cable there, or on a cable bus of its own): singularity
     * {@code freq} (0: none), a mode component (null: receive-only), and a creative energy cell if {@code creative}.
     */
    static TeleporterPadPart pad(ServerLevel level, BlockPos pos, long freq, @Nullable ItemLike component,
            boolean creative) {
        var pad = PartHelper.setPart(level, pos, Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
        if (pad == null) {
            throw new IllegalStateException("could not place a pad at " + pos);
        }
        fill(pad, freq, component, creative);
        return pad;
    }

    /** Gives a pad its singularity ({@code freq} 0: none), mode component and maybe a creative energy cell. */
    static void fill(TeleporterPadPart pad, long freq, @Nullable ItemLike component, boolean creative) {
        if (freq != 0) {
            pad.getSingularityInventory().insertItem(0, singularity(freq), false);
        }
        if (component != null) {
            pad.getModeInventory().insertItem(0, new ItemStack(component), false);
        }
        if (creative) {
            pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
        }
    }

    /** The pad on the given side of the cable bus at a relative position, or null. */
    @Nullable
    static TeleporterPadPart padAt(GameTestHelper helper, BlockPos pos, Direction side) {
        return helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof IPartHost host
                && host.getPart(side) instanceof TeleporterPadPart pad ? pad : null;
    }

    /** Every entity a plain entity pad would send from {@code area}, with no protection checks. */
    static List<Entity> scan(ServerLevel level, Box area, PadSpace space) {
        return EntityTransfer.scan(level, area, space, EntityTransfer.Kind.ENTITY, Protection.ANYWHERE);
    }

    /** Moves the entities with no protection checks at the destination. */
    static List<Entity> move(List<Entity> entities, Box src, PadSpace srcSpace, ServerLevel dstLevel, Box dst,
            PadSpace dstSpace) {
        return EntityTransfer.move(entities, src, srcSpace, dstLevel, dst, dstSpace, Protection.ANYWHERE);
    }

    /** Swaps two cubes, each in its own pad's grid only, with no protection checks. */
    static List<Entity> swap(ServerLevel levelA, BlockPos minA, ServerLevel levelB, BlockPos minB, int size) {
        return SpatialSwap.swap(levelA, minA, PadSpace.WORLD, SpatialSwap.OWN_GRID, Protection.ANYWHERE, levelB,
                minB, PadSpace.WORLD, SpatialSwap.OWN_GRID, Protection.ANYWHERE, size, List.of());
    }
}
