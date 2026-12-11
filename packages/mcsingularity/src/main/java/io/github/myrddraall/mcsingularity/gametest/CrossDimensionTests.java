package io.github.myrddraall.mcsingularity.gametest;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.blockentity.qnb.QuantumBridgeBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Pads in two dimensions on one grid, joined by a Quantum Network Bridge.
 * <p>
 * Overworld (relative): energy cell at x=0, cable along x=1..10 at y=1 z=2, pad A on it at x=2, and a
 * bridge ring standing in the z=4 plane (link chamber at 6,3,4) fed by cables at 6,1,3 and 6,1,4.
 * Nether: the same idea at a force-loaded spot per test, with a receive-only pad B. The bridge
 * forms, gets one entangled singularity on each side, and the two halves become one grid.
 */
@GameTestHolder(MCSingularity.MODID)
@PrefixGameTestTemplate(false)
public final class CrossDimensionTests {
    private static final String EMPTY = "empty";

    private CrossDimensionTests() {}

    /** A pig carrying a chicken goes from the Overworld to the Nether, rider still mounted, both sick. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void teleportsAcrossDimensionsWithRiders(GameTestHelper helper) {
        var rig = new Rig(helper, 0, 91L);
        helper.startSequence()
                .thenWaitUntil(rig::assertFormed)
                .thenExecute(rig::bridge)
                .thenWaitUntil(rig::assertLinked)
                .thenExecute(() -> {
                    var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
                    var chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, new BlockPos(2, 2, 2));
                    chicken.startRiding(pig, true);
                })
                .thenWaitUntil(() -> {
                    var pigs = rig.nether.getEntitiesOfClass(Pig.class, new AABB(rig.padB.above()).inflate(1));
                    helper.assertTrue(!pigs.isEmpty(), "no pig in the Nether");
                    var pig = pigs.get(0);
                    helper.assertTrue(pig.getFirstPassenger() instanceof Chicken, "rider " + pig.getPassengers());
                    helper.assertTrue(pig.hasEffect(ModRegistries.TELEPORT_SICKNESS), "pig not sick");
                    helper.assertTrue(((Chicken) pig.getFirstPassenger()).hasEffect(ModRegistries.TELEPORT_SICKNESS),
                            "rider not sick");
                })
                .thenExecute(() -> {
                    helper.assertEntityNotPresent(EntityType.PIG, new BlockPos(2, 2, 2));
                    rig.clean();
                })
                .thenSucceed();
    }

    /** Taking the singularity out of the bridge splits the grid: the pads lose each other, each now off the network. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void breakingTheBridgeDropsTheLink(GameTestHelper helper) {
        var rig = new Rig(helper, 1, 92L);
        helper.startSequence()
                .thenWaitUntil(rig::assertFormed)
                .thenExecute(rig::bridge)
                .thenWaitUntil(rig::assertLinked)
                .thenExecute(() -> rig.core(helper.getLevel(), rig.linkA).clearContent())
                .thenWaitUntil(() -> helper.assertTrue(rig.a.getStatus() == PadStatus.PARTNER_OFF_NETWORK,
                        "pad A " + rig.a.getStatus()))
                .thenExecute(rig::clean)
                .thenSucceed();
    }

    /** One test's two halves: the Overworld side in the test area, the Nether side at its own spot. */
    private static final class Rig {
        final GameTestHelper helper;
        final ServerLevel nether;
        final BlockPos netherBase;
        final BlockPos linkA;
        final BlockPos linkB;
        final BlockPos padB;
        final TeleporterPadPart a;

