package io.github.myrddraall.mcsingularity.ae;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.ids.AEComponents;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartItem;
import appeng.api.parts.IPartModel;
import appeng.core.AppEng;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.items.parts.PartModels;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.parts.PartModel;
import appeng.parts.automation.UpgradeablePart;
import appeng.util.SettingsFrom;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import appeng.util.inv.filter.IAEItemFilter;
import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.core.Box;
import io.github.myrddraall.mcsingularity.core.Face;
import io.github.myrddraall.mcsingularity.core.LinkRules;
import io.github.myrddraall.mcsingularity.core.PadArea;
import io.github.myrddraall.mcsingularity.core.PadActivity;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/**
 * The teleporter pad: an AE2 cable-bus part. Holds one half of an entangled singularity pair;
 * {@link PadGridService} links it to the pad holding the other half on the same grid.
 */
public class TeleporterPadPart extends UpgradeablePart implements IGridTickable, InternalInventoryHost {

    @PartModels
    public static final IPartModel MODEL = new PartModel(AppEng.makeId("part/energy_acceptor"));

    private final AppEngInternalInventory singularityInv = new AppEngInternalInventory(this, 1, 1,
            new SingularityFilter());
    private final AppEngInternalInventory modeInv = new AppEngInternalInventory(this, 1, 1, new ModeFilter());
    private final AppEngInternalInventory energyInv = new AppEngInternalInventory(this, 1, 1, new EnergyCellFilter());

    // Persisted
    private double internalCharge;
    private SendMode sendMode = SendMode.IGNORE;
    private ReceiveMode receiveMode = ReceiveMode.IGNORE;
    private int cooldown;
    private boolean pendingPulse;
    /** The pending pulse already found nothing to send: it lasts only while the signal stays on. */
    private boolean pulseScannedEmpty;
    private boolean lastPowered;

    // Runtime, set by PadGridService each tick
    private PadStatus status = PadStatus.OFFLINE;
    private int cooldownMax = 1;
    /** Ticks until an idle pad scans again; not a cooldown (nothing happened), so not shown or saved. */
    private int scanWait;
    @Nullable
    private TeleporterPadPart partner;

    public TeleporterPadPart(IPartItem<?> partItem) {
        super(partItem);
        getMainNode().setIdlePowerUsage(1.0).addService(IGridTickable.class, this);
    }

    // ---- Identity and capabilities -------------------------------------------------------------

    /** Frequency of the held singularity, or 0 if none. */
    public long getFrequency() {
        var stack = singularityInv.getStackInSlot(0);
        if (!AEItems.QUANTUM_ENTANGLED_SINGULARITY.is(stack)) {
            return 0;
        }
        Long freq = stack.get(AEComponents.ENTANGLED_SINGULARITY_ID);
        return freq == null ? 0 : freq;
    }

    public PadMode getPadMode() {
        var stack = modeInv.getStackInSlot(0);
        if (AEItems.SPATIAL_2_CELL_COMPONENT.is(stack) || AEItems.SPATIAL_16_CELL_COMPONENT.is(stack)
                || AEItems.SPATIAL_128_CELL_COMPONENT.is(stack)) {
            return PadMode.SPATIAL;
        }
        if (AEItems.CELL_COMPONENT_1K.is(stack) || AEItems.CELL_COMPONENT_4K.is(stack)
                || AEItems.CELL_COMPONENT_16K.is(stack) || AEItems.CELL_COMPONENT_64K.is(stack)
                || AEItems.CELL_COMPONENT_256K.is(stack)) {
            return PadMode.ENTITY;
        }
        return PadMode.RECEIVE_ONLY;
    }

    /** Side length of the area cube. */
    public int getRange() {
        var stack = modeInv.getStackInSlot(0);
        if (AEItems.CELL_COMPONENT_4K.is(stack) || AEItems.SPATIAL_16_CELL_COMPONENT.is(stack)) {
            return 3;
        }
        if (AEItems.CELL_COMPONENT_16K.is(stack) || AEItems.SPATIAL_128_CELL_COMPONENT.is(stack)) {
            return 5;
        }
        if (AEItems.CELL_COMPONENT_64K.is(stack)) {
            return 7;
        }
        if (AEItems.CELL_COMPONENT_256K.is(stack)) {
            return 9;
        }
        return 1;
    }

