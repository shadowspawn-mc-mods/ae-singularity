package io.github.myrddraall.mcsingularity.client;

import appeng.init.client.InitScreens;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = MCSingularity.MODID, dist = Dist.CLIENT)
public final class MCSingularityClient {
    public MCSingularityClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onClientTick);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onComputeFov);
        NeoForge.EVENT_BUS.addListener(AreaOutlineRenderer::onRenderLevel);
        NeoForge.EVENT_BUS.addListener(PadItemTooltip::onTooltip);
        modBus.addListener(MCSingularityClient::registerGuiLayers);
        modBus.addListener(MCSingularityClient::registerClientExtensions);
        modBus.addListener(MCSingularityClient::registerScreens);
    }

    private static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new SicknessIcon(), ModRegistries.TELEPORT_SICKNESS.get());
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(MCSingularity.id("sickness_flash"), SicknessVisuals::renderFlash);
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        // AE2 resolves style paths in its own namespace: assets/ae2/screens/mcsingularity/...
        InitScreens.register(event, TeleporterPadMenu.TYPE, TeleporterPadScreen::new,
                "/screens/mcsingularity/teleporter_pad.json");
    }
}
