package io.github.myrddraall.aesingularity.client;

import io.github.myrddraall.aesingularity.ae.ModeComponents;
import io.github.myrddraall.aesingularity.core.PadMode;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** The pad item's tooltip: what it does, and with Shift, how to set it up. */
final class PadItemTooltip {
    private PadItemTooltip() {}

    static void onTooltip(ItemTooltipEvent event) {
        var component = ModeComponents.of(event.getItemStack());
        if (component != null && component.mode() == PadMode.ENTITY) {
            int r = component.range();
            event.getToolTip().add(Component.translatable("item.ae_singularity.entity_cell_component.tooltip", r, r, r)
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        if (!event.getItemStack().is(ModRegistries.TELEPORTER_PAD.get())) {
            return;
        }
        var lines = event.getToolTip();
        lines.add(line("what", ChatFormatting.GRAY));
        if (Screen.hasShiftDown()) {
            lines.add(line("singularity", ChatFormatting.GRAY));
            lines.add(line("entity", ChatFormatting.GRAY));
            lines.add(line("items", ChatFormatting.GRAY));
            lines.add(line("spatial", ChatFormatting.GRAY));
            lines.add(line("receive", ChatFormatting.GRAY));
        } else {
            lines.add(line("shift", ChatFormatting.DARK_GRAY));
        }
    }

    private static Component line(String key, ChatFormatting style) {
        return Component.translatable("item.ae_singularity.teleporter_pad.tooltip." + key).withStyle(style);
    }
}
