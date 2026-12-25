package com.gtnhthing.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.integration.NeiNetworkAccess;

import codechicken.nei.ItemsGrid;

@Mixin(value = ItemsGrid.class, remap = false)
public abstract class NeiStockMixin {

    @Inject(method = "draw(II)V", at = @At("RETURN"), remap = false)
    private void gtnhthing$networkStock(int mouseX, int mouseY, CallbackInfo ci) {
        NeiNetworkAccess.draw((ItemsGrid<?, ?>) (Object) this);
    }
}
