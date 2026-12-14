package io.github.myrddraall.aesingularity.ae;

import appeng.menu.slot.RestrictedInputSlot;
import net.minecraft.world.item.ItemStack;

/** An upgrade slot that takes a stack of one card type, within the card's maximum. */
public class PadUpgradeSlot extends RestrictedInputSlot {
    private final PadUpgradeInventory upgrades;
    private final int index;

    public PadUpgradeSlot(PadUpgradeInventory upgrades, int index) {
        super(PlacableItemType.UPGRADES, upgrades, index);
        this.upgrades = upgrades;
        this.index = index;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return super.mayPlace(stack) && upgrades.roomFor(index, stack) > 0;
    }

    /** What a player can put here: the cards already in the slot plus the room left for this card. */
    @Override
    public int getMaxStackSize(ItemStack stack) {
        var current = getItem();
        int room = upgrades.roomFor(index, stack);
        return Math.min(stack.getMaxStackSize(), (current.isEmpty() ? 0 : current.getCount()) + room);
    }
}
