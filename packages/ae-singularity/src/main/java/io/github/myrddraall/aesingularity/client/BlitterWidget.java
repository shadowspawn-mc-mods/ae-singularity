package io.github.myrddraall.aesingularity.client;

import appeng.client.gui.style.Blitter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A style image drawn as a widget, so it can be shown and hidden. */
class BlitterWidget extends AbstractWidget {
    private final Blitter image;

    BlitterWidget(Blitter image) {
        super(0, 0, image.getSrcWidth(), image.getSrcHeight(), Component.empty());
        this.image = image.copy();
        this.active = false;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        image.dest(getX(), getY()).blit(graphics);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
