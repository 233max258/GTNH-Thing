package com.gtnhthing.container;

import net.minecraft.item.ItemStack;

import com.gtnhthing.item.ItemWcwtCard;

import appeng.container.slot.SlotRestrictedInput;

/**
 * The upgrade column's slot: AE2's own upgrade cards (whatever
 * {@link SlotRestrictedInput.PlacableItemType#UPGRADES} accepts) plus the three 1.21 cards.
 *
 * <p>
 * The cards are not {@code IUpgradeModule}s - 1.21 stores them in an {@code IUpgradeInventory}
 * beside the AE2 cards, and AE2WTLib's own items are plain {@code Item}s - so the restriction has to
 * be widened here rather than by faking an {@code Upgrades} type the card does not have.
 *
 * <p>
 * Each card also carries the install limit 1.21 registers for this terminal in {@code WcwtMod}:
 * {@code Upgrades.add(ENERGY_CARD, wcwt, 10)}, {@code quantum_bridge_card x1},
 * {@code magnet_card x1}. Because the 1.7.10 card items are ours rather than registry entries with
 * an {@code Upgrades} association, the count has to be enforced here - the same place 1.21's
 * {@code RestrictedInputSlot} asks {@code Upgrades.getMaxInstallable}.
 */
public class SlotWcwtUpgrade extends SlotRestrictedInput {

    public SlotWcwtUpgrade(final net.minecraft.inventory.IInventory inventory, final int index, final int x,
        final int y, final net.minecraft.entity.player.InventoryPlayer player) {
        super(PlacableItemType.UPGRADES, inventory, index, x, y, player);
    }

    @Override
    public boolean isItemValid(final ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemWcwtCard card)) {
            return super.isItemValid(stack);
        }
        return this.countSameKind(card.kind()) < card.kind()
            .limit();
    }

    private int countSameKind(final ItemWcwtCard.Kind kind) {
        int found = 0;
        for (int i = 0; i < this.inventory.getSizeInventory(); i++) {
            final ItemStack existing = this.inventory.getStackInSlot(i);
            if (existing != null && existing.getItem() instanceof ItemWcwtCard other && other.kind() == kind) {
                found++;
            }
        }
        return found;
    }
}
