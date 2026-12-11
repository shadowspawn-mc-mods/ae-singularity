package io.github.myrddraall.mcsingularity.ae;

import io.github.myrddraall.mcsingularity.core.Vec3d;
import io.github.myrddraall.mcsingularity.core.PadSpace;
import dev.ryanhcode.sable.companion.SableCompanion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
import io.github.myrddraall.mcsingularity.MCSingularity;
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
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.inventories.ISegmentedInventory;
import appeng.util.Platform;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.network.RegistryFriendlyByteBuf;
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

    private static final ResourceLocation MODEL_BASE = MCSingularity.id("part/teleporter_pad_base");
    @PartModels
    public static final IPartModel MODELS_OFF = new PartModel(MODEL_BASE,
            MCSingularity.id("part/teleporter_pad_off"));
    @PartModels
    public static final IPartModel MODELS_ON = new PartModel(MODEL_BASE, MCSingularity.id("part/teleporter_pad_on"));
    @PartModels
    public static final IPartModel MODELS_LINKED = new PartModel(MODEL_BASE,
            MCSingularity.id("part/teleporter_pad_linked"));

    /** The centre glow of a linked pad between scans. */
    private static final float GLOW_IDLE = 0.35f;

    private final AppEngInternalInventory singularityInv = new AppEngInternalInventory(this, 1, 1,
            new SingularityFilter());
    private final AppEngInternalInventory modeInv = new AppEngInternalInventory(this, 1, 1, new ModeFilter());
    private final AppEngInternalInventory energyInv = new AppEngInternalInventory(this, 1, 1, new EnergyCellFilter());
    /** Replaces AE2's upgrade inventory (see {@link #getUpgrades()}): cards stack in a slot. */
    private final PadUpgradeInventory padUpgrades;

    // Persisted
    private double internalCharge;
    private SendMode sendMode = SendMode.IGNORE;
    private ReceiveMode receiveMode = ReceiveMode.IGNORE;
    private int cooldown;
    /** The cooldown's full length, and the config length it came from before Acceleration Cards (to rescale it). */
    private int cooldownMax = 1;
    private int cooldownBase;
    private boolean pendingPulse;
    private boolean pendingReceivePulse;
    private boolean lastPowered;
    /** Draw the area's outline in the world (toggled from the screen). */
    private boolean showArea;
    /** This end of the pair, for {@link SingularityRegistry}; kept through Create moves. Null without a singularity. */
    @Nullable
    private UUID endId;
    /** What clients were last sent for the outline: shown, side length, offset, side length that swaps. */
    private int syncedOutline = -1;
    /** Client only: the outline to draw, or null. */
    @Nullable
    private Box clientOutline;
    /** Client only: the part of the outline that swaps, when smaller than the outline; else null. */
    @Nullable
    private Box clientActive;
    /** Client only: whether the pad shows its "linked" lights. */
    private boolean clientLinked;
    /** Flashes so far (not saved): each new one tells clients to flash the centre glow. */
    private int flashes;
    /** How long the last flash fades, in ticks. */
    private int flashFade = 1;
    /** Client only: the last flash count seen (-1: none yet), when its flash started and how long it fades. */
    private int clientFlashes = -1;
    private long flashStart;
    private int flashLength;

    // Runtime, set by PadGridService each tick
    private PadStatus status = PadStatus.OFFLINE;
    /** What exactly is wrong, for statuses that need it (see {@link PadStatus}). */
    private int statusDetail;
    /** While a Memory Card's settings go in: AE2 takes every card out and puts them back, so cells must not drop. */
    private boolean importing;
    @Nullable
    private TeleporterPadPart partner;

    public TeleporterPadPart(IPartItem<?> partItem) {
        super(partItem);
        padUpgrades = new PadUpgradeInventory(this, partItem, getUpgradeSlots());
        getMainNode().setIdlePowerUsage(1.0).addService(IGridTickable.class, this);
        updateCellLimit();
    }

    /** The pad's own upgrade inventory, used by its menu, the Memory Card and everything here. */
    @Override
    public IUpgradeInventory getUpgrades() {
        // AE2's constructor asks for upgrades before ours exists; it only needs a placeholder then.
        return padUpgrades != null ? padUpgrades : super.getUpgrades();
    }

    @Override
    public InternalInventory getSubInventory(ResourceLocation id) {
        if (ISegmentedInventory.UPGRADES.equals(id)) {
            return padUpgrades;
        }
        return super.getSubInventory(id);
    }

    // ---- Identity and capabilities -------------------------------------------------------------

    @Nullable
    public UUID getEndId() {
        return endId;
    }

    UUID ensureEndId() {
        if (endId == null) {
            endId = UUID.randomUUID();
            markForSave();
        }
        return endId;
    }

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
        var c = ModeComponents.of(modeInv.getStackInSlot(0));
        return c == null ? PadMode.RECEIVE_ONLY : c.mode();
    }

    /** Side length of the area cube. */
    public int getRange() {
        var c = ModeComponents.of(modeInv.getStackInSlot(0));
        return c == null ? 1 : c.range();
    }

    public int getEnergyCards() {
        return getUpgrades().getInstalledUpgrades(AEItems.ENERGY_CARD);
    }

    /** Blocks the area is pushed away from the pad face: one per Wireless Booster. */
    public int getAreaDistance() {
        return getUpgrades().getInstalledUpgrades(AEItems.WIRELESS_BOOSTER);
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

    /**
     * The pad's block grid: the world's, or a Sable ship's when the pad is on one (through Sable
     * Companion, which answers "not on a ship" when Sable is absent). Asked fresh each time, never
     * cached: ships move.
     */
    public PadSpace getSpace() {
        var level = getServerLevel();
        var pos = getPos();
        if (level == null || pos == null) {
            return PadSpace.WORLD;
        }
        var ship = SableCompanion.INSTANCE.getContaining(level, pos);
        if (ship == null) {
            return PadSpace.WORLD;
        }
        var pose = ship.logicalPose();
        return new PadSpace() {
            @Override
            public Vec3d toWorld(Vec3d local) {
                var w = pose.transformPosition(new Vec3(local.x(), local.y(), local.z()));
                return new Vec3d(w.x, w.y, w.z);
            }

            @Override
            public Vec3d toLocal(Vec3d world) {
                var l = pose.transformPositionInverse(new Vec3(world.x(), world.y(), world.z()));
                return new Vec3d(l.x, l.y, l.z);
            }
        };
    }

    /** The pad's area of effect, in its own block grid (see {@link #getSpace()}); null if not placed. */
    @Nullable
    public Box getArea(int range) {
        var pos = getPos();
        var side = getSide();
        if (pos == null || side == null) {
            return null;
        }
        return PadArea.of(pos.getX(), pos.getY(), pos.getZ(), Face.values()[side.get3DDataValue()], range,
                getAreaDistance());
    }

    /** The player who placed the pad, for protection checks; null if unknown (placed by a machine or a command). */
    @Nullable
    public UUID getOwner() {
        var node = getMainNode().getNode();
        return node == null ? null : node.getOwningPlayerProfileId();
    }

    /** Grid online, powered and has a channel. */
    public boolean isOnline() {
        return getMainNode().isActive();
    }

    // ---- Redstone ------------------------------------------------------------------------------

    public boolean canSend() {
        return cooldown <= 0 && effectiveSendMode().allows(hasRedstoneSignal(), pendingPulse);
    }

    public boolean canReceive() {
        // Receiving never has a cooldown: a pad's cooldown only holds back its own scans.
        return effectiveReceiveMode().allows(hasRedstoneSignal(), pendingReceivePulse);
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
        return effectiveReceiveMode().activity(hasRedstoneSignal(), pendingReceivePulse);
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
     * tick by {@link PadGridService}, so no edge is missed. A send pulse that comes during the
     * pad's cooldown is dropped: it does not fire later, when what was in the area may have moved on. Send
     * on pulse: the next scan uses it up whatever it finds. Scan on pulse: it lasts until something
     * is sent (see {@link #consumePulse(boolean)}). Receive on pulse: it lasts until one send
     * arrives (see {@link #consumeReceivePulse()}). The signal must go off and on again to arm a
     * pulse once more.
     */
    public void updateRedstone() {
        boolean powered = hasRedstoneSignal();
        if (powered && !lastPowered) {
            if (effectiveSendMode().isPulsed() && !pendingPulse && cooldown <= 0) {
                pendingPulse = true;
                markForSave();
            }
            if (effectiveReceiveMode() == ReceiveMode.PULSE && !pendingReceivePulse) {
                pendingReceivePulse = true;
                markForSave();
            }
        }
        if (powered != lastPowered) {
            lastPowered = powered;
            markForSave();
        }
    }

    /**
     * The pad scanned. Send on pulse: the pulse is used up whatever the scan found. Scan on pulse:
     * only once something was sent.
     */
    public void consumePulse(boolean sent) {
        if (pendingPulse && (sent || effectiveSendMode() != SendMode.SCAN_ON_PULSE)) {
            pendingPulse = false;
            markForSave();
        }
    }

    /** A send arrived: a receive-on-pulse pad waits for the next pulse. */
    public void consumeReceivePulse() {
        if (pendingReceivePulse) {
            pendingReceivePulse = false;
            markForSave();
        }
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
        pendingReceivePulse = false;
        markForSave();
    }

    // ---- Cooldown and status -------------------------------------------------------------------

    public void tickCooldown() {
        if (cooldown > 0) {
            cooldown--;
        }
    }

    /**
     * Called on every scan (and swap): starts a cooldown of {@code base} ticks (a config length), shortened by the
     * pad's Acceleration Cards, and flashes the centre glow, fading over it.
     */
    public void startCooldown(int base) {
        cooldownBase = Math.max(0, base);
        cooldownMax = cooldownFor(cooldownBase);
        cooldown = cooldownMax;
        flash(cooldownMax);
    }

    private int cooldownFor(int base) {
        double reduction = Config.SPEC.isLoaded() ? Config.COOLDOWN_REDUCTION_PER_CARD.get() : 0;
        return LinkRules.cooldown(base, getAccelerationCards(), reduction);
    }

    /** Acceleration Cards changed: a running cooldown keeps the share of it that is left, of the new length. */
    private void rescaleCooldown() {
        if (cooldownBase <= 0 || cooldownMax <= 0) {
            return;
        }
        int max = cooldownFor(cooldownBase);
        if (max != cooldownMax) {
            if (cooldown > 0) {
                cooldown = Math.max(1, (int) Math.round(cooldown * (double) max / cooldownMax));
            }
            cooldownMax = max;
            markForSave();
        }
    }

    /** Flashes the centre glow on clients (a scan, or entities arriving); it fades over {@code fadeTicks}. */
    public void flash(int fadeTicks) {
        flashes++;
        flashFade = Math.max(1, fadeTicks);
        if (getHost() != null) {
            getHost().markForUpdate();
        }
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

    public int getStatusDetail() {
        return statusDetail;
    }

    public void setStatus(PadStatus status) {
        setStatus(status, 0);
    }

    public void setStatus(PadStatus status, int detail) {
        boolean relight = (status == PadStatus.LINKED) != (this.status == PadStatus.LINKED);
        this.status = status;
        if (relight && !isClientSide() && getHost() != null) {
            getHost().markForUpdate(); // the "linked" lights
        }
        this.statusDetail = detail;
        if (status != PadStatus.LINKED && status != PadStatus.NO_LINK_MODE && status != PadStatus.INTERFERENCE) {
            partner = null;
        }
        syncOutline(); // the partner's size sets how much of a spatial area swaps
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

    /** The internal buffer is one more cell of the inserted kind; with no cells it has its own size. */
    private double internalMax() {
        var stack = energyInv.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty() && !hasCreativeCell()
                ? ps.getAEMaxPower(stack) : Config.INTERNAL_BUFFER.get();
    }

    // A stack of cells shares one charge value (they only stack at the same charge), so each AE2
    // call below works per cell and the totals are scaled by the stack size.

    private double externalCharge() {
        var stack = energyInv.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAECurrentPower(stack) * stack.getCount() : 0;
    }

    private double externalMax() {
        var stack = energyInv.getStackInSlot(0);
        return stack.getItem() instanceof IAEItemPowerStorage ps ? ps.getAEMaxPower(stack) * stack.getCount() : 0;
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

    /** Takes {@code cost} from the buffer and the cells in proportion to what each holds, so they drain evenly. */
    public void pay(long cost) {
        if (hasCreativeCell() || cost <= 0) {
            return;
        }
        double stored = getStoredEnergy();
        double remaining = cost;
        var stack = energyInv.getStackInSlot(0);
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
        markForSave();
        wakeUp();
    }

    /** AE per tick one inserted cell charges at (AE2's own rates), or 0 with no cells. */
    private double cellRate() {
        var stack = energyInv.getStackInSlot(0);
        if (AEBlocks.DENSE_ENERGY_CELL.is(stack)) {
            return Config.DENSE_ENERGY_CELL_CHARGE_RATE.get();
        }
        if (AEBlocks.ENERGY_CELL.is(stack)) {
            return Config.ENERGY_CELL_CHARGE_RATE.get();
        }
        return 0;
    }

    /** One cell's rate: the inserted cells' rate, or the buffer's own rate with no cells. */
    private double unitRate() {
        double cell = cellRate();
        return cell > 0 ? cell : Config.CHARGE_RATE.get();
    }

    /**
     * How many cells charge at once, the buffer counting as one: one by default, and each Equal
     * Distribution Card adds one more.
     */
    private int chargingCells() {
        int cells = hasCreativeCell() ? 0 : energyInv.getStackInSlot(0).getCount();
        return LinkRules.parallelCells(1 + cells, getUpgrades().getInstalledUpgrades(AEItems.EQUAL_DISTRIBUTION_CARD));
    }

    /** AE per tick the buffer and the cells draw together while not full. */
    private double maxChargeRate() {
        return unitRate() * chargingCells();
    }

    /**
     * What the pad screen shows about this pad. Receive cost is for arrivals from {@code partner}'s
     * area, or from an area this pad's size with no partner.
     */
    public PadStats getStats(@Nullable TeleporterPadPart partner) {
        var b = PadStats.builder();
        boolean creative = hasCreativeCell();
        boolean online = isOnline();
        var stack = energyInv.getStackInSlot(0);
        int kind = AEBlocks.CREATIVE_ENERGY_CELL.is(stack) ? 3 : AEBlocks.DENSE_ENERGY_CELL.is(stack) ? 2
                : AEBlocks.ENERGY_CELL.is(stack) ? 1 : 0;
        var upgrades = getUpgrades();
        int accel = getAccelerationCards();
        int energyCards = getEnergyCards();
        int capacity = upgrades.getInstalledUpgrades(AEItems.CAPACITY_CARD);
        int equal = upgrades.getInstalledUpgrades(AEItems.EQUAL_DISTRIBUTION_CARD);
        int cells = creative ? 0 : stack.getCount();

        b.creative(creative).energy(getStoredEnergy(), getMaxEnergy());
        b.internal(creative ? 0 : internalCharge, internalMax(), creative || !online ? 0 : getChargeRate());
        b.cells(cells, getMaxEnergyCells(), Config.SPEC.isLoaded() ? Config.BASE_ENERGY_CELLS.get() : 1, kind);
        b.cellsEnergy(creative ? 0 : externalCharge(), creative ? 0 : externalMax(), unitRate(),
                creative ? 0 : chargingCells(), 0);
        b.cards(accel, energyCards, capacity, equal);
        b.area(getAreaDistance());
        if (!creative) {
            b.rates(unitRate(), maxChargeRate());
        }

        if (Config.SPEC.isLoaded()) {
            int scan = Config.SCAN_COOLDOWN.get();
            int send = Config.SEND_COOLDOWN.get();
            b.cooldowns(scan, PadGridService.cooldown(scan, this), send, PadGridService.cooldown(send, this));
            var costs = PadGridService.costs();
            var me = PadGridService.side(this);
            var plain = new LinkRules.Side(getRange(), 0, 0);
            int senderRange = partner != null ? partner.getRange() : getRange();
            var sender = new LinkRules.Side(senderRange, 0, 0);
            b.costs(LinkRules.scanCost(costs, me),
                    LinkRules.transferCosts(costs, me, true, plain, false)[0],
                    LinkRules.transferCosts(costs, sender, true, me, false)[1],
                    LinkRules.scanCost(costs, plain),
                    LinkRules.transferCosts(costs, plain, true, plain, false)[0],
                    LinkRules.transferCosts(costs, sender, true, plain, false)[1]);
            int swapRange = partner != null ? Math.min(getRange(), partner.getRange()) : getRange();
            int swapCooldown = Config.SPATIAL_COOLDOWN.get();
            b.swap(LinkRules.swapCost(costs, Config.SPATIAL_SWAP_COST.get(), me, swapRange),
                    LinkRules.swapCost(costs, Config.SPATIAL_SWAP_COST.get(), plain, swapRange),
                    swapCooldown, PadGridService.cooldown(swapCooldown, this));
            b.percents((int) Math.round(accel * Config.SPEED_CARD_COST_INCREASE.get() * 100),
                    (int) Math.round(Math.min(1, energyCards * Config.ENERGY_CARD_DISCOUNT.get()) * 100),
                    (int) Math.round(Math.min(1, accel * Config.COOLDOWN_REDUCTION_PER_CARD.get()) * 100));
        }
        return b.build();
    }

    /** AE drawn from the grid per tick while charging: the internal buffer and the cells, if not full. */
    public double getChargeRate() {
        if (hasCreativeCell()) {
            return 0;
        }
        return isFull() ? 0 : maxChargeRate();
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

        // Buffer and cells charge as one pool, each share in proportion to its room, so they fill evenly.
        double roomInternal = Math.max(0, internalMax() - internalCharge);
        double roomCells = Math.max(0, externalMax() - externalCharge());
        double want = Math.min(maxChargeRate() * ticksSinceLastCall, roomInternal + roomCells);
        if (want > 0) {
            double got = energy.extractAEPower(want, Actionable.MODULATE, PowerMultiplier.CONFIG);
            double toInternal = Math.min(roomInternal, got * roomInternal / (roomInternal + roomCells));
            internalCharge += toInternal;
            double leftover = got - toInternal;
            var stack = energyInv.getStackInSlot(0);
            if (leftover > 0 && stack.getItem() instanceof IAEItemPowerStorage ps && !stack.isEmpty()) {
                int cells = stack.getCount();
                leftover = ps.injectAEPower(stack, leftover / cells, Actionable.MODULATE) * cells;
            }
            if (leftover > 0) {
                energy.injectPower(leftover, Actionable.MODULATE); // rounding: give it back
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
        if (inv == singularityInv && !isClientSide() && getServerLevel() != null) {
            // A new singularity is a new end; the old one left this pad as an item.
            SingularityRegistry.forget(this, endId);
            endId = null;
            if (getHost() != null && getHost().isInWorld()) {
                SingularityRegistry.record(this);
            }
        } else if (inv == energyInv) {
            // The buffer is sized like the inserted cell, so taking cells out can shrink it.
            internalCharge = Math.min(internalCharge, internalMax());
            markForSave();
            wakeUp();
        } else if (inv == padUpgrades) {
            updateCellLimit();
            if (!importing) {
                dropExcessCells();
            }
            rescaleCooldown();
            if (!hasRedstoneCard() && (pendingPulse || pendingReceivePulse)) {
                // A pulse latched before the card came out must not fire when it goes back in.
                pendingPulse = false;
                pendingReceivePulse = false;
                markForSave();
            }
            upgradesChanged();
            wakeUp();
        }
        syncOutline();
    }

    /** Cells the energy slot takes: the base plus some per Capacity Card. */
    public int getMaxEnergyCells() {
        if (!Config.SPEC.isLoaded()) {
            return 1;
        }
        int cards = padUpgrades == null ? 0 : padUpgrades.getInstalledUpgrades(AEItems.CAPACITY_CARD);
        return Math.max(1, Config.BASE_ENERGY_CELLS.get() + cards * Config.CELLS_PER_CAPACITY_CARD.get());
    }

    private void updateCellLimit() {
        energyInv.setMaxStackSize(0, getMaxEnergyCells());
    }

    /** A Capacity Card came out: the cells that no longer fit drop at the pad. */
    private void dropExcessCells() {
        var stack = energyInv.getStackInSlot(0);
        int excess = stack.getCount() - getMaxEnergyCells();
        var level = getServerLevel();
        var pos = getPos();
        if (excess <= 0 || level == null || pos == null) {
            return;
        }
        var dropped = stack.copyWithCount(excess);
        energyInv.setItemDirect(0, stack.copyWithCount(stack.getCount() - excess));
        Platform.spawnDrops(level, pos, List.of(dropped));
    }

    @Override
    protected int getUpgradeSlots() {
        return 5;
    }

    @Override
    public void addAdditionalDrops(List<ItemStack> drops, boolean wrenched) {
        super.addAdditionalDrops(drops, wrenched);
        if (!isClientSide()) {
            SingularityRegistry.forget(this, endId); // the singularity leaves as an item
        }
        for (var stack : padUpgrades) {
            if (!stack.isEmpty()) {
                drops.add(stack);
            }
        }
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
        padUpgrades.clear();
        singularityInv.clear();
        modeInv.clear();
        energyInv.clear();
    }

    // ---- Persistence ---------------------------------------------------------------------------

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        // Same key as AE2's: AE2 just read it into its own inventory, which the pad does not use.
        padUpgrades.readFromNBT(data, "upgrades", registries);
        super.getUpgrades().clear();
        singularityInv.readFromNBT(data, "singularity", registries);
        modeInv.readFromNBT(data, "mode", registries);
        updateCellLimit();
        energyInv.readFromNBT(data, "energy", registries);
        internalCharge = data.getDouble("internalCharge");
        sendMode = readEnum(SendMode.class, data.getString("sendMode"), SendMode.IGNORE);
        receiveMode = readEnum(ReceiveMode.class, data.getString("receiveMode"), ReceiveMode.IGNORE);
        cooldown = data.getInt("cooldown");
        cooldownBase = data.getInt("cooldownBase");
        cooldownMax = Math.max(1, data.contains("cooldownMax") ? data.getInt("cooldownMax") : cooldown);
        pendingPulse = data.getBoolean("pendingPulse");
        pendingReceivePulse = data.getBoolean("pendingReceivePulse");
        lastPowered = data.getBoolean("lastPowered");
        showArea = data.getBoolean("showArea");
        endId = data.hasUUID("endId") ? data.getUUID("endId") : null;
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        padUpgrades.writeToNBT(data, "upgrades", registries); // replaces AE2's (empty) one
        singularityInv.writeToNBT(data, "singularity", registries);
        modeInv.writeToNBT(data, "mode", registries);
        energyInv.writeToNBT(data, "energy", registries);
        data.putDouble("internalCharge", internalCharge);
        data.putString("sendMode", sendMode.name());
        data.putString("receiveMode", receiveMode.name());
        data.putInt("cooldown", cooldown);
        data.putInt("cooldownBase", cooldownBase);
        data.putInt("cooldownMax", cooldownMax);
        data.putBoolean("pendingPulse", pendingPulse);
        data.putBoolean("pendingReceivePulse", pendingReceivePulse);
        data.putBoolean("lastPowered", lastPowered);
        data.putBoolean("showArea", showArea);
        if (endId != null) {
            data.putUUID("endId", endId);
        }
    }

    // ---- Area outline --------------------------------------------------------------------------

    public boolean isShowingArea() {
        return showArea;
    }

    public void toggleShowArea() {
        showArea = !showArea;
        markForSave();
        syncOutline();
    }

    /** Whether the outline is drawn: a receive-only pad has no area of its own. */
    private boolean outlineShown() {
        return showArea && getPadMode() != PadMode.RECEIVE_ONLY;
    }

    /** Sends the outline to clients when it has changed. */
    private void syncOutline() {
        if (isClientSide() || getHost() == null) {
            return;
        }
        int packed = outlineShown() ? (getActiveRange() << 16) | (getRange() << 8) | (getAreaDistance() << 1) | 1 : 0;
        if (packed != syncedOutline) {
            syncedOutline = packed;
            getHost().markForUpdate();
        }
    }

    /**
     * Side length of the cube that actually moves: a spatial pair swaps the smaller pad's cube, so on the bigger
     * pad only part of its area swaps. Otherwise the pad's own range.
     */
    public int getActiveRange() {
        var p = getPartner();
        if (getPadMode() == PadMode.SPATIAL && p != null && p.getPadMode() == PadMode.SPATIAL) {
            return Math.min(getRange(), p.getRange());
        }
        return getRange();
    }

    /** Client only: the part of the outline that swaps when it is smaller than the outline; else null. */
    @Nullable
    public Box getClientActive() {
        return clientActive;
    }

    /** Client only: the outline to draw, in the pad's own block grid; null when off. */
    @Nullable
    public Box getClientOutline() {
        return clientOutline;
    }

    @Override
    public void writeToStream(RegistryFriendlyByteBuf data) {
        super.writeToStream(data);
        data.writeBoolean(outlineShown());
        data.writeVarInt(getRange());
        data.writeVarInt(getActiveRange());
        data.writeVarInt(getAreaDistance());
        data.writeBoolean(status == PadStatus.LINKED);
        data.writeVarInt(flashes);
        data.writeVarInt(flashFade);
    }

    @Override
    public boolean readFromStream(RegistryFriendlyByteBuf data) {
        boolean changed = super.readFromStream(data);
        boolean show = data.readBoolean();
        int range = data.readVarInt();
        int active = data.readVarInt();
        int distance = data.readVarInt();
        boolean linked = data.readBoolean();
        changed |= linked != clientLinked;
        clientLinked = linked;
        int flashCount = data.readVarInt();
        int fade = data.readVarInt();
        if (clientFlashes >= 0 && flashCount != clientFlashes && getLevel() != null) {
            flashStart = getLevel().getGameTime();
            flashLength = Math.max(1, fade);
        }
        clientFlashes = flashCount;
        var pos = getPos();
        var side = getSide();
        clientOutline = show && pos != null && side != null
                ? PadArea.of(pos.getX(), pos.getY(), pos.getZ(), Face.values()[side.get3DDataValue()], range,
                        distance)
                : null;
        clientActive = clientOutline != null && active < range
                ? PadArea.of(pos.getX(), pos.getY(), pos.getZ(), Face.values()[side.get3DDataValue()], active,
                        distance)
                : null;
        AreaOutlines.update(this);
        return changed;
    }

    @Override
    public void addToWorld() {
        super.addToWorld();
        if (!isClientSide()) {
            SingularityRegistry.added(this);
        }
    }

    @Override
    public void removeFromWorld() {
        if (isClientSide()) {
            clientOutline = null;
            clientActive = null;
            AreaOutlines.update(this);
        } else {
            SingularityRegistry.removed(this); // before super: the host still knows where the pad was
        }
        super.removeFromWorld();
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
        importing = true;
        try {
            super.importSettings(mode, input, player);
        } finally {
            importing = false;
        }
        // Only now, with the cards back in, drop the cells that really no longer fit.
        updateCellLimit();
        dropExcessCells();
        var settings = input.get(ModRegistries.EXPORTED_PAD_SETTINGS.get());
        if (mode != SettingsFrom.MEMORY_CARD || settings == null) {
            return;
        }
        sendMode = settings.sendMode();
        receiveMode = settings.receiveMode();
        pendingPulse = false;
        pendingReceivePulse = false;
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
        if (clientLinked && isPowered()) {
            return MODELS_LINKED;
        }
        return isPowered() ? MODELS_ON : MODELS_OFF;
    }

    /** Client only: how bright the centre glows, 0 to 1. Linked: a scan flashes it full, then it fades over the cooldown. */
    public float getClientGlow(float partialTicks) {
        if (!clientLinked || !isPowered() || getLevel() == null) {
            return 0;
        }
        float t = getLevel().getGameTime() - flashStart + partialTicks;
        float fade = flashLength > 0 ? Math.max(0, 1 - t / flashLength) : 0;
        return GLOW_IDLE + (1 - GLOW_IDLE) * fade;
    }

    @Override
    public boolean requireDynamicRender() {
        return true;
    }

    @Override
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT) // stripped on servers
    public void renderDynamic(float partialTicks, com.mojang.blaze3d.vertex.PoseStack poseStack,
            net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay) {
        io.github.myrddraall.mcsingularity.client.PadGlowRenderer.render(this, partialTicks, poseStack, buffers);
    }

    @Override
    public void getBoxes(IPartCollisionHelper bch) {
        bch.addBox(2, 2, 13, 14, 14, 16); // plate and ring
        bch.addBox(5, 5, 12, 11, 11, 13); // neck with the status lights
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
            return ModeComponents.of(stack) != null;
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
