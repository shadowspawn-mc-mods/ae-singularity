package io.github.myrddraall.aesingularity.ae;

import appeng.menu.slot.InaccessibleSlot;
import java.util.List;

import appeng.api.inventories.InternalInventory;
import appeng.api.util.IConfigManager;
import appeng.client.gui.Icon;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.implementations.UpgradeableMenu;
import appeng.menu.slot.AppEngSlot;
import appeng.util.inv.AppEngInternalInventory;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.core.PadActivity;
import io.github.myrddraall.aesingularity.core.PadMode;
import io.github.myrddraall.aesingularity.core.PadStatus;
import io.github.myrddraall.aesingularity.core.ReceiveMode;
import io.github.myrddraall.aesingularity.core.SendMode;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public class TeleporterPadMenu extends UpgradeableMenu<TeleporterPadPart> {
    public static final SlotSemantic SINGULARITY = SlotSemantics.register("AE_SINGULARITY_SINGULARITY", false, 10);
    public static final SlotSemantic MODE = SlotSemantics.register("AE_SINGULARITY_MODE", false, 9);
    public static final SlotSemantic ENERGY = SlotSemantics.register("AE_SINGULARITY_ENERGY", false, 8);
    public static final SlotSemantic PARTNER_MODE = SlotSemantics.register("AE_SINGULARITY_PARTNER_MODE", false, 7);
    public static final SlotSemantic PARTNER_ENERGY = SlotSemantics.register("AE_SINGULARITY_PARTNER_ENERGY", false,
            6);

    public static final MenuType<TeleporterPadMenu> TYPE = MenuTypeBuilder
            .create(TeleporterPadMenu::new, TeleporterPadPart.class)
            .buildUnregistered(AESingularity.id("teleporter_pad"));

    private static final String ACTION_CYCLE_SEND = "cycleSend";
    private static final String ACTION_CYCLE_RECEIVE = "cycleReceive";
    private static final String ACTION_TOGGLE_AREA = "toggleArea";

    @GuiSync(10)
    public PadStatus status = PadStatus.OFFLINE;
    @GuiSync(45)
    public int statusDetail;
    @GuiSync(11)
    public PadMode padMode = PadMode.RECEIVE_ONLY;
    @GuiSync(12)
    public int range = 1;
    @GuiSync(13)
    public SendMode sendMode = SendMode.IGNORE;
    @GuiSync(14)
    public ReceiveMode receiveMode = ReceiveMode.IGNORE;
    @GuiSync(15)
    public double storedEnergy;
    @GuiSync(16)
    public double maxEnergy;
    @GuiSync(17)
    public int cooldown;
    @GuiSync(18)
    public int cooldownMax = 1;
    @GuiSync(19)
    public long frequency;
    @GuiSync(20)
    public boolean charging;
    @GuiSync(21)
    public double chargeRate;
    @GuiSync(22)
    public PadActivity sendActivity = PadActivity.NONE;
    @GuiSync(23)
    public PadActivity receiveActivity = PadActivity.ACTIVE;
    @GuiSync(24)
    public PadStats stats = PadStats.EMPTY;

    // The partner pad, while one is paired with this pad.
    @GuiSync(30)
    public boolean hasPartner;
    @GuiSync(31)
    public PadMode partnerPadMode = PadMode.RECEIVE_ONLY;
    @GuiSync(32)
    public int partnerRange = 1;
    @GuiSync(33)
    public double partnerStoredEnergy;
    @GuiSync(34)
    public double partnerMaxEnergy;
    @GuiSync(35)
    public int partnerCooldown;
    @GuiSync(36)
    public int partnerCooldownMax = 1;
    @GuiSync(37)
    public boolean partnerCharging;
    @GuiSync(38)
    public double partnerChargeRate;
    @GuiSync(39)
    public PadActivity partnerSendActivity = PadActivity.NONE;
    @GuiSync(40)
    public PadActivity partnerReceiveActivity = PadActivity.ACTIVE;
    @GuiSync(41)
    public PadStats partnerStats = PadStats.EMPTY;
    @GuiSync(42)
    public boolean showArea;
    /** Where the partner was last seen, when it is not linked: its dimension ("" if unknown) and block. */
    @GuiSync(43)
    public String partnerDimension = "";
    @GuiSync(44)
    public long partnerWhere;

    /**
     * Copies of the partner's mode component and energy cell, for display only. Created in
     * {@link #setupInventorySlots()}, which the base constructor calls before field initialisers run.
     */
    private AppEngInternalInventory partnerInv;

    public TeleporterPadMenu(int id, Inventory playerInventory, TeleporterPadPart host) {
        super(TYPE, id, playerInventory, host);
        registerClientAction(ACTION_CYCLE_SEND, this::cycleSendMode);
        registerClientAction(ACTION_CYCLE_RECEIVE, this::cycleReceiveMode);
        registerClientAction(ACTION_TOGGLE_AREA, this::toggleShowArea);
    }

    @Override
    protected void setupInventorySlots() {
        var host = getHost();
        // AE2 always opens the menu with a host; empty stand-ins keep the slot layout intact if not.
        addSlot(slot(host != null ? host.getSingularityInventory() : new AppEngInternalInventory(1),
                Icon.BACKGROUND_SINGULARITY, "singularity"), SINGULARITY);
        addSlot(slot(host != null ? host.getModeInventory() : new AppEngInternalInventory(1),
                Icon.BACKGROUND_STORAGE_COMPONENT, "mode"), MODE);
        addSlot(slot(host != null ? host.getEnergyInventory() : new AppEngInternalInventory(1),
                null, "energy"), ENERGY); // AE2's charger icon is an unfinished sprite; the screen draws ours
        partnerInv = new AppEngInternalInventory(2);
        addSlot(new InaccessibleSlot(partnerInv, 0), PARTNER_MODE);
        addSlot(new InaccessibleSlot(partnerInv, 1), PARTNER_ENERGY);
    }

    /** The pad's upgrade slots take a stack of one card type each (see {@link PadUpgradeInventory}). */
    @Override
    protected void setupUpgrades() {
        var host = getHost();
        if (host != null && host.getUpgrades() instanceof PadUpgradeInventory upgrades) {
            for (int i = 0; i < upgrades.size(); i++) {
                var slot = new PadUpgradeSlot(upgrades, i);
                slot.setNotDraggable();
                addSlot(slot, SlotSemantics.UPGRADE);
            }
        } else {
            super.setupUpgrades();
        }
    }

    /** A single-item slot with AE2's ghost icon and a tooltip explaining what it takes. */
    private static AppEngSlot slot(InternalInventory inv, Icon icon, String key) {
        var slot = new AppEngSlot(inv, 0);
        slot.setIcon(icon);
        var tooltip = List.<Component>of(
                Component.translatable("gui.ae_singularity.slot." + key),
                Component.translatable("gui.ae_singularity.slot." + key + ".hint").withStyle(ChatFormatting.GRAY));
        slot.setEmptyTooltip(() -> tooltip);
        return slot;
    }

    /** The pad keeps its own redstone modes; it registers no AE2 settings for the base menu to read. */
    @Override
    protected void loadSettingsFromHost(IConfigManager cm) {
    }

    @Override
    public void broadcastChanges() {
        var host = getHost();
        if (isServerSide() && host != null) {
            status = host.getStatus();
            statusDetail = host.getStatusDetail();
            padMode = host.getPadMode();
            range = host.getRange();
            sendMode = host.getSendMode();
            receiveMode = host.getReceiveMode();
            storedEnergy = host.getStoredEnergy();
            maxEnergy = host.getMaxEnergy();
            cooldown = host.getCooldown();
            cooldownMax = host.getCooldownMax();
            frequency = host.getFrequency();
            charging = host.isCharging();
            chargeRate = host.getChargeRate();
            sendActivity = host.getSendActivity();
            receiveActivity = host.getReceiveActivity();
            showArea = host.isShowingArea();
            var end = status == PadStatus.PARTNER_OFF_NETWORK || status == PadStatus.PARTNER_IN_TRANSIT
                    || status == PadStatus.PARTNER_UNLOADED || status == PadStatus.PARTNER_OFFLINE
                    ? SingularityRegistry.partnerOf(host) : null;
            partnerDimension = end == null ? "" : end.dimension().location().toString();
            partnerWhere = end == null ? 0 : BlockPos.containing(end.world().x(), end.world().y(), end.world().z())
                    .asLong();

            var partner = host.getPartner();
            hasPartner = partner != null;
            stats = host.getStats(partner);
            if (partner != null) {
                partnerPadMode = partner.getPadMode();
                partnerRange = partner.getRange();
                partnerStoredEnergy = partner.getStoredEnergy();
                partnerMaxEnergy = partner.getMaxEnergy();
                partnerCooldown = partner.getCooldown();
                partnerCooldownMax = partner.getCooldownMax();
                partnerCharging = partner.isCharging();
                partnerChargeRate = partner.getChargeRate();
                partnerSendActivity = partner.getSendActivity();
                partnerReceiveActivity = partner.getReceiveActivity();
                partnerStats = partner.getStats(host);
            }
            mirror(0, partner == null ? ItemStack.EMPTY : partner.getModeInventory().getStackInSlot(0));
            mirror(1, partner == null ? ItemStack.EMPTY : partner.getEnergyInventory().getStackInSlot(0));
        }
        super.broadcastChanges();
    }

    public void cycleSendMode() {
        if (isClientSide()) {
            sendClientAction(ACTION_CYCLE_SEND);
        } else if (getHost() != null) {
            getHost().cycleSendMode();
        }
    }

    public void cycleReceiveMode() {
        if (isClientSide()) {
            sendClientAction(ACTION_CYCLE_RECEIVE);
        } else if (getHost() != null) {
            getHost().cycleReceiveMode();
        }
    }

    public void toggleShowArea() {
        if (isClientSide()) {
            sendClientAction(ACTION_TOGGLE_AREA);
        } else if (getHost() != null) {
            getHost().toggleShowArea();
        }
    }

    private void mirror(int slot, ItemStack stack) {
        if (partnerInv == null) {
            return;
        }
        if (stack == null) {
            stack = ItemStack.EMPTY;
        }
        if (!ItemStack.matches(partnerInv.getStackInSlot(slot), stack)) {
            partnerInv.setItemDirect(slot, stack.copy());
        }
    }
}
