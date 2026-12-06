package io.github.myrddraall.mcsingularity.ae;

import appeng.api.inventories.InternalInventory;
import appeng.menu.slot.AppEngSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Shows an item that cannot be taken or replaced: the partner pad's mode component and energy cell. */
public class ViewOnlySlot extends AppEngSlot {
    public ViewOnlySlot(InternalInventory inv, int invSlot) {
        super(inv, invSlot);
        setNotDraggable();
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return false;
    }

    @Override
    public boolean mayPickup(Player player) {
        return false;
    }
}
