package io.github.myrddraall.aesingularity.ae;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.myrddraall.aesingularity.core.PadMode;
import io.github.myrddraall.aesingularity.core.PadStatus;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Text about a pad shared by its screen and the in-world tooltip (Jade / The One Probe). */
public final class PadText {
    private PadText() {}

    /** The 1–2 word status label: green when linked, red otherwise. */
    public static Component statusLabel(PadStatus status) {
        return Component.translatable("gui.ae_singularity.status." + lower(status))
                .withStyle(status == PadStatus.LINKED ? ChatFormatting.DARK_GREEN : ChatFormatting.DARK_RED);
    }

    /** What the status means, exactly: one line, or one per interference cause. */
    public static List<Component> statusLines(PadStatus status, int detail) {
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
                        Component.translatable("gui.ae_singularity.status." + lower(why))));
            }
            default -> List.of(line("status." + lower(status)));
        };
    }

    /** "Entity 3x3x3", "Spatial 5x5x5", "Receive only". */
    public static Component modeText(PadMode mode, int range) {
        if (mode == null) {
            return Component.empty();
        }
        return Component.translatable("gui.ae_singularity.mode." + lower(mode), range, range, range);
    }

    /**
     * Where the partner is ("Partner at: Nether 10, 64, -3"), or was last seen while a contraption carries it. A
     * dimension without a name in the lang file shows its id.
     */
    public static Component partnerPlace(PadStatus status, String dimension, BlockPos at) {
        var name = Component.translatableWithFallback("gui.ae_singularity.dimension." + dimension.replace(':', '.'),
                dimension);
        return line(status == PadStatus.PARTNER_IN_TRANSIT ? "link.last_at" : "link.at",
                name.append(" " + at.getX() + ", " + at.getY() + ", " + at.getZ()).withStyle(ChatFormatting.WHITE));
    }

    /** A value in a tooltip line: white. */
    public static Component value(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }

    /** A grey tooltip line, {@code gui.ae_singularity.tt.<key>}. */
    public static Component line(String key, Object... args) {
        return Component.translatable("gui.ae_singularity.tt." + key, args).withStyle(ChatFormatting.GRAY);
    }

    public static String lower(Enum<?> value) {
        return value == null ? "offline" : value.name().toLowerCase(Locale.ROOT);
    }
}
