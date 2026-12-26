package com.gtnhthing.coremod.mixin;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.IFluidHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import com.enderio.core.common.util.BlockCoord;
import com.gtnhthing.eio.EioLiquidConduitAccess;

import crazypants.enderio.conduit.liquid.AbstractLiquidConduit;

/** Exposes protected helpers of {@code AbstractLiquidConduit} to the optimizer mixins. */
@Mixin(value = AbstractLiquidConduit.class, remap = false)
public interface EioLiquidConduitAccessMixin extends EioLiquidConduitAccess {

    @Override
    @Invoker("hasExtractableMode")
    boolean eio$hasExtractableMode();

    @Override
    @Invoker("autoExtractForDir")
    boolean eio$autoExtractForDir(final ForgeDirection dir);

    @Override
    @Invoker("getTankContainer")
    IFluidHandler eio$getTankContainer(final BlockCoord bc);
}
