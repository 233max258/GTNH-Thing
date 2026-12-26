package com.gtnhthing.eio;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import crazypants.enderio.conduit.item.IItemConduit;

/** View of {@code NetworkedInventory} internals exposed by its Mixin for the even-split distributor. */
public interface EioNetworkedInventoryView {

    IItemConduit eio$conduit();

    ForgeDirection eio$connectionDir();

    /** Invokes the private {@code NetworkedInventory.insertItem(ItemStack)} on this inventory. */
    int eio$insertItem(ItemStack stack);
}
