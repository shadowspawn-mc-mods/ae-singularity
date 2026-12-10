package io.github.myrddraall.mcsingularity.client;

import net.minecraft.core.BlockPos;
import appeng.client.gui.Icon;
import appeng.client.gui.widgets.ToggleButton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import appeng.client.gui.implementations.UpgradeableScreen;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.slot.AppEngSlot;
import io.github.myrddraall.mcsingularity.MCSingularity;
import appeng.core.definitions.AEItems;
import appeng.menu.interfaces.IProgressProvider;
import appeng.util.Platform;
import io.github.myrddraall.mcsingularity.ae.PadStats;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import io.github.myrddraall.mcsingularity.core.PadActivity;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.entity.player.Inventory;

/**
 * The pad's screen, laid out like the original AE Quantum teleporter: this pad on the left, the
 * singularity in the middle, the partner pad (view only) on the right.
 */
public class TeleporterPadScreen extends UpgradeableScreen<TeleporterPadMenu> {
    private static final Blitter ENERGY_SLOT_ICON = Blitter
            .texture(MCSingularity.id("textures/gui/energy_slot.png"), 16, 16)
            .src(0, 0, 16, 16);
    private final PadBar cooldownBar;
    private final PadBar energyBar;
    private final PadBar partnerCooldownBar;
    private final PadBar partnerEnergyBar;
    private final BlitterWidget[] partnerBackgrounds;
    private final RedstoneModeButton sendButton;
    private final RedstoneModeButton receiveButton;
    private final ToggleButton areaButton;
    private final TooltipArea linkTooltip;
    private final TooltipArea areaTooltip;
    private final TooltipArea partnerAreaTooltip;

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

        // Over the link status under the singularity (one or two short words): what the status means, and the
        // singularity's ID.
        linkTooltip = new TooltipArea(60, 6);
        widgets.add("link_status_tooltip", linkTooltip);
        // Over each side's mode line ("Entity 3x3x3"): the area's size and offset.
        areaTooltip = new TooltipArea(60, 5);
        widgets.add("mode_this_tooltip", areaTooltip);
        partnerAreaTooltip = new TooltipArea(60, 5);
        widgets.add("mode_other_tooltip", partnerAreaTooltip);

        sendButton = addToLeftToolbar(new RedstoneModeButton("gui.mcsingularity.send", () -> menu.sendMode,
                menu::cycleSendMode));
        receiveButton = addToLeftToolbar(new RedstoneModeButton("gui.mcsingularity.receive",
                () -> menu.receiveMode, menu::cycleReceiveMode));
        areaButton = addToLeftToolbar(new ToggleButton(Icon.OVERLAY_ON, Icon.OVERLAY_OFF,
                Component.translatable("gui.mcsingularity.area_outline"),
                Component.translatable("gui.mcsingularity.area_outline.hint"), on -> menu.toggleShowArea()));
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
        areaButton.setState(menu.showArea);
        areaButton.setVisibility(menu.padMode != PadMode.RECEIVE_ONLY);

        setTextContent("mode_this", modeText(menu.padMode, menu.range));
        setTextContent("mode_other", modeText(menu.partnerPadMode, menu.partnerRange));
        setTextHidden("mode_other", !partner);
        areaTooltip.setTooltip(areaText(menu.padMode, menu.range, menu.stats));
        partnerAreaTooltip.setTooltip(partner ? areaText(menu.partnerPadMode, menu.partnerRange, menu.partnerStats)
                : List.of());
        activity("send_this", "send", menu.sendActivity, true);
        activity("receive_this", "receive", menu.receiveActivity, true);
        activity("send_other", "send", menu.partnerSendActivity, partner);
        activity("receive_other", "receive", menu.partnerReceiveActivity, partner);

        var status = Component.translatable("gui.mcsingularity.status." + lower(menu.status))
                .withStyle(menu.status == PadStatus.LINKED ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED);
        setTextContent("link_status", status);
        var id = menu.frequency == 0 ? Component.translatable("gui.mcsingularity.tt.cell.0")
                : Component.literal(String.format(Locale.ROOT, "%016X", menu.frequency));
        var link = new ArrayList<Component>(List.of(Component.translatable("gui.mcsingularity.tt.link.title"),
                status));
        link.addAll(statusText(menu.status, menu.statusDetail));
        link.add(line("link.id", id));
        if (!menu.partnerDimension.isEmpty()) {
            var at = BlockPos.of(menu.partnerWhere);
            link.add(line(menu.status == PadStatus.PARTNER_IN_TRANSIT ? "link.last_at" : "link.at",
                    value(dimensionName(menu.partnerDimension) + " " + at.getX() + ", " + at.getY() + ", " + at.getZ())));
        }
        linkTooltip.setTooltip(link);

