package io.github.myrddraall.mcsingularity.client;

import java.util.List;
import java.util.function.Supplier;

import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.widgets.IconButton;
import io.github.myrddraall.mcsingularity.MCSingularity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Left-toolbar button showing AE2's redstone icon for the pad's current send or receive mode. */
class RedstoneModeButton extends IconButton {
    private static final Blitter LOOP_OVERLAY = Blitter
            .texture(MCSingularity.id("textures/gui/scan_on_pulse_overlay.png"), 16, 16)
            .src(0, 0, 16, 16);

    private final String langPrefix;
    private final Supplier<Enum<?>> mode;

    RedstoneModeButton(String langPrefix, Supplier<Enum<?>> mode, Runnable onPress) {
        super(b -> onPress.run());
        this.langPrefix = langPrefix;
        this.mode = mode;
    }

    @Override
    protected Icon getIcon() {
        var value = mode.get();
        if (value == null) {
            return Icon.REDSTONE_IGNORE;
        }
        return switch (value.name()) {
            case "HIGH_SIGNAL" -> Icon.REDSTONE_HIGH;
            case "LOW_SIGNAL" -> Icon.REDSTONE_LOW;
            case "PULSE", "SCAN_ON_PULSE" -> Icon.REDSTONE_PULSE;
            case "NEVER" -> Icon.INVALID;
            default -> Icon.REDSTONE_IGNORE;
        };
    }

    /** Scan on pulse: AE2's pulse icon with a small loop mark in the empty lower left. */
    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        var value = mode.get();
        if (visible && !isHalfSize() && value != null && value.name().equals("SCAN_ON_PULSE")) {
            // Where IconButton draws a full-size icon: one pixel down, one more while hovered.
            LOOP_OVERLAY.dest(getX(), getY() + 1 + (isHovered() ? 1 : 0)).zOffset(4).blit(graphics);
        }
    }

    @Override
    public List<Component> getTooltipMessage() {
        var value = mode.get();
        var title = Component.translatable(langPrefix + ".title");
        if (value == null) {
            return List.of(title);
        }
        String key = langPrefix + "." + value.name().toLowerCase(java.util.Locale.ROOT);
        return List.of(title, Component.translatable(key));
    }
}
