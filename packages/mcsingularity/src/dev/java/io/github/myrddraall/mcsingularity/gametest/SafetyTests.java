package io.github.myrddraall.mcsingularity.gametest;

import static io.github.myrddraall.mcsingularity.gametest.Rig.move;
import static io.github.myrddraall.mcsingularity.gametest.Rig.network;
import static io.github.myrddraall.mcsingularity.gametest.Rig.pad;
import static io.github.myrddraall.mcsingularity.gametest.Rig.scan;
import static io.github.myrddraall.mcsingularity.gametest.Rig.singularity;
import static io.github.myrddraall.mcsingularity.gametest.Rig.swap;

import appeng.api.parts.IPartHost;
import io.github.myrddraall.mcsingularity.ae.SingularityRegistry;
import io.github.myrddraall.mcsingularity.dev.RigRun;
import io.github.myrddraall.mcsingularity.dev.Testbed;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.util.SettingsFrom;
import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.PadActivity;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import io.github.myrddraall.mcsingularity.transfer.SpatialSwap;
import io.github.myrddraall.mcsingularity.transfer.TeleportSickness;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Holes found in the teleporter review (2026-12-11): what pads must never do to the world, its entities or their
 * owners' neighbours.
 * <p>
 * Layout as in the other pad tests: a creative energy cell at x=0, cable along x=1..10 at y=1 z=2, pads on top. A
 * 1k area is the block above its pad; a 4k one is the 3x3x3 cube above it (x-1..x+1, y=2..4, z=1..3).
 */
@GameTestHolder(MCSingularity.MODID)
@PrefixGameTestTemplate(false)
public final class SafetyTests {
    private static final String EMPTY = "empty";

    /** Absolute positions where a stand-in claim mod refuses block breaks. */
    private static final Set<BlockPos> CLAIMED = ConcurrentHashMap.newKeySet();
    private static boolean claimsListening;

    private SafetyTests() {
    }

    // ---- Entities no pad moves -----------------------------------------------------------------

