package com.gtnhthing.eio;

import crazypants.enderio.conduit.IConduit;

/** Mixin accessor for EnderIO's external-connection GUI. */
public interface EioGuiExternalConnectionAccess {

    /** Conduit whose settings tab is currently shown. */
    IConduit eio$activeConduit();
}
