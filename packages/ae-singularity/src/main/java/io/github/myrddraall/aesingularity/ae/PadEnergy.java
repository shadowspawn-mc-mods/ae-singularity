package io.github.myrddraall.aesingularity.ae;

import java.util.function.IntSupplier;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.energy.IEnergyService;
import appeng.core.definitions.AEBlocks;
import io.github.myrddraall.aesingularity.Config;
import io.github.myrddraall.aesingularity.core.LinkRules;
import net.minecraft.nbt.CompoundTag;

/**
 * A pad's energy: an internal buffer plus the cells in its energy slot, charged and drained as one pool. The buffer
 * is one more cell of the inserted kind (same size and rate); with no cells it has its own size and rate. A Creative
 * Energy Cell makes the pad infinite.
 * <p>
 * A stack of cells shares one charge value (they only stack at the same charge), so each AE2 call below works per
 * cell and the totals are scaled by the stack size.
 */
final class PadEnergy {
    /** The pad's energy slot. */
    private final InternalInventory slot;
    /** Equal Distribution Cards installed: each charges one more cell at once. */
    private final IntSupplier equalDistributionCards;
    private double internalCharge;

    PadEnergy(InternalInventory slot, IntSupplier equalDistributionCards) {
        this.slot = slot;
        this.equalDistributionCards = equalDistributionCards;
    }

    boolean hasCreativeCell() {
        return AEBlocks.CREATIVE_ENERGY_CELL.is(slot.getStackInSlot(0));
    }

    /** Cells in the slot (none counted for a creative cell). */
    int cells() {
        return hasCreativeCell() ? 0 : slot.getStackInSlot(0).getCount();
    }

    double internalCharge() {
        return internalCharge;
    }

    double internalMax() {
        var stack = slot.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty() && !hasCreativeCell()
                ? ps.getAEMaxPower(stack) : Config.INTERNAL_BUFFER.get();
    }

    double externalCharge() {
        var stack = slot.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAECurrentPower(stack) * stack.getCount() : 0;
    }

    double externalMax() {
        var stack = slot.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAEMaxPower(stack) * stack.getCount() : 0;
    }

    double stored() {
        return hasCreativeCell() ? Double.MAX_VALUE : internalCharge + externalCharge();
    }

    double max() {
        return hasCreativeCell() ? Double.MAX_VALUE : internalMax() + externalMax();
    }

    boolean canPay(long cost) {
        return hasCreativeCell() || stored() >= cost;
    }

    /** Takes {@code cost} from the buffer and the cells in proportion to what each holds, so they drain evenly. */
    void pay(long cost) {
        if (hasCreativeCell() || cost <= 0) {
            return;
        }
        double stored = stored();
        double remaining = cost;
        var stack = slot.getStackInSlot(0);
        if (stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty() && stored > 0) {
            int cells = stack.getCount();
            double fromCells = cost * externalCharge() / stored;
            remaining -= ps.extractAEPower(stack, fromCells / cells, Actionable.MODULATE) * cells;
        }
        if (remaining > 0) {
            double fromBuffer = Math.min(remaining, internalCharge);
            internalCharge -= fromBuffer;
            remaining -= fromBuffer;
        }
        if (remaining > 0 && stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty()) {
            ps.extractAEPower(stack, remaining / stack.getCount(), Actionable.MODULATE); // rounding
        }
    }

    /** The cells changed: the buffer is sized like them, so taking cells out can shrink it. */
    void cellsChanged() {
        internalCharge = Math.min(internalCharge, internalMax());
    }

    /** AE per tick one inserted cell charges at (AE2's own rates), or 0 with no cells. */
    private double cellRate() {
        var stack = slot.getStackInSlot(0);
        if (AEBlocks.DENSE_ENERGY_CELL.is(stack)) {
            return Config.DENSE_ENERGY_CELL_CHARGE_RATE.get();
        }
        if (AEBlocks.ENERGY_CELL.is(stack)) {
            return Config.ENERGY_CELL_CHARGE_RATE.get();
        }
        return 0;
    }

    /** One cell's rate: the inserted cells' rate, or the buffer's own rate with no cells. */
    double unitRate() {
        double cell = cellRate();
        return cell > 0 ? cell : Config.CHARGE_RATE.get();
    }

    /**
     * How many cells charge at once, the buffer counting as one: one by default, and each Equal Distribution Card adds
     * one more.
     */
    int chargingCells() {
        return LinkRules.parallelCells(1 + cells(), equalDistributionCards.getAsInt());
    }

    /** AE per tick the buffer and the cells draw together while not full. */
    double maxChargeRate() {
        return unitRate() * chargingCells();
    }

    /** AE drawn from the grid per tick while charging: the internal buffer and the cells, if not full. */
    double chargeRate() {
        return isFull() ? 0 : maxChargeRate();
    }

    boolean isFull() {
        return hasCreativeCell() || (internalCharge >= internalMax() && externalCharge() >= externalMax());
    }

    /**
     * Draws up to {@code ticks} ticks' worth of charge from the grid. The buffer and the cells charge as one pool, each
     * share in proportion to its room, so they fill evenly.
     */
    void charge(IEnergyService grid, int ticks) {
        double roomInternal = Math.max(0, internalMax() - internalCharge);
        double roomCells = Math.max(0, externalMax() - externalCharge());
        double want = Math.min(maxChargeRate() * ticks, roomInternal + roomCells);
        if (want <= 0) {
            return;
        }
        double got = grid.extractAEPower(want, Actionable.MODULATE, PowerMultiplier.CONFIG);
        double toInternal = Math.min(roomInternal, got * roomInternal / (roomInternal + roomCells));
        internalCharge += toInternal;
        double leftover = got - toInternal;
        var stack = slot.getStackInSlot(0);
        if (leftover > 0 && stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty()) {
            int cells = stack.getCount();
            leftover = ps.injectAEPower(stack, leftover / cells, Actionable.MODULATE) * cells;
        }
        if (leftover > 0) {
            grid.injectPower(leftover, Actionable.MODULATE); // rounding: give it back
        }
    }

    /** The energy part of the screen's numbers. {@code online}: whether the pad can charge now. */
    void addTo(PadStats.Builder b, boolean online) {
        boolean creative = hasCreativeCell();
        b.creative(creative).energy(stored(), max());
        b.internal(creative ? 0 : internalCharge, internalMax()).chargeRate(online ? chargeRate() : 0);
        b.cellsEnergy(creative ? 0 : externalCharge(), creative ? 0 : externalMax(), creative ? 0 : chargingCells());
        if (!creative) {
            b.rates(unitRate(), maxChargeRate());
        }
    }

    void readFromNBT(CompoundTag data) {
        internalCharge = data.getDouble("internalCharge");
    }

    void writeToNBT(CompoundTag data) {
        data.putDouble("internalCharge", internalCharge);
    }
}