        // A spatial pad swaps space with a spatial partner (or shows what it would); with any other it moves entities.
        boolean spatial = menu.padMode == PadMode.SPATIAL && (!partner || menu.partnerPadMode == PadMode.SPATIAL);
        cooldownBar.setTooltip(cooldownText(menu.cooldown, menu.cooldownMax, menu.stats, spatial));
        partnerCooldownBar.setTooltip(cooldownText(menu.partnerCooldown, menu.partnerCooldownMax, menu.partnerStats,
                spatial));
        energyBar.setTooltip(energyText(menu.stats, spatial));
        partnerEnergyBar.setTooltip(energyText(menu.partnerStats, spatial));
    }

    /** Draws the energy slots' ghost icon (an empty battery) when they are empty. */
    @Override
    public void renderSlot(GuiGraphics graphics, Slot slot) {
        if (!slot.hasItem() && (menu.getSlots(TeleporterPadMenu.ENERGY).contains(slot)
                || menu.getSlots(TeleporterPadMenu.PARTNER_ENERGY).contains(slot))) {
            float opacity = slot instanceof AppEngSlot s ? s.getOpacityOfIcon() : 0.4f;
            ENERGY_SLOT_ICON.dest(slot.x, slot.y).opacity(opacity).blit(graphics);
        }
        super.renderSlot(graphics, slot);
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

    // Tooltips always have the same lines, so they do not jump about as values change.

    /** What the status means, exactly: one line, or one per interference cause. */
    private static List<Component> statusText(PadStatus status, int detail) {
        return switch (status) {
            case INTERFERENCE -> {
                var lines = new ArrayList<Component>();
                if ((detail & PadStatus.INTERFERE_OVERLAP) != 0) {
                    lines.add(line("status.interference.overlap"));
                }
                if ((detail & PadStatus.INTERFERE_SELF_IN_PARTNER_AREA) != 0) {
                    lines.add(line("status.interference.self_in_partner_area"));
                }
                if ((detail & PadStatus.INTERFERE_PARTNER_IN_SELF_AREA) != 0) {
                    lines.add(line("status.interference.partner_in_self_area"));
                }
                yield lines;
            }
            case ERROR_FULL -> List.of(line("status.error_full", detail));
            case PARTNER_OFFLINE -> {
                var values = PadStatus.values();
                var why = detail >= 0 && detail < values.length ? values[detail] : PadStatus.OFFLINE;
                yield List.of(line("status.partner_offline",
                        Component.translatable("gui.mcsingularity.status." + lower(why))));
            }
            default -> List.of(line("status." + lower(status)));
        };
    }

    private static Component line(String key, Object... args) {
        return Component.translatable("gui.mcsingularity.tt." + key, args).withStyle(ChatFormatting.GRAY);
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f", Math.max(0, ticks) / 20.0);
    }

    private static String ae(double amount) {
        return Platform.formatPower(amount, false);
    }

    private static String rate(double perTick) {
        return Platform.formatPower(perTick, true);
    }

    /** A signed percent change: green when it helps, red when it hurts, dark gray at 0. */
    private static Component change(int percent, boolean lowerIsBetter, String prefix) {
        var colour = percent == 0 ? ChatFormatting.DARK_GRAY
                : (percent < 0) == lowerIsBetter ? ChatFormatting.GREEN : ChatFormatting.RED;
        String sign = percent > 0 ? "+" : percent < 0 ? "-" : "\u00b1";
        return Component.literal(prefix + sign + " " + Math.abs(percent) + "%").withStyle(colour);
    }

    /** One card's effect, e.g. {@code -80%}. */
    private static Component change(int percent, boolean lowerIsBetter) {
        return change(percent, lowerIsBetter, " ");
    }

    /** {@code = 20%}: the result as a share of the base, green below 100% (better), red above. */
    private static Component net(double result, double base, boolean lowerIsBetter) {
        int percent = base > 0 ? (int) Math.round(result / base * 100) : 100;
        var colour = percent == 100 ? ChatFormatting.DARK_GRAY
                : (percent < 100) == lowerIsBetter ? ChatFormatting.GREEN : ChatFormatting.RED;
        return Component.literal(" =").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(" " + percent + "%").withStyle(colour));
    }


    /** {@code (base parts...)}: the base in gray, each part as given. */
    private static Component equation(String base, Component... parts) {
        var eq = Component.literal("(" + base).withStyle(ChatFormatting.GRAY);
        for (var part : parts) {
            eq.append(part);
        }
        return eq.append(Component.literal(")").withStyle(ChatFormatting.GRAY));
    }

    /** {@code (800 AE/t × 5 cells)}, or nothing when 0 or 1 cell is charging. */
    private static Component streams(double total, double unit) {
        int count = unit > 0 ? (int) Math.round(total / unit) : 0;
        if (total <= 0 || count <= 1) {
            return Component.empty();
        }
        return equation(rate(unit), Component.literal(" \u00d7 " + cells(count)).withStyle(ChatFormatting.GRAY));
    }

    private static Component value(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }

    /** {@code 1 cell} / {@code 3 cells}. */
    private static String cells(int count) {
        return Component.translatable(count == 1 ? "gui.mcsingularity.tt.cells.one" : "gui.mcsingularity.tt.cells",
                count).getString();
    }

    /**
     * {@code (base change... = N%)} with only the changes that are not 0, or nothing at all when no
     * card changes the value.
     */
    private static Component percentEquation(String base, int... changes) {
        var parts = new ArrayList<Component>();
        for (int change : changes) {
            if (change != 0) {
                parts.add(change(change, true));
            }
        }
        if (parts.isEmpty()) {
            return Component.empty();
        }
        int total = 100;
        for (int change : changes) {
            total += change;
        }
        parts.add(net(Math.max(0, total), 100, true)); // from the cards, not the rounded AE
        return equation(base, parts.toArray(Component[]::new));
    }

    private static List<Component> cooldownText(int remaining, int total, PadStats s, boolean spatial) {
        var lines = new ArrayList<Component>(4);
        lines.add(Component.translatable("gui.mcsingularity.cooldown.title"));
        lines.add(remaining > 0 ? line("cooldown.remaining", value(seconds(remaining) + "s"), seconds(total) + "s")
                : line("cooldown.ready", seconds(total) + "s"));
        if (spatial) {
            lines.add(line("cooldown.swap", value(seconds(s.swapCooldown()) + "s"), percentEquation(
                    seconds(s.swapCooldownBase()) + "s", -s.cooldownPercent())));
            return lines;
        }
        lines.add(line("cooldown.scan", value(seconds(s.scanCooldown()) + "s"), percentEquation(
                seconds(s.scanCooldownBase()) + "s", -s.cooldownPercent())));
        lines.add(line("cooldown.send", value(seconds(s.sendCooldown()) + "s"), percentEquation(
                seconds(s.sendCooldownBase()) + "s", -s.cooldownPercent())));
        return lines;
    }

    private static List<Component> energyText(PadStats s, boolean spatial) {
        var lines = new ArrayList<Component>(10);
        lines.add(Component.translatable("gui.mcsingularity.energy.title"));
        lines.add(s.creative() ? line("energy.creative") : line("energy.stored", value(ae(s.stored())), ae(s.max())));
        // The buffer counts as one cell: a rate = one cell's rate x the cells charging.
        lines.add(line("energy.charging", value(rate(s.chargeRate())), streams(s.chargeRate(), s.unitRate())));
        lines.add(line("energy.max_rate", value(rate(s.maxRate())), streams(s.maxRate(), s.unitRate())));
        // The internal buffer is just one more cell (weaker with no cells inserted).
        // The internal cell is the base; the bracket is what the energy slot adds on top.
        var cellsEq = s.maxCells() > 0
                ? Component.literal("(").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("+ " + cells(s.maxCells())).withStyle(ChatFormatting.GREEN))
                        .append(Component.literal(")").withStyle(ChatFormatting.GRAY))
                : Component.empty();
        lines.add(line("energy.cells", value((1 + s.cells()) + " / " + (1 + s.maxCells())), cellsEq));
        int extraParallel = Math.max(0, s.parallel() - 1);
        lines.add(line("energy.parallel", value(cells(s.parallel())), extraParallel > 0
                ? equation(cells(1), Component.literal(" + " + cells(extraParallel)).withStyle(ChatFormatting.GREEN))
                : Component.empty()));

        if (spatial) {
            lines.add(line("energy.swap", value(ae(s.swapCost())), percentEquation(ae(s.swapCostBase()),
                    s.speedPercent(), -s.energyPercent())));
            return lines;
        }
        lines.add(line("energy.scan", value(ae(s.scanCost())), percentEquation(ae(s.scanCostBase()),
                s.speedPercent(), -s.energyPercent())));
        lines.add(line("energy.send", value(ae(s.sendCost())), percentEquation(ae(s.sendCostBase()),
                s.speedPercent(), -s.energyPercent())));
        lines.add(line("energy.receive", value(ae(s.receiveCost())), percentEquation(ae(s.receiveCostBase()),
                -s.energyPercent())));
        return lines;
    }

    private static List<Component> areaText(PadMode mode, int range, PadStats s) {
        if (mode == null || mode == PadMode.RECEIVE_ONLY) {
            return List.of(); // receive-only pads have no area
        }
        var size = line("area.size", value(range + "\u00d7" + range + "\u00d7" + range));
        int boosters = s.areaDistance();
        var why = boosters > 0 ? Component.literal("(").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(plural("boosters", boosters)).withStyle(ChatFormatting.GREEN))
                .append(Component.literal(")").withStyle(ChatFormatting.GRAY)) : Component.empty();
        return List.of(Component.translatable("gui.mcsingularity.tt.area.title"), size,
                line("area.offset", value(plural("blocks", boosters)), why));
    }

    /** "Overworld", "Nether", "End", or the dimension's id. */
    private static String dimensionName(String id) {
        return switch (id) {
            case "minecraft:overworld" -> "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> "End";
            default -> id;
        };
    }

    /** "1 block" / "3 blocks". */
    private static String plural(String key, int count) {
        return Component.translatable("gui.mcsingularity.tt." + key + (count == 1 ? ".one" : ""), count).getString();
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
