package io.github.myrddraall.aesingularity.gametest;

import static io.github.myrddraall.aesingularity.gametest.Rig.network;
import static io.github.myrddraall.aesingularity.gametest.Rig.pad;

import io.github.myrddraall.aesingularity.ae.PadSettings;
import java.util.Optional;
import net.minecraft.core.component.DataComponentMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.util.SettingsFrom;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.aesingularity.ae.TeleporterPadPart;
import io.github.myrddraall.aesingularity.Config;
import io.github.myrddraall.aesingularity.core.LinkRules;
import io.github.myrddraall.aesingularity.core.PadActivity;
import io.github.myrddraall.aesingularity.core.PadMode;
import io.github.myrddraall.aesingularity.core.PadStatus;
import io.github.myrddraall.aesingularity.core.ReceiveMode;
import io.github.myrddraall.aesingularity.core.SendMode;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import io.github.myrddraall.aesingularity.transfer.TeleportSickness;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In-world tests. Run with {@code ./gradlew runGameTestServer}.
 * <p>
 * Layout (relative): a creative energy cell at x=0, cable along x=1..10 at y=1, pads mounted on top
 * of the cable. Each pad's range-1 area is the block above it.
 */
@GameTestHolder(AESingularity.MODID)
@PrefixGameTestTemplate(false)
public final class TeleporterPadTests {
    private static final String EMPTY = "empty";

    private TeleporterPadTests() {}

    /** Every slot of the menu, partner slots included, can be read once the menu is built. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void menuSlotsAreReadable(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 15L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 15L, ModRegistries.ENTITY_COMPONENT_4K, false);
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        helper.runAfterDelay(5, () -> {
            var menu = new TeleporterPadMenu(0, player.getInventory(), a);
            menu.broadcastChanges();
            for (var slot : menu.slots) {
                slot.getItem();
            }
            var partnerMode = menu.getSlots(TeleporterPadMenu.PARTNER_MODE).getFirst().getItem();
            helper.assertTrue(partnerMode.is(ModRegistries.ENTITY_COMPONENT_4K.get()), "partner mode slot shows " + partnerMode);
            helper.succeed();
        });
    }

    /**
     * Pads of different sizes: arrivals land in the receiver's own area, their positions scaled to fit. A pig in a
     * corner of a 4k pad's 3x3x3 lands in the 1k pad's 1x1x1, not a block off to the side.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void arrivalsLandInTheReceiversArea(GameTestHelper helper) {
        network(helper);
        var big = pad(helper, 2, 19L, ModRegistries.ENTITY_COMPONENT_4K, false);
        pad(helper, 8, 19L, ModRegistries.ENTITY_COMPONENT_1K, false);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE); // so the pig stays in the corner
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
        helper.succeedWhen(() -> {
            var at = helper.relativeVec(pig.position());
            helper.assertTrue(BlockPos.containing(at).equals(new BlockPos(8, 2, 2)), "pig at " + at);
            helper.assertTrue(big.getActiveRange() == 3, "a spatial-only rule shrank an entity pad");
        });
    }

    /** A pad with an AE2 storage component sends only items: the diamond goes, the pig stays. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void storageComponentSendsOnlyItems(GameTestHelper helper) {
        network(helper);
        var sender = pad(helper, 2, 20L, AEItems.CELL_COMPONENT_1K, false);
        pad(helper, 8, 20L, null, false);
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.spawnItem(net.minecraft.world.item.Items.DIAMOND, 2.5f, 2.2f, 2.5f);
        helper.succeedWhen(() -> {
            helper.assertItemEntityPresent(net.minecraft.world.item.Items.DIAMOND, new BlockPos(8, 2, 2), 1);
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.assertTrue(sender.getPadMode() == PadMode.ITEMS, "mode " + sender.getPadMode());
        });
    }

    /** Teleported mobs get sickness and stay where they landed while it lasts (default 100 ticks). */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void sicknessBlocksReteleport(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 14L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 14L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        // The send happens within a few ticks; from then until ~tick 100 the pig is sick and stays on B,
        // although both pads are off cooldown from about tick 45.
        for (int t = 50; t <= 90; t += 10) {
            helper.runAfterDelay(t, () -> {
                helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
                helper.assertTrue(TeleportSickness.isTeleportBlocked(pig), "pig is not teleport-immune");
                var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
                helper.assertTrue(sickness != null && sickness.getAmplifier() == 0, "first sickness: " + sickness);
                helper.assertFalse(pig.hasEffect(MobEffects.CONFUSION), "vanilla nausea applied");
                // 200-tick sickness, immune while more than 100 ticks are left.
                helper.assertTrue(sickness.getDuration() > 100, "sickness too short: " + sickness.getDuration());
            });
        }
        helper.runAfterDelay(91, helper::succeed);
    }

