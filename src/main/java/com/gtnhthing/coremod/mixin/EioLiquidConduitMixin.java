package com.gtnhthing.coremod.mixin;

import java.util.Set;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.eio.ConduitRetry;
import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioLiquidAccess;
import com.gtnhthing.eio.EioLiquidConduitAccess;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioWorldTime;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.liquid.LiquidConduit;
import crazypants.enderio.conduit.liquid.LiquidConduitNetwork;

/**
 * Interval and smart-sleep scheduling for the basic liquid conduit's extraction pass. Each external
 * connection gets its own schedule; extraction itself still goes through the conduit's own
 * {@code pushLiquid} so pipe networks behave exactly as before.
 *
 * <p>
 * If no side uses a custom interval the original method runs untouched (including EnderIO's own
 * failure backoff). Sides left at "native" inside a mixed conduit keep that same backoff.
 */
@Mixin(value = LiquidConduit.class, remap = false)
public abstract class EioLiquidConduitMixin {

    @Shadow
    private LiquidConduitNetwork network;

    @Shadow
    private int pushLiquid(final ForgeDirection from, final FluidStack pushStack, final boolean doPush,
        final int token) {
        throw new AssertionError();
    }

    @Unique
    private final ConduitRetry gtnhthing$retry = new ConduitRetry();

    @Unique
    private long gtnhthing$nativeTicks = 0;

    @Inject(method = "doExtract", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$doExtract(final CallbackInfo ci) {
        final EioConduitTuning tuning = (EioConduitTuning) (Object) this;
        boolean anyCustom = false;
        for (final ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
            if (EioOptConfig.effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir)) > 0) {
                anyCustom = true;
                break;
            }
        }
        if (!anyCustom) return;

        ci.cancel();
        final EioLiquidConduitAccess access = (EioLiquidConduitAccess) (Object) this;
        if (!access.eio$hasExtractableMode()) return;
        final Set<ForgeDirection> external = ((IConduit) (Object) this).getExternalConnections();
        if (external == null) return;
        final long now = EioWorldTime.nowOrNegative(this);
        if (now < 0) return;

        boolean hasNative = false;
        for (final ForgeDirection dir : external) {
            if (access.eio$autoExtractForDir(dir)
                && EioOptConfig.effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir)) == 0) {
                hasNative = true;
                break;
            }
        }
        boolean nativeDue = true;
        if (hasNative) {
            this.gtnhthing$nativeTicks++;
            // Same gate as EnderIO's LiquidConduit.doExtract (after 10 failing ticks, check each 10).
            nativeDue = !(this.gtnhthing$nativeTicks > 9 && this.gtnhthing$nativeTicks % 10 != 0);
        }

        for (final ForgeDirection dir : external) {
            if (!access.eio$autoExtractForDir(dir)) continue;
            final int interval = EioOptConfig
                .effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir));
            if (interval == 0) {
                if (!nativeDue) continue;
                if (this.gtnhthing$extractOnce(access, dir)) this.gtnhthing$nativeTicks = 0;
                continue;
            }
            final boolean sleepEnabled = EioOptConfig.smartSleepToggle() && !tuning.isSleepDisabled(dir);
            final int maxSleep = EioOptConfig.maxSleep(EioOptConfig.KIND_FLUID);
            if (!this.gtnhthing$retry.isDue(dir, now)) continue;

            final boolean moved = this.gtnhthing$extractOnce(access, dir);
            if (moved) {
                this.gtnhthing$retry.onSuccess(dir, now, interval);
            } else {
                this.gtnhthing$retry.onFailure(dir, now, interval, sleepEnabled, maxSleep);
            }
        }
    }

    @Unique
    private boolean gtnhthing$extractOnce(final EioLiquidConduitAccess access, final ForgeDirection dir) {
        final IFluidHandler extTank = access.eio$getTankContainer(
            ((IConduit) (Object) this).getLocation()
                .getLocation(dir));
        if (extTank == null) return false;

        boolean foundFluid = false;
        final FluidTankInfo[] info = extTank.getTankInfo(dir.getOpposite());
        if (info != null) {
            for (final FluidTankInfo inf : info) {
                if (inf != null && inf.fluid != null && inf.fluid.amount > 0) {
                    foundFluid = true;
                    break;
                }
            }
        }
        if (!foundFluid) return false;

        final FluidStack couldDrain = extTank.drain(dir.getOpposite(), LiquidConduit.MAX_EXTRACT_PER_TICK, false);
        if (couldDrain == null || couldDrain.amount <= 0
            || !((IFluidHandler) (Object) this).canFill(dir, couldDrain.getFluid())) return false;

        final int used = this
            .pushLiquid(dir, couldDrain, true, this.network == null ? -1 : EioLiquidAccess.nextPushToken(this.network));
        extTank.drain(dir.getOpposite(), used, true);
        if (used > 0 && this.network != null && this.network.getFluidType() == null) {
            this.network.setFluidType(couldDrain);
        }
        return used > 0;
    }
}