    public int getEnergyCards() {
        return getUpgrades().getInstalledUpgrades(AEItems.ENERGY_CARD);
    }

    public int getAccelerationCards() {
        return getUpgrades().getInstalledUpgrades(AEItems.SPEED_CARD);
    }

    /** The pad's block position, or null while it is not attached to a block. */
    @Nullable
    public BlockPos getPos() {
        var be = getBlockEntity();
        return be == null ? null : be.getBlockPos();
    }

    /** The server level the pad is in, or null on the client or while not attached to a block. */
    @Nullable
    public ServerLevel getServerLevel() {
        var be = getBlockEntity();
        return be != null && be.getLevel() instanceof ServerLevel level ? level : null;
    }

    /** The pad's area of effect, in its own block grid (the world grid for now); null if not placed. */
    @Nullable
    public Box getArea(int range) {
        var pos = getPos();
        var side = getSide();
        if (pos == null || side == null) {
            return null;
        }
        return PadArea.of(pos.getX(), pos.getY(), pos.getZ(), Face.values()[side.get3DDataValue()], range);
    }

    /** Grid online, powered and has a channel. */
    public boolean isOnline() {
        return getMainNode().isActive();
    }

    // ---- Redstone ------------------------------------------------------------------------------

    public boolean canSend() {
        return cooldown <= 0 && scanWait <= 0 && effectiveSendMode().allows(hasRedstoneSignal(), pendingPulse);
    }

    public boolean canReceive() {
        return cooldown <= 0 && effectiveReceiveMode().allows(hasRedstoneSignal());
    }

    /** What sending does right now: NONE for a receive-only pad, else from the effective mode. */
    public PadActivity getSendActivity() {
        if (getPadMode() == PadMode.RECEIVE_ONLY) {
            return PadActivity.NONE;
        }
        return effectiveSendMode().activity(hasRedstoneSignal(), pendingPulse);
    }

    /** What receiving does right now, from the effective mode. */
    public PadActivity getReceiveActivity() {
        return effectiveReceiveMode().activity(hasRedstoneSignal());
    }

    private boolean hasRedstoneSignal() {
        var host = getHost();
        return host != null && host.hasRedstone();
    }

    private void markForSave() {
        var host = getHost();
        if (host != null) {
            host.markForSave();
        }
    }

    @Override
    public boolean canConnectRedstone() {
        return true;
    }

    @Override
    public void onNeighborChanged(BlockGetter level, BlockPos pos, BlockPos neighbor) {
        updateRedstone();
    }

    /**
     * Arms a pulse-mode pad when its redstone signal turns on. Called on neighbour changes and every
     * tick by {@link PadGridService}, so no edge is missed. The pulse stays armed until the pad
     * sends something (see {@link #pulseResult(boolean)}), however long the cooldown takes; the
     * signal must go off and on again to arm it once more. If a scan finds nothing, the pulse
     * keeps scanning only while the signal stays on: a player walking onto a pressure plate
     * presses it before they are over the pad.
     */
    public void updateRedstone() {
        boolean powered = hasRedstoneSignal();
        if (powered && !lastPowered && effectiveSendMode() == SendMode.PULSE) {
            pendingPulse = true;
            pulseScannedEmpty = false;
            markForSave();
        } else if (!powered && lastPowered && pendingPulse && pulseScannedEmpty) {
            pendingPulse = false;
            pulseScannedEmpty = false;
            markForSave();
        }
        if (powered != lastPowered) {
            lastPowered = powered;
            markForSave();
        }
    }

    /**
     * The pad scanned to send. If it sent something the pulse is used up: wait for the next one.
     * If not, the pulse stays armed while the signal stays on.
     */
    /** A pulse is armed and waiting to send. */
    public boolean hasPendingPulse() {
        return pendingPulse;
    }

    public void pulseResult(boolean sent) {
        if (!pendingPulse) {
            return;
        }
        if (sent) {
            pendingPulse = false;
            pulseScannedEmpty = false;
        } else {
            pulseScannedEmpty = true;
        }
        markForSave();
    }

    /** Redstone modes only apply with a Redstone Card installed; without one the pad always runs. */
    public boolean hasRedstoneCard() {
        return getUpgrades().getInstalledUpgrades(AEItems.REDSTONE_CARD) > 0;
    }

    /** The send mode in force: the chosen one with a Redstone Card, else IGNORE (always). */
    public SendMode effectiveSendMode() {
        return hasRedstoneCard() ? sendMode : SendMode.IGNORE;
    }

