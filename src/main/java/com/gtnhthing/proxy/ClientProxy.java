package com.gtnhthing.proxy;

import cpw.mods.fml.common.Loader;

public class ClientProxy extends CommonProxy {

    /**
     * NEI resolves recipe-transfer handlers by exact screen class, so the WCWT has to hand it one;
     * without it the fill button stays disabled and reads "Mismatch Crafting Grid" instead. The
     * reference to the integration class sits inside the guard on purpose: {@code NeiIntegration}
     * implements a NEI interface and cannot even be loaded when NEI is absent.
     */
    @Override
    public void init() {
        super.init();
        com.gtnhthing.client.WcwtKeys.register();
        com.gtnhthing.integration.TooltipProbe.register();
        if (Loader.isModLoaded("NotEnoughItems")) {
            com.gtnhthing.integration.NeiIntegration.register();
            // F over a hovered item fills the terminal search box - the 1.7.10 counterpart of the
            // fill-search hotkey the 1.21 screen listens for. Registered here so it applies to
            // every AE2 terminal, not only the WCWT one.
            com.gtnhthing.integration.NeiSearchFill.register();
            // The hammer next to NEI's "+": pulls a crafting recipe's materials out of the network
            // into the terminal's own 3x3. NEI's own button list is rebuilt through an event, so
            // this needs no mixin - see NeiHammerButtonHandler.
            com.gtnhthing.integration.NeiHammerButtonHandler.register();
            // The magnet filter page is a plain GuiContainer, so AE2's drag-n-drop never reaches it.
            com.gtnhthing.integration.NeiMagnetDrag.register();
        }
    }

    /**
     * Machine recipes have to wait for post-init: their overlay idents come from GT's recipe
     * categories, and that registry is still empty while {@code init} runs.
     */
    @Override
    public void postInit() {
        super.postInit();
        if (Loader.isModLoaded("NotEnoughItems")) {
            com.gtnhthing.integration.NeiIntegration.registerProcessing();
        }
    }
}
