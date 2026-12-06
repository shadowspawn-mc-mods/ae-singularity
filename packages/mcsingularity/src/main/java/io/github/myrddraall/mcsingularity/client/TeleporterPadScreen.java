package io.github.myrddraall.mcsingularity.client;

import appeng.client.gui.implementations.UpgradeableScreen;
import appeng.client.gui.style.ScreenStyle;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadMenu;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class TeleporterPadScreen extends UpgradeableScreen<TeleporterPadMenu> {
    private final Button sendButton;
    private final Button receiveButton;

    public TeleporterPadScreen(TeleporterPadMenu menu, Inventory playerInventory, Component title,
            ScreenStyle style) {
        super(menu, playerInventory, title, style);
        sendButton = Button.builder(Component.empty(), b -> menu.cycleSendMode()).build();
        receiveButton = Button.builder(Component.empty(), b -> menu.cycleReceiveMode()).build();
        widgets.add("send_mode", sendButton);
        widgets.add("receive_mode", receiveButton);
        widgets.addBackgroundPanel("mode_slot_frame");
        widgets.addBackgroundPanel("energy_slot_frame");
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        sendButton.setMessage(Component.translatable("gui.mcsingularity.send." + lower(menu.sendMode)));
        receiveButton.setMessage(Component.translatable("gui.mcsingularity.receive." + lower(menu.receiveMode)));

        setTextContent("status", Component.translatable("gui.mcsingularity.status." + lower(menu.status)));
        setTextContent("mode", Component.translatable("gui.mcsingularity.mode." + lower(menu.padMode), menu.range,
                menu.range, menu.range));
        setTextContent("energy", menu.maxEnergy == Long.MAX_VALUE
                ? Component.translatable("gui.mcsingularity.energy.infinite")
                : Component.translatable("gui.mcsingularity.energy", menu.storedEnergy, menu.maxEnergy));
        setTextContent("cooldown", menu.cooldown > 0
                ? Component.translatable("gui.mcsingularity.cooldown", (menu.cooldown + 19) / 20)
                : Component.translatable("gui.mcsingularity.ready"));
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(java.util.Locale.ROOT);
    }
}