    /** Items get sickness too: a dropped item stays on B while sick, then goes back to A. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void itemsGetSicknessToo(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 17L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 17L, ModRegistries.ENTITY_COMPONENT_1K, false);
        // Centre of the block: at the corner an item misses the thin cable and pad and falls past them.
        var item = helper.spawnItem(Items.DIAMOND, 2.5f, 2.2f, 2.5f);
        item.setNeverPickUp();
        item.setUnlimitedLifetime();

        var stayedOnB = new AtomicBoolean();
        for (int t = 50; t <= 90; t += 10) {
            int tick = t;
            helper.runAfterDelay(t, () -> {
                helper.assertItemEntityPresent(Items.DIAMOND, new BlockPos(8, 2, 2), 1.0);
                helper.assertTrue(TeleportSickness.isTeleportBlocked(item), "item is not teleport-immune");
                if (tick == 90) {
                    stayedOnB.set(true);
                }
            });
        }
        helper.succeedWhen(() -> {
            helper.assertTrue(stayedOnB.get(), "still checking the stay on B");
            helper.assertItemEntityPresent(Items.DIAMOND, new BlockPos(2, 2, 2), 1.0);
        });
    }

    /** Sickness stops endermen and chorus fruit teleports; healthy mobs and commands are not stopped. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void sicknessBlocksOtherTeleports(GameTestHelper helper) {
        var enderman = helper.spawnWithNoFreeWill(EntityType.ENDERMAN, new BlockPos(3, 2, 2));
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(6, 2, 2));
        double x = enderman.getX(), y = enderman.getY(), z = enderman.getZ();

        helper.assertFalse(EventHooks.onEnderTeleport(enderman, x + 4, y, z).isCanceled(), "healthy enderman blocked");
        helper.assertFalse(EventHooks.onChorusFruitTeleport(pig, x + 4, y, z).isCanceled(), "healthy chorus blocked");

        TeleportSickness.apply(List.of(enderman, pig));
        helper.assertTrue(EventHooks.onEnderTeleport(enderman, x + 4, y, z).isCanceled(), "sick enderman teleported");
        helper.assertTrue(EventHooks.onChorusFruitTeleport(pig, x + 4, y, z).isCanceled(), "sick chorus teleported");
        helper.assertFalse(EventHooks.onEntityTeleportCommand(pig, x + 4, y, z).isCanceled(), "/tp was blocked");
        helper.succeed();
    }

    /** The sickness itself slows from level III (-15%, like Slowness I) and not below it. */
    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void slownessFromLevelThree(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 18L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 18L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        var speed = pig.getAttribute(Attributes.MOVEMENT_SPEED);
        var id = AESingularity.id("teleportation_sickness_slowness");

        helper.onEachTick(() -> {
            helper.assertFalse(pig.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "separate Slowness effect applied");
            var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
            var mod = speed.getModifier(id);
            if (sickness != null && sickness.getAmplifier() < 2) {
                helper.assertTrue(mod == null || mod.amount() == 0,
                        "slowed at sickness level " + (sickness.getAmplifier() + 1) + ": " + mod);
            }
        });
        helper.succeedWhen(() -> {
            var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
            helper.assertTrue(sickness != null && sickness.getAmplifier() == 2, "sickness not level III yet: " + sickness);
            var mod = speed.getModifier(id);
            helper.assertTrue(mod != null && Math.abs(mod.amount() + 0.15) < 1e-9, "level III slowness: " + mod);
        });
    }

