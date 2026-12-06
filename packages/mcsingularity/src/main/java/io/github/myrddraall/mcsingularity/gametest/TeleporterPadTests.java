package io.github.myrddraall.mcsingularity.gametest;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.util.SettingsFrom;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In-world tests. Run with {@code ./gradlew runGameTestServer}.
 * <p>
 * Layout (relative): a creative energy cell at x=0, cable along x=1..10 at y=1, pads mounted on top
 * of the cable. Each pad's range-1 area is the block above it.
 */
@GameTestHolder(MCSingularity.MODID)
@PrefixGameTestTemplate(false)
public final class TeleporterPadTests {
    private static final String EMPTY = "empty";

    private TeleporterPadTests() {}

    /** Every slot of the menu, partner slots included, can be read once the menu is built. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void menuSlotsAreReadable(GameTestHelper helper) {
        buildNetwork(helper);
        var a = placePad(helper, 2, 15L, AEItems.CELL_COMPONENT_1K);
        placePad(helper, 8, 15L, AEItems.CELL_COMPONENT_4K);
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        helper.runAfterDelay(5, () -> {
            var menu = new TeleporterPadMenu(0, player.getInventory(), a);
            menu.broadcastChanges();
            for (var slot : menu.slots) {
                slot.getItem();
            }
            var partnerMode = menu.getSlots(TeleporterPadMenu.PARTNER_MODE).getFirst().getItem();
            helper.assertTrue(AEItems.CELL_COMPONENT_4K.is(partnerMode), "partner mode slot shows " + partnerMode);
            helper.succeed();
        });
    }

    /** On a two-way link an arrival stays put until it steps off the pad; no ping-pong. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void twoWayDoesNotBounceArrivals(GameTestHelper helper) {
        buildNetwork(helper);
        placePad(helper, 2, 14L, AEItems.CELL_COMPONENT_1K);
        placePad(helper, 8, 14L, AEItems.CELL_COMPONENT_1K);
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        // Checked every 10 ticks: a bounce takes about 40, so a single check can land on B by luck.
        for (int t = 60; t <= 200; t += 10) {
            helper.runAfterDelay(t, () -> {
                helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
                helper.assertEntityNotPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            });
        }
        helper.runAfterDelay(201, helper::succeed);
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void oneWaySendsMobToReceiver(GameTestHelper helper) {
        buildNetwork(helper);
        var sender = placePad(helper, 2, 11L, AEItems.CELL_COMPONENT_1K);
        var receiver = placePad(helper, 8, 11L, null);

        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        helper.succeedWhen(() -> {
            helper.assertTrue(sender.getStatus() == PadStatus.LINKED, "sender status " + sender.getStatus());
            helper.assertTrue(receiver.getStatus() == PadStatus.LINKED, "receiver status " + receiver.getStatus());
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.assertTrue(pig.blockPosition().equals(helper.absolutePos(new BlockPos(8, 2, 2))),
                    "pig at " + helper.relativePos(pig.blockPosition()));
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void receiveOnlyPadDoesNotSend(GameTestHelper helper) {
        buildNetwork(helper);
        placePad(helper, 2, 12L, AEItems.CELL_COMPONENT_1K);
        placePad(helper, 8, 12L, null);

        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 2, 2));

        // A cow on the receive-only side must stay put.
        helper.runAfterDelay(120, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(8, 2, 2));
            helper.assertEntityNotPresent(EntityType.COW, new BlockPos(2, 2, 2));
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void twoWaySwapsBothSides(GameTestHelper helper) {
        buildNetwork(helper);
        placePad(helper, 2, 13L, AEItems.CELL_COMPONENT_1K);
        placePad(helper, 8, 13L, AEItems.CELL_COMPONENT_1K);

        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 2, 2));

        helper.succeedWhen(() -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2));
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void statusesForMissingAndExtraPartners(GameTestHelper helper) {
        buildNetwork(helper);
        var alone = placePad(helper, 2, 21L, AEItems.CELL_COMPONENT_1K);
        var empty = placePad(helper, 4, 0L, null);
        var x1 = placePad(helper, 6, 22L, null);
        var x2 = placePad(helper, 8, 22L, null);
        var x3 = placePad(helper, 10, 22L, null);

        helper.succeedWhen(() -> {
            helper.assertTrue(alone.getStatus() == PadStatus.PARTNER_MISSING, "alone: " + alone.getStatus());
            helper.assertTrue(empty.getStatus() == PadStatus.NO_SINGULARITY, "empty: " + empty.getStatus());
            for (var p : new TeleporterPadPart[] { x1, x2, x3 }) {
                helper.assertTrue(p.getStatus() == PadStatus.ERROR_FULL, "triple: " + p.getStatus());
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void padsOnSeparateNetworksDoNotLink(GameTestHelper helper) {
        // Two networks: cell at x=0 with cable x=1..4, and cell at x=11 with cable x=6..10.
        helper.setBlock(new BlockPos(0, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(new BlockPos(11, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= 10; x++) {
            if (x != 5) {
                cable(helper, x);
            }
        }
        var a = placePad(helper, 2, 31L, AEItems.CELL_COMPONENT_1K);
        var b = placePad(helper, 8, 31L, null);
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        helper.runAfterDelay(120, () -> {
            helper.assertTrue(a.getStatus() == PadStatus.PARTNER_MISSING, "a: " + a.getStatus());
            helper.assertTrue(b.getStatus() == PadStatus.PARTNER_MISSING, "b: " + b.getStatus());
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY)
    public static void memoryCardCopiesSettingsButNeverTheSingularity(GameTestHelper helper) {
        buildNetwork(helper);
        var source = placePad(helper, 2, 41L, AEItems.CELL_COMPONENT_4K);
        source.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(), false);
        source.cycleSendMode(); // IGNORE -> HIGH_SIGNAL
        source.cycleReceiveMode(); // IGNORE -> HIGH_SIGNAL
        source.cycleReceiveMode(); // -> LOW_SIGNAL
        var target = placePad(helper, 8, 42L, null);

        var card = source.exportSettings(SettingsFrom.MEMORY_CARD);
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        player.getAbilities().instabuild = true; // the mock player does not set this from its game mode
        target.importSettings(SettingsFrom.MEMORY_CARD, card, player);

        helper.assertTrue(target.getSendMode() == SendMode.HIGH_SIGNAL, "send " + target.getSendMode());
        helper.assertTrue(target.getReceiveMode() == ReceiveMode.LOW_SIGNAL, "receive " + target.getReceiveMode());
        helper.assertTrue(AEItems.CELL_COMPONENT_4K.is(target.getModeInventory().getStackInSlot(0)), "mode slot");
        helper.assertTrue(AEBlocks.ENERGY_CELL.is(target.getEnergyInventory().getStackInSlot(0)), "energy slot");
        helper.assertTrue(target.getFrequency() == 42L, "singularity changed to " + target.getFrequency());
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void memoryCardInSurvivalTakesItemsFromThePlayer(GameTestHelper helper) {
        buildNetwork(helper);
        var source = placePad(helper, 2, 51L, AEItems.CELL_COMPONENT_4K);
        source.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(), false);
        var target = placePad(helper, 8, 52L, AEItems.CELL_COMPONENT_1K);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getInventory().add(AEItems.CELL_COMPONENT_4K.stack());
        // No energy cell in the player's inventory: that slot must be left as it is.

        target.importSettings(SettingsFrom.MEMORY_CARD, source.exportSettings(SettingsFrom.MEMORY_CARD), player);

        helper.assertTrue(AEItems.CELL_COMPONENT_4K.is(target.getModeInventory().getStackInSlot(0)), "mode slot");
        helper.assertTrue(target.getEnergyInventory().getStackInSlot(0).isEmpty(), "energy slot should be empty");
        helper.assertTrue(player.getInventory().countItem(AEItems.CELL_COMPONENT_4K.asItem()) == 0, "4k not taken");
        helper.assertTrue(player.getInventory().countItem(AEItems.CELL_COMPONENT_1K.asItem()) == 1,
                "1k not returned");
        helper.succeed();
    }

    // ---- helpers -------------------------------------------------------------------------------

    private static void buildNetwork(GameTestHelper helper) {
        helper.setBlock(new BlockPos(0, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= 10; x++) {
            cable(helper, x);
        }
    }

    private static void cable(GameTestHelper helper, int x) {
        PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), null, null,
                AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
    }

    /** Places a pad on top of the cable at x, with a singularity of {@code freq} (0 = none). */
    private static TeleporterPadPart placePad(GameTestHelper helper, int x, long freq, ItemLike modeComponent) {
        var pad = PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), Direction.UP,
                null, ModRegistries.TELEPORTER_PAD.get());
        if (pad == null) {
            throw new IllegalStateException("could not place pad at x=" + x);
        }
        if (freq != 0) {
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
            pad.getSingularityInventory().insertItem(0, singularity, false);
        }
        if (modeComponent != null) {
            pad.getModeInventory().insertItem(0, new ItemStack(modeComponent), false);
        }
        return pad;
    }
}
