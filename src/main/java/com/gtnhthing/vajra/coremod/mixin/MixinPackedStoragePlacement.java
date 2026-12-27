package com.gtnhthing.vajra.coremod.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.server.management.ItemInWorldManager;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gtnhthing.storage.StoreItemBlock;

@Mixin(ItemInWorldManager.class)
public abstract class MixinPackedStoragePlacement {

    @Redirect(
        method = "activateBlockOrUseItem",
        at = @At(value = "FIELD", target = "Lnet/minecraft/item/ItemStack;stackSize:I", opcode = Opcodes.PUTFIELD))
    private void gtnhthing$restoreCreativeStackSize(ItemStack stack, int oldSize) {
        // Forge already commits the decrement on success or restores it on cancellation.
        if (!StoreItemBlock.isPacked(stack)) stack.stackSize = oldSize;
    }
}
