package io.github.myrddraall.mcsingularity.datagen;

import java.util.concurrent.CompletableFuture;

import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import io.github.myrddraall.mcsingularity.transfer.EntityTransfer;
import io.github.myrddraall.mcsingularity.transfer.SpatialSwap;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.tags.EntityTypeTagsProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.data.BlockTagsProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/**
 * Data generators: {@code ./gradlew runData} writes their output to {@code src/generated/resources}.
 * Lang and the part models stay hand-written in {@code src/main/resources}.
 */
public final class ModDataGen {
    /** AE2's tag for glass cable in any colour. */
    private static final TagKey<Item> GLASS_CABLE = ItemTags
            .create(ResourceLocation.fromNamespaceAndPath("ae2", "glass_cable"));
    private static final TagKey<Item> FLUIX_DUST = ItemTags.create(ResourceLocation.fromNamespaceAndPath("c", "dusts/fluix"));

    private ModDataGen() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ModDataGen::gather);
    }

    private static void gather(GatherDataEvent event) {
        var gen = event.getGenerator();
        var output = gen.getPackOutput();
        var lookup = event.getLookupProvider();
        var files = event.getExistingFileHelper();
        gen.addProvider(event.includeServer(), new Recipes(output, lookup));
        gen.addProvider(event.includeServer(), new BlockTags(output, lookup, files));
        gen.addProvider(event.includeServer(), new EntityTags(output, lookup, files));
        gen.addProvider(event.includeClient(), new ItemModels(output, files));
    }

    private static final class Recipes extends RecipeProvider {
        Recipes(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup) {
            super(output, lookup);
        }

        @Override
        protected void buildRecipes(RecipeOutput output) {
            // Expensive on purpose. The housing stands for the mode slot, the Energy Acceptor for the energy slot.
            ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModRegistries.TELEPORTER_PAD.get())
                    .pattern("PEP")
                    .pattern("CQC")
                    .pattern("HGA")
                    .define('P', AEItems.FLUIX_PEARL)
                    .define('E', AEItems.ENGINEERING_PROCESSOR)
                    .define('C', AEItems.CALCULATION_PROCESSOR)
                    .define('Q', AEBlocks.QUANTUM_LINK)
                    .define('H', AEItems.ITEM_CELL_HOUSING)
                    .define('G', GLASS_CABLE)
                    .define('A', Ingredient.of(AEBlocks.ENERGY_ACCEPTOR, AEParts.ENERGY_ACCEPTOR))
                    .unlockedBy("has_quantum_link", has(AEBlocks.QUANTUM_LINK))
                    .save(output, MCSingularity.id("teleporter_pad"));

            // Entity components follow AE2's spatial components: ender pearls for fluix pearls, fluix dust for
            // glowstone. Each tier takes four of the one below.
            ItemLike previous = null;
            for (var component : ModRegistries.ENTITY_COMPONENTS) {
                var recipe = ShapedRecipeBuilder.shaped(RecipeCategory.MISC, component.get())
                        .pattern("aba")
                        .pattern("bcb")
                        .pattern("aba")
                        .define('a', FLUIX_DUST)
                        .define('c', AEItems.ENGINEERING_PROCESSOR);
                if (previous == null) {
                    recipe.define('b', Tags.Items.ENDER_PEARLS).unlockedBy("has_ender_pearl", has(Tags.Items.ENDER_PEARLS));
                } else {
                    recipe.define('b', previous).unlockedBy("has_previous", has(previous));
                }
                recipe.save(output, component.getId());
                previous = component.get();
            }
        }
    }

    private static final class BlockTags extends BlockTagsProvider {
        BlockTags(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup, ExistingFileHelper files) {
            super(output, lookup, MCSingularity.MODID, files);
        }

        @Override
        protected void addTags(HolderLookup.Provider provider) {
            // Blocks a spatial swap leaves where they are. Empty: packs and other mods fill it.
            tag(SpatialSwap.IMMOVABLE);
        }
    }

    private static final class EntityTags extends EntityTypeTagsProvider {
        EntityTags(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup, ExistingFileHelper files) {
            super(output, lookup, MCSingularity.MODID, files);
        }

        @Override
        protected void addTags(HolderLookup.Provider provider) {
            // Entities no pad moves. The ender dragon: sent out of the End, the End makes a new one.
            tag(EntityTransfer.BLACKLIST).add(EntityType.ENDER_DRAGON);
        }
    }

    private static final class ItemModels extends ItemModelProvider {
        ItemModels(PackOutput output, ExistingFileHelper files) {
            super(output, MCSingularity.MODID, files);
        }

        @Override
        protected void registerModels() {
            withExistingParent(ModRegistries.TELEPORTER_PAD.getId().getPath(), modLoc("part/teleporter_pad_item"));
            ModRegistries.ENTITY_COMPONENTS.forEach(c -> basicItem(c.get()));
        }
    }
}
