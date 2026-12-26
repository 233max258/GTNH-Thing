package com.gtnhthing.eio;

import net.minecraftforge.common.util.ForgeDirection;

/** Access to the protected gas-conduit extraction predicate (mixin on AbstractGasConduit). */
public interface EioGasConduitAccess {

    boolean eio$autoExtractForDir(ForgeDirection dir);
}
