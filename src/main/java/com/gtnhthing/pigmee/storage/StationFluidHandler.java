package com.gtnhthing.pigmee.storage;

import java.util.IdentityHashMap;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;

import com.gtnhthing.pigmee.TilePigmeeSynthesisStation;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEFluidStackType;

/** 把合成站六邻里的 Forge {@link IFluidHandler} 聚合成 AE2 的流体存储处理器。 */
public class StationFluidHandler implements IMEInventoryHandler<IAEFluidStack> {

    private final TilePigmeeSynthesisStation host;

    public StationFluidHandler(final TilePigmeeSynthesisStation host) {
        this.host = host;
    }

    @Override
    public IAEFluidStack injectItems(final IAEFluidStack input, final Actionable mode, final BaseActionSource src) {
        if (input == null || input.getStackSize() <= 0) {
            return null;
        }
        final FluidStack wanted = input.getFluidStack();
        if (wanted == null || wanted.getFluid() == null) {
            return input;
        }
        long remaining = input.getStackSize();
        final IdentityHashMap<IFluidHandler, Boolean> seen = new IdentityHashMap<IFluidHandler, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.fluid == null || seen.containsKey(neighbor.fluid)) {
                continue;
            }
            seen.put(neighbor.fluid, Boolean.TRUE);
            final IFluidHandler handler = neighbor.fluid;
            final ForgeDirection side = neighbor.neighborSide;
            if (mode == Actionable.SIMULATE) {
                final FluidStack offer = wanted.copy();
                offer.amount = (int) Math.min(remaining, Integer.MAX_VALUE);
                final int filled = handler.fill(side, offer, false);
                if (filled > 0) {
                    remaining -= Math.min(remaining, filled);
                }
            } else {
                while (remaining > 0) {
                    final FluidStack offer = wanted.copy();
                    offer.amount = (int) Math.min(remaining, Integer.MAX_VALUE);
                    final int filled = handler.fill(side, offer, true);
                    if (filled <= 0) {
                        break;
                    }
                    remaining -= Math.min(remaining, filled);
                }
            }
            if (remaining <= 0) {
                break;
            }
        }
        if (remaining <= 0) {
            return null;
        }
        final IAEFluidStack leftover = input.copy();
        leftover.setStackSize(remaining);
        return leftover;
    }

    @Override
    public IAEFluidStack extractItems(final IAEFluidStack request, final Actionable mode, final BaseActionSource src) {
        if (request == null || request.getStackSize() <= 0) {
            return null;
        }
        final FluidStack wanted = request.getFluidStack();
        if (wanted == null || wanted.getFluid() == null) {
            return null;
        }
        long remaining = request.getStackSize();
        long extracted = 0;
        final IdentityHashMap<IFluidHandler, Boolean> seen = new IdentityHashMap<IFluidHandler, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.fluid == null || seen.containsKey(neighbor.fluid)) {
                continue;
            }
            seen.put(neighbor.fluid, Boolean.TRUE);
            final IFluidHandler handler = neighbor.fluid;
            final ForgeDirection side = neighbor.neighborSide;
            if (mode == Actionable.SIMULATE) {
                long available = 0;
                final FluidTankInfo[] infos = handler.getTankInfo(side);
                if (infos != null) {
                    for (final FluidTankInfo info : infos) {
                        if (info != null && info.fluid != null
                            && info.fluid.amount > 0
                            && info.fluid.isFluidEqual(wanted)) {
                            available += info.fluid.amount;
                        }
                    }
                } else {
                    final FluidStack sim = handler.drain(side, (int) Math.min(remaining, Integer.MAX_VALUE), false);
                    if (sim != null && sim.amount > 0 && sim.isFluidEqual(wanted)) {
                        available = sim.amount;
                    }
                }
                final long take = Math.min(remaining, available);
                remaining -= take;
                extracted += take;
            } else {
                while (remaining > 0) {
                    final FluidStack got = handler.drain(side, (int) Math.min(remaining, Integer.MAX_VALUE), true);
                    if (got == null || got.amount <= 0 || got.getFluid() == null || !got.isFluidEqual(wanted)) {
                        break;
                    }
                    final int taken = (int) Math.min(remaining, got.amount);
                    remaining -= taken;
                    extracted += taken;
                }
            }
            if (remaining <= 0) {
                break;
            }
        }
        if (extracted <= 0) {
            return null;
        }
        final IAEFluidStack result = request.copy();
        result.setStackSize(extracted);
        return result;
    }

    @Override
    public IItemList<IAEFluidStack> getAvailableItems(final IItemList<IAEFluidStack> out, final int iteration) {
        final IdentityHashMap<IFluidHandler, Boolean> seen = new IdentityHashMap<IFluidHandler, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.fluid == null || seen.containsKey(neighbor.fluid)) {
                continue;
            }
            seen.put(neighbor.fluid, Boolean.TRUE);
            final FluidTankInfo[] infos = neighbor.fluid.getTankInfo(neighbor.neighborSide);
            if (infos == null) {
                continue;
            }
            for (final FluidTankInfo info : infos) {
                if (info == null || info.fluid == null || info.fluid.amount <= 0) {
                    continue;
                }
                final IAEFluidStack aeStack = AEFluidStack.create(info.fluid);
                if (aeStack != null) {
                    out.addStorage(aeStack);
                }
            }
        }
        return out;
    }

    @Override
    public AccessRestriction getAccess() {
        return AccessRestriction.READ_WRITE;
    }

    @Override
    public boolean isPrioritized(final IAEFluidStack input) {
        return false;
    }

    @Override
    public boolean canAccept(final IAEFluidStack input) {
        return true;
    }

    @Override
    public int getPriority() {
        return 0;
    }

    @Override
    public int getSlot() {
        return 0;
    }

    @Override
    public boolean validForPass(final int i) {
        return true;
    }

    @Override
    public StorageChannel getChannel() {
        return StorageChannel.FLUIDS;
    }

    @Override
    public IAEStackType<?> getStackType() {
        return AEFluidStackType.FLUID_STACK_TYPE;
    }
}
