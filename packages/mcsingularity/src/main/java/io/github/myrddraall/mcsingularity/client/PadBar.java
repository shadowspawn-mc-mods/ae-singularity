package io.github.myrddraall.mcsingularity.client;

import java.util.List;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.ProgressBar;
import appeng.menu.interfaces.IProgressProvider;
import net.minecraft.network.chat.Component;

/** A vertical progress bar with a multi-line tooltip that is hidden along with the bar. */
class PadBar extends ProgressBar {
    private List<Component> tooltip = List.of();

    PadBar(IProgressProvider source, Blitter blitter) {
        super(source, blitter, Direction.VERTICAL);
    }

    void setTooltip(List<Component> lines) {
        this.tooltip = lines;
    }

    @Override
    public List<Component> getTooltipMessage() {
        return tooltip;
    }

    @Override
    public boolean isTooltipAreaVisible() {
        return visible;
    }
}
