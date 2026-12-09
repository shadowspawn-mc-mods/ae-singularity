package io.github.myrddraall.mcsingularity.registry;

import appeng.api.parts.PartModels;
import appeng.items.parts.PartItem;
import appeng.items.parts.PartModelsHelper;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.PadSettings;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import net.minecraft.core.component.DataComponentType;
import io.github.myrddraall.mcsingularity.effect.TeleportSicknessEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRegistries {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MCSingularity.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,
            MCSingularity.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister
            .createDataComponents(Registries.DATA_COMPONENT_TYPE, MCSingularity.MODID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT,
            MCSingularity.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB,
            MCSingularity.MODID);

    public static final DeferredItem<PartItem<TeleporterPadPart>> TELEPORTER_PAD = ITEMS.register("teleporter_pad",
            () -> new PartItem<>(new Item.Properties(), TeleporterPadPart.class, TeleporterPadPart::new));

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
                    .title(Component.translatable("itemGroup.mcsingularity"))
                    .icon(() -> TELEPORTER_PAD.get().getDefaultInstance())
                    .displayItems((params, output) -> output.accept(TELEPORTER_PAD.get()))
                    .build());

    private ModRegistries() {}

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
