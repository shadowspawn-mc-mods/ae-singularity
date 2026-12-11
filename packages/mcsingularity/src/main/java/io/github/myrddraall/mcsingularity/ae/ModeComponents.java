package io.github.myrddraall.mcsingularity.ae;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import appeng.core.definitions.AEItems;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * What each component in a pad's mode slot gives: entity components send every entity, AE2 cell components only
 * items, spatial components swap space. The tiers give ranges 1, 3, 5, 7, 9 (spatial: 1, 3, 5).
 */
public final class ModeComponents {
    public record Entry(ItemLike item, PadMode mode, int range) {}

    private static final int[] RANGES = { 1, 3, 5, 7, 9 };
    private static List<Entry> all;

    private ModeComponents() {}

    /** The component {@code stack} is, or null if it is not one. */
    @Nullable
    public static Entry of(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        for (var c : all()) {
            if (stack.is(c.item().asItem())) {
                return c;
            }
        }
        return null;
    }

    private static List<Entry> all() {
        if (all == null) { // items exist only once registries are filled
            var list = new java.util.ArrayList<Entry>();
            ItemLike[] items = { AEItems.CELL_COMPONENT_1K, AEItems.CELL_COMPONENT_4K, AEItems.CELL_COMPONENT_16K,
                    AEItems.CELL_COMPONENT_64K, AEItems.CELL_COMPONENT_256K };
            for (int i = 0; i < RANGES.length; i++) {
                list.add(new Entry(ModRegistries.ENTITY_COMPONENTS.get(i).get(), PadMode.ENTITY, RANGES[i]));
                list.add(new Entry(items[i], PadMode.ITEMS, RANGES[i]));
            }
            ItemLike[] spatial = { AEItems.SPATIAL_2_CELL_COMPONENT, AEItems.SPATIAL_16_CELL_COMPONENT,
                    AEItems.SPATIAL_128_CELL_COMPONENT };
            for (int i = 0; i < spatial.length; i++) {
                list.add(new Entry(spatial[i], PadMode.SPATIAL, RANGES[i]));
            }
            all = List.copyOf(list);
        }
        return all;
    }
}