        Rig(GameTestHelper helper, int slot, long freq) {
            this.helper = helper;
            var level = helper.getLevel();
            nether = level.getServer().getLevel(Level.NETHER);
            if (nether == null) {
                throw new IllegalStateException("no Nether in the test world");
            }

            helper.setBlock(new BlockPos(0, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
            for (int x = 1; x <= 10; x++) {
                cable(level, helper.absolutePos(new BlockPos(x, 1, 2)));
            }
            cable(level, helper.absolutePos(new BlockPos(6, 1, 3)));
            cable(level, helper.absolutePos(new BlockPos(6, 1, 4)));
            linkA = helper.absolutePos(new BlockPos(6, 3, 4));
            ring(level, linkA);
            a = pad(level, helper.absolutePos(new BlockPos(2, 1, 2)), freq, true);

            // Far from spawn, a separate chunk per test slot.
            netherBase = new BlockPos(1024 + slot * 32, 64, 1024);
            var chunk = new ChunkPos(netherBase);
            nether.setChunkForced(chunk.x, chunk.z, true);
            for (int dx = -1; dx <= 9; dx++) {
                for (int dz = -1; dz <= 4; dz++) {
                    nether.setBlockAndUpdate(netherBase.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                    for (int dy = 0; dy <= 5; dy++) {
                        nether.setBlockAndUpdate(netherBase.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            nether.setBlockAndUpdate(netherBase, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
            for (int x = 1; x <= 7; x++) {
                cable(nether, netherBase.east(x));
            }
            cable(nether, netherBase.offset(5, 0, 1));
            cable(nether, netherBase.offset(5, 0, 2));
            linkB = netherBase.offset(5, 2, 2);
            ring(nether, linkB);
            padB = netherBase.east(2);
            pad(nether, padB, freq, false);
        }

        void assertFormed() {
            helper.assertTrue(core(helper.getLevel(), linkA).isFormed(), "Overworld bridge not formed");
            helper.assertTrue(core(nether, linkB).isFormed(), "Nether bridge not formed");
        }

        /** One entangled pair: a singularity in each link chamber. */
        void bridge() {
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            QuantumBridgeBlockEntity.assignFrequency(singularity);
            core(helper.getLevel(), linkA).getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
            core(nether, linkB).getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
        }

        void assertLinked() {
            helper.assertTrue(a.getStatus() == PadStatus.LINKED, "pad A " + a.getStatus());
        }

        QuantumBridgeBlockEntity core(ServerLevel level, BlockPos pos) {
            if (level.getBlockEntity(pos) instanceof QuantumBridgeBlockEntity core) {
                return core;
            }
            throw new IllegalStateException("no link chamber at " + pos);
        }

        /** Removes the Nether side and lets its chunk unload. */
        void clean() {
            var box = new AABB(netherBase.offset(-1, 0, -1).getCenter(), netherBase.offset(9, 5, 4).getCenter());
            nether.getEntities((net.minecraft.world.entity.Entity) null, box.inflate(1), e -> !(e instanceof
                    net.minecraft.world.entity.player.Player)).forEach(e -> e.discard());
            for (int dx = -1; dx <= 9; dx++) {
                for (int dz = -1; dz <= 4; dz++) {
                    for (int dy = 0; dy <= 5; dy++) {
                        nether.setBlockAndUpdate(netherBase.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            var chunk = new ChunkPos(netherBase);
            nether.setChunkForced(chunk.x, chunk.z, false);
        }

        private static void cable(ServerLevel level, BlockPos pos) {
            PartHelper.setPart(level, pos, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        }

        /** A link chamber at {@code link} with 8 rings around it in the x-y plane. */
        private static void ring(ServerLevel level, BlockPos link) {
            level.setBlockAndUpdate(link, AEBlocks.QUANTUM_LINK.block().defaultBlockState());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx != 0 || dy != 0) {
                        level.setBlockAndUpdate(link.offset(dx, dy, 0), AEBlocks.QUANTUM_RING.block().defaultBlockState());
                    }
                }
            }
        }

        /** A pad on top of the cable at {@code pos}; {@code sends} gives it a 1k component, else receive-only. */
        private static TeleporterPadPart pad(ServerLevel level, BlockPos pos, long freq, boolean sends) {
            var pad = PartHelper.setPart(level, pos, Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
            if (pad == null) {
                throw new IllegalStateException("could not place a pad at " + pos);
            }
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
            pad.getSingularityInventory().insertItem(0, singularity, false);
            if (sends) {
                pad.getModeInventory().insertItem(0, new ItemStack(ModRegistries.ENTITY_COMPONENT_1K.get()), false);
            }
            return pad;
        }
    }
}
