package com.gtnhthing.coremod.mixin;

import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gtnhthing.storage.StoreTile;

import crazypants.enderio.conduit.item.filter.ItemFilterLimited;

@Mixin(value = ItemFilterLimited.class, remap = false)
public abstract class EioStorageLimitedFilterMixin {

    @Redirect(
        method = "getInsertLimit",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/inventory/ISidedInventory;getStackInSlot(I)Lnet/minecraft/item/ItemStack;",
            remap = true))
    private ItemStack gtnhthing$countStoredItems(ISidedInventory inventory, int slot) {
        return inventory instanceof StoreTile store ? store.automationStack(slot) : inventory.getStackInSlot(slot);
    }
}
