package io.github.myrddraall.aesingularity;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import appeng.api.networking.GridServices;
import appeng.api.upgrades.Upgrades;
import appeng.core.definitions.AEItems;
import io.github.myrddraall.aesingularity.ae.PadGridService;
import io.github.myrddraall.aesingularity.ae.PadInWorldTooltip;
import io.github.myrddraall.aesingularity.ae.SingularityCommand;
import io.github.myrddraall.aesingularity.ae.SingularityRegistry;
import io.github.myrddraall.aesingularity.datagen.ModDataGen;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import io.github.myrddraall.aesingularity.transfer.TeleportSickness;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod(AESingularity.MODID)
public final class AESingularity {
    public static final String MODID = "ae_singularity";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AESingularity(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        ModRegistries.register(modBus);
        ModDataGen.register(modBus);
        PadInWorldTooltip.register(); // Jade / The One Probe, through AE2
        // One PadGridService per ME grid; links singularity pairs on the same grid.
        GridServices.register(PadGridService.class, PadGridService.class);
        modBus.addListener(AESingularity::commonSetup);
        NeoForge.EVENT_BUS.addListener(TeleportSickness::onTeleport);
        NeoForge.EVENT_BUS.addListener(TeleportSickness::onTravelToDimension);
        NeoForge.EVENT_BUS.addListener(SingularityRegistry::onServerTick);
        NeoForge.EVENT_BUS.addListener(SingularityRegistry::onServerStopped);
        NeoForge.EVENT_BUS.addListener(SingularityCommand::register);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            var pad = ModRegistries.TELEPORTER_PAD.get();
            Upgrades.add(AEItems.SPEED_CARD, pad, 4, "group.ae_singularity.teleporter_pad");
            Upgrades.add(AEItems.WIRELESS_BOOSTER, pad, 3, "group.ae_singularity.teleporter_pad");
            Upgrades.add(AEItems.ENERGY_CARD, pad, 4, "group.ae_singularity.teleporter_pad");
            Upgrades.add(AEItems.REDSTONE_CARD, pad, 1, "group.ae_singularity.teleporter_pad");
            Upgrades.add(AEItems.CAPACITY_CARD, pad, 3, "group.ae_singularity.teleporter_pad");
            Upgrades.add(AEItems.EQUAL_DISTRIBUTION_CARD, pad, 3, "group.ae_singularity.teleporter_pad");
        });
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
