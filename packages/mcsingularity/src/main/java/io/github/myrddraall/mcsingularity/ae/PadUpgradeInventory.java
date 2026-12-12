package io.github.myrddraall.mcsingularity.ae;

import appeng.api.inventories.InternalInventory;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.Upgrades;
import appeng.core.definitions.AEItems;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;
import appeng.util.inv.filter.IAEItemFilter;
import io.github.myrddraall.mcsingularity.Config;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * The pad's upgrade slots. Unlike AE2's, a slot holds a stack of one card type (up to
 * {@code upgradeCardStack}), and every card in the stack counts. The per-card maximum from
 * {@link Upgrades#add} still applies across all slots.
 */
public class PadUpgradeInventory extends AppEngInternalInventory implements IUpgradeInventory {
    private final ItemLike upgradable;

    public PadUpgradeInventory(InternalInventoryHost host, ItemLike upgradable, int slots) {
        super(host, slots, cardStack());
        this.upgradable = upgradable;
        setFilter(new CardFilter());
    }

    /** Cards per slot; 4 if the server config is not loaded yet. */
    public static int cardStack() {
        return Config.SPEC.isLoaded() ? Config.UPGRADE_CARD_STACK.get() : 4;
    }

    /** Read each time, so a config change applies to pads already placed. */
    @Override
    public int getSlotLimit(int slot) {
        return cardStack();
    }

    @Override
    public ItemLike getUpgradableItem() {
        return upgradable;
    }

    @Override
    public int getInstalledUpgrades(ItemLike card) {
        if (card == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < size(); i++) {
            var stack = getStackInSlot(i);
            if (!stack.isEmpty() && stack.is(card.asItem())) {
                total += stack.getCount();
            }
        }
        return total;
    }

    @Override
    public int getMaxInstalled(ItemLike card) {
        return card == null ? 0 : Upgrades.getMaxInstallable(card, upgradable);
    }

    /**
     * How many of {@code stack} could go into {@code slot} now: the slot must be empty or hold the
     * same card, within the per-slot stack and the card's maximum across all slots.
     */
    public int roomFor(int slot, ItemStack stack) {
        if (stack == null || stack.isEmpty() || slot < 0 || slot >= size()) {
            return 0;
        }
        var current = getStackInSlot(slot);
        if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, stack)) {
            return 0;
        }
        int bySlot = cardStack() - current.getCount();
        int byMax = getMaxInstalled(stack.getItem()) - getInstalledUpgrades(stack.getItem());
        return Math.max(0, Math.min(bySlot, byMax));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        int room = roomFor(slot, stack);
        if (room <= 0) {
            return stack;
        }
        int moving = Math.min(room, stack.getCount());
        var rest = super.insertItem(slot, stack.copyWithCount(moving), simulate);
        return stack.copyWithCount(stack.getCount() - moving + rest.getCount());
    }

    private final class CardFilter implements IAEItemFilter {
        @Override
        public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
            // Wireless Boosters are not AE2 upgrade cards, but the pad takes them like one.
            return (Upgrades.isUpgradeCardItem(stack) || AEItems.WIRELESS_BOOSTER.is(stack))
                    && getMaxInstalled(stack.getItem()) > 0;
        }
    }
}
