package io.github.myrddraall.mcsingularity.gametest;

import appeng.api.ids.AEComponents;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.core.definitions.ItemDefinition;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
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
                })
                .thenSucceed();
    }

    // ---- helpers -------------------------------------------------------------------------------

    private static void network(GameTestHelper helper) {
        helper.setBlock(new BlockPos(0, 1, 2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        for (int x = 1; x <= 10; x++) {
            PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), null, null,
                    AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        }
    }

    private static TeleporterPadPart pad(GameTestHelper helper, int x, long freq, ItemDefinition<?> component) {
        var pad = PartHelper.setPart(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)), Direction.UP,
                null, ModRegistries.TELEPORTER_PAD.get());
        if (pad == null) {
            throw new IllegalStateException("could not place pad at x=" + x);
        }
        var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
        pad.getSingularityInventory().insertItem(0, singularity, false);
        pad.getModeInventory().insertItem(0, component.stack(), false);
        pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
        return pad;
    }
}
