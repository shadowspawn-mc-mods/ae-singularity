package io.github.myrddraall.mcsingularity.ae;

import java.util.Arrays;

import appeng.menu.guisync.PacketWritable;
import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * Everything the pad screen's tooltips show about one pad, synced as one value: energy and its
 * parts, charge rates, cards, cooldowns and costs, each with its value before upgrades.
 */
public record PadStats(double[] v) implements PacketWritable {
    // Indexes into the value array.
    private static final int CREATIVE = 0, STORED = 1, MAX = 2, INTERNAL = 3, INTERNAL_MAX = 4,
            INTERNAL_RATE = 5, CELLS = 6, MAX_CELLS = 7, BASE_CELLS = 8, CELL_KIND = 9, CELLS_CHARGE = 10,
            CELLS_MAX = 11, CELL_RATE = 12, PARALLEL = 13, CELLS_RATE = 14, ACCELERATION = 15, ENERGY_CARDS = 16,
            CAPACITY = 17, EQUAL_DISTRIBUTION = 18, SCAN_BASE = 19, SCAN = 20, SEND_BASE = 21, SEND = 22,
            SCAN_COST = 23, SEND_COST = 24, RECEIVE_COST = 25, SCAN_COST_BASE = 26, SEND_COST_BASE = 27,
            RECEIVE_COST_BASE = 28, SPEED_PERCENT = 29, ENERGY_PERCENT = 30, COOLDOWN_PERCENT = 31, UNIT_RATE = 32, MAX_RATE = 33,
            AREA_DISTANCE = 34, SWAP_COST = 35, SWAP_COST_BASE = 36, SWAP = 37, SWAP_BASE = 38,
            COUNT = 39;

    public static final PadStats EMPTY = new PadStats(new double[COUNT]);

    /** Read from a packet: AE2 builds synced values with this constructor. */
    public PadStats(RegistryFriendlyByteBuf buf) {
        this(read(buf));
    }

    private static double[] read(RegistryFriendlyByteBuf buf) {
        int n = buf.readVarInt();
        var values = new double[COUNT];
        for (int i = 0; i < n; i++) {
            double d = buf.readDouble();
            if (i < COUNT) {
                values[i] = d;
            }
        }
        return values;
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(v.length);
        for (double d : v) {
            buf.writeDouble(d);
        }
    }

    /** By content, so AE2 only resends when a value changed. */
    @Override
    public boolean equals(Object o) {
        return o instanceof PadStats other && Arrays.equals(v, other.v);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(v);
    }

    // ---- Reading -------------------------------------------------------------------------------

    public boolean creative() { return v[CREATIVE] != 0; }
    public double stored() { return v[STORED]; }
    public double max() { return v[MAX]; }
    public double internal() { return v[INTERNAL]; }
    public double internalMax() { return v[INTERNAL_MAX]; }
    /** AE/t the whole pad (buffer and cells together) is charging at now (0 when full). */
    public double internalRate() { return v[INTERNAL_RATE]; }
    public int cells() { return (int) v[CELLS]; }
    public int maxCells() { return (int) v[MAX_CELLS]; }
    public int baseCells() { return (int) v[BASE_CELLS]; }
    /** 0 none, 1 Energy Cell, 2 Dense Energy Cell, 3 Creative Energy Cell. */
    public int cellKind() { return (int) v[CELL_KIND]; }
    public double cellsCharge() { return v[CELLS_CHARGE]; }
    public double cellsMax() { return v[CELLS_MAX]; }
    /** AE/t one cell charges at (the buffer counts as one). */
    public double cellRate() { return v[CELL_RATE]; }
    /** Cells charging at once, the buffer included. */
    public int parallel() { return (int) v[PARALLEL]; }
    /** AE/t the cells are charging at now (0 when full). */
    public double cellsRate() { return v[CELLS_RATE]; }
    public double chargeRate() { return internalRate(); } // the whole pad: buffer and cells charge as one
    /** AE/t one charging stream gets: a cell's rate, or the buffer's own with no cells. */
    public double unitRate() { return v[UNIT_RATE]; }
    /** AE/t the pad charges at with the buffer and every cell charging. */
    public double maxRate() { return v[MAX_RATE]; }
    /** Blocks the area is pushed out from the pad face (one per Wireless Booster). */
    public int areaDistance() { return (int) v[AREA_DISTANCE]; }
    public int accelerationCards() { return (int) v[ACCELERATION]; }
    public int energyCards() { return (int) v[ENERGY_CARDS]; }
    public int capacityCards() { return (int) v[CAPACITY]; }
    public int equalDistributionCards() { return (int) v[EQUAL_DISTRIBUTION]; }
    public int scanCooldownBase() { return (int) v[SCAN_BASE]; }
    public int scanCooldown() { return (int) v[SCAN]; }
    public int sendCooldownBase() { return (int) v[SEND_BASE]; }
    public int sendCooldown() { return (int) v[SEND]; }
    public long scanCost() { return (long) v[SCAN_COST]; }
    public long sendCost() { return (long) v[SEND_COST]; }
    /** Spatial swap: this pad's cost and cooldown, for the cube it would swap with its partner. */
    public long swapCost() { return (long) v[SWAP_COST]; }
    public long swapCostBase() { return (long) v[SWAP_COST_BASE]; }
    public int swapCooldown() { return (int) v[SWAP]; }
    public int swapCooldownBase() { return (int) v[SWAP_BASE]; }
    public long receiveCost() { return (long) v[RECEIVE_COST]; }
    public long scanCostBase() { return (long) v[SCAN_COST_BASE]; }
    public long sendCostBase() { return (long) v[SEND_COST_BASE]; }
    public long receiveCostBase() { return (long) v[RECEIVE_COST_BASE]; }
    /** Acceleration Card surcharge on scans and sends, in percent. */
    public int speedPercent() { return (int) v[SPEED_PERCENT]; }
    /** Energy Card discount on everything, in percent. */
    public int energyPercent() { return (int) v[ENERGY_PERCENT]; }
    /** Acceleration Card cooldown reduction, in percent. */
    public int cooldownPercent() { return (int) v[COOLDOWN_PERCENT]; }

