package com.gtnhthing.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gtnhthing.config.GTNHThingConfig;

import codechicken.nei.ItemPanel;
import codechicken.nei.NEIClientConfig;

@Mixin(value = ItemPanel.class, remap = false)
public abstract class NeiItemHistoryMixin {

    // Release the original footer space and avoid registering the history widget twice.
    @Redirect(
        method = { "resizeFooter", "setVisible" },
        at = @At(value = "INVOKE", target = "Lcodechicken/nei/NEIClientConfig;showHistoryPanelWidget()Z"),
        remap = false)
    private boolean gtnhthing$rightHistory() {
        return NEIClientConfig.showHistoryPanelWidget() && !GTNHThingConfig.historyOnLeft();
    }
}