    /** Running out drops one level at a time; the lower levels last 100 ticks and give no immunity. */
    @GameTest(template = EMPTY, timeoutTicks = 500)
    public static void sicknessWearsOffALevelAtATime(GameTestHelper helper) {
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        for (int i = 0; i < 3; i++) {
            TeleportSickness.apply(List.of(pig)); // three teleports in a row: level III
        }
        int[][] expect = { // tick after start, expected amplifier (-1 = gone), immune
                { 10, 2, 1 }, { 110, 2, 0 }, { 210, 1, 0 }, { 310, 0, 0 }, { 410, -1, 0 } };
        for (int[] e : expect) {
            helper.runAfterDelay(e[0], () -> {
                var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
                int amp = sickness == null ? -1 : sickness.getAmplifier();
                helper.assertTrue(amp == e[1], "at +" + e[0] + " expected amplifier " + e[1] + " but was " + amp);
                helper.assertTrue(TeleportSickness.isTeleportBlocked(pig) == (e[2] == 1),
                        "at +" + e[0] + " immunity should be " + (e[2] == 1));
            });
        }
        helper.runAfterDelay(411, helper::succeed);
    }

    /** On a two-way link an entity goes back once the sickness and the cooldowns are over. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void twoWayBouncesBackAfterCooldown(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 16L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 16L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        var reachedB = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!reachedB.get() && helper.getEntities(EntityType.PIG, new BlockPos(8, 2, 2), 0.5).size() == 1) {
                reachedB.set(true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(reachedB.get(), "pig has not reached B yet");
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            // The second teleport (after the immunity) found the sickness still active: level II.
            var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
            helper.assertTrue(sickness != null && sickness.getAmplifier() == 1, "sickness after 2 teleports: " + sickness);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void oneWaySendsMobToReceiver(GameTestHelper helper) {
        network(helper);
        var sender = pad(helper, 2, 11L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var receiver = pad(helper, 8, 11L, null, false);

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
        network(helper);
        pad(helper, 2, 12L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 12L, null, false);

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
        network(helper);
        pad(helper, 2, 13L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 13L, ModRegistries.ENTITY_COMPONENT_1K, false);

        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 2, 2));

        helper.succeedWhen(() -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2));
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void statusesForMissingAndExtraPartners(GameTestHelper helper) {
        network(helper);
        var alone = pad(helper, 2, 21L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var empty = pad(helper, 4, 0L, null, false);
        var x1 = pad(helper, 6, 22L, null, false);
        var x2 = pad(helper, 8, 22L, null, false);
        var x3 = pad(helper, 10, 22L, null, false);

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
                Rig.cable(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)));
            }
        }
        var a = pad(helper, 2, 31L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var b = pad(helper, 8, 31L, null, false);
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        helper.runAfterDelay(120, () -> {
            helper.assertTrue(a.getStatus() == PadStatus.PARTNER_OFF_NETWORK, "a: " + a.getStatus());
            helper.assertTrue(b.getStatus() == PadStatus.PARTNER_OFF_NETWORK, "b: " + b.getStatus());
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.succeed();
        });
    }

    /** Redstone modes only apply with a Redstone Card: without one a "send on signal" pad still sends. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void redstoneModesNeedARedstoneCard(GameTestHelper helper) {
        network(helper);
        var withoutCard = pad(helper, 2, 61L, ModRegistries.ENTITY_COMPONENT_1K, false);
        withoutCard.cycleSendMode(); // IGNORE -> HIGH_SIGNAL, but no card: ignored
        pad(helper, 4, 61L, null, false);
        var withCard = pad(helper, 6, 62L, ModRegistries.ENTITY_COMPONENT_1K, false);
        withCard.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        withCard.cycleSendMode(); // HIGH_SIGNAL with a card, and no signal: must not send
        pad(helper, 8, 62L, null, false);

        helper.assertTrue(withCard.hasRedstoneCard(), "redstone card was not accepted");
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(6, 2, 2));
        helper.runAfterDelay(100, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(4, 2, 2));
            helper.assertEntityPresent(EntityType.COW, new BlockPos(6, 2, 2));
            helper.assertEntityNotPresent(EntityType.COW, new BlockPos(8, 2, 2));
            helper.succeed();
        });
    }

    /**
     * Pulse mode: the signal turning on arms the pad; it fires once, then not again until the signal
     * goes off and on. A pulse during the cooldown is dropped: it never fires.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void pulseFiresOncePerSignalAndDropsDuringCooldown(GameTestHelper helper) {
        network(helper);
        var sender = pad(helper, 2, 63L, ModRegistries.ENTITY_COMPONENT_1K, false);
        sender.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 3; i++) {
            sender.cycleSendMode(); // IGNORE -> HIGH -> LOW -> PULSE
        }
        helper.assertTrue(sender.getSendMode() == SendMode.PULSE, "mode " + sender.getSendMode());
        pad(helper, 8, 63L, null, false);
        var signal = new BlockPos(2, 1, 3); // next to the sender's cable bus block
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));

        helper.runAfterDelay(20, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2)); // no pulse yet
            helper.setBlock(signal, Blocks.REDSTONE_BLOCK);
        });
        helper.runAfterDelay(25, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2)); // fired right away
            helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 2));
            helper.setBlock(signal, Blocks.AIR); // off and on again during the send cooldown
        });
        helper.runAfterDelay(30, () -> helper.setBlock(signal, Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(35, () -> helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2)));
        helper.runAfterDelay(80, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2)); // that pulse was dropped
            helper.setBlock(signal, Blocks.AIR); // off and on again after the cooldown
        });
        helper.runAfterDelay(85, () -> helper.setBlock(signal, Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(90, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(8, 2, 2)); // fired
            helper.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(2, 2, 2));
        });
        helper.runAfterDelay(170, () -> {
            helper.assertEntityPresent(EntityType.SHEEP, new BlockPos(2, 2, 2)); // signal still on: no second fire
            helper.succeed();
        });
    }

    /** Never scan stops a pad sending; never receive stops arrivals; the pads report it. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void neverModesTurnSidesOff(GameTestHelper helper) {
        network(helper);
        var neverSends = pad(helper, 2, 64L, ModRegistries.ENTITY_COMPONENT_1K, false);
        neverSends.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 5; i++) {
            neverSends.cycleSendMode(); // IGNORE -> HIGH -> LOW -> PULSE -> SCAN_ON_PULSE -> NEVER
        }
        pad(helper, 4, 64L, null, false);
        pad(helper, 6, 65L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var neverReceives = pad(helper, 8, 65L, null, false);
        neverReceives.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 4; i++) {
            neverReceives.cycleReceiveMode(); // IGNORE -> HIGH -> LOW -> PULSE -> NEVER
        }

        helper.assertTrue(neverSends.getSendMode() == SendMode.NEVER, "send " + neverSends.getSendMode());
        helper.assertTrue(neverReceives.getReceiveMode() == ReceiveMode.NEVER,
                "receive " + neverReceives.getReceiveMode());
        helper.assertTrue(neverSends.getSendActivity() == PadActivity.NEVER, "send " + neverSends.getSendActivity());
        helper.assertTrue(neverReceives.getSendActivity() == PadActivity.NONE,
                "receive-only send " + neverReceives.getSendActivity());
        helper.assertTrue(neverReceives.getReceiveActivity() == PadActivity.NEVER,
                "receive " + neverReceives.getReceiveActivity());
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(6, 2, 2));
        helper.runAfterDelay(100, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.assertEntityPresent(EntityType.COW, new BlockPos(6, 2, 2));
            helper.assertEntityNotPresent(EntityType.COW, new BlockPos(8, 2, 2));
            helper.succeed();
        });
    }

    /**
     * A pulses and never receives; B receives on signal (powered) and never sends. A plate on A,
     * stepped on from the edge, sends once the mob is over the pad.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void pulseToReceiveOnSignal(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 66L, ModRegistries.ENTITY_COMPONENT_1K, false);
        a.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 3; i++) {
            a.cycleSendMode(); // -> PULSE
        }
        for (int i = 0; i < 4; i++) {
            a.cycleReceiveMode(); // -> NEVER
        }
        var b = pad(helper, 8, 66L, ModRegistries.ENTITY_COMPONENT_1K, false);
        b.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 5; i++) {
            b.cycleSendMode(); // -> NEVER
        }
        b.cycleReceiveMode(); // -> HIGH_SIGNAL
        helper.setBlock(new BlockPos(8, 1, 3), Blocks.REDSTONE_BLOCK);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE_PRESSURE_PLATE); // on top of A

        helper.runAfterDelay(20, () -> {
            helper.assertTrue(b.getReceiveActivity() == PadActivity.ACTIVE, "b receive " + b.getReceiveActivity());
            helper.assertTrue(a.getSendActivity() == PadActivity.WAITING_PULSE, "a send " + a.getSendActivity());
            // Like a player walking on: the plate is pressed while the pig's centre is still off the pad.
            helper.spawnWithNoFreeWill(EntityType.PIG, 1.8f, 2.0f, 2.5f);
            // The scan the press triggers finds it: sent at once, not after a scan cooldown.
            helper.runAfterDelay(4, () -> {
                helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
                helper.succeed();
            });
        });
    }

    /** One pulse, one scan: an empty scan takes the scan cooldown and the pulse is used up. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void onePulseOneScan(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 68L, ModRegistries.ENTITY_COMPONENT_1K, false);
        a.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 3; i++) {
            a.cycleSendMode(); // -> PULSE
        }
        pad(helper, 8, 68L, null, false);
        helper.runAfterDelay(20, () -> helper.setBlock(new BlockPos(2, 1, 3), Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(23, () -> {
            helper.assertTrue(a.getCooldown() > 0, "the pulse did not scan");
            helper.assertTrue(a.getCooldownMax() == Config.SCAN_COOLDOWN.get(), "cooldown " + a.getCooldownMax());
            helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2)); // signal still on
        });
        helper.runAfterDelay(90, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2)); // no second scan
            helper.assertTrue(a.getCooldown() == 0, "scanned again: " + a.getCooldown());
            helper.succeed();
        });
    }

    /** Entities found but the teleport is refused (partner not receiving): only the scan cooldown. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void refusedTeleportTakesScanCooldown(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 69L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var b = pad(helper, 8, 69L, null, false);
        b.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        b.cycleReceiveMode(); // -> HIGH_SIGNAL, and no signal
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.runAfterDelay(30, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.assertTrue(a.getCooldownMax() == Config.SCAN_COOLDOWN.get(), "cooldown " + a.getCooldownMax());
            helper.assertTrue(b.getCooldown() == 0, "b cooldown " + b.getCooldown());
            helper.succeed();
        });
    }

    /** Scan on pulse: a pulse starts scanning, which goes on until something is sent. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void scanOnPulseScansUntilSent(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 70L, ModRegistries.ENTITY_COMPONENT_1K, false);
        a.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 4; i++) {
            a.cycleSendMode(); // -> SCAN_ON_PULSE
        }
        helper.assertTrue(a.getSendMode() == SendMode.SCAN_ON_PULSE, "mode " + a.getSendMode());
        pad(helper, 8, 70L, null, false);
        var signal = new BlockPos(2, 1, 3);
        helper.runAfterDelay(20, () -> helper.setBlock(signal, Blocks.REDSTONE_BLOCK));
        helper.runAfterDelay(25, () -> helper.setBlock(signal, Blocks.AIR)); // a short pulse, nobody there
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(a.getSendActivity() == PadActivity.ACTIVE, "a send " + a.getSendActivity());
            helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        });
        helper.runAfterDelay(60, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2)); // still scanning: sent
            helper.assertTrue(a.getSendActivity() == PadActivity.WAITING_PULSE, "a send " + a.getSendActivity());
            helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 2));
        });
        helper.runAfterDelay(140, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2)); // pulse used up by the send
            helper.succeed();
        });
    }

    /** Receive on pulse: each pulse lets one send arrive. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void receiveOnPulseTakesOneSend(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 71L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var b = pad(helper, 8, 71L, null, false);
        b.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 3; i++) {
            b.cycleReceiveMode(); // -> PULSE
        }
        helper.assertTrue(b.getReceiveMode() == ReceiveMode.PULSE, "mode " + b.getReceiveMode());
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.runAfterDelay(30, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2)); // no pulse yet
            helper.assertTrue(b.getReceiveActivity() == PadActivity.WAITING_PULSE, "b " + b.getReceiveActivity());
            helper.setBlock(new BlockPos(8, 1, 3), Blocks.REDSTONE_BLOCK);
        });
        helper.runAfterDelay(55, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 2));
        });
        helper.runAfterDelay(140, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(2, 2, 2)); // signal still on: one send only
            helper.succeed();
        });
    }

    /**
     * Receiving never has a cooldown: B sends too, so it is on its own scan cooldown most of the
     * time, yet one pulse lets A's next scan through.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void receivingIgnoresCooldown(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 72L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var b = pad(helper, 8, 72L, ModRegistries.ENTITY_COMPONENT_1K, false);
        b.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < 3; i++) {
            b.cycleReceiveMode(); // -> PULSE; B still sends continuously
        }
        b.startCooldown(7); // B's scan clock out of step with A's, as happens in play
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.runAfterDelay(37, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.setBlock(new BlockPos(8, 1, 3), Blocks.REDSTONE_BLOCK);
        });
        // A scans within one scan cooldown of the pulse, whatever B's own cooldown is doing.
        helper.runAfterDelay(37 + Config.SCAN_COOLDOWN.get() + 3, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.succeed();
        });
    }

    /** Cards of one type stack in a slot up to the per-slot limit; the card's maximum still applies. */
    @GameTest(template = EMPTY)
    public static void upgradeCardsStackInASlot(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 73L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var upgrades = pad.getUpgrades();
        var rest = upgrades.insertItem(0, AEItems.SPEED_CARD.stack(6), false);
        helper.assertTrue(upgrades.getStackInSlot(0).getCount() == 4, "slot 0: " + upgrades.getStackInSlot(0));
        helper.assertTrue(rest.getCount() == 2, "left over: " + rest.getCount());
        helper.assertTrue(pad.getAccelerationCards() == 4, "acceleration cards " + pad.getAccelerationCards());
        helper.assertTrue(upgrades.insertItem(1, AEItems.SPEED_CARD.stack(), false).getCount() == 1,
                "a fifth Acceleration Card went in");
        helper.assertTrue(upgrades.insertItem(0, AEItems.ENERGY_CARD.stack(), false).getCount() == 1,
                "an Energy Card joined the Acceleration Card stack");
        upgrades.insertItem(1, AEItems.ENERGY_CARD.stack(2), false);
        helper.assertTrue(pad.getEnergyCards() == 2, "energy cards " + pad.getEnergyCards());
        helper.succeed();
    }

