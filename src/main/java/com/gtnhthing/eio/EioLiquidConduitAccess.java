package com.gtnhthing.eio;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.IFluidHandler;

import com.enderio.core.common.util.BlockCoord;

/** Access to protected liquid-conduit helpers (implemented by a mixin on AbstractLiquidConduit). */
public interface EioLiquidConduitAccess {

    boolean eio$hasExtractableMode();

    boolean eio$autoExtractForDir(ForgeDirection dir);

    IFluidHandler eio$getTankContainer(BlockCoord bc);
}
