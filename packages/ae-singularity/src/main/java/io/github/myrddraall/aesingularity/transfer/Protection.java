package io.github.myrddraall.aesingularity.transfer;

import java.util.HashMap;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.util.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Whether a pad's owner may change a place: spawn protection, the world border, and claim or protection mods. Checked
 * the way AE2's own tools do it (the Matter Cannon): {@code mayInteract}, then a block break event for a fake player
 * with the owner's id (AE2's default fake player when the pad has no owner). A pad moves a block or an entity only
 * where its owner could have broken the block itself.
 */
public final class Protection {
    /** Everything allowed: for tests and callers that do their own checks. */
    public static final Predicate<BlockPos> ANYWHERE = pos -> true;

    private Protection() {
    }

    /** A check for one transfer: each position is asked once, then remembered. */
    public static Predicate<BlockPos> of(ServerLevel level, @Nullable UUID owner) {
        var player = Platform.getFakePlayer(level, owner);
        var known = new HashMap<BlockPos, Boolean>();
        return pos -> known.computeIfAbsent(pos.immutable(), p -> level.mayInteract(player, p)
                && !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, p, level.getBlockState(p), player))
                        .isCanceled());
    }
}
