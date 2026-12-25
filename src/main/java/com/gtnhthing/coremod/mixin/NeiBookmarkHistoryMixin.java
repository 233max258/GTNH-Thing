package com.gtnhthing.coremod.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.config.GTNHThingConfig;

import codechicken.nei.BookmarkPanel;
import codechicken.nei.ItemHistoryPanel;
import codechicken.nei.ItemsGrid;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;

@Mixin(value = BookmarkPanel.class, remap = false)
public abstract class NeiBookmarkHistoryMixin {

    @Unique
    private boolean gtnhthing$historyFits;

    @Inject(method = "resizeFooter", at = @At("RETURN"), cancellable = true, remap = false)
    private void gtnhthing$reserveHistory(GuiContainer gui, CallbackInfoReturnable<Integer> cir) {
        gtnhthing$historyFits = false;
        if (!GTNHThingConfig.historyOnLeft() || !NEIClientConfig.showHistoryPanelWidget()
            || LayoutManager.itemPanel == null) return;
        final BookmarkPanel panel = (BookmarkPanel) (Object) this;
        final ItemHistoryPanel history = LayoutManager.itemPanel.historyPanel;
        final int footer = cir.getReturnValue();
        if (history == null || panel.w < ItemsGrid.SLOT_SIZE || history.setPanelWidth(panel.w) <= 0) return;
        if (panel.h < footer + history.h + 2 * ItemsGrid.SLOT_SIZE) return;
        history.x = panel.x;
        history.y = panel.y + panel.h - footer - history.h;
        history.resize(gui);
        gtnhthing$historyFits = true;
        cir.setReturnValue(footer + history.h);
    }

    @Inject(method = "setVisible", at = @At("RETURN"), remap = false)
    private void gtnhthing$showHistory(CallbackInfo ci) {
        if (gtnhthing$historyFits && GTNHThingConfig.historyOnLeft() && NEIClientConfig.showHistoryPanelWidget()) {
            LayoutManager.addWidget(LayoutManager.itemPanel.historyPanel);
        }
    }
}
