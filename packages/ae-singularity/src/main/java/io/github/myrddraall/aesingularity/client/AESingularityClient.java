package io.github.myrddraall.aesingularity.client;

import appeng.init.client.InitScreens;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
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

@Mod(value = AESingularity.MODID, dist = Dist.CLIENT)
public final class AESingularityClient {
    public AESingularityClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onClientTick);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(SicknessVisuals::onComputeFov);
        NeoForge.EVENT_BUS.addListener(AreaOutlineRenderer::onRenderLevel);
        NeoForge.EVENT_BUS.addListener(PadItemTooltip::onTooltip);
        modBus.addListener(AESingularityClient::registerGuiLayers);
        modBus.addListener(AESingularityClient::registerClientExtensions);
        modBus.addListener(AESingularityClient::registerScreens);
    }

    private static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new SicknessIcon(), ModRegistries.TELEPORT_SICKNESS.get());
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(AESingularity.id("sickness_flash"), SicknessVisuals::renderFlash);
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        // AE2 resolves style paths in its own namespace: assets/ae2/screens/ae_singularity/...
        InitScreens.register(event, TeleporterPadMenu.TYPE, TeleporterPadScreen::new,
                "/screens/ae_singularity/teleporter_pad.json");
    }
}
