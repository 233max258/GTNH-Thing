package com.gtnhthing.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.enderio.core.client.gui.GuiContainerBase;
import com.gtnhthing.eio.client.EioConduitPanel;

import crazypants.enderio.conduit.gui.GuiExternalConnection;

/**
 * Forwards typing to the optimizer strip while EnderIO's external-connection GUI is open, so the
 * numeric field can capture digits / backspace before EnderIO or the screen handles them.
 */
@Mixin(value = GuiContainerBase.class, remap = false)
public abstract class EioGuiContainerBaseMixin {

    @Inject(method = { "keyTyped", "func_73869_a" }, require = 1, at = @At("HEAD"), cancellable = true)
    private void gtnhthing$keyTyped(final char typedChar, final int keyCode, final CallbackInfo ci) {
        if ((Object) this instanceof GuiExternalConnection) {
            if (EioConduitPanel.keyTyped((GuiExternalConnection) (Object) this, typedChar, keyCode)) ci.cancel();
        }
    }
}