    // ---- Building ------------------------------------------------------------------------------

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final double[] v = new double[COUNT];

        private Builder set(int i, double value) {
            v[i] = Double.isFinite(value) ? value : (value > 0 ? Double.MAX_VALUE : 0);
            return this;
        }

        public Builder creative(boolean b) { return set(CREATIVE, b ? 1 : 0); }
        public Builder energy(double stored, double max) { return set(STORED, stored).set(MAX, max); }
        public Builder internal(double charge, double max, double rate) {
            return set(INTERNAL, charge).set(INTERNAL_MAX, max).set(INTERNAL_RATE, rate);
        }
        public Builder cells(int count, int max, int base, int kind) {
            return set(CELLS, count).set(MAX_CELLS, max).set(BASE_CELLS, base).set(CELL_KIND, kind);
        }
        public Builder cellsEnergy(double charge, double max, double perCell, int parallel, double rate) {
            return set(CELLS_CHARGE, charge).set(CELLS_MAX, max).set(CELL_RATE, perCell).set(PARALLEL, parallel)
                    .set(CELLS_RATE, rate);
        }
        public Builder cards(int acceleration, int energy, int capacity, int equalDistribution) {
            return set(ACCELERATION, acceleration).set(ENERGY_CARDS, energy).set(CAPACITY, capacity)
                    .set(EQUAL_DISTRIBUTION, equalDistribution);
        }
        public Builder cooldowns(int scanBase, int scan, int sendBase, int send) {
            return set(SCAN_BASE, scanBase).set(SCAN, scan).set(SEND_BASE, sendBase).set(SEND, send);
        }
        public Builder costs(long scan, long send, long receive, long scanBase, long sendBase, long receiveBase) {
            return set(SCAN_COST, scan).set(SEND_COST, send).set(RECEIVE_COST, receive).set(SCAN_COST_BASE, scanBase)
                    .set(SEND_COST_BASE, sendBase).set(RECEIVE_COST_BASE, receiveBase);
        }
        public Builder rates(double unit, double max) {
            return set(UNIT_RATE, unit).set(MAX_RATE, max);
        }
        public Builder swap(long cost, long costBase, int cooldownBase, int cooldown) {
            return set(SWAP_COST, cost).set(SWAP_COST_BASE, costBase).set(SWAP_BASE, cooldownBase).set(SWAP, cooldown);
        }
        public Builder area(int distance) {
            return set(AREA_DISTANCE, distance);
        }
        public Builder percents(int speed, int energy, int cooldown) {
            return set(SPEED_PERCENT, speed).set(ENERGY_PERCENT, energy).set(COOLDOWN_PERCENT, cooldown);
        }

        public PadStats build() {
            return new PadStats(v.clone());
        }
    }
}
