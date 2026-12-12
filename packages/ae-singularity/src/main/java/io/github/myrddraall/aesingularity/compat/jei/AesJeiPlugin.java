package io.github.myrddraall.aesingularity.compat.jei;

import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** JEI: an information page on the pad. JEI finds this class by its annotation; without JEI it never loads. */
@JeiPlugin
public final class AesJeiPlugin implements IModPlugin {
    private static final String[] PAGES = { "linking", "entity", "spatial", "redstone", "cards", "energy" };

    @Override
    public ResourceLocation getPluginUid() {
        return AESingularity.id("jei");
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var lines = new Component[PAGES.length];
        for (int i = 0; i < PAGES.length; i++) {
            lines[i] = Component.translatable("jei.ae_singularity.teleporter_pad." + PAGES[i]);
        }
        registration.addItemStackInfo(ModRegistries.TELEPORTER_PAD.get().getDefaultInstance(), lines);
    }
}
