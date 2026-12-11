package io.github.myrddraall.mcsingularity.gametest;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.SingularityRegistry;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Tracking where each end of a pair is ({@link SingularityRegistry}). A Create contraption moves a pad by saving its
 * block, removing it, and placing it again elsewhere with the saved data; these tests do the same by hand.
 * <p>
 * Layout (relative): a creative energy cell at x=0, cable along x=1..10 at y=1 and the given z, pads on top.
 */
@GameTestHolder(MCSingularity.MODID)
@PrefixGameTestTemplate(false)
public final class SingularityTests {
    private static final String EMPTY = "empty";

    private SingularityTests() {
    }

    /** Picked up: the partner shows "in transit". Put down elsewhere on the grid: linked again. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void movedPadRelinks(GameTestHelper helper) {
        network(helper, 2, 10);
        var stay = pad(helper, 2, 2, 901L);
        stay.getModeInventory().insertItem(0, new ItemStack(ModRegistries.ENTITY_COMPONENT_1K.get()), false); // a pair needs a sender
        var moving = pad(helper, 8, 2, 901L);
        var from = helper.absolutePos(new BlockPos(8, 1, 2));
        var to = helper.absolutePos(new BlockPos(3, 2, 2)); // on the cable at x=3
        var level = helper.getLevel();
        var carried = new Object[2]; // block state and block entity data, between the steps

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(stay.getStatus() == PadStatus.LINKED, "linked first"))
                .thenExecute(() -> {
                    var id = moving.getEndId();
                    helper.assertTrue(id != null, "pad has no end id");
                    // Assembly: save the block entity, then remove it and the block.
                    var state = level.getBlockState(from);
                    var tag = level.getBlockEntity(from).saveWithFullMetadata(level.registryAccess());
                    level.removeBlockEntity(from); // as Create does, so nothing drops
                    level.setBlock(from, Blocks.AIR.defaultBlockState(), 2 | 16 | 32 | 64);
                    carried[0] = state;
                    carried[1] = tag;
                })
                .thenWaitUntil(() -> helper.assertTrue(stay.getStatus() == PadStatus.PARTNER_IN_TRANSIT,
                        "while carried: " + stay.getStatus()))
                .thenExecute(() -> {
                    // Disassembly: place the block at the new spot and load the saved data into it.
                    level.setBlock(to, (BlockState) carried[0], 3 | 64);
                    var tag = ((CompoundTag) carried[1]).copy();
                    tag.putInt("x", to.getX());
                    tag.putInt("y", to.getY());
                    tag.putInt("z", to.getZ());
                    level.getBlockEntity(to).loadWithComponents(tag, level.registryAccess());
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(stay.getStatus() == PadStatus.LINKED, "after the move: " + stay.getStatus());
                    var partner = stay.getPartner();
                    helper.assertTrue(partner != null && to.equals(partner.getPos()), "partner at " +
                            (partner == null ? null : partner.getPos()));
                    var end = SingularityRegistry.all(level.getServer()).stream()
                            .filter(e -> e.id().equals(partner.getEndId())).findFirst().orElse(null);
                    helper.assertTrue(end != null && end.pos().equals(to)
                            && end.state() == SingularityRegistry.State.PLACED, "registry: " + end);
                })
                .thenSucceed();
    }

    /** Broken: the singularity drops as an item, so the partner is in no pad. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void brokenPadLeavesPartnerMissing(GameTestHelper helper) {
        network(helper, 2, 10);
        var stay = pad(helper, 2, 2, 902L);
        stay.getModeInventory().insertItem(0, new ItemStack(ModRegistries.ENTITY_COMPONENT_1K.get()), false);
        pad(helper, 8, 2, 902L);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(stay.getStatus() == PadStatus.LINKED, "linked first"))
                .thenExecute(() -> helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(8, 1, 2)), true))
                .thenWaitUntil(() -> helper.assertTrue(stay.getStatus() == PadStatus.PARTNER_MISSING,
                        "after breaking: " + stay.getStatus()))
                .thenSucceed();
    }

    /** A partner on another grid is "not on network", not missing. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void partnerOnAnotherGridIsOffNetwork(GameTestHelper helper) {
        network(helper, 2, 4);
        network(helper, 5, 4);
        var a = pad(helper, 2, 2, 903L);
        var b = pad(helper, 2, 5, 903L);
        helper.succeedWhen(() -> {
            helper.assertTrue(a.getStatus() == PadStatus.PARTNER_OFF_NETWORK, "a: " + a.getStatus());
            helper.assertTrue(b.getStatus() == PadStatus.PARTNER_OFF_NETWORK, "b: " + b.getStatus());
        });
    }

    /** A copy of a pad (schematic, /clone) on another grid makes a third: all of them show the error. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void copyOnAnotherGridIsErrorFull(GameTestHelper helper) {
        network(helper, 2, 10);
        network(helper, 5, 4);
        var a = pad(helper, 2, 2, 904L);
        var b = pad(helper, 8, 2, 904L);
        var copy = pad(helper, 2, 5, 904L);
        helper.succeedWhen(() -> {
            for (var p : new TeleporterPadPart[] { a, b, copy }) {
                helper.assertTrue(p.getStatus() == PadStatus.ERROR_FULL, p.getPos() + ": " + p.getStatus());
            }
        });
    }

    /** A pad on cable with no energy source says the network has no power. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void unpoweredNetworkSaysNoPower(GameTestHelper helper) {
        for (int x = 1; x <= 3; x++) {
            PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), null, null,
                    AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        }
        var a = pad(helper, 2, 2, 905L);
        helper.succeedWhen(() -> helper.assertTrue(a.getStatus() == PadStatus.NO_POWER, "a: " + a.getStatus()));
    }

    // ---- helpers -------------------------------------------------------------------------------

    /** A creative energy cell at x=0 and cable along x=1..length, at the given z. */
    private static void network(GameTestHelper helper, int z, int length) {
        helper.setBlock(new BlockPos(0, 1, z), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= length; x++) {
            PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z)), null, null,
                    AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        }
    }

    private static TeleporterPadPart pad(GameTestHelper helper, int x, int z, long freq) {
        var pad = PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z)), Direction.UP,
                null, ModRegistries.TELEPORTER_PAD.get());
        if (pad == null) {
            throw new IllegalStateException("could not place pad at " + x + ", " + z);
        }
        var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
        pad.getSingularityInventory().insertItem(0, singularity, false);
        return pad;
    }
}
