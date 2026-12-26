package com.gtnhthing.eio;

import java.lang.reflect.Method;

import net.minecraft.world.World;

/**
 * Reads the conduit bundle's world tick counter without compiling against {@code IConduitBundle}
 * (whose optional integration super-interfaces are not part of this mod's compile classpath).
 */
public final class EioWorldTime {

    private static final Method GET_BUNDLE;
    private static final Method GET_WORLD;

    static {
        Method getBundle = null;
        Method getWorld = null;
        try {
            final Class<?> conduit = Class.forName("crazypants.enderio.conduit.IConduit");
            final Class<?> bundle = Class.forName("crazypants.enderio.conduit.IConduitBundle");
            getBundle = conduit.getMethod("getBundle");
            getWorld = bundle.getMethod("getWorld");
        } catch (final Throwable ignored) {
            // leave null: callers treat -1 as "timing unavailable" and keep native behavior
        }
        GET_BUNDLE = getBundle;
        GET_WORLD = getWorld;
    }

    private EioWorldTime() {}

    /** Returns the server world time of the conduit's bundle, or {@code -1} if not attached. */
    public static long nowOrNegative(final Object conduit) {
        if (GET_BUNDLE == null || GET_WORLD == null) return -1L;
        try {
            final Object bundle = GET_BUNDLE.invoke(conduit);
            if (bundle == null) return -1L;
            final Object world = GET_WORLD.invoke(bundle);
            if (!(world instanceof World)) return -1L;
            return ((World) world).getTotalWorldTime();
        } catch (final Throwable t) {
            return -1L;
        }
    }
}
