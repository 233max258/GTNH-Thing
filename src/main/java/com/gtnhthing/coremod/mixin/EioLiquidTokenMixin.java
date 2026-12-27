package com.gtnhthing.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import com.gtnhthing.eio.EioLiquidAccess;

import crazypants.enderio.conduit.liquid.LiquidConduitNetwork;

@Mixin(value = LiquidConduitNetwork.class, remap = false)
public interface EioLiquidTokenMixin extends EioLiquidAccess {

    @Override
    @Invoker("getNextPushToken")
    int eio$nextPushToken();
}
