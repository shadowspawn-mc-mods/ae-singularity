package io.github.myrddraall.aesingularity.gametest;

import java.util.List;

import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The crafting recipes load: the pad (either Energy Acceptor, any glass cable colour) and the entity components. */
@GameTestHolder(AESingularity.MODID)
@PrefixGameTestTemplate(false)
public final class RecipeTests {
    private static final String EMPTY = "empty";

    private RecipeTests() {
    }

    @GameTest(template = EMPTY)
    public static void padRecipe(GameTestHelper helper) {
        assertCrafts(helper, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT), AEBlocks.ENERGY_ACCEPTOR);
        assertCrafts(helper, AEParts.GLASS_CABLE.item(AEColor.RED), AEParts.ENERGY_ACCEPTOR);
        helper.succeed();
    }

    /** Entity components: fluix dust and ender pearls round an Engineering Processor, then four of the tier below. */
    @GameTest(template = EMPTY)
    public static void entityComponentRecipes(GameTestHelper helper) {
        var level = helper.getLevel();
        ItemLike ring = net.minecraft.world.item.Items.ENDER_PEARL;
        for (var component : ModRegistries.ENTITY_COMPONENTS) {
            var a = stack(AEItems.FLUIX_DUST);
            var b = stack(ring);
            var input = CraftingInput.of(3, 3, List.of(a, b, a.copy(), b.copy(), stack(AEItems.ENGINEERING_PROCESSOR),
                    b.copy(), a.copy(), b.copy(), a.copy()));
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
            helper.assertTrue(recipe.isPresent(), "no recipe for " + component.getId());
            var result = recipe.get().value().assemble(input, level.registryAccess());
            helper.assertTrue(result.is(component.get()) && result.getCount() == 1, "made " + result);
            ring = component.get();
        }
        helper.succeed();
    }

    private static void assertCrafts(GameTestHelper helper, ItemLike cable, ItemLike acceptor) {
        var level = helper.getLevel();
        var input = CraftingInput.of(3, 3, List.of(
                stack(AEItems.FLUIX_PEARL), stack(AEItems.ENGINEERING_PROCESSOR), stack(AEItems.FLUIX_PEARL),
                stack(AEItems.CALCULATION_PROCESSOR), stack(AEBlocks.QUANTUM_LINK), stack(AEItems.CALCULATION_PROCESSOR),
                stack(AEItems.ITEM_CELL_HOUSING), stack(cable), stack(acceptor)));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        helper.assertTrue(recipe.isPresent(), "no recipe with " + cable + " and " + acceptor);
        var result = recipe.get().value().assemble(input, level.registryAccess());
        helper.assertTrue(result.is(ModRegistries.TELEPORTER_PAD.get()) && result.getCount() == 1,
                "made " + result);
    }

    private static ItemStack stack(ItemLike item) {
        return new ItemStack(item);
    }
}
