package com.gtnhthing.coremod.mixin;

import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import com.gtnhthing.eio.EioGasConduitAccess;

import crazypants.enderio.conduit.gas.AbstractGasConduit;

/** Exposes the protected extraction predicate of {@code AbstractGasConduit}. */
@Mixin(value = AbstractGasConduit.class, remap = false)
public interface EioGasConduitAccessMixin extends EioGasConduitAccess {

    @Override
    @Invoker("autoExtractForDir")
    boolean eio$autoExtractForDir(final ForgeDirection dir);
}
