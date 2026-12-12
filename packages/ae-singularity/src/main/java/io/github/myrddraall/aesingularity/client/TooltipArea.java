package io.github.myrddraall.aesingularity.client;

import java.util.List;

import appeng.client.gui.widgets.ITooltip;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/** An invisible area with a tooltip, laid over a line of screen text. */
class TooltipArea extends AbstractWidget implements ITooltip {
    private List<Component> lines = List.of();

    TooltipArea(int width, int height) {
        super(0, 0, width, height, Component.empty());
        this.active = false;
    }

    void setTooltip(List<Component> lines) {
        this.lines = lines == null ? List.of() : lines;
    }

    @Override
    public List<Component> getTooltipMessage() {
        return lines;
    }

    @Override
    public Rect2i getTooltipArea() {
        return new Rect2i(getX(), getY(), width, height);
    }

    @Override
    public boolean isTooltipAreaVisible() {
        return visible && !lines.isEmpty();
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
