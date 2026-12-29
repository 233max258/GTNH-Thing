package com.gtnhthing.coremod.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.blade.BladeSupplies;

@Pseudo
@Mixin(targets = "twilightforest.inventory.ContainerTFUncrafting", remap = false)
public abstract class TwilightBladeUncraftingMixin {

    @Inject(
        method = "<init>(Lnet/minecraft/entity/player/InventoryPlayer;Lnet/minecraft/world/World;III)V",
        at = @At("RETURN"),
        require = 1)
    private void gtnhthing$restrictSlot(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        net.minecraft.inventory.Container menu = (net.minecraft.inventory.Container) (Object) this;
        net.minecraft.inventory.Slot slot = menu.getSlot(0);
        if (slot.getClass() == net.minecraft.inventory.Slot.class && slot.inventory.getClass()
            .getName()
            .equals("twilightforest.inventory.InventoryTFGoblinInput"))
            menu.inventorySlots.set(0, new BladeSupplies.UncraftingInput(slot));
    }

    @Inject(
        method = "getRecipeFor(Lnet/minecraft/item/ItemStack;)Lnet/minecraft/item/crafting/IRecipe;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void gtnhthing$denySalvage(ItemStack input, CallbackInfoReturnable<IRecipe> cir) {
        if (BladeSupplies.protectedItem(input)) cir.setReturnValue(null);
    }

    @Inject(
        method = "isValidMatchForInput(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void gtnhthing$denyRebuild(ItemStack input, ItemStack result, CallbackInfoReturnable<Boolean> cir) {
        if (BladeSupplies.protectedItem(input) || BladeSupplies.protectedItem(result)) cir.setReturnValue(false);
    }
}
