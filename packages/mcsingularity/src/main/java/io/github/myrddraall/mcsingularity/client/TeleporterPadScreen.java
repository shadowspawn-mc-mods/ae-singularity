package io.github.myrddraall.mcsingularity.client;

import java.util.List;
import java.util.Locale;

import appeng.client.gui.implementations.UpgradeableScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.definitions.AEItems;
import appeng.menu.interfaces.IProgressProvider;
import appeng.util.Platform;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.mcsingularity.core.PadActivity;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The pad's screen, laid out like the original AE Quantum teleporter: this pad on the left, the
 * singularity in the middle, the partner pad (view only) on the right.
 */
public class TeleporterPadScreen extends UpgradeableScreen<TeleporterPadMenu> {
    private final PadBar cooldownBar;
    private final PadBar energyBar;
    private final PadBar partnerCooldownBar;
    private final PadBar partnerEnergyBar;
    private final BlitterWidget[] partnerBackgrounds;
    private final RedstoneModeButton sendButton;
    private final RedstoneModeButton receiveButton;

    public TeleporterPadScreen(TeleporterPadMenu menu, Inventory playerInventory, Component title,
            ScreenStyle style) {
        super(menu, playerInventory, title, style);

        background("storage_slot_bg", "slot_bg");
        background("energy_slot_bg", "slot_bg");
        background("cooldown_bar_bg", "bar_bg");
        background("energy_bar_bg", "bar_bg");
        partnerBackgrounds = new BlitterWidget[] {
                background("partner_storage_slot_bg", "slot_bg"),
                background("partner_energy_slot_bg", "slot_bg"),
                background("partner_cooldown_bar_bg", "bar_bg"),
                background("partner_energy_bar_bg", "bar_bg"),
        };

        cooldownBar = bar("cooldown_bar", "cooldown_bar", () -> menu.cooldown, () -> menu.cooldownMax);
        energyBar = bar("energy_bar", "energy_bar", () -> percent(menu.storedEnergy, menu.maxEnergy), () -> 100);
        partnerCooldownBar = bar("partner_cooldown_bar", "cooldown_bar", () -> menu.partnerCooldown,
                () -> menu.partnerCooldownMax);
        partnerEnergyBar = bar("partner_energy_bar", "energy_bar",
                () -> percent(menu.partnerStoredEnergy, menu.partnerMaxEnergy), () -> 100);

        sendButton = addToLeftToolbar(new RedstoneModeButton("gui.mcsingularity.send", () -> menu.sendMode,
                menu::cycleSendMode));
        receiveButton = addToLeftToolbar(new RedstoneModeButton("gui.mcsingularity.receive",
                () -> menu.receiveMode, menu::cycleReceiveMode));
    }

    private BlitterWidget background(String widgetId, String imageId) {
        var widget = new BlitterWidget(style.getImage(imageId));
        widgets.add(widgetId, widget);
        return widget;
    }

    private PadBar bar(String widgetId, String imageId, IntSupplier current, IntSupplier max) {
        var bar = new PadBar(new IProgressProvider() {
            @Override
            public int getCurrentProgress() {
                return current.getAsInt();
            }

            @Override
            public int getMaxProgress() {
                return max.getAsInt();
            }
        }, style.getImage(imageId));
        widgets.add(widgetId, bar);
        return bar;
    }

    @FunctionalInterface
    private interface IntSupplier {
        int getAsInt();
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();

        boolean partner = menu.hasPartner;
        for (var bg : partnerBackgrounds) {
            bg.visible = partner;
        }
        partnerCooldownBar.visible = partner;
        partnerEnergyBar.visible = partner;
        setSlotsHidden(TeleporterPadMenu.PARTNER_MODE, !partner);
        setSlotsHidden(TeleporterPadMenu.PARTNER_ENERGY, !partner);
        // Redstone modes need a Redstone Card; a receive-only pad never sends.
        boolean redstone = menu.hasUpgrade(AEItems.REDSTONE_CARD);
        sendButton.setVisibility(redstone && menu.padMode != PadMode.RECEIVE_ONLY);
        receiveButton.setVisibility(redstone);

