package io.github.myrddraall.aesingularity.client;

import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.transfer.TeleportSickness;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * Draws the sickness icon with its level as a small Roman numeral in the corner: purple while it
 * gives teleport immunity, green once pads can move the player again.
 */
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

    private static final ResourceLocation READY = AESingularity.id("textures/gui/teleportation_sickness_ready.png");

    private static final String[] ROMAN = { "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X" };

    /** I to X, then plain numbers. */
    static String roman(int n) {
        return n >= 1 && n <= ROMAN.length ? ROMAN[n - 1] : Integer.toString(n);
    }

    private static void drawIcon(MobEffectInstance instance, GuiGraphics graphics, int x, int y, float alpha) {
        if (instance == null) {
            return;
        }
        var mc = Minecraft.getInstance();
        graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
        if (TeleportSickness.isImmune(instance)) {
            graphics.blit(x, y, 0, 18, 18, mc.getMobEffectTextures().get(instance.getEffect()));
        } else {
            // Green once the teleport immunity is over: pads can move you again.
            graphics.blit(READY, x, y, 0, 0, 18, 18, 18, 18);
        }
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);

        // Half-size Roman numeral in the bottom-right corner, above the icon as item counts are.
        String level = roman(instance.getAmplifier() + 1);
        graphics.pose().pushPose();
        graphics.pose().translate(x + 18 - mc.font.width(level) * 0.5f, y + 14, 200);
        graphics.pose().scale(0.5f, 0.5f, 1.0f);
        graphics.drawString(mc.font, level, 0, 0, 0xFFFFFF, true);
        graphics.pose().popPose();
    }
}
