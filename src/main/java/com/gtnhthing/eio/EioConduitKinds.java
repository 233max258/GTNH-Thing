package com.gtnhthing.eio;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.gas.IGasConduit;
import crazypants.enderio.conduit.item.IItemConduit;
import crazypants.enderio.conduit.liquid.ILiquidConduit;

/** Maps conduit instances to the three optimizer families. */
public final class EioConduitKinds {

    private EioConduitKinds() {}

    public static int kindOf(final IConduit conduit) {
        if (conduit instanceof IItemConduit) return EioOptConfig.KIND_ITEM;
        if (conduit instanceof ILiquidConduit) return EioOptConfig.KIND_FLUID;
        if (conduit instanceof IGasConduit) return EioOptConfig.KIND_GAS;
        return -1;
    }

    public static int kindOfName(final String name) {
        if ("item".equals(name)) return EioOptConfig.KIND_ITEM;
        if ("fluid".equals(name)) return EioOptConfig.KIND_FLUID;
        if ("gas".equals(name)) return EioOptConfig.KIND_GAS;
        return -1;
    }

    public static String nameOf(final int kind) {
        switch (kind) {
            case EioOptConfig.KIND_ITEM:
                return "item";
            case EioOptConfig.KIND_FLUID:
                return "fluid";
            case EioOptConfig.KIND_GAS:
                return "gas";
            default:
                return "unknown";
        }
    }

    public static Class<? extends IConduit> conduitClass(final int kind) {
        switch (kind) {
            case EioOptConfig.KIND_ITEM:
                return IItemConduit.class;
            case EioOptConfig.KIND_FLUID:
                return ILiquidConduit.class;
            case EioOptConfig.KIND_GAS:
                return IGasConduit.class;
            default:
                return null;
        }
    }
}
