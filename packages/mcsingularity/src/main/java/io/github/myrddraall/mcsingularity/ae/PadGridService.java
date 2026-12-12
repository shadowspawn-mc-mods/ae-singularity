package io.github.myrddraall.mcsingularity.ae;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridServiceProvider;
import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.LinkMode;
import io.github.myrddraall.mcsingularity.core.LinkRules;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.core.Vec3d;
import io.github.myrddraall.mcsingularity.transfer.EntityTransfer;
import io.github.myrddraall.mcsingularity.transfer.Protection;
import io.github.myrddraall.mcsingularity.transfer.ShipReach;
import io.github.myrddraall.mcsingularity.transfer.SpatialSwap;
import io.github.myrddraall.mcsingularity.transfer.TeleportSickness;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * One instance per ME grid. Tracks the teleporter pads on the grid and links the two pads that
 * hold the same entangled singularity pair. Grids joined by a Quantum Network Bridge are a single
 * grid, so pairs link across quantum rings with no extra work.
 */
public final class PadGridService implements IGridServiceProvider {
    private static final Logger LOG = LogUtils.getLogger();
    private final Set<TeleporterPadPart> pads = new LinkedHashSet<>();

    public PadGridService(IGrid grid) {
    }

    @Override
    public void addNode(IGridNode node, @Nullable CompoundTag savedData) {
        if (node != null && node.getOwner() instanceof TeleporterPadPart pad) {
            pads.add(pad);
        }
    }

    @Override
    public void removeNode(IGridNode node) {
        if (node != null && node.getOwner() instanceof TeleporterPadPart pad) {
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
            pad.updateRedstone();
            // Not attached to a block (being placed or removed), or not a server pad: nothing to do.
            if (pad.getServerLevel() == null) {
                pad.setStatus(PadStatus.OFFLINE);
                continue;
            }
            if (!pad.isOnline()) {
                pad.setStatus(offline(pad));
                continue;
            }
            long freq = pad.getFrequency();
            if (freq == 0) {
                pad.setStatus(PadStatus.NO_SINGULARITY);
                continue;
            }
            byFrequency.computeIfAbsent(freq, f -> new ArrayList<>(2)).add(pad);
        }

        for (var entry : byFrequency.entrySet()) {
            var group = entry.getValue();
            // Copies of a pad (schematics, /clone) can put a third one on another grid, or in an unloaded chunk:
            // count the live pads and the ends the registry knows of.
            var server = group.getFirst().getServerLevel().getServer();
            int count = Math.max(group.size(), Math.max(SingularityRegistry.liveCount(entry.getKey()),
                    SingularityRegistry.endCount(server, entry.getKey())));
            if (count > 2) {
                group.forEach(p -> p.setStatus(PadStatus.ERROR_FULL, count));
            } else if (group.size() == 1) {
                partnerStatus(group.getFirst());
            } else {
                tickPair(group.get(0), group.get(1));
            }
        }
    }

    /** Why an online check failed: the network is starting, has no power, or has no channel for the pad. */
    private static PadStatus offline(TeleporterPadPart pad) {
        var node = pad.getMainNode().getNode();
        if (node == null) {
            return PadStatus.OFFLINE;
        }
        if (!node.hasGridBooted()) {
            return PadStatus.BOOTING;
        }
        if (!node.isPowered()) {
            return PadStatus.NO_POWER;
        }
        return node.meetsChannelRequirements() ? PadStatus.OFFLINE : PadStatus.NO_CHANNEL;
    }

    /** A pad whose partner is not online on this grid: where the partner is instead. */
    private void partnerStatus(TeleporterPadPart pad) {
        var end = SingularityRegistry.partnerOf(pad);
        if (end == null) {
            pad.setStatus(PadStatus.PARTNER_MISSING);
        } else if (end.state() == SingularityRegistry.State.IN_TRANSIT) {
            pad.setStatus(PadStatus.PARTNER_IN_TRANSIT);
        } else {
            var live = SingularityRegistry.livePad(end.id());
            if (live == null) {
                pad.setStatus(PadStatus.PARTNER_UNLOADED);
            } else if (pads.contains(live)) {
                pad.setStatus(PadStatus.PARTNER_OFFLINE, live.getStatus().ordinal());
            } else {
                pad.setStatus(PadStatus.PARTNER_OFF_NETWORK);
            }
        }
    }

    private static void log(String what, TeleporterPadPart from, TeleporterPadPart to, List<Entity> moved) {
        if (LOG.isDebugEnabled() && !moved.isEmpty()) {
            LOG.debug("Pad {} {} -> {}: {}", what, from.getPos(), to.getPos(),
                    moved.stream().map(Entity::getScoreboardName).toList());
        }
    }