    /** A vehicle goes with its rider still mounted, and both get the sickness. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void ridersStayMounted(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 79L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 79L, null, false);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        var chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, new BlockPos(2, 2, 2));
        chicken.startRiding(pig, true);
        helper.runAfterDelay(30, () -> {
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2));
            helper.assertTrue(chicken.getVehicle() == pig, "rider " + chicken.getVehicle());
            helper.assertTrue(pig.hasEffect(ModRegistries.TELEPORT_SICKNESS), "pig not sick");
            helper.assertTrue(chicken.hasEffect(ModRegistries.TELEPORT_SICKNESS), "rider not sick");
            helper.succeed();
        });
    }

    /** Up to 3 Wireless Boosters; each pushes the area one block further from the pad face. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void wirelessBoostersPushTheArea(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 78L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var rest = a.getUpgrades().insertItem(0, AEItems.WIRELESS_BOOSTER.stack(4), false);
        helper.assertTrue(rest.getCount() == 1 && a.getAreaDistance() == 3, "boosters " + a.getAreaDistance());
        pad(helper, 8, 78L, null, false);
        helper.setBlock(new BlockPos(2, 4, 2), Blocks.GLASS); // the area is now 4 above the pad: y 5
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2)); // the old area: ignored
        helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 5, 2));
        helper.runAfterDelay(30, () -> {
            helper.assertEntityPresent(EntityType.COW, new BlockPos(8, 2, 2)); // lands in B's own area
            helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
            helper.succeed();
        });
    }

    /** One cell without Capacity Cards, one more per card; removing a card drops the cells that no longer fit. */
    @GameTest(template = EMPTY)
    public static void capacityCardsAddCells(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 74L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var cells = pad.getEnergyInventory();
        helper.assertTrue(cells.insertItem(0, AEBlocks.ENERGY_CELL.stack(4), false).getCount() == 3,
                "cells without a Capacity Card: " + cells.getStackInSlot(0).getCount());
        pad.getUpgrades().insertItem(0, AEItems.CAPACITY_CARD.stack(2), false);
        cells.insertItem(0, AEBlocks.ENERGY_CELL.stack(4), false);
        helper.assertTrue(cells.getStackInSlot(0).getCount() == 3, "cells with 2 cards: " + cells.getStackInSlot(0));
        double expected = 200_000.0 * (1 + 3); // the buffer is one more cell of the inserted kind
        helper.assertTrue(Math.abs(pad.getMaxEnergy() - expected) < 1, "max energy " + pad.getMaxEnergy());

        pad.getUpgrades().extractItem(0, 1, false); // one Capacity Card out
        helper.assertTrue(cells.getStackInSlot(0).getCount() == 2, "cells after removing a card: "
                + cells.getStackInSlot(0).getCount());
        helper.assertItemEntityPresent(AEBlocks.ENERGY_CELL.asItem(), new BlockPos(2, 1, 2), 2.0);
        helper.succeed();
    }

