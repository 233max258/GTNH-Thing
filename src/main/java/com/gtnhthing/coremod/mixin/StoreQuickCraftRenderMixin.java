package com.gtnhthing.coremod.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import com.gtnhthing.storage.StoreScreen;

@Mixin(GuiContainer.class)
public abstract class StoreQuickCraftRenderMixin {

    @Inject(method = "func_146977_a", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$renderQuickCraftSlot(Slot slot, CallbackInfo ci) {
        if ((Object) this instanceof StoreScreen screen && screen.renderQuickCraftSlot(slot)) ci.cancel();
    }

    @ModifyArgs(
        method = "drawScreen",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/inventory/GuiContainer;drawItemStack(Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V",
            ordinal = 0))
    private void gtnhthing$renderQuickCraftCursor(Args args) {
        if (!((Object) this instanceof StoreScreen screen)) return;
        ItemStack held = args.get(0);
        ItemStack preview = screen.quickCraftCursor(held);
        if (preview == held) return;
        args.set(0, preview);
        if (preview.stackSize == 0) args.set(3, "\u00a7e0");
    }
}
