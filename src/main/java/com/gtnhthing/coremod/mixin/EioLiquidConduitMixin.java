package com.gtnhthing.coremod.mixin;

import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioLiquidAccess;
import com.gtnhthing.eio.EioLiquidConduitAccess;
import com.gtnhthing.eio.LiquidSchedule;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.liquid.LiquidConduit;
import crazypants.enderio.conduit.liquid.LiquidConduitNetwork;

@Mixin(value = LiquidConduit.class, remap = false)
public abstract class EioLiquidConduitMixin implements LiquidSchedule.Port {

    @Shadow
    private LiquidConduitNetwork network;

    @Shadow
    private void doExtract() {
        throw new AssertionError();
    }

    @Shadow
    private int pushLiquid(ForgeDirection side, FluidStack stack, boolean push, int token) {
        throw new AssertionError();
    }

    @Unique
    private LiquidSchedule gtnhthing$schedule;

    @Redirect(
        method = "updateEntity",
        at = @At(value = "INVOKE", target = "Lcrazypants/enderio/conduit/liquid/LiquidConduit;doExtract()V"),
        require = 1)
    private void gtnhthing$extract(LiquidConduit self, World world) {
        if (world == null || !((Object) network instanceof EioLiquidAccess)
            || !LiquidSchedule.needed((EioConduitTuning) (Object) this)) {
            gtnhthing$schedule = null;
            doExtract();
            return;
        }
        if (gtnhthing$schedule == null) gtnhthing$schedule = new LiquidSchedule();
        gtnhthing$schedule.tick(this, world.getTotalWorldTime(), 9);
    }

    @Override
    public boolean eio$extractOnce(ForgeDirection side) {
        IFluidHandler tank = ((EioLiquidConduitAccess) (Object) this).eio$getTankContainer(
            ((IConduit) (Object) this).getLocation()
                .getLocation(side));
        if (tank == null) return false;
        ForgeDirection input = side.getOpposite();
        FluidTankInfo[] tanks = tank.getTankInfo(input);
        if (tanks == null) return false;
        for (FluidTankInfo info : tanks) {
            if (info == null || info.fluid == null || info.fluid.amount <= 0) continue;
            FluidStack available = tank.drain(input, LiquidConduit.MAX_EXTRACT_PER_TICK, false);
            if (available == null || available.amount <= 0
                || !((IFluidHandler) (Object) this).canFill(side, available.getFluid())) return false;
            int moved = pushLiquid(side, available, true, ((EioLiquidAccess) (Object) network).eio$nextPushToken());
            if (moved <= 0) return false;
            tank.drain(input, moved, true);
            if (network.getFluidType() == null) network.setFluidType(available);
            return true;
        }
        return false;
    }
}