    /**
     * The buffer counts as a cell: one cell charges at a time, and each Equal Distribution Card charges
     * one more at once, at the inserted cells' rate.
     */
    @GameTest(template = EMPTY)
    public static void equalDistributionChargesCellsInParallel(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 75L, ModRegistries.ENTITY_COMPONENT_1K, false);
        int base = Config.CHARGE_RATE.get();
        int cell = Config.ENERGY_CELL_CHARGE_RATE.get();
        helper.assertTrue(pad.getChargeRate() == base, "no cells: " + pad.getChargeRate());
        pad.getUpgrades().insertItem(0, AEItems.CAPACITY_CARD.stack(3), false);
        pad.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(4), false);
        helper.assertTrue(pad.getChargeRate() == cell, "buffer + 4 cells, no card: " + pad.getChargeRate());
        pad.getUpgrades().insertItem(1, AEItems.EQUAL_DISTRIBUTION_CARD.stack(3), false);
        helper.assertTrue(pad.getChargeRate() == 4 * cell, "buffer + 4 cells, 3 cards: " + pad.getChargeRate());
        helper.succeed();
    }

    /** The buffer takes the inserted cell's size and fills at the same pace as the cells. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void bufferMatchesAndChargesWithCells(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 77L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad.getUpgrades().insertItem(0, AEItems.CAPACITY_CARD.stack(1), false);
        var dense = AEBlocks.DENSE_ENERGY_CELL.stack(2);
        pad.getEnergyInventory().insertItem(0, dense, false);
        var stats = pad.getStats(null);
        helper.assertTrue(stats.internalMax() == 1_600_000, "buffer size " + stats.internalMax());
        helper.runAfterDelay(40, () -> {
            var s = pad.getStats(null);
            double buffer = s.internal() / s.internalMax();
            double cells = s.cellsCharge() / s.cellsMax();
            helper.assertTrue(buffer > 0 && Math.abs(buffer - cells) < 0.001,
                    "buffer " + buffer + " vs cells " + cells);
            helper.succeed();
        });
    }

    /** Acceleration Cards shorten the scan cooldown as well as the send cooldown. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void accelerationCardsShortenScanCooldown(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 76L, ModRegistries.ENTITY_COMPONENT_1K, false);
        a.getUpgrades().insertItem(0, AEItems.SPEED_CARD.stack(2), false);
        pad(helper, 8, 76L, null, false);
        int expected = LinkRules.cooldown(Config.SCAN_COOLDOWN.get(), 2, Config.COOLDOWN_REDUCTION_PER_CARD.get());
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(expected < Config.SCAN_COOLDOWN.get(), "test needs a reduction: " + expected);
            helper.assertTrue(a.getCooldownMax() == expected, "scan cooldown " + a.getCooldownMax() + ", want " + expected);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY)
    public static void memoryCardCopiesSettingsButNeverTheSingularity(GameTestHelper helper) {
        network(helper);
        var source = pad(helper, 2, 41L, ModRegistries.ENTITY_COMPONENT_4K, false);
        source.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(), false);
        source.cycleSendMode(); // IGNORE -> HIGH_SIGNAL
        source.cycleReceiveMode(); // IGNORE -> HIGH_SIGNAL
        source.cycleReceiveMode(); // -> LOW_SIGNAL
        var target = pad(helper, 8, 42L, null, false);

        var card = source.exportSettings(SettingsFrom.MEMORY_CARD);
        var player = helper.makeMockPlayer(GameType.CREATIVE);
        player.getAbilities().instabuild = true; // the mock player does not set this from its game mode
        target.importSettings(SettingsFrom.MEMORY_CARD, card, player);

        helper.assertTrue(target.getSendMode() == SendMode.HIGH_SIGNAL, "send " + target.getSendMode());
        helper.assertTrue(target.getReceiveMode() == ReceiveMode.LOW_SIGNAL, "receive " + target.getReceiveMode());
        helper.assertTrue(target.getModeInventory().getStackInSlot(0).is(ModRegistries.ENTITY_COMPONENT_4K.get()), "mode slot");
        helper.assertTrue(AEBlocks.ENERGY_CELL.is(target.getEnergyInventory().getStackInSlot(0)), "energy slot");
        helper.assertTrue(target.getFrequency() == 42L, "singularity changed to " + target.getFrequency());
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void memoryCardInSurvivalTakesItemsFromThePlayer(GameTestHelper helper) {
        network(helper);
        var source = pad(helper, 2, 51L, ModRegistries.ENTITY_COMPONENT_4K, false);
        source.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(), false);
        var target = pad(helper, 8, 52L, ModRegistries.ENTITY_COMPONENT_1K, false);
        target.getEnergyInventory().insertItem(0, AEBlocks.DENSE_ENERGY_CELL.stack(), false);

        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(ModRegistries.ENTITY_COMPONENT_4K.get()));
        // No energy cell in the player's inventory: that slot must be left as it is.

        target.importSettings(SettingsFrom.MEMORY_CARD, source.exportSettings(SettingsFrom.MEMORY_CARD), player);

        helper.assertTrue(target.getModeInventory().getStackInSlot(0).is(ModRegistries.ENTITY_COMPONENT_4K.get()), "mode slot");
        helper.assertTrue(AEBlocks.DENSE_ENERGY_CELL.is(target.getEnergyInventory().getStackInSlot(0)),
                "energy slot changed: " + target.getEnergyInventory().getStackInSlot(0));
        helper.assertTrue(player.getInventory().countItem(ModRegistries.ENTITY_COMPONENT_4K.asItem()) == 0, "4k not taken");
        helper.assertTrue(player.getInventory().countItem(ModRegistries.ENTITY_COMPONENT_1K.asItem()) == 1,
                "1k not returned");
        helper.succeed();
    }

    /** A card naming an item the slot refuses (edited, or from another mod version) takes nothing from the player. */
    @GameTest(template = EMPTY)
    public static void memoryCardNeverTakesAnItemTheSlotRefuses(GameTestHelper helper) {
        network(helper);
        var target = pad(helper, 2, 53L, ModRegistries.ENTITY_COMPONENT_1K, false);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(Items.DIAMOND));
        var settings = new PadSettings(SendMode.IGNORE, ReceiveMode.IGNORE, Optional.of(Items.DIAMOND),
                Optional.empty());
        var card = DataComponentMap.builder().set(ModRegistries.EXPORTED_PAD_SETTINGS.get(), settings).build();

        target.importSettings(SettingsFrom.MEMORY_CARD, card, player);

        helper.assertTrue(target.getModeInventory().getStackInSlot(0).is(ModRegistries.ENTITY_COMPONENT_1K.get()),
                "mode slot: " + target.getModeInventory().getStackInSlot(0));
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 1, "the diamond was taken");
        helper.assertTrue(player.getInventory().countItem(ModRegistries.ENTITY_COMPONENT_1K.asItem()) == 0,
                "the 1k was given back");
        helper.succeed();
    }

    /** The per-slot card limit follows the config without replacing the pad. Its own batch: it changes the config. */
    @GameTest(template = EMPTY, batch = "upgradeCardStackConfig")
    public static void cardSlotLimitFollowsTheConfig(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 0L, ModRegistries.ENTITY_COMPONENT_1K, false);
        int was = Config.UPGRADE_CARD_STACK.get();
        try {
            Config.UPGRADE_CARD_STACK.set(2);
            helper.assertTrue(pad.getUpgrades().getSlotLimit(0) == 2, "limit " + pad.getUpgrades().getSlotLimit(0));
        } finally {
            Config.UPGRADE_CARD_STACK.set(was);
        }
        helper.succeed();
    }
}
