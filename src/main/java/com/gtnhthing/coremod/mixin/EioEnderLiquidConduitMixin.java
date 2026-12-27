package com.gtnhthing.coremod.mixin;

import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.LiquidSchedule;

import crazypants.enderio.conduit.liquid.AbstractEnderLiquidConduit;
import crazypants.enderio.conduit.liquid.EnderLiquidConduitNetwork;

@Mixin(value = AbstractEnderLiquidConduit.class, remap = false)
public abstract class EioEnderLiquidConduitMixin implements LiquidSchedule.Port {

    @Shadow
    private EnderLiquidConduitNetwork network;

    @Shadow
    private void doExtract() {
        throw new AssertionError();
    }

    @Unique
    private LiquidSchedule gtnhthing$schedule;

    @Redirect(
        method = "updateEntity",
        at = @At(
            value = "INVOKE",
            target = "Lcrazypants/enderio/conduit/liquid/AbstractEnderLiquidConduit;doExtract()V"),
        require = 1)
    private void gtnhthing$extract(AbstractEnderLiquidConduit self, World world) {
        if (world == null || network == null || !LiquidSchedule.needed((EioConduitTuning) (Object) this)) {
            gtnhthing$schedule = null;
            doExtract();
            return;
        }
        if (gtnhthing$schedule == null) gtnhthing$schedule = new LiquidSchedule();
        gtnhthing$schedule.tick(this, world.getTotalWorldTime(), 25);
    }

    @Override
    public boolean eio$extractOnce(ForgeDirection side) {
        return network.extractFrom((AbstractEnderLiquidConduit) (Object) this, side);
    }
}
