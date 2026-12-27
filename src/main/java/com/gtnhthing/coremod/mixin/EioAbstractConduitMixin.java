package com.gtnhthing.coremod.mixin;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.eio.EioConduitTuning;

import crazypants.enderio.conduit.AbstractConduit;

/**
 * Gives every EnderIO 1.7.10 conduit per-side optimizer settings and stores them in the conduit's
 * own NBT (inside the bundle tile entity), so they survive chunk saves and reloads.
 */
@Mixin(value = AbstractConduit.class, remap = false)
public abstract class EioAbstractConduitMixin implements EioConduitTuning {

    @Unique
    private static final String GTNHTHING$TAG = "gtnhThingEioTuning";

    @Unique
    private final int[] gtnhthing$intervals = new int[6];

    @Unique
    private final byte[] gtnhthing$flags = new byte[6];

    @Unique
    private final int[] gtnhthing$splitCursor = new int[6];

    @Override
    public int getExtractInterval(final ForgeDirection dir) {
        final int i = gtnhthing$index(dir);
        return i < 0 ? 0 : this.gtnhthing$intervals[i];
    }

    @Override
    public void setExtractInterval(final ForgeDirection dir, final int ticks) {
        final int i = gtnhthing$index(dir);
        if (i < 0) return;
        this.gtnhthing$intervals[i] = Math.max(0, Math.min(200, ticks));
    }

    @Override
    public boolean isSleepDisabled(final ForgeDirection dir) {
        final int i = gtnhthing$index(dir);
        return i >= 0 && (this.gtnhthing$flags[i] & 1) != 0;
    }

    @Override
    public void setSleepDisabled(final ForgeDirection dir, final boolean disabled) {
        final int i = gtnhthing$index(dir);
        if (i < 0) return;
        this.gtnhthing$flags[i] = (byte) (disabled ? this.gtnhthing$flags[i] | 1 : this.gtnhthing$flags[i] & ~1);
    }

    @Override
    public boolean isMathSplit(final ForgeDirection dir) {
        final int i = gtnhthing$index(dir);
        return i >= 0 && (this.gtnhthing$flags[i] & 2) != 0;
    }

    @Override
    public void setMathSplit(final ForgeDirection dir, final boolean enabled) {
        final int i = gtnhthing$index(dir);
        if (i < 0) return;
        this.gtnhthing$flags[i] = (byte) (enabled ? this.gtnhthing$flags[i] | 2 : this.gtnhthing$flags[i] & ~2);
    }

    @Override
    public int getSplitCursor(final ForgeDirection dir) {
        final int i = gtnhthing$index(dir);
        return i < 0 ? 0 : this.gtnhthing$splitCursor[i];
    }

    @Override
    public void setSplitCursor(final ForgeDirection dir, final int cursor) {
        final int i = gtnhthing$index(dir);
        if (i < 0) return;
        this.gtnhthing$splitCursor[i] = Math.max(0, cursor);
    }

    @Unique
    private static int gtnhthing$index(final ForgeDirection dir) {
        if (dir == null || dir.ordinal() < 0 || dir.ordinal() >= 6) return -1;
        return dir.ordinal();
    }

    @Inject(method = "writeToNBT", at = @At("TAIL"))
    private void gtnhthing$writeTuning(final NBTTagCompound nbtRoot, final CallbackInfo ci) {
        boolean any = false;
        for (int i = 0; i < 6; i++) {
            if (this.gtnhthing$intervals[i] != 0 || this.gtnhthing$flags[i] != 0
                || this.gtnhthing$splitCursor[i] != 0) {
                any = true;
                break;
            }
        }
        if (!any) return;
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setIntArray("intervals", this.gtnhthing$intervals);
        tag.setByteArray("flags", this.gtnhthing$flags);
        tag.setIntArray("cursors", this.gtnhthing$splitCursor);
        nbtRoot.setTag(GTNHTHING$TAG, tag);
    }

    @Inject(method = "readFromNBT", at = @At("TAIL"))
    private void gtnhthing$readTuning(final NBTTagCompound nbtRoot, final short nbtVersion, final CallbackInfo ci) {
        for (int i = 0; i < 6; i++) {
            this.gtnhthing$intervals[i] = 0;
            this.gtnhthing$flags[i] = 0;
            this.gtnhthing$splitCursor[i] = 0;
        }
        if (!nbtRoot.hasKey(GTNHTHING$TAG)) return;
        final Object raw = nbtRoot.getTag(GTNHTHING$TAG);
        if (!(raw instanceof NBTTagCompound)) return;
        final NBTTagCompound tag = (NBTTagCompound) raw;
        final int[] intervals = tag.getIntArray("intervals");
        if (intervals != null) {
            for (int i = 0; i < Math.min(6, intervals.length); i++) {
                this.gtnhthing$intervals[i] = Math.max(0, Math.min(200, intervals[i]));
            }
        }
        final byte[] flags = tag.getByteArray("flags");
        if (flags != null) {
            for (int i = 0; i < Math.min(6, flags.length); i++) {
                this.gtnhthing$flags[i] = flags[i];
            }
        }
        final int[] cursors = tag.getIntArray("cursors");
        if (cursors != null) {
            for (int i = 0; i < Math.min(6, cursors.length); i++) {
                this.gtnhthing$splitCursor[i] = Math.max(0, cursors[i]);
            }
        }
    }
}
