package io.github.myrddraall.aesingularity.ae;

import java.util.Locale;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /ae_singularity singularities [id]}: where each end of each pair was last seen. For debugging. */
public final class SingularityCommand {
    private SingularityCommand() {
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ae_singularity").requires(s -> s.hasPermission(2))
                .then(Commands.literal("singularities")
                        .executes(ctx -> list(ctx, null))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> list(ctx, StringArgumentType.getString(ctx, "id"))))));
    }

    private static int list(CommandContext<CommandSourceStack> ctx, String filter) {
        var source = ctx.getSource();
        int n = 0;
        for (var end : SingularityRegistry.all(source.getServer())) {
            var id = String.format(Locale.ROOT, "%016X", end.freq());
            if (filter != null && !id.endsWith(filter.toUpperCase(Locale.ROOT))) {
                continue;
            }
            var line = String.format(Locale.ROOT, "%s %s %d, %d, %d %s", id, end.dimension().location(),
                    Math.round(Math.floor(end.world().x())), Math.round(Math.floor(end.world().y())),
                    Math.round(Math.floor(end.world().z())),
                    end.state() == SingularityRegistry.State.IN_TRANSIT ? "in transit" : "placed");
            source.sendSuccess(() -> Component.literal(line), false);
            n++;
        }
        if (n == 0) {
            source.sendSuccess(() -> Component.literal("No singularities in pads"), false);
        }
        return n;
    }
}
