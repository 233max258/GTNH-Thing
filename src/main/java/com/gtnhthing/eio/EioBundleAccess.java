package com.gtnhthing.eio;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;

/**
 * Accesses {@code TileConduitBundle.getConduits()} without linking against {@code IConduitBundle}:
 * that interface extends optional mod APIs which are not on this mod's compile classpath.
 */
public final class EioBundleAccess {

    private static volatile Method getConduits;

    private EioBundleAccess() {}

    private static Method method() {
        Method m = getConduits;
        if (m == null) {
            synchronized (EioBundleAccess.class) {
                m = getConduits;
                if (m == null) {
                    try {
                        final Class<?> tile = Class.forName("crazypants.enderio.conduit.TileConduitBundle");
                        m = tile.getMethod("getConduits");
                        getConduits = m;
                    } catch (final Throwable t) {
                        return null;
                    }
                }
            }
        }
        return m;
    }

    public static boolean isBundle(final Object tile) {
        if (tile == null) return false;
        final Method m = method();
        return m != null && m.getDeclaringClass()
            .isInstance(tile);
    }

    public static Collection<?> conduits(final Object tile) {
        if (!isBundle(tile)) return Collections.emptyList();
        try {
            final Object result = method().invoke(tile);
            if (result instanceof Collection) return (Collection<?>) result;
        } catch (final Throwable ignored) {
            // fall through: treat as a bundle with no readable conduits
        }
        return Collections.emptyList();
    }
}
