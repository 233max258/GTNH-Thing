package com.gtnhthing.inventory.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.inventory.InventoryHandler;

import appeng.container.PrimaryGui;

/**
 * {@link PrimaryGui} that reopens this terminal rather than an AE2 {@code GuiBridge}.
 *
 * <p>
 * Used by every screen the terminal owns - the crafting-status screen, and the craft-amount and
 * confirm screens the hammer opens - so their "back" tab returns to the terminal instead of doing
 * nothing. AE2 builds that return tab from {@code GuiBridge.getGuiByContainerClass(getClass())},
 * and {@code GuiBridge} is a closed enum without an entry for our containers, so the tab has to
 * carry its own reopen path.
 */
public final class WcwtPrimaryGui extends PrimaryGui {

    public WcwtPrimaryGui(final ItemStack icon, final TileEntity te, final ForgeDirection side, final int slotIndex) {
        super(GuiType.WCWT, icon, te, side);
        this.setSlotIndex(slotIndex);
    }

    @Override
    public void open(final EntityPlayer player) {
        // x carries the inventory slot for item-hosted terminals; see InventoryHandler.
        InventoryHandler.openGui(player, player.worldObj, this.slotIndex, ForgeDirection.UNKNOWN, GuiType.WCWT);
    }
}