    /** The receive mode in force: the chosen one with a Redstone Card, else IGNORE (always). */
    public ReceiveMode effectiveReceiveMode() {
        return hasRedstoneCard() ? receiveMode : ReceiveMode.IGNORE;
    }

    /** The chosen send mode, kept while no Redstone Card is installed. */
    public SendMode getSendMode() {
        return sendMode;
    }

    public ReceiveMode getReceiveMode() {
        return receiveMode;
    }

    public void cycleSendMode() {
        var values = SendMode.values();
        sendMode = values[(sendMode.ordinal() + 1) % values.length];
        pendingPulse = false;
        markForSave();
    }

    public void cycleReceiveMode() {
        var values = ReceiveMode.values();
        receiveMode = values[(receiveMode.ordinal() + 1) % values.length];
        markForSave();
    }

    // ---- Cooldown and status -------------------------------------------------------------------

    public void tickCooldown() {
        if (cooldown > 0) {
            cooldown--;
        }
        if (scanWait > 0) {
            scanWait--;
        }
    }

    /** A scan found nothing: wait this long before scanning again. Receiving is not affected. */
    public void waitBeforeNextScan(int ticks) {
        scanWait = ticks;
    }

    public void startCooldown(int ticks) {
        cooldown = ticks;
        cooldownMax = Math.max(1, ticks);
    }

    public int getCooldown() {
        return cooldown;
    }

    public int getCooldownMax() {
        return cooldownMax;
    }

    public PadStatus getStatus() {
        return status;
    }

    public void setStatus(PadStatus status) {
        this.status = status;
        if (status != PadStatus.LINKED && status != PadStatus.NO_LINK_MODE
                && status != PadStatus.DIFFERENT_DIMENSION) {
            partner = null;
        }
    }

    /** The pad holding the other half of the pair, while both are on this grid. */
    @Nullable
    public TeleporterPadPart getPartner() {
        if (partner != null && partner.getBlockEntity() == null) {
            partner = null; // removed from the world without the grid telling us yet
        }
        return partner;
    }

    public void setPartner(@Nullable TeleporterPadPart partner) {
        this.partner = partner;
    }

    // ---- Energy --------------------------------------------------------------------------------

    private boolean hasCreativeCell() {
        return AEBlocks.CREATIVE_ENERGY_CELL.is(energyInv.getStackInSlot(0));
    }

    private double internalMax() {
        return Config.INTERNAL_BUFFER.get();
    }

    private double externalCharge() {
        var stack = energyInv.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAECurrentPower(stack) : 0;
    }

    private double externalMax() {
        var stack = energyInv.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAEMaxPower(stack) : 0;
    }

    public double getStoredEnergy() {
        return hasCreativeCell() ? Double.MAX_VALUE : internalCharge + externalCharge();
    }

    public double getMaxEnergy() {
        return hasCreativeCell() ? Double.MAX_VALUE : internalMax() + externalMax();
    }

    public boolean canPay(long cost) {
        return hasCreativeCell() || getStoredEnergy() >= cost;
    }

    /** Takes {@code cost} from the energy cell first, then the internal buffer. */
    public void pay(long cost) {
        if (hasCreativeCell() || cost <= 0) {
            return;
        }
        double remaining = cost;
        var stack = energyInv.getStackInSlot(0);
        if (stack.getItem() instanceof IAEItemPowerStorage ps) {
            remaining -= ps.extractAEPower(stack, remaining, Actionable.MODULATE);
        }
        if (remaining > 0) {
            internalCharge = Math.max(0, internalCharge - remaining);
        }
        markForSave();
        wakeUp();
    }

    /** AE drawn from the grid per tick while charging. */
    public double getChargeRate() {
        return LinkRules.chargeRate(Config.CHARGE_RATE.get(), getAccelerationCards(),
                Config.COOLDOWN_REDUCTION_PER_CARD.get());
    }

    public boolean isCharging() {
        return isOnline() && !isFull();
    }

    private boolean isFull() {
        return hasCreativeCell() || (internalCharge >= internalMax() && externalCharge() >= externalMax());
    }

    private void wakeUp() {
        getMainNode().ifPresent((grid, node) -> grid.getTickManager().wakeDevice(node));
    }