    private void tickPair(TeleporterPadPart a, TeleporterPadPart b) {
        var levelA = a.getServerLevel();
        var levelB = b.getServerLevel();
        // An earlier pair's spatial swap this tick can move a pad off the grid.
        if (levelA == null || levelB == null || !pads.contains(a) || !pads.contains(b)) {
            return;
        }
        // The pads may be in different dimensions: a grid can span them through a Quantum Network
        // Bridge. Each pad scans its own level; arrivals land in the partner's.
        a.setPartner(b);
        b.setPartner(a);
        var mode = LinkRules.resolve(a.getPadMode(), b.getPadMode());
        if (mode == LinkMode.NONE) {
            a.setStatus(PadStatus.NO_LINK_MODE);
            b.setStatus(PadStatus.NO_LINK_MODE);
            return;
        }
        if (mode == LinkMode.SPATIAL_TWOWAY) {
            // Settle the status before setting it: a pad set to LINKED and then to INTERFERENCE in one tick
            // would send its lights to clients twice a tick.
            int causes = interference(a, b);
            if (causes != 0) {
                a.setStatus(PadStatus.INTERFERENCE, causes);
                b.setStatus(PadStatus.INTERFERENCE, swapSides(causes));
                return;
            }
        }
        a.setStatus(PadStatus.LINKED);
        b.setStatus(PadStatus.LINKED);

        switch (mode) {
            case ENTITY_ONEWAY_TO_B -> trySend(a, b);
            case ENTITY_ONEWAY_TO_A -> trySend(b, a);
            case ENTITY_TWOWAY -> {
                if (a.canSend() && b.canSend() && a.canReceive() && b.canReceive()
                        && a.canPay(scanCost(a)) && b.canPay(scanCost(b))) {
                    trySwap(a, b);
                } else {
                    // Each side that is ready scans; one whose partner cannot take the arrivals
                    // just takes the scan cooldown. A send puts the sender on cooldown.
                    trySend(a, b);
                    trySend(b, a);
                }
            }
            case SPATIAL_TWOWAY -> {
                if (!trySpatial(a, b)) {
                    trySpatial(b, a);
                }
            }
            case NONE -> {
            }
        }
    }

    /**
     * Spatial interference, as {@code PadStatus.INTERFERE_*} bits from {@code a}'s point of view (0: none): in one
     * level, the two swap areas overlap, {@code a} is in {@code b}'s area, or {@code b} is in {@code a}'s. With a pad
     * on a ship every cell has to be looked up across grids, so that is only redone when a swap could start or once a
     * second (see {@link LinkRules#recheckShipInterference}); in between the pads keep the causes they show.
     */
    private static int interference(TeleporterPadPart a, TeleporterPadPart b) {
        var level = a.getServerLevel();
        if (level != b.getServerLevel()) {
            return 0;
        }
        int range = Math.min(a.getRange(), b.getRange());
        var areaA = a.getArea(range);
        var areaB = b.getArea(range);
        if (areaA == null || areaB == null) {
            return 0;
        }
        if (!a.getSpace().isWorld() || !b.getSpace().isWorld()) {
            boolean blocked = a.getStatus() == PadStatus.INTERFERENCE;
            if (!LinkRules.recheckShipInterference(a.canSend() || b.canSend(), blocked, level.getGameTime())) {
                return blocked ? a.getStatusDetail() : 0;
            }
            // A pad on a ship: its cube is in the ship's grid, so compare the blocks the cells reach.
            return SpatialSwap.interference(level, min(areaA), ShipReach.of(level, a.getPos()), a.getPos(),
                    min(areaB), ShipReach.of(level, b.getPos()), b.getPos(), range);
        }
        int causes = 0;
        if (SpatialSwap.overlaps(min(areaA), min(areaB), range)) {
            causes |= PadStatus.INTERFERE_OVERLAP;
        }
        if (holds(areaB, a)) {
            causes |= PadStatus.INTERFERE_SELF_IN_PARTNER_AREA;
        }
        if (holds(areaA, b)) {
            causes |= PadStatus.INTERFERE_PARTNER_IN_SELF_AREA;
        }
        return causes;
    }

    /** The same causes from the partner's point of view. */
    private static int swapSides(int causes) {
        int self = causes & PadStatus.INTERFERE_SELF_IN_PARTNER_AREA;
        int partner = causes & PadStatus.INTERFERE_PARTNER_IN_SELF_AREA;
        return causes & PadStatus.INTERFERE_OVERLAP | (self != 0 ? PadStatus.INTERFERE_PARTNER_IN_SELF_AREA : 0)
                | (partner != 0 ? PadStatus.INTERFERE_SELF_IN_PARTNER_AREA : 0);
    }

