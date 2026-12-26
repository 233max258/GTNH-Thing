package com.gtnhthing.coremod.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.integration.NeiStockButton;

import codechicken.nei.LayoutManager;
import codechicken.nei.VisiblityData;

@Mixin(value = LayoutManager.class, remap = false)
public abstract class NeiStockButtonMixin {

    @Inject(method = "updateWidgetVisiblities", at = @At("RETURN"), remap = false)
    private static void gtnhthing$stockToggle(GuiContainer gui, VisiblityData visibility, CallbackInfo ci) {
        if (visibility.showNEI) NeiStockButton.attach();
    }
}
