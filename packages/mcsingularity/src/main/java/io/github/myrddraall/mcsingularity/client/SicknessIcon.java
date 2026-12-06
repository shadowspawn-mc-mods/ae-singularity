package io.github.myrddraall.mcsingularity.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/** Draws the sickness icon with its level in the corner, like an item stack count. */
public final class SicknessIcon implements IClientMobEffectExtensions {
    @Override
    public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics graphics, int x, int y, float z,
            float alpha) {
        // Vanilla draws the 18x18 icon at (x + 3, y + 3) inside its 24x24 HUD frame.
        drawIcon(instance, graphics, x + 3, y + 3, alpha);
        return true;
    }

    @Override
    public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
            GuiGraphics graphics, int x, int y, int blitOffset) {
        // Vanilla draws it at (x, y + 7) in the inventory's effect list.
        drawIcon(instance, graphics, x, y + 7, 1.0f);
        return true;
    }

    private static void drawIcon(MobEffectInstance instance, GuiGraphics graphics, int x, int y, float alpha) {
        if (instance == null) {
            return;
        }
        var mc = Minecraft.getInstance();
        var sprite = mc.getMobEffectTextures().get(instance.getEffect());
        graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
        graphics.blit(x, y, 0, 18, 18, sprite);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);

        String level = Integer.toString(instance.getAmplifier() + 1);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200); // above the icon, as item counts are
        graphics.drawString(mc.font, level, x + 19 - mc.font.width(level), y + 10, 0xFFFFFF, true);
        graphics.pose().popPose();
    }
}
