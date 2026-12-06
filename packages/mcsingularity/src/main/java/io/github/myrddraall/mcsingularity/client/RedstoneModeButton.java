package io.github.myrddraall.mcsingularity.client;

import java.util.List;
import java.util.function.Supplier;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;
import net.minecraft.network.chat.Component;

/** Left-toolbar button showing AE2's redstone icon for the pad's current send or receive mode. */
class RedstoneModeButton extends IconButton {
    private final String langPrefix;
    private final Supplier<Enum<?>> mode;

    RedstoneModeButton(String langPrefix, Supplier<Enum<?>> mode, Runnable onPress) {
        super(b -> onPress.run());
        this.langPrefix = langPrefix;
        this.mode = mode;
    }

    @Override
    protected Icon getIcon() {
        return switch (mode.get().name()) {
            case "HIGH_SIGNAL" -> Icon.REDSTONE_HIGH;
            case "LOW_SIGNAL" -> Icon.REDSTONE_LOW;
            case "PULSE" -> Icon.REDSTONE_PULSE;
            default -> Icon.REDSTONE_IGNORE;
        };
    }

    @Override
    public List<Component> getTooltipMessage() {
        String key = langPrefix + "." + mode.get().name().toLowerCase(java.util.Locale.ROOT);
        return List.of(Component.translatable(langPrefix + ".title"), Component.translatable(key));
    }
}
