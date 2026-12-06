package io.github.myrddraall.mcsingularity;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(MCSingularity.MODID)
public final class MCSingularity {
    public static final String MODID = "mcsingularity";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MCSingularity(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        // Registries (items, parts, menus, attachments) get wired here in Phase 1. See PLAN.md.
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