    /** The ender dragon is blacklisted, and its body parts are never found on their own. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void dragonsAndTheirPartsStay(GameTestHelper helper) {
        var level = helper.getLevel();
        var dragon = helper.spawnWithNoFreeWill(EntityType.ENDER_DRAGON, new BlockPos(4, 4, 4));
        dragon.aiStep(); // places the parts around it
        var part = dragon.getParts()[0].getBoundingBox().getCenter();
        var body = dragon.getBoundingBox().getCenter();
        var nearPart = scan(level, around(part.x, part.y, part.z), PadSpace.WORLD);
        var nearBody = scan(level, around(body.x, body.y, body.z), PadSpace.WORLD);
        dragon.discard();
        helper.assertTrue(nearPart.isEmpty(), "found at a part: " + nearPart);
        helper.assertTrue(nearBody.isEmpty(), "found at the body: " + nearBody);
        helper.succeed();
    }

    /** Item frames stay on their wall; the armor stand beside them goes. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void itemFramesStayOnTheirWall(GameTestHelper helper) {
        network(helper);
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.STONE);
        var frame = new ItemFrame(helper.getLevel(), helper.absolutePos(new BlockPos(2, 2, 2)), Direction.SOUTH);
        helper.getLevel().addFreshEntity(frame);
        helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 2, 2));
        pad(helper, 2, 2001L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 2001L, null, false);
        helper.succeedWhen(() -> {
            helper.assertEntityPresent(EntityType.ARMOR_STAND, new BlockPos(8, 2, 2));
            helper.assertTrue(frame.isAlive() && frame.blockPosition().equals(helper.absolutePos(new BlockPos(2, 2, 2))),
                    "frame moved to " + frame.blockPosition());
        });
    }

    /** With playersMustSneak, a player is sent only while sneaking. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void playersMustSneakWhenTheConfigSaysSo(GameTestHelper helper) {
        network(helper);
        pad(helper, 2, 2002L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad(helper, 8, 2002L, null, false);
        var player = helper.makeMockServerPlayerInLevel();
        var start = helper.absolutePos(new BlockPos(2, 2, 2));
        player.teleportTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        Config.PLAYERS_MUST_SNEAK.set(true);
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(player.blockPosition().equals(start), "sent without sneaking: " + player.blockPosition());
                    player.setShiftKeyDown(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        player.blockPosition().equals(helper.absolutePos(new BlockPos(8, 2, 2))),
                        "sneaking player at " + player.blockPosition()))
                .thenExecute(() -> {
                    Config.PLAYERS_MUST_SNEAK.set(false);
                    helper.getLevel().getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    // ---- Arrivals ------------------------------------------------------------------------------

    /** Mapped onto a slab, a pig lands on top of it, not in it. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void arrivalsStepOutOfBlocks(GameTestHelper helper) {
        network(helper);
        // Receive-only B lands arrivals in a 3x3x3 like A's: the pig at A's x=2 y=2 z=2 maps to B's 8, 2, 2.
        helper.setBlock(new BlockPos(8, 2, 2), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        pad(helper, 2, 2003L, ModRegistries.ENTITY_COMPONENT_4K, true);
        pad(helper, 8, 2003L, null, true);
        helper.succeedWhen(() -> {
            var landing = helper.absolutePos(new BlockPos(8, 2, 2));
            helper.assertTrue(pig.getBlockX() == landing.getX() && pig.getBlockZ() == landing.getZ(), "pig at "
                    + pig.blockPosition() + ", want above " + landing);
            helper.assertTrue(pig.getY() == landing.getY() + 0.5, "pig y " + pig.getY() + ", want " + (landing.getY() + 0.5));
            helper.assertTrue(helper.getLevel().noCollision(pig), "pig inside a block");
        });
    }

    /** With no free spot to land on, the pig stays home and the sender pays only the scan. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void blockedArrivalsStayHome(GameTestHelper helper) {
        network(helper);
        for (int y = 2; y <= 4; y++) {
            helper.setBlock(new BlockPos(8, y, 2), Blocks.STONE);
        }
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        var a = pad(helper, 2, 2004L, ModRegistries.ENTITY_COMPONENT_4K, true);
        pad(helper, 8, 2004L, null, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.getCooldown() > 0, "no scan yet"))
                .thenExecute(() -> {
                    helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2));
                    helper.assertTrue(a.getCooldownMax() == Config.SCAN_COOLDOWN.get(), "cooldown " + a.getCooldownMax());
                })
                .thenSucceed();
    }

    /** No landing below or above the build height, or above the Nether's roof. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void noLandingOutsideTheWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var nether = level.getServer().getLevel(Level.NETHER);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        var home = pig.blockPosition();
        var src = new Box(home.getX(), home.getY(), home.getZ(), home.getX() + 1, home.getY() + 1, home.getZ() + 1);
        int top = level.getMaxBuildHeight();
        var aboveTop = new Box(home.getX(), top, home.getZ(), home.getX() + 1, top + 1, home.getZ() + 1);
        int bottom = level.getMinBuildHeight();
        var belowBottom = new Box(home.getX(), bottom - 2, home.getZ(), home.getX() + 1, bottom - 1, home.getZ() + 1);
        var netherRoof = new Box(0, 200, 0, 1, 201, 1);
        for (var dst : List.of(aboveTop, belowBottom)) {
            var arrived = move(List.of(pig), src, PadSpace.WORLD, level, dst, PadSpace.WORLD);
            helper.assertTrue(arrived.isEmpty() && pig.blockPosition().equals(home), "moved to " + pig.blockPosition());
        }
        var arrived = move(List.of(pig), src, PadSpace.WORLD, nether, netherRoof, PadSpace.WORLD);
        helper.assertTrue(arrived.isEmpty() && pig.isAlive(), "sent to the Nether roof");
        helper.succeed();
    }

    /** A villager asleep in a bed wakes before it goes: the bed is free, and it does not snap back to it. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void sleepersWakeBeforeTheyGo(GameTestHelper helper) {
        network(helper);
        var head = new BlockPos(2, 2, 2);
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT));
        helper.setBlock(head, Blocks.RED_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.HEAD));
        var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, head);
        villager.startSleeping(helper.absolutePos(head));
        helper.assertTrue(villager.isSleeping(), "villager not asleep");
        pad(helper, 2, 2005L, ModRegistries.ENTITY_COMPONENT_1K, true);
        pad(helper, 8, 2005L, null, true);
        helper.succeedWhen(() -> {
            helper.assertTrue(villager.blockPosition().equals(helper.absolutePos(new BlockPos(8, 2, 2))), "villager at "
                    + villager.blockPosition());
            helper.assertFalse(villager.isSleeping(), "still asleep");
            helper.assertFalse(helper.getBlockState(head).getValue(BedBlock.OCCUPIED), "bed still occupied");
        });
    }

    /** Two-way pads whose areas overlap move an entity in both once, not there and straight back. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void overlappingTwoWayAreasMoveOnce(GameTestHelper helper) {
        network(helper);
        // A's 4k area is x=1..3, B's x=3..5: the pig at x=3 is in both.
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 2));
        pad(helper, 2, 2006L, ModRegistries.ENTITY_COMPONENT_4K, true);
        pad(helper, 4, 2006L, ModRegistries.ENTITY_COMPONENT_4K, true);
        helper.succeedWhen(() -> {
            var sickness = pig.getEffect(ModRegistries.TELEPORT_SICKNESS);
            if (sickness == null) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("pig not moved");
            }
            helper.assertTrue(sickness.getAmplifier() == 0, "moved more than once: level " + (sickness.getAmplifier() + 1));
            // Which pad goes first depends on the order the grid lists them (AE2 grid merges can change it):
            // x=3 is x=5 in B's 3..5 area going A to B, or x=1 in A's 1..3 going B to A.
            var toB = helper.absolutePos(new BlockPos(5, 2, 2)); // it settles onto the cable below
            var toA = helper.absolutePos(new BlockPos(1, 2, 2));
            helper.assertTrue((pig.getBlockX() == toB.getX() || pig.getBlockX() == toA.getX())
                    && pig.getBlockZ() == toB.getZ(), "pig at " + pig.blockPosition() + ", want above " + toB
                    + " or " + toA);
        });
    }

    // ---- Claims and protection -----------------------------------------------------------------

    /** A cell its owner may not break stays, and so does its partner cell; the rest of the cube swaps. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void protectedBlocksDoNotSwap(GameTestHelper helper) {
        network(helper);
        listenForClaims();
        var claimed = new BlockPos(1, 2, 1);
        helper.setBlock(claimed, Blocks.GLASS);
        helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
        CLAIMED.add(helper.absolutePos(claimed));
        var a = pad(helper, 2, 2007L, AEItems.SPATIAL_16_CELL_COMPONENT, true);
        pad(helper, 8, 2007L, AEItems.SPATIAL_16_CELL_COMPONENT, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.STONE, new BlockPos(9, 4, 3)))
                .thenExecute(() -> {
                    CLAIMED.remove(helper.absolutePos(claimed));
                    helper.assertBlockPresent(Blocks.GLASS, claimed);
                    helper.assertBlockNotPresent(Blocks.GLASS, new BlockPos(7, 2, 1));
                    helper.assertTrue(a.getCooldown() > 0, "no swap");
                })
                .thenSucceed();
    }

    /** A pig standing where the sender's owner may not build stays; so does one whose landing spot is claimed. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void protectedEntitiesStay(GameTestHelper helper) {
        network(helper);
        listenForClaims();
        var from = helper.absolutePos(new BlockPos(2, 2, 2));
        var to = helper.absolutePos(new BlockPos(8, 2, 2));
        CLAIMED.add(from);
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        var a = pad(helper, 2, 2008L, ModRegistries.ENTITY_COMPONENT_1K, true);
        pad(helper, 8, 2008L, null, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.getCooldown() > 0, "no scan yet"))
                .thenExecute(() -> {
                    helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2)); // its spot is claimed
                    CLAIMED.remove(from);
                    CLAIMED.add(to);
                })
                .thenIdle(Config.SCAN_COOLDOWN.get() + 5)
                .thenExecute(() -> {
                    helper.assertEntityPresent(EntityType.PIG, new BlockPos(2, 2, 2)); // the landing spot is
                    CLAIMED.remove(to);
                })
                .thenWaitUntil(() -> helper.assertEntityPresent(EntityType.PIG, new BlockPos(8, 2, 2)))
                .thenSucceed();
    }

    // ---- Spatial -------------------------------------------------------------------------------

    /** Cells past the build height or above the Nether roof never swap: the chest stays with its diamonds. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void swapLeavesCellsOutsideTheWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var chest = new BlockPos(2, 2, 2);
        helper.setBlock(chest, Blocks.CHEST);
        ((ChestBlockEntity) helper.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
        var abs = helper.absolutePos(chest);
        var top = new BlockPos(abs.getX(), level.getMaxBuildHeight(), abs.getZ());
        swap(level, abs, level, top, 1);
        helper.assertBlockPresent(Blocks.CHEST, chest);
        var held = ((ChestBlockEntity) helper.getBlockEntity(chest)).getItem(0);
        helper.assertTrue(held.is(Items.DIAMOND) && held.getCount() == 5, "chest holds " + held);
        var nether = level.getServer().getLevel(Level.NETHER);
        helper.assertFalse(SpatialSwap.placeable(nether, new BlockPos(0, 200, 0)), "Nether roof is inside the world");
        helper.assertTrue(SpatialSwap.placeable(nether, new BlockPos(0, 100, 0)), "Nether y=100 is outside the world");
        helper.succeed();
    }

    /** A wall torch moved without its wall drops as an item instead of vanishing. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void unsupportedBlocksDropWhenSwapped(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.STONE);
        var torch = new BlockPos(2, 2, 2);
        helper.setBlock(torch, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH));
        var other = new BlockPos(8, 2, 2);
        swap(level, helper.absolutePos(torch), level, helper.absolutePos(other), 1);
        helper.assertBlockNotPresent(Blocks.WALL_TORCH, other);
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(other)).inflate(2),
                e -> e.getItem().is(Items.TORCH));
        helper.assertTrue(drops.size() == 1, "torch drops: " + drops.size());
        helper.succeed();
    }

    /** An entity still immune from its last teleport goes with its blocks, instead of being left inside new ones. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void immuneEntitiesSwapWithTheirBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        var a = new BlockPos(2, 2, 2);
        var b = new BlockPos(8, 2, 2);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, a);
        TeleportSickness.apply(List.of(pig));
        helper.assertTrue(TeleportSickness.isTeleportBlocked(pig), "pig not immune");
        helper.setBlock(b, Blocks.STONE);
        swap(level, helper.absolutePos(a), level, helper.absolutePos(b), 1);
        helper.assertTrue(pig.blockPosition().equals(helper.absolutePos(b)), "pig at " + pig.blockPosition());
        helper.assertTrue(helper.getLevel().noCollision(pig), "pig inside a block");
        helper.succeed();
    }

    /**
     * Cubes in different grids (a ship's and the world's) interfere when their cells reach the same blocks, though
     * their own coordinates are far apart.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void shipCubesThatShareBlocksInterfere(GameTestHelper helper) {
        var level = helper.getLevel();
        var worldMin = helper.absolutePos(new BlockPos(6, 2, 1));
        var worldPad = worldMin.offset(1, -1, 1);
        // A "ship" cube far away whose cells reach the world one block west of the world cube: they share two layers.
        var plotMin = new BlockPos(20_000_000, 100, 20_000_000);
        var plotPad = plotMin.below();
        SpatialSwap.Cells reach = cell -> worldMin.offset(-1, 0, 0).offset(cell.subtract(plotMin));
        int causes = SpatialSwap.interference(level, plotMin, reach, plotPad, worldMin, SpatialSwap.OWN_GRID, worldPad, 3);
        helper.assertTrue((causes & PadStatus.INTERFERE_OVERLAP) != 0, "overlap not found: " + causes);
        int apart = SpatialSwap.interference(level, plotMin, SpatialSwap.OWN_GRID, plotPad, worldMin, SpatialSwap.OWN_GRID,
                worldPad, 3);
        helper.assertTrue(apart == 0, "apart, yet " + apart);
        // The world pad itself among the ship cube's blocks.
        SpatialSwap.Cells ontoPad = cell -> cell.equals(plotMin) ? worldPad : cell;
        int onPad = SpatialSwap.interference(level, plotMin, ontoPad, plotPad, worldMin, SpatialSwap.OWN_GRID, worldPad, 3);
        helper.assertTrue((onPad & PadStatus.INTERFERE_PARTNER_IN_SELF_AREA) != 0, "pad not found: " + onPad);
        helper.succeed();
    }

    // ---- Pad state -----------------------------------------------------------------------------

    /** A Memory Card applied in survival keeps the pad's cells: AE2 takes the Capacity Card out and puts it back. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void memoryCardKeepsCells(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 0L, null, false);
        pad.getUpgrades().insertItem(0, AEItems.CAPACITY_CARD.stack(1), false);
        pad.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(2), false);
        var card = pad.exportSettings(SettingsFrom.MEMORY_CARD);
        pad.importSettings(SettingsFrom.MEMORY_CARD, card, helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        helper.assertTrue(pad.getEnergyInventory().getStackInSlot(0).getCount() == 2,
                "cells " + pad.getEnergyInventory().getStackInSlot(0).getCount());
        helper.assertTrue(pad.getUpgrades().getInstalledUpgrades(AEItems.CAPACITY_CARD) == 1, "capacity card gone");
        helper.assertItemEntityNotPresent(AEBlocks.ENERGY_CELL.asItem());
        helper.succeed();
    }

    /** Taking the Redstone Card out forgets latched pulses, so putting it back fires nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void removingTheRedstoneCardDropsLatchedPulses(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 0L, ModRegistries.ENTITY_COMPONENT_1K, false); // no singularity: never scans
        pad.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        while (pad.getSendMode() != SendMode.SCAN_ON_PULSE) {
            pad.cycleSendMode();
        }
        while (pad.getReceiveMode() != ReceiveMode.PULSE) {
            pad.cycleReceiveMode();
        }
        helper.setBlock(new BlockPos(2, 1, 3), Blocks.REDSTONE_BLOCK);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(pad.getSendActivity() == PadActivity.ACTIVE, "send " + pad.getSendActivity());
                    helper.assertTrue(pad.getReceiveActivity() == PadActivity.PULSE_READY, "receive " + pad.getReceiveActivity());
                })
                .thenExecute(() -> {
                    var upgrades = pad.getUpgrades();
                    for (int i = 0; i < upgrades.size(); i++) {
                        if (upgrades.getStackInSlot(i).is(AEItems.REDSTONE_CARD.asItem())) {
                            upgrades.extractItem(i, 1, false);
                        }
                    }
                    upgrades.addItems(AEItems.REDSTONE_CARD.stack());
                    helper.assertTrue(pad.getSendActivity() == PadActivity.WAITING_PULSE, "send " + pad.getSendActivity());
                    helper.assertTrue(pad.getReceiveActivity() == PadActivity.WAITING_PULSE,
                            "receive " + pad.getReceiveActivity());
                })
                .thenSucceed();
    }

    /** Acceleration Cards added or taken out during a cooldown rescale what is left of it. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void accelerationCardsRescaleARunningCooldown(GameTestHelper helper) {
        network(helper);
        var pad = pad(helper, 2, 0L, ModRegistries.ENTITY_COMPONENT_1K, false);
        pad.startCooldown(40);
        helper.assertTrue(pad.getCooldown() == 40, "cooldown " + pad.getCooldown());
        pad.getUpgrades().addItems(AEItems.SPEED_CARD.stack(2)); // -40%
        helper.assertTrue(pad.getCooldownMax() == 24 && pad.getCooldown() == 24,
                "with cards " + pad.getCooldown() + "/" + pad.getCooldownMax());
        var upgrades = pad.getUpgrades();
        for (int i = 0; i < upgrades.size(); i++) {
            upgrades.extractItem(i, 64, false);
        }
        helper.assertTrue(pad.getCooldownMax() == 40 && pad.getCooldown() == 40,
                "without cards " + pad.getCooldown() + "/" + pad.getCooldownMax());
        helper.succeed();
    }

    /**
     * A copy of a pad (/clone, a schematic) made far away becomes an end of its own, so it still counts once its chunk
     * unloads: the pair stays "Too many".
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void aCopiedPadInAnUnloadedChunkIsTooMany(GameTestHelper helper) {
        network(helper);
        var level = helper.getLevel();
        var a = pad(helper, 2, 2009L, ModRegistries.ENTITY_COMPONENT_1K, true);
        pad(helper, 8, 2009L, null, true);
        var from = helper.absolutePos(new BlockPos(2, 1, 2));
        var far = from.offset(4096, 1, 0);
        var chunk = new ChunkPos(far);
        TeleporterPadPart[] copy = new TeleporterPadPart[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.getStatus() == PadStatus.LINKED, "pad A " + a.getStatus()))
                .thenExecute(() -> {
                    level.setChunkForced(chunk.x, chunk.z, true);
                    level.setBlockAndUpdate(far.below(), Blocks.STONE.defaultBlockState());
                    // As /clone does: the same block and block entity data, pad A's end id included.
                    var tag = level.getBlockEntity(from).saveWithFullMetadata(level.registryAccess());
                    tag.putInt("x", far.getX());
                    tag.putInt("y", far.getY());
                    tag.putInt("z", far.getZ());
                    level.setBlockAndUpdate(far, level.getBlockState(from));
                    level.getBlockEntity(far).loadWithComponents(tag, level.registryAccess());
                    copy[0] = level.getBlockEntity(far) instanceof IPartHost host
                            && host.getPart(Direction.UP) instanceof TeleporterPadPart p ? p : null;
                    helper.assertTrue(copy[0] != null, "no copy");
                })
                .thenWaitUntil(() -> helper.assertTrue(a.getStatus() == PadStatus.ERROR_FULL, "pad A " + a.getStatus()))
                .thenExecute(() -> {
                    helper.assertTrue(copy[0].getEndId() != null && !copy[0].getEndId().equals(a.getEndId()),
                            "the copy kept pad A's end id");
                    helper.assertTrue(SingularityRegistry.endCount(level.getServer(), 2009L) == 3,
                            "ends " + SingularityRegistry.endCount(level.getServer(), 2009L));
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null,
                        "far chunk still loaded"))
                .thenIdle(5)
                .thenExecute(() -> helper.assertTrue(a.getStatus() == PadStatus.ERROR_FULL, "pad A " + a.getStatus()))
                .thenSucceed();
    }

    /** Leaving the world ends the testbed's rig runs, so none of them goes on in the next world. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void rigRunsEndWhenTheServerStops(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean[] acted = new boolean[1];
        var run = new RigRun("stop test").waitTicks(2).act("late", () -> acted[0] = true).start(server);
        Testbed.onServerStopping(new ServerStoppingEvent(server));
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> helper.assertTrue(run.isDone() && !acted[0], "the run went on"))
                .thenSucceed();
    }

    // ---- helpers -------------------------------------------------------------------------------

    private static Box around(double x, double y, double z) {
        return new Box(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5);
    }

    /** A stand-in claim mod: refuses block breaks at {@link #CLAIMED} positions. */
    private static synchronized void listenForClaims() {
        if (!claimsListening) {
            claimsListening = true;
            NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent event) -> {
                if (CLAIMED.contains(event.getPos())) {
                    event.setCanceled(true);
                }
            });
        }
    }
}
