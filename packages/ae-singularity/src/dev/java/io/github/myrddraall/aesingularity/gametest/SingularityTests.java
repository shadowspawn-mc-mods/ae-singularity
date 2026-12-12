package io.github.myrddraall.aesingularity.gametest;

import static io.github.myrddraall.aesingularity.gametest.Rig.network;

import io.github.myrddraall.aesingularity.core.PadActivity;
import io.github.myrddraall.aesingularity.core.ReceiveMode;
import io.github.myrddraall.aesingularity.core.SendMode;
import net.minecraft.world.level.ChunkPos;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.ae.SingularityRegistry;
import io.github.myrddraall.aesingularity.ae.TeleporterPadPart;
import io.github.myrddraall.aesingularity.core.PadStatus;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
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
@GameTestHolder(AESingularity.MODID)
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

    /**
     * Everything a pad saves comes back when it is moved the way Create moves it, in one tick: modes, cards, cooldown,
     * latched pulses, the area outline, the internal charge, and its end of the pair.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void aMovedPadKeepsEverythingItSaves(GameTestHelper helper) {
        network(helper, 2, 10);
        var pad = pad(helper, 2, 2, 906L);
        pad.getModeInventory().insertItem(0, new ItemStack(ModRegistries.ENTITY_COMPONENT_1K.get()), false);
        pad.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        pad.getUpgrades().addItems(AEItems.SPEED_CARD.stack(2));
        while (pad.getSendMode() != SendMode.SCAN_ON_PULSE) {
            pad.cycleSendMode();
        }
        while (pad.getReceiveMode() != ReceiveMode.PULSE) {
            pad.cycleReceiveMode();
        }
        pad.toggleShowArea();
        helper.setBlock(new BlockPos(2, 1, 3), Blocks.REDSTONE_BLOCK);
        helper.setBlock(new BlockPos(6, 1, 7), Blocks.REDSTONE_BLOCK); // the same signal at the new spot
        var from = helper.absolutePos(new BlockPos(2, 1, 2));
        var to = helper.absolutePos(new BlockPos(6, 1, 6)); // off the network
        var level = helper.getLevel();
        CompoundTag[] saved = new CompoundTag[1];
        TeleporterPadPart[] moved = new TeleporterPadPart[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(pad.getStoredEnergy() > 0, "no internal charge yet");
                    helper.assertTrue(pad.getSendActivity() == PadActivity.ACTIVE, "send " + pad.getSendActivity());
                    helper.assertTrue(pad.getReceiveActivity() == PadActivity.PULSE_READY,
                            "receive " + pad.getReceiveActivity());
                })
                .thenExecute(() -> {
                    pad.startCooldown(100);
                    saved[0] = new CompoundTag();
                    pad.writeToNBT(saved[0], level.registryAccess());
                    var state = level.getBlockState(from);
                    var tag = level.getBlockEntity(from).saveWithFullMetadata(level.registryAccess());
                    level.removeBlockEntity(from);
                    level.setBlock(from, Blocks.AIR.defaultBlockState(), 2 | 16 | 32 | 64);
                    level.setBlock(to, state, 3 | 64);
                    tag.putInt("x", to.getX());
                    tag.putInt("y", to.getY());
                    tag.putInt("z", to.getZ());
                    level.getBlockEntity(to).loadWithComponents(tag, level.registryAccess());
                    moved[0] = Rig.padAt(helper, new BlockPos(6, 1, 6), Direction.UP);
                    helper.assertTrue(moved[0] != null, "no pad after the move");
                    var now = new CompoundTag();
                    moved[0].writeToNBT(now, level.registryAccess());
                    helper.assertTrue(now.equals(saved[0]), "saved " + saved[0] + "\nafter the move " + now);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(saved[0].getUUID("endId").equals(moved[0].getEndId()),
                            "a move made a new end: " + moved[0].getEndId());
                    helper.assertTrue(SingularityRegistry.endCount(level.getServer(), 906L) == 1,
                            "ends " + SingularityRegistry.endCount(level.getServer(), 906L));
                })
                .thenSucceed();
    }

    /** A partner whose chunk unloads shows as unloaded, not missing or off the network. */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void partnerInAnUnloadedChunkIsUnloaded(GameTestHelper helper) {
        network(helper, 2, 4);
        var a = pad(helper, 2, 2, 907L);
        var level = helper.getLevel();
        var far = helper.absolutePos(new BlockPos(2, 2, 2)).offset(4096, 0, 4096);
        var chunk = new ChunkPos(far);
        helper.startSequence()
                .thenExecute(() -> {
                    level.setChunkForced(chunk.x, chunk.z, true);
                    level.setBlockAndUpdate(far.below(), Blocks.STONE.defaultBlockState());
                    Rig.pad(level, far, 907L, null, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(a.getStatus() == PadStatus.PARTNER_OFF_NETWORK,
                        "while loaded: " + a.getStatus()))
                .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
                .thenWaitUntil(() -> helper.assertTrue(a.getStatus() == PadStatus.PARTNER_UNLOADED,
                        "after unloading: " + a.getStatus()))
                .thenSucceed();
    }

    /** A pad on the cable at (x, z), holding singularity {@code freq}. */
    private static TeleporterPadPart pad(GameTestHelper helper, int x, int z, long freq) {
        return Rig.pad(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z)), freq, null, false);
    }
}
