package io.github.myrddraall.aesingularity.registry;

import appeng.api.parts.PartModels;
import appeng.items.parts.PartItem;
import appeng.items.parts.PartModelsHelper;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.ae.PadSettings;
import io.github.myrddraall.aesingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.aesingularity.ae.TeleporterPadPart;
import net.minecraft.core.component.DataComponentType;
import io.github.myrddraall.aesingularity.effect.TeleportSicknessEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import java.util.List;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRegistries {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AESingularity.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,
            AESingularity.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister
            .createDataComponents(Registries.DATA_COMPONENT_TYPE, AESingularity.MODID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT,
            AESingularity.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB,
            AESingularity.MODID);

    public static final DeferredItem<PartItem<TeleporterPadPart>> TELEPORTER_PAD = ITEMS.register("teleporter_pad",
            () -> new PartItem<>(new Item.Properties(), TeleporterPadPart.class, TeleporterPadPart::new));

    /** Entity components, 1k to 256k: put in a pad's mode slot, it sends entities of every kind (ranges 1 to 9). */
    public static final DeferredItem<Item> ENTITY_COMPONENT_1K = entityComponent("1k");
    public static final DeferredItem<Item> ENTITY_COMPONENT_4K = entityComponent("4k");
    public static final DeferredItem<Item> ENTITY_COMPONENT_16K = entityComponent("16k");
    public static final DeferredItem<Item> ENTITY_COMPONENT_64K = entityComponent("64k");
    public static final DeferredItem<Item> ENTITY_COMPONENT_256K = entityComponent("256k");
    /** Smallest first. */
    public static final List<DeferredItem<Item>> ENTITY_COMPONENTS = List.of(ENTITY_COMPONENT_1K, ENTITY_COMPONENT_4K,
            ENTITY_COMPONENT_16K, ENTITY_COMPONENT_64K, ENTITY_COMPONENT_256K);

    public static final DeferredHolder<MenuType<?>, MenuType<TeleporterPadMenu>> TELEPORTER_PAD_MENU = MENUS
            .register("teleporter_pad", () -> TeleporterPadMenu.TYPE);

    public static final DeferredHolder<MobEffect, TeleportSicknessEffect> TELEPORT_SICKNESS = EFFECTS
            .register("teleportation_sickness", TeleportSicknessEffect::new);

    /** Pad settings on a Memory Card. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PadSettings>> EXPORTED_PAD_SETTINGS = COMPONENTS
            .registerComponentType("exported_pad_settings",
                    b -> b.persistent(PadSettings.CODEC).networkSynchronized(PadSettings.STREAM_CODEC));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.ae_singularity"))
                    .icon(() -> TELEPORTER_PAD.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(TELEPORTER_PAD.get());
                        ENTITY_COMPONENTS.forEach(c -> output.accept(c.get()));
                    })
                    .build());

    private ModRegistries() {}

    private static DeferredItem<Item> entityComponent(String size) {
        return ITEMS.registerSimpleItem("entity_cell_component_" + size);
    }

    public static void register(IEventBus modBus) {
        // Part models must be known to AE2 before model baking.
        PartModels.registerModels(PartModelsHelper.createModels(TeleporterPadPart.class));
        ITEMS.register(modBus);
        MENUS.register(modBus);
        COMPONENTS.register(modBus);
        EFFECTS.register(modBus);
        TABS.register(modBus);
    }
}