    @Override
    public TickingRequest getTickingRequest(IGridNode node) {
        return new TickingRequest(1, 20, isFull());
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int ticksSinceLastCall) {
        if (!isOnline() || isFull()) {
            return TickRateModulation.SLEEP;
        }
        var grid = node.getGrid();
        if (grid == null) {
            return TickRateModulation.SLEEP;
        }
        var energy = grid.getEnergyService();
        double budget = getChargeRate() * ticksSinceLastCall;

        double wantInternal = Math.min(budget, internalMax() - internalCharge);
        if (wantInternal > 0) {
            double got = energy.extractAEPower(wantInternal, Actionable.MODULATE, PowerMultiplier.CONFIG);
            internalCharge += got;
            budget -= got;
        }
        var stack = energyInv.getStackInSlot(0);
        if (budget > 0 && stack.getItem() instanceof IAEItemPowerStorage ps) {
            double wantExternal = Math.min(budget, ps.getAEMaxPower(stack) - ps.getAECurrentPower(stack));
            if (wantExternal > 0) {
                double got = energy.extractAEPower(wantExternal, Actionable.MODULATE, PowerMultiplier.CONFIG);
                ps.injectAEPower(stack, got, Actionable.MODULATE);
            }
        }
        markForSave();
        return isFull() ? TickRateModulation.SLEEP : TickRateModulation.URGENT;
    }