    private static boolean holds(Box area, TeleporterPadPart pad) {
        var pos = pad.getPos();
        return pos != null && area.contains(new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    private static BlockPos min(Box area) {
        return BlockPos.containing(area.minX(), area.minY(), area.minZ());
    }

    /**
     * Spatial: when {@code from} is ready to send (cooldown over, send mode met) and {@code to} can receive, the two
     * areas swap blocks, block entities and entities. The cube is the smaller pad's. Each pad pays the swap cost for
     * it and both take the spatial cooldown. Other pads in the areas move with their blocks. If either cannot pay, nothing moves: {@code from}
     * takes the scan cooldown.
     *
     * @return whether {@code from} was ready, so its partner does not also try this tick
     */
    private boolean trySpatial(TeleporterPadPart from, TeleporterPadPart to) {
        if (!from.canSend()) {
            return false;
        }
        int range = Math.min(from.getRange(), to.getRange());
        var areaFrom = from.getArea(range);
        var areaTo = to.getArea(range);
        if (areaFrom == null || areaTo == null) {
            return true;
        }
        var levelFrom = from.getServerLevel();
        var levelTo = to.getServerLevel();
        var costs = costs();
        int perBlock = Config.SPATIAL_SWAP_COST.get();
        long costFrom = LinkRules.swapCost(costs, perBlock, side(from), range);
        long costTo = LinkRules.swapCost(costs, perBlock, side(to), range);
        if (!to.canReceive() || !from.canPay(costFrom) || !to.canPay(costTo)) {
            from.consumePulse(false);
            from.startCooldown(Config.SCAN_COOLDOWN.get());
            return true;
        }
        from.consumePulse(true);
        to.consumeReceivePulse();
        var arrived = SpatialSwap.swap(levelFrom, min(areaFrom), from.getSpace(), ShipReach.of(levelFrom, from.getPos()),
                Protection.of(levelFrom, from.getOwner()), levelTo, min(areaTo), to.getSpace(),
                ShipReach.of(levelTo, to.getPos()), Protection.of(levelTo, to.getOwner()), range,
                List.of(new SpatialSwap.Slot(levelFrom, from.getPos()), new SpatialSwap.Slot(levelTo, to.getPos())));
        TeleportSickness.apply(arrived);
        log("spatial swap", from, to, arrived);
        from.pay(costFrom);
        to.pay(costTo);
        from.startCooldown(Config.SPATIAL_COOLDOWN.get());
        to.startCooldown(Config.SPATIAL_COOLDOWN.get());
        return true;
    }

    /**
     * One-way: entities in {@code from}'s area go to {@code to}'s, their positions scaled to fit when the sizes
     * differ. A receive-only pad has no area of its own, so its arrivals land in a cube the sender's size.
     * The pads may be in different levels: {@code from} scans its own, arrivals land in {@code to}'s.
     *
     * <p>Whenever the sender is ready and can pay for a scan, it pays and scans once. Entities found
     * are teleported at once: the sender pays the send cost, the receiver the receive cost, and the
     * sender takes the send cooldown (receiving never has a cooldown). A scan that teleports
     * nothing (nothing there, the partner cannot receive, either pad cannot pay, or nothing found has a free,
     * allowed spot to land on) costs only the scan and takes the scan cooldown.
     */
    private void trySend(TeleporterPadPart from, TeleporterPadPart to) {
        if (!from.canSend()) {
            return;
        }
        var src = from.getArea(from.getRange());
        var dst = to.getArea(arrivalRange(from, to));
        long scan = scanCost(from);
        if (src == null || dst == null || !from.canPay(scan)) {
            return; // no energy for a scan: wait until there is
        }
        from.pay(scan);
        var fromSpace = from.getSpace();
        var found = EntityTransfer.scan(from.getServerLevel(), src, fromSpace, kind(from),
                Protection.of(from.getServerLevel(), from.getOwner()));
        long[] cost = LinkRules.transferCosts(costs(), side(from), true, side(to), false);
        var arrived = found.isEmpty() || !to.canReceive() || !from.canPay(cost[0]) || !to.canPay(cost[1])
                ? List.<Entity>of()
                : EntityTransfer.move(found, src, fromSpace, to.getServerLevel(), dst, to.getSpace(),
                        Protection.of(to.getServerLevel(), to.getOwner()));
        if (arrived.isEmpty()) {
            from.consumePulse(false);
            from.startCooldown(Config.SCAN_COOLDOWN.get());
            return;
        }
        from.consumePulse(true);
        to.consumeReceivePulse();
        TeleportSickness.apply(arrived);
        log("send", from, to, arrived);
        from.pay(cost[0]);
        to.pay(cost[1]);
        from.startCooldown(Config.SEND_COOLDOWN.get());
        to.flash(from.getCooldownMax()); // arrivals: fades with the sender
    }

    /** What a pad's scan looks for: only items for a storage component, else every entity. */
    private static EntityTransfer.Kind kind(TeleporterPadPart pad) {
        return pad.getPadMode().sendsOnlyItems ? EntityTransfer.Kind.ITEMS : EntityTransfer.Kind.ENTITY;
    }

    /**
     * Two-way: both pads pay for and run their scans, then each side's entities go to the other.
     * A pad whose scan found something pays the send cost and takes the send cooldown; a pad that
     * gets arrivals pays the receive cost. So if both scans found something, both pay scan, send
     * and receive. If nothing is found, either pad cannot pay, or nothing found can land, both pay only their
     * scans and take the scan cooldown. An entity in both areas (they overlap) goes from A to B only.
     */
    private void trySwap(TeleporterPadPart a, TeleporterPadPart b) {
        // Each pad's entities land in the other's own area, their positions scaled to fit.
        var srcA = a.getArea(a.getRange());
        var srcB = b.getArea(b.getRange());
        var dstB = srcB;
        var dstA = srcA;
        if (srcA == null || srcB == null) {
            return;
        }
        a.pay(scanCost(a));
        b.pay(scanCost(b));
        var spaceA = a.getSpace();
        var spaceB = b.getSpace();
        var levelA = a.getServerLevel();
        var levelB = b.getServerLevel();
        var allowedA = Protection.of(levelA, a.getOwner());
        var allowedB = Protection.of(levelB, b.getOwner());
        var foundA = EntityTransfer.scan(levelA, srcA, spaceA, kind(a), allowedA);
        var foundB = new ArrayList<>(EntityTransfer.scan(levelB, srcB, spaceB, kind(b), allowedB));
        foundB.removeAll(foundA); // overlapping areas: one move, not there and straight back
        long[] cost = LinkRules.transferCosts(costs(), side(a), !foundA.isEmpty(), side(b), !foundB.isEmpty());
        // Both scans ran first, so A's arrivals at B are not sent straight back.
        boolean pays = a.canPay(cost[0]) && b.canPay(cost[1]);
        var arrivedB = pays ? EntityTransfer.move(foundA, srcA, spaceA, levelB, dstB, spaceB, allowedB) : List.<Entity>of();
        var arrivedA = pays ? EntityTransfer.move(foundB, srcB, spaceB, levelA, dstA, spaceA, allowedA) : List.<Entity>of();
        boolean aSends = !arrivedB.isEmpty();
        boolean bSends = !arrivedA.isEmpty();
        if (!aSends && !bSends) {
            a.consumePulse(false);
            b.consumePulse(false);
            a.startCooldown(Config.SCAN_COOLDOWN.get());
            b.startCooldown(Config.SCAN_COOLDOWN.get());
            return;
        }
        cost = LinkRules.transferCosts(costs(), side(a), aSends, side(b), bSends);
        a.consumePulse(aSends);
        b.consumePulse(bSends);
        if (aSends) {
            b.consumeReceivePulse();
        }
        if (bSends) {
            a.consumeReceivePulse();
        }
        TeleportSickness.apply(arrivedB);
        TeleportSickness.apply(arrivedA);
        log("swap", a, b, arrivedB);
        log("swap", b, a, arrivedA);
        a.pay(cost[0]);
        b.pay(cost[1]);
        a.startCooldown(aSends ? Config.SEND_COOLDOWN.get() : Config.SCAN_COOLDOWN.get());
        b.startCooldown(bSends ? Config.SEND_COOLDOWN.get() : Config.SCAN_COOLDOWN.get());
    }

    static LinkRules.Costs costs() {
        return new LinkRules.Costs(Config.SCAN_COST.get(), Config.SEND_COST.get(), Config.RECEIVE_COST.get(),
                Config.COST_EXPONENT.get(), Config.SPEED_CARD_COST_INCREASE.get(), Config.ENERGY_CARD_DISCOUNT.get());
    }

    static long scanCost(TeleporterPadPart pad) {
        return LinkRules.scanCost(costs(), side(pad));
    }

    static LinkRules.Side side(TeleporterPadPart pad) {
        return new LinkRules.Side(pad.getRange(), pad.getAccelerationCards(), pad.getEnergyCards());
    }

    /** Side of the cube arrivals land in: the receiver's own, or the sender's when the receiver has none. */
    private static int arrivalRange(TeleporterPadPart from, TeleporterPadPart to) {
        return to.getPadMode() == PadMode.RECEIVE_ONLY ? from.getRange() : to.getRange();
    }

    static int cooldown(int base, TeleporterPadPart pad) {
        return LinkRules.cooldown(base, pad.getAccelerationCards(), Config.COOLDOWN_REDUCTION_PER_CARD.get());
    }
}
