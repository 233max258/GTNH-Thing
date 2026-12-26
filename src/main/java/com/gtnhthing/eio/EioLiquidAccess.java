package com.gtnhthing.eio;

import java.lang.reflect.Method;

import crazypants.enderio.conduit.liquid.LiquidConduitNetwork;

/**
 * Bridge to {@code LiquidConduitNetwork.getNextPushToken()}, which is package-private in EnderIO's
 * liquid package and therefore not callable from this mod's package directly.
 */
public final class EioLiquidAccess {

    private static final Method NEXT_PUSH_TOKEN;

    static {
        Method m = null;
        try {
            m = LiquidConduitNetwork.class.getDeclaredMethod("getNextPushToken");
            m.setAccessible(true);
        } catch (final Throwable ignored) {
            m = null;
        }
        NEXT_PUSH_TOKEN = m;
    }

    private EioLiquidAccess() {}

    public static int nextPushToken(final LiquidConduitNetwork network) {
        if (NEXT_PUSH_TOKEN == null) return -1;
        try {
            return ((Integer) NEXT_PUSH_TOKEN.invoke(network)).intValue();
        } catch (final Throwable t) {
            return -1;
        }
    }
}
