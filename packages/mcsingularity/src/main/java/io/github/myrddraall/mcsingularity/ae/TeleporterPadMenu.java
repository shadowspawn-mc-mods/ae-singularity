package io.github.myrddraall.mcsingularity.ae;

import appeng.api.util.IConfigManager;
import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.implementations.UpgradeableMenu;
import appeng.menu.slot.AppEngSlot;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.core.PadMode;
import io.github.myrddraall.mcsingularity.core.PadStatus;
import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;

public class TeleporterPadMenu extends UpgradeableMenu<TeleporterPadPart> {
    public static final SlotSemantic SINGULARITY = SlotSemantics.register("MCSINGULARITY_SINGULARITY", false, 10);
    public static final SlotSemantic MODE = SlotSemantics.register("MCSINGULARITY_MODE", false, 9);
    public static final SlotSemantic ENERGY = SlotSemantics.register("MCSINGULARITY_ENERGY", false, 8);

    public static final MenuType<TeleporterPadMenu> TYPE = MenuTypeBuilder
            .create(TeleporterPadMenu::new, TeleporterPadPart.class)
            .buildUnregistered(MCSingularity.id("teleporter_pad"));

    private static final String ACTION_CYCLE_SEND = "cycleSend";
    private static final String ACTION_CYCLE_RECEIVE = "cycleReceive";

    @GuiSync(10)
    public PadStatus status = PadStatus.OFFLINE;
    @GuiSync(11)
    public PadMode padMode = PadMode.RECEIVE_ONLY;
    @GuiSync(12)
    public int range = 1;
    @GuiSync(13)
    public SendMode sendMode = SendMode.IGNORE;
    @GuiSync(14)
    public ReceiveMode receiveMode = ReceiveMode.IGNORE;
    @GuiSync(15)
    public long storedEnergy;
    @GuiSync(16)
    public long maxEnergy;
    @GuiSync(17)
    public int cooldown;
    @GuiSync(18)
    public int cooldownMax = 1;

    public TeleporterPadMenu(int id, Inventory playerInventory, TeleporterPadPart host) {
        super(TYPE, id, playerInventory, host);
        registerClientAction(ACTION_CYCLE_SEND, () -> getHost().cycleSendMode());
        registerClientAction(ACTION_CYCLE_RECEIVE, () -> getHost().cycleReceiveMode());
    }

    @Override
    protected void setupInventorySlots() {
        var host = getHost();
        addSlot(new AppEngSlot(host.getSingularityInventory(), 0), SINGULARITY);
        addSlot(new AppEngSlot(host.getModeInventory(), 0), MODE);
        addSlot(new AppEngSlot(host.getEnergyInventory(), 0), ENERGY);
    }

    /** The pad keeps its own redstone modes; it registers no AE2 settings for the base menu to read. */
    @Override
    protected void loadSettingsFromHost(IConfigManager cm) {
    }

    @Override
    public void broadcastChanges() {
        if (isServerSide()) {
            var host = getHost();
            status = host.getStatus();
            padMode = host.getPadMode();
            range = host.getRange();
            sendMode = host.getSendMode();
            receiveMode = host.getReceiveMode();
            storedEnergy = clampToLong(host.getStoredEnergy());
            maxEnergy = clampToLong(host.getMaxEnergy());
            cooldown = host.getCooldown();
            cooldownMax = host.getCooldownMax();
        }
        super.broadcastChanges();
    }

    public void cycleSendMode() {
        if (isClientSide()) {
            sendClientAction(ACTION_CYCLE_SEND);
        } else {
            getHost().cycleSendMode();
        }
    }

    public void cycleReceiveMode() {
        if (isClientSide()) {
            sendClientAction(ACTION_CYCLE_RECEIVE);
        } else {
            getHost().cycleReceiveMode();
        }
    }

    private static long clampToLong(double value) {
        return value >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) value;
    }
}
