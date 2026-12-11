package io.github.myrddraall.mcsingularity.gametest;

import java.util.List;

import appeng.api.ids.AEComponents;
import appeng.api.parts.IPartHost;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.core.definitions.ItemDefinition;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.transfer.SpatialSwap;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Spatial mode: two pads with spatial components swap their areas. Both pads get a creative energy cell, as a
 * 3x3x3 swap costs more than the internal buffer holds.
 * <p>
 * Layout (relative): a creative energy cell at x=0, cable along x=1..10 at y=1 z=2, pads on top at x=2 and x=8.
 * A range-1 area is the block above the pad; a range-3 one is the 3x3x3 cube above it, y=2..4.
 */
@GameTestHolder(MCSingularity.MODID)
@PrefixGameTestTemplate(false)
public final class SpatialTests {
    private static final String EMPTY = "empty";
    private static final BlockPos ABOVE_A = new BlockPos(2, 2, 2);
    private static final BlockPos ABOVE_B = new BlockPos(8, 2, 2);

    private SpatialTests() {
    }

    /** Blocks keep their state and a chest keeps its items; nothing drops. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void swapsBlocksAndAChestWithItsItems(GameTestHelper helper) {
        network(helper);
        helper.setBlock(ABOVE_A, Blocks.STONE);
        helper.setBlock(ABOVE_B, Blocks.CHEST);
        ((ChestBlockEntity) helper.getBlockEntity(ABOVE_B)).setItem(0, new ItemStack(Items.DIAMOND, 5));
        pad(helper, 2, 1001L, AEItems.SPATIAL_2_CELL_COMPONENT);
        pad(helper, 8, 1001L, AEItems.SPATIAL_2_CELL_COMPONENT);

        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.CHEST, ABOVE_A);
            helper.assertBlockPresent(Blocks.STONE, ABOVE_B);
            var chest = (ChestBlockEntity) helper.getBlockEntity(ABOVE_A);
            helper.assertTrue(chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 5,
                    "chest holds " + chest.getItem(0));
            helper.assertItemEntityNotPresent(Items.DIAMOND);
            helper.assertItemEntityNotPresent(Items.CHEST);
        });
    }

    /** Bedrock never moves, and neither does what would have taken its place. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void immovableBlocksStay(GameTestHelper helper) {
        network(helper);
        helper.setBlock(ABOVE_A, Blocks.BEDROCK);
        helper.setBlock(ABOVE_B, Blocks.STONE);
        var a = pad(helper, 2, 1002L, AEItems.SPATIAL_2_CELL_COMPONENT);
        pad(helper, 8, 1002L, AEItems.SPATIAL_2_CELL_COMPONENT);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.getCooldown() > 0, "no swap yet"))
                .thenExecute(() -> {
                    helper.assertBlockPresent(Blocks.BEDROCK, ABOVE_A);
                    helper.assertBlockPresent(Blocks.STONE, ABOVE_B);
                })
                .thenSucceed();
    }

    /** Entities in the areas swap along with the blocks. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void entitiesSwapWithTheBlocks(GameTestHelper helper) {
        network(helper);
        helper.spawnWithNoFreeWill(EntityType.PIG, ABOVE_A);
        helper.spawnWithNoFreeWill(EntityType.COW, ABOVE_B);
        pad(helper, 2, 1003L, AEItems.SPATIAL_2_CELL_COMPONENT);
        pad(helper, 8, 1003L, AEItems.SPATIAL_2_CELL_COMPONENT);

        helper.succeedWhen(() -> {
            helper.assertEntityPresent(EntityType.COW, ABOVE_A);
            helper.assertEntityPresent(EntityType.PIG, ABOVE_B);
        });
    }

    /** Two 3x3x3 areas swap block for block, at the same place in each cube. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void cubesSwapBlockForBlock(GameTestHelper helper) {
        network(helper);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.GLASS);
        helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(8, 3, 2), Blocks.OAK_PLANKS);
        pad(helper, 2, 1004L, AEItems.SPATIAL_16_CELL_COMPONENT);
        pad(helper, 8, 1004L, AEItems.SPATIAL_16_CELL_COMPONENT);

        helper.succeedWhen(() -> {
            helper.assertBlockPresent(Blocks.GLASS, new BlockPos(7, 2, 1));
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(9, 4, 3));
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(2, 3, 2));
            helper.assertBlockNotPresent(Blocks.GLASS, new BlockPos(1, 2, 1));
            helper.assertBlockNotPresent(Blocks.OAK_PLANKS, new BlockPos(8, 3, 2));
        });
    }

    /** Pads of different sizes swap the smaller pad's cube. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void mixedSizesSwapTheSmallerCube(GameTestHelper helper) {
        network(helper);
        helper.setBlock(ABOVE_A, Blocks.STONE);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.GLASS); // inside A's 3x3x3, outside the 1x1x1
        var a = pad(helper, 2, 1005L, AEItems.SPATIAL_16_CELL_COMPONENT);
        pad(helper, 8, 1005L, AEItems.SPATIAL_2_CELL_COMPONENT);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.STONE, ABOVE_B))
                .thenExecute(() -> {
                    helper.assertBlockNotPresent(Blocks.STONE, ABOVE_A);
                    helper.assertBlockPresent(Blocks.GLASS, new BlockPos(1, 2, 1));
                    helper.assertTrue(a.getCooldown() > 0, "pad A has no cooldown");
                    // The outline shows the 1x1x1 that swaps inside A's 3x3x3.
                    helper.assertTrue(a.getActiveRange() == 1, "active range " + a.getActiveRange());
                })
                .thenSucceed();
    }

    /** A pad that is not one of the swapping pair moves with its block, singularity and all; nothing drops. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void otherPadsMoveWithTheArea(GameTestHelper helper) {
        network(helper);
        loosePad(helper, ABOVE_A, 1007L);
        pad(helper, 2, 1006L, AEItems.SPATIAL_2_CELL_COMPONENT);
        pad(helper, 8, 1006L, AEItems.SPATIAL_2_CELL_COMPONENT);

        helper.succeedWhen(() -> {
            helper.assertTrue(padAt(helper, ABOVE_A) == null, "a pad is still at A");
            var moved = padAt(helper, ABOVE_B);
            helper.assertTrue(moved != null && moved.getFrequency() == 1007L, "no pad with its singularity at B");
            helper.assertItemEntityNotPresent(AEItems.QUANTUM_ENTANGLED_SINGULARITY.asItem());
            helper.assertItemEntityNotPresent(ModRegistries.TELEPORTER_PAD.get());
        });
    }

    /** Pad B sits in pad A's area: the swap is refused as interference and nothing moves. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void partnerInTheAreaInterferes(GameTestHelper helper) {
        network(helper);
        // A cable column from the main line up to pad B at (3,3,2), inside A's 3x3x3 cube (x 1..3, y 2..4).
        var level = helper.getLevel();
        PartHelper.setPart(level, helper.absolutePos(new BlockPos(3, 2, 2)), null, null,
                AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        PartHelper.setPart(level, helper.absolutePos(new BlockPos(3, 3, 2)), null, null,
                AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        var b = PartHelper.setPart(level, helper.absolutePos(new BlockPos(3, 3, 2)), Direction.EAST, null,
                ModRegistries.TELEPORTER_PAD.get());
        fill(b, 1008L, AEItems.SPATIAL_16_CELL_COMPONENT);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.GLASS);
        var a = pad(helper, 2, 1008L, AEItems.SPATIAL_16_CELL_COMPONENT);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(a.getStatus() == PadStatus.INTERFERENCE
                        && b.getStatus() == PadStatus.INTERFERENCE, "statuses " + a.getStatus() + ", " + b.getStatus()))
                .thenExecute(() -> {
                    helper.assertTrue(a.getStatusDetail() == PadStatus.INTERFERE_PARTNER_IN_SELF_AREA,
                            "pad A causes " + a.getStatusDetail());
                    helper.assertTrue(b.getStatusDetail() == PadStatus.INTERFERE_SELF_IN_PARTNER_AREA,
                            "pad B causes " + b.getStatusDetail());
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertBlockPresent(Blocks.GLASS, new BlockPos(1, 2, 1));
                    helper.assertTrue(padAt(helper, new BlockPos(3, 3, 2), Direction.EAST) == b, "pad B moved");
                })
                .thenSucceed();
    }

    /** Pads 2 blocks apart: their 3x3x3 areas share a column. Both say the areas overlap, and nothing else. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void overlappingAreasAreBlocked(GameTestHelper helper) {
        network(helper);
        var a = pad(helper, 2, 1009L, AEItems.SPATIAL_16_CELL_COMPONENT);
        var b = pad(helper, 4, 1009L, AEItems.SPATIAL_16_CELL_COMPONENT);
        helper.succeedWhen(() -> {
            helper.assertTrue(a.getStatus() == PadStatus.INTERFERENCE && b.getStatus() == PadStatus.INTERFERENCE,
                    "statuses " + a.getStatus() + ", " + b.getStatus());
            helper.assertTrue(a.getStatusDetail() == PadStatus.INTERFERE_OVERLAP
                    && b.getStatusDetail() == PadStatus.INTERFERE_OVERLAP,
                    "causes " + a.getStatusDetail() + ", " + b.getStatusDetail());
        });
    }

    // ---- helpers -------------------------------------------------------------------------------

    /**
     * Ship reach, without Sable: every cell of a 2x2x2 cube on side A finds the same block (as cells of a tilted cube
     * can). It is taken once; the other cells and their partners stay. The kept block never moves.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void reachTakesEachBlockOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var target = helper.absolutePos(new BlockPos(1, 2, 6));
        var kept = helper.absolutePos(new BlockPos(3, 2, 6));
        helper.setBlock(new BlockPos(1, 2, 6), Blocks.GOLD_BLOCK);
        helper.setBlock(new BlockPos(3, 2, 6), Blocks.DIAMOND_BLOCK);
        var minB = helper.absolutePos(new BlockPos(6, 2, 6));
        for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 2; dy++) {
                for (int dz = 0; dz < 2; dz++) {
                    level.setBlock(minB.offset(dx, dy, dz), Blocks.HAY_BLOCK.defaultBlockState(), 3);
                }
            }
        }
        var minA = helper.absolutePos(new BlockPos(1, 5, 1));
        SpatialSwap.swap(level, minA, PadSpace.WORLD, cell -> cell.getY() == minA.getY() + 1 ? kept : target, level,
                minB, PadSpace.WORLD, SpatialSwap.OWN_GRID, 2, List.of(new SpatialSwap.Slot(level, kept)));

        int gold = 0;
        int hay = 0;
        for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 2; dy++) {
                for (int dz = 0; dz < 2; dz++) {
                    var state = level.getBlockState(minB.offset(dx, dy, dz));
                    gold += state.is(Blocks.GOLD_BLOCK) ? 1 : 0;
                    hay += state.is(Blocks.HAY_BLOCK) ? 1 : 0;
                }
            }
        }
        helper.assertTrue(gold == 1 && hay == 7, "cube B has " + gold + " gold, " + hay + " hay");
        helper.assertBlockPresent(Blocks.HAY_BLOCK, new BlockPos(1, 2, 6));
        helper.assertBlockPresent(Blocks.DIAMOND_BLOCK, new BlockPos(3, 2, 6));
        helper.succeed();
    }

    private static void network(GameTestHelper helper) {
        helper.setBlock(new BlockPos(0, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= 10; x++) {
            PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), null, null,
                    AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        }
    }

    /** A pad on its own cable bus at {@code pos}, facing up, holding a singularity but on no network. */
    private static TeleporterPadPart loosePad(GameTestHelper helper, BlockPos pos, long freq) {
        var pad = PartHelper.setPart(helper.getLevel(), helper.absolutePos(pos), Direction.UP, null,
                ModRegistries.TELEPORTER_PAD.get());
        if (pad == null) {
            throw new IllegalStateException("could not place pad at " + pos);
        }
        var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
        pad.getSingularityInventory().insertItem(0, singularity, false);
        return pad;
    }

    private static TeleporterPadPart padAt(GameTestHelper helper, BlockPos pos) {
        return padAt(helper, pos, Direction.UP);
    }

    private static TeleporterPadPart padAt(GameTestHelper helper, BlockPos pos, Direction side) {
        return helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof IPartHost host
                && host.getPart(side) instanceof TeleporterPadPart pad ? pad : null;
    }

    private static TeleporterPadPart pad(GameTestHelper helper, int x, long freq, ItemDefinition<?> component) {
        var pad = PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), Direction.UP,
                null, ModRegistries.TELEPORTER_PAD.get());
        fill(pad, freq, component);
        return pad;
    }

    /** Gives a pad its singularity, mode component and a creative energy cell. */
    private static void fill(TeleporterPadPart pad, long freq, ItemDefinition<?> component) {
        if (pad == null) {
            throw new IllegalStateException("could not place pad");
        }
        var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
        pad.getSingularityInventory().insertItem(0, singularity, false);
        pad.getModeInventory().insertItem(0, component.stack(), false);
        pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
    }
}
