package io.github.myrddraall.mcsingularity.client;

import io.github.myrddraall.mcsingularity.MCSingularity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = MCSingularity.MODID, dist = Dist.CLIENT)
public final class MCSingularityClient {
    public MCSingularityClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