        var freq = menu.frequency == 0 ? Component.literal("-")
                : Component.literal(String.format(Locale.ROOT, "%016X", menu.frequency));
        setTextContent("freq_this", freq);
        setTextContent("freq_other", freq);
        setTextHidden("freq_other", !partner);
        setTextContent("mode_this", modeText(menu.padMode, menu.range));
        setTextContent("mode_other", modeText(menu.partnerPadMode, menu.partnerRange));
        setTextHidden("mode_other", !partner);
        activity("send_this", "send", menu.sendActivity, true);
        activity("receive_this", "receive", menu.receiveActivity, true);
        activity("send_other", "send", menu.partnerSendActivity, partner);
        activity("receive_other", "receive", menu.partnerReceiveActivity, partner);

        var status = Component.translatable("gui.mcsingularity.status." + lower(menu.status))
                .withStyle(menu.status == PadStatus.LINKED ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED);
        setTextContent("link_status", status);

        cooldownBar.setTooltip(cooldownText(menu.cooldown));
        partnerCooldownBar.setTooltip(cooldownText(menu.partnerCooldown));
        energyBar.setTooltip(energyText(menu.storedEnergy, menu.maxEnergy, menu.charging, menu.chargeRate));
        partnerEnergyBar.setTooltip(energyText(menu.partnerStoredEnergy, menu.partnerMaxEnergy,
                menu.partnerCharging, menu.partnerChargeRate));
    }

    /** One line of what a side is doing; hidden when it does not apply (a receive-only pad's send). */
    private void activity(String id, String side, PadActivity activity, boolean shown) {
        boolean visible = shown && activity != null && activity != PadActivity.NONE;
        setTextHidden(id, !visible);
        if (!visible) {
            return;
        }
        var colour = switch (activity) {
            case ACTIVE, PULSE_READY -> ChatFormatting.DARK_GREEN;
            case NEEDS_SIGNAL, SIGNAL_BLOCKS, WAITING_PULSE -> ChatFormatting.GOLD;
            default -> ChatFormatting.DARK_RED;
        };
        setTextContent(id, Component.translatable("gui.mcsingularity.state." + side,
                Component.translatable("gui.mcsingularity.state." + side + "." + lower(activity)).withStyle(colour)));
    }

    private static Component modeText(PadMode mode, int range) {
        if (mode == null) {
            return Component.empty();
        }
        return Component.translatable("gui.mcsingularity.mode." + lower(mode), range, range, range);
    }

    private static List<Component> cooldownText(int ticks) {
        var title = Component.translatable("gui.mcsingularity.cooldown.title");
        var value = ticks > 0
                ? Component.translatable("gui.mcsingularity.cooldown", String.format(Locale.ROOT, "%.1f", ticks / 20.0))
                : Component.translatable("gui.mcsingularity.ready");
        return List.of(title, value.withStyle(ChatFormatting.GRAY));
    }

    private static List<Component> energyText(double stored, double max, boolean charging, double rate) {
        var title = Component.translatable("gui.mcsingularity.energy.title");
        if (max >= Double.MAX_VALUE) {
            return List.of(title,
                    Component.translatable("gui.mcsingularity.energy.infinite").withStyle(ChatFormatting.GRAY));
        }
        var amount = Component.translatable("gui.mcsingularity.energy", Platform.formatPower(stored, false),
                Platform.formatPower(max, false)).withStyle(ChatFormatting.GRAY);
        if (!charging) {
            return List.of(title, amount);
        }
        return List.of(title, amount, Component.translatable("gui.mcsingularity.energy.rate",
                Platform.formatPower(rate, true)).withStyle(ChatFormatting.GRAY));
    }

    private static int percent(double stored, double max) {
        if (max <= 0) {
            return 0;
        }
        if (max >= Double.MAX_VALUE) {
            return 100;
        }
        return (int) Math.round(stored / max * 100);
    }

    private static String lower(Enum<?> value) {
        return value == null ? "offline" : value.name().toLowerCase(Locale.ROOT);
    }
}
