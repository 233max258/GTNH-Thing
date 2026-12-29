package com.gtnhthing.coremod.mixin;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.blade.BladeSupplies;

@Pseudo
@Mixin(targets = "twilightforest.inventory.InventoryTFGoblinInput", remap = false)
public abstract class TwilightBladeInputMixin {

    @Inject(
        method = { "isItemValidForSlot(ILnet/minecraft/item/ItemStack;)Z",
            "func_94041_b(ILnet/minecraft/item/ItemStack;)Z" },
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void gtnhthing$denyInput(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (BladeSupplies.protectedItem(stack)) cir.setReturnValue(false);
    }
}
