package io.github.myrddraall.mcsingularity.ae;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridServiceProvider;
import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.core.LinkMode;
import io.github.myrddraall.mcsingularity.core.LinkRules;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.transfer.EntityTransfer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/**
 * One instance per ME grid. Tracks the teleporter pads on the grid and links the two pads that
 * hold the same entangled singularity pair. Grids joined by a Quantum Network Bridge are a single
 * grid, so pairs link across quantum rings with no extra work.
 */
public final class PadGridService implements IGridServiceProvider {
    private final Set<TeleporterPadPart> pads = new LinkedHashSet<>();

    public PadGridService(IGrid grid) {
    }

    @Override
    public void addNode(IGridNode node, @Nullable CompoundTag savedData) {
        if (node.getOwner() instanceof TeleporterPadPart pad) {
            pads.add(pad);
        }
    }

    @Override
    public void removeNode(IGridNode node) {
        if (node.getOwner() instanceof TeleporterPadPart pad) {
            pads.remove(pad);
            pad.setStatus(PadStatus.OFFLINE);
            for (var other : pads) {
                if (other.getPartner() == pad) {
                    other.setPartner(null);
                }
            }
        }
    }

    @Override
    public void onServerEndTick() {
        Map<Long, List<TeleporterPadPart>> byFrequency = new LinkedHashMap<>();
        for (var pad : pads) {
            pad.tickCooldown();
            if (!pad.isOnline()) {
                pad.setStatus(PadStatus.OFFLINE);
                continue;
            }
            long freq = pad.getFrequency();
            if (freq == 0) {
                pad.setStatus(PadStatus.NO_SINGULARITY);
                continue;
            }
            byFrequency.computeIfAbsent(freq, f -> new ArrayList<>(2)).add(pad);
        }

        for (var group : byFrequency.values()) {
            if (group.size() == 1) {
                group.getFirst().setStatus(PadStatus.PARTNER_MISSING);
            } else if (group.size() > 2) {
                group.forEach(p -> p.setStatus(PadStatus.ERROR_FULL));
            } else {
                tickPair(group.get(0), group.get(1));
            }
        }
    }

    private void tickPair(TeleporterPadPart a, TeleporterPadPart b) {
        if (!(a.getLevel() instanceof ServerLevel levelA) || !(b.getLevel() instanceof ServerLevel levelB)) {
            return;
        }
        a.setPartner(b);
        b.setPartner(a);
        if (levelA != levelB) {
            a.setStatus(PadStatus.DIFFERENT_DIMENSION);
            b.setStatus(PadStatus.DIFFERENT_DIMENSION);
            return;
        }
        var mode = LinkRules.resolve(a.getPadMode(), b.getPadMode());
        if (mode == LinkMode.NONE) {
            a.setStatus(PadStatus.NO_LINK_MODE);
            b.setStatus(PadStatus.NO_LINK_MODE);
            return;
        }
        a.setStatus(PadStatus.LINKED);
        b.setStatus(PadStatus.LINKED);

        try {
            switch (mode) {
                case ENTITY_ONEWAY_TO_B -> trySend(a, b);
                case ENTITY_ONEWAY_TO_A -> trySend(b, a);
                case ENTITY_TWOWAY -> {
                    if (a.canSend() && b.canSend() && a.canReceive() && b.canReceive()) {
                        trySwap(a, b);
                    } else if (a.canSend() && b.canReceive()) {
                        trySend(a, b);
                    } else if (b.canSend() && a.canReceive()) {
                        trySend(b, a);
                    }
                }
                // Spatial swap is Phase 5. Until then a spatial pair does nothing.
                case SPATIAL_TWOWAY, NONE -> {
                }
            }
        } finally {
            a.clearPendingPulse();
            b.clearPendingPulse();
        }
    }

    /** One-way: entities in {@code from}'s area go to {@code to}. Area size is the sender's range. */
    private void trySend(TeleporterPadPart from, TeleporterPadPart to) {
        if (!from.canSend() || !to.canReceive()) {
            return;
        }
        int range = from.getRange();
        long[] cost = costFor(from, to, LinkMode.ENTITY_ONEWAY_TO_B);
        if (!from.canPay(cost[0]) || !to.canPay(cost[1])) {
            return;
        }
        var src = from.getArea(range);
        var found = EntityTransfer.scan((ServerLevel) from.getLevel(), src);
        if (found.isEmpty()) {
            from.startCooldown(Config.SCAN_COOLDOWN.get());
            return;
        }
        EntityTransfer.move(found, src, (ServerLevel) to.getLevel(), to.getArea(range));
        from.pay(cost[0]);
        to.pay(cost[1]);
        from.startCooldown(cooldown(Config.SEND_COOLDOWN.get(), from));
        to.startCooldown(cooldown(Config.RECEIVE_COOLDOWN.get(), to));
    }

    /** Two-way: both areas are scanned first, then each side's entities go to the other. */
    private void trySwap(TeleporterPadPart a, TeleporterPadPart b) {
        long[] cost = costFor(a, b, LinkMode.ENTITY_TWOWAY);
        if (!a.canPay(cost[0]) || !b.canPay(cost[1])) {
            return;
        }
        var level = (ServerLevel) a.getLevel();
        var srcA = a.getArea(a.getRange());
        var srcB = b.getArea(b.getRange());
        var foundA = EntityTransfer.scan(level, srcA);
        var foundB = EntityTransfer.scan(level, srcB);
        if (foundA.isEmpty() && foundB.isEmpty()) {
            int scan = Config.SCAN_COOLDOWN.get();
            a.startCooldown(scan);
            b.startCooldown(scan);
            return;
        }
        // Each side's entities land in an area the size of their own pad's range.
        EntityTransfer.move(foundA, srcA, level, b.getArea(a.getRange()));
        EntityTransfer.move(foundB, srcB, level, a.getArea(b.getRange()));
        a.pay(cost[0]);
        b.pay(cost[1]);
        a.startCooldown(cooldown(Config.SEND_COOLDOWN.get(), a));
        b.startCooldown(cooldown(Config.SEND_COOLDOWN.get(), b));
    }

    /**
     * Cost as [sender, receiver] for {@code ENTITY_ONEWAY_TO_B} (first is the sender), or [a, b] for
     * {@code ENTITY_TWOWAY}. A one-way move on a two-way link is charged the one-way price.
     */
    private static long[] costFor(TeleporterPadPart first, TeleporterPadPart second, LinkMode mode) {
        var costs = new LinkRules.Costs(Config.SEND_COST.get(), Config.RECEIVE_COST.get(),
                Config.SPATIAL_SWAP_COST.get(), Config.COST_REDUCTION_PER_CARD.get());
        return LinkRules.operationCost(mode, first.getRange(), second.getRange(),
                first.getEnergyCards(), second.getEnergyCards(), costs);
    }

    private static int cooldown(int base, TeleporterPadPart pad) {
        return LinkRules.cooldown(base, pad.getAccelerationCards(), Config.COOLDOWN_REDUCTION_PER_CARD.get());
    }
}