    @Override
    protected void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        if (isOnline()) {
            wakeUp();
        }
    }

    // ---- Inventories ---------------------------------------------------------------------------

    public InternalInventory getSingularityInventory() {
        return singularityInv;
    }

    public InternalInventory getModeInventory() {
        return modeInv;
    }

    public InternalInventory getEnergyInventory() {
        return energyInv;
    }

    @Override
    public void saveChangedInventory(AppEngInternalInventory inv) {
        markForSave();
    }

    @Override
    public void onChangeInventory(AppEngInternalInventory inv, int slot) {
        if (inv == energyInv) {
            wakeUp();
        }
    }

    @Override
    protected int getUpgradeSlots() {
        return 5;
    }

    @Override
    public void addAdditionalDrops(List<ItemStack> drops, boolean wrenched) {
        super.addAdditionalDrops(drops, wrenched);
        for (var inv : List.of(singularityInv, modeInv, energyInv)) {
            var stack = inv.getStackInSlot(0);
            if (!stack.isEmpty()) {
                drops.add(stack);
            }
        }
    }

    @Override
    public void clearContent() {
        super.clearContent();
        singularityInv.clear();
        modeInv.clear();
        energyInv.clear();
    }

    // ---- Persistence ---------------------------------------------------------------------------

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        singularityInv.readFromNBT(data, "singularity", registries);
        modeInv.readFromNBT(data, "mode", registries);
        energyInv.readFromNBT(data, "energy", registries);
        internalCharge = data.getDouble("internalCharge");
        sendMode = readEnum(SendMode.class, data.getString("sendMode"), SendMode.IGNORE);
        receiveMode = readEnum(ReceiveMode.class, data.getString("receiveMode"), ReceiveMode.IGNORE);
        cooldown = data.getInt("cooldown");
        pendingPulse = data.getBoolean("pendingPulse");
        pulseScannedEmpty = data.getBoolean("pulseScannedEmpty");
        lastPowered = data.getBoolean("lastPowered");
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        singularityInv.writeToNBT(data, "singularity", registries);
        modeInv.writeToNBT(data, "mode", registries);
        energyInv.writeToNBT(data, "energy", registries);
        data.putDouble("internalCharge", internalCharge);
        data.putString("sendMode", sendMode.name());
        data.putString("receiveMode", receiveMode.name());
        data.putInt("cooldown", cooldown);
        data.putBoolean("pendingPulse", pendingPulse);
        data.putBoolean("pulseScannedEmpty", pulseScannedEmpty);
        data.putBoolean("lastPowered", lastPowered);
    }

    private static <E extends Enum<E>> E readEnum(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    // ---- Memory Card ---------------------------------------------------------------------------

    @Override
    public void exportSettings(SettingsFrom mode, DataComponentMap.Builder builder) {
        super.exportSettings(mode, builder);
        if (mode == SettingsFrom.MEMORY_CARD) {
            builder.set(ModRegistries.EXPORTED_PAD_SETTINGS.get(), new PadSettings(sendMode, receiveMode,
                    itemIn(modeInv), itemIn(energyInv)));
        }
    }

    @Override
    public void importSettings(SettingsFrom mode, DataComponentMap input, @Nullable Player player) {
        super.importSettings(mode, input, player);
        var settings = input.get(ModRegistries.EXPORTED_PAD_SETTINGS.get());
        if (mode != SettingsFrom.MEMORY_CARD || settings == null) {
            return;
        }
        sendMode = settings.sendMode();
        receiveMode = settings.receiveMode();
        pendingPulse = false;
        if (player != null) {
            restoreSlot(modeInv, settings.modeComponent(), player);
            restoreSlot(energyInv, settings.energyCell(), player);
        }
        markForSave();
    }

    private static Optional<Item> itemIn(InternalInventory inv) {
        var stack = inv.getStackInSlot(0);
        return stack.isEmpty() ? Optional.empty() : Optional.of(stack.getItem());
    }

    /**
     * Makes the slot hold {@code wanted} (or nothing), like AE2 does for upgrade cards. In creative
     * the item is created; in survival it is taken from the player's inventory, and the item it
     * replaces goes back to the player. If the player has no matching item, the slot is unchanged.
     */
    private static void restoreSlot(InternalInventory inv, Optional<Item> wanted, Player player) {
        var current = inv.getStackInSlot(0);
        if (wanted.isEmpty() ? current.isEmpty() : current.is(wanted.get())) {
            return;
        }
        ItemStack replacement = ItemStack.EMPTY;
        if (wanted.isPresent()) {
            var item = wanted.get();
            if (player.getAbilities().instabuild) {
                replacement = new ItemStack(item);
            } else {
                var playerInv = player.getInventory();
                for (int i = 0; i < playerInv.getContainerSize(); i++) {
                    if (playerInv.getItem(i).is(item)) {
                        replacement = playerInv.removeItem(i, 1);
                        break;
                    }
                }
                if (replacement.isEmpty()) {
                    return;
                }
            }
        }
        var removed = inv.extractItem(0, Integer.MAX_VALUE, false);
        if (!removed.isEmpty() && !player.getAbilities().instabuild) {
            player.getInventory().placeItemBackInInventory(removed);
        }
        if (!replacement.isEmpty()) {
            inv.insertItem(0, replacement, false);
        }
    }

    // ---- Interaction and rendering -------------------------------------------------------------

    @Override
    public boolean onUseWithoutItem(Player player, Vec3 pos) {
        if (!isClientSide()) {
            MenuOpener.open(TeleporterPadMenu.TYPE, player, MenuLocators.forPart(this));
        }
        return true;
    }

    @Override
    public IPartModel getStaticModels() {
        return MODEL;
    }

    @Override
    public void getBoxes(IPartCollisionHelper bch) {
        bch.addBox(2, 2, 14, 14, 14, 16);
        bch.addBox(4, 4, 12, 12, 12, 14);
    }

    @Override
    public float getCableConnectionLength(appeng.api.util.AECableType cable) {
        return 2;
    }

    // ---- Slot filters --------------------------------------------------------------------------

    private static final class SingularityFilter implements IAEItemFilter {
        @Override
        public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
            return AEItems.QUANTUM_ENTANGLED_SINGULARITY.is(stack)
                    && stack.has(AEComponents.ENTANGLED_SINGULARITY_ID);
        }
    }

    private static final class ModeFilter implements IAEItemFilter {
        @Override
        public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
            return AEItems.CELL_COMPONENT_1K.is(stack) || AEItems.CELL_COMPONENT_4K.is(stack)
                    || AEItems.CELL_COMPONENT_16K.is(stack) || AEItems.CELL_COMPONENT_64K.is(stack)
                    || AEItems.CELL_COMPONENT_256K.is(stack) || AEItems.SPATIAL_2_CELL_COMPONENT.is(stack)
                    || AEItems.SPATIAL_16_CELL_COMPONENT.is(stack) || AEItems.SPATIAL_128_CELL_COMPONENT.is(stack);
        }
    }

    private static final class EnergyCellFilter implements IAEItemFilter {
        @Override
        public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
            return AEBlocks.ENERGY_CELL.is(stack) || AEBlocks.DENSE_ENERGY_CELL.is(stack)
                    || AEBlocks.CREATIVE_ENERGY_CELL.is(stack);
        }
    }
}
