package io.github.myrddraall.mcsingularity.ae;

import java.util.Locale;

import appeng.api.integrations.igtooltip.PartTooltips;
import appeng.api.integrations.igtooltip.TooltipBuilder;
import appeng.api.integrations.igtooltip.TooltipContext;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * Lines on the pad in Jade or The One Probe, through AE2's own in-world tooltip API: status and its cause, mode
 * and range, cooldown left, and where the partner is.
 */
public final class PadInWorldTooltip {
    private static final String STATUS = "mcsingularity:status";
    private static final String DETAIL = "mcsingularity:detail";
    private static final String MODE = "mcsingularity:mode";
    private static final String RANGE = "mcsingularity:range";
    private static final String COOLDOWN = "mcsingularity:cooldown";
    private static final String PARTNER_DIM = "mcsingularity:partner_dim";
    private static final String PARTNER_POS = "mcsingularity:partner_pos";

    private PadInWorldTooltip() {}

    public static void register() {
        PartTooltips.addServerData(TeleporterPadPart.class, PadInWorldTooltip::serverData);
        PartTooltips.addBody(TeleporterPadPart.class, PadInWorldTooltip::body);
    }

    private static void serverData(Player player, TeleporterPadPart pad, CompoundTag tag) {
        tag.putInt(STATUS, pad.getStatus().ordinal());
        tag.putInt(DETAIL, pad.getStatusDetail());
        tag.putInt(MODE, pad.getPadMode().ordinal());
        tag.putInt(RANGE, pad.getRange());
        tag.putInt(COOLDOWN, pad.getCooldown());
        var end = SingularityRegistry.partnerOf(pad);
        if (end != null) {
            tag.putString(PARTNER_DIM, end.dimension().location().toString());
            tag.putLong(PARTNER_POS, BlockPos.containing(end.world().x(), end.world().y(), end.world().z()).asLong());
        }
    }

    private static void body(TeleporterPadPart pad, TooltipContext context, TooltipBuilder tooltip) {
        var data = context.serverData();
        if (!data.contains(STATUS)) {
            return;
        }
        var status = PadStatus.values()[Math.floorMod(data.getInt(STATUS), PadStatus.values().length)];
        tooltip.addLine(PadText.statusLabel(status));
        if (status != PadStatus.LINKED) {
            PadText.statusLines(status, data.getInt(DETAIL)).forEach(tooltip::addLine);
        }
        var mode = PadMode.values()[Math.floorMod(data.getInt(MODE), PadMode.values().length)];
        tooltip.addLine(PadText.modeText(mode, data.getInt(RANGE)).copy().withStyle(ChatFormatting.GRAY));
        int cooldown = data.getInt(COOLDOWN);
        if (cooldown > 0) {
            tooltip.addLine(PadText.line("cooldown.left", value(String.format(Locale.ROOT, "%.1f s", cooldown / 20.0))));
        }
        if (data.contains(PARTNER_DIM)) {
            var at = BlockPos.of(data.getLong(PARTNER_POS));
            tooltip.addLine(PadText.line(status == PadStatus.PARTNER_IN_TRANSIT ? "link.last_at" : "link.at",
                    value(PadText.dimensionName(data.getString(PARTNER_DIM)) + " " + at.getX() + ", " + at.getY()
                            + ", " + at.getZ())));
        }
    }

    private static Component value(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }
}
