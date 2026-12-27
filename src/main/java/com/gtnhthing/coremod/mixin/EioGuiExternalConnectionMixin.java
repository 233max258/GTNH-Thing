package com.gtnhthing.coremod.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.eio.EioGuiExternalConnectionAccess;
import com.gtnhthing.eio.client.EioConduitPanel;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.gui.GuiExternalConnection;

/**
 * Embeds the conduit optimizer strip into EnderIO's external-connection GUI and tracks which
 * conduit tab is active so the strip always edits the conduit the player is looking at.
 */
@Mixin(value = GuiExternalConnection.class, remap = false)
public abstract class EioGuiExternalConnectionMixin implements EioGuiExternalConnectionAccess {

    @Shadow
    private List<IConduit> conduits;

    @Shadow
    private int activeTab;

    @Override
    public IConduit eio$activeConduit() {
        if (this.conduits == null) return null;
        if (this.activeTab < 0 || this.activeTab >= this.conduits.size()) return null;
        return this.conduits.get(this.activeTab);
    }

    @Inject(method = { "initGui", "func_73866_w_" }, require = 1, at = @At("TAIL"))
    private void gtnhthing$initOverlay(final CallbackInfo ci) {
        EioConduitPanel.onGuiInit((GuiExternalConnection) (Object) this);
    }

    @Inject(method = { "drawGuiContainerBackgroundLayer", "func_146976_a" }, require = 1, at = @At("TAIL"))
    private void gtnhthing$drawOverlay(final float partialTicks, final int mouseX, final int mouseY,
        final CallbackInfo ci) {
        EioConduitPanel.draw((GuiExternalConnection) (Object) this, mouseX, mouseY);
    }

    @Inject(method = { "mouseClicked", "func_73864_a" }, require = 1, at = @At("HEAD"), cancellable = true)
    private void gtnhthing$clickOverlay(final int x, final int y, final int button, final CallbackInfo ci) {
        if (EioConduitPanel.mouseClicked((GuiExternalConnection) (Object) this, x, y, button)) ci.cancel();
    }
}
