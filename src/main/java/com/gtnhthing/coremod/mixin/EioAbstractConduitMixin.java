package com.gtnhthing.coremod.mixin;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioOptConfig;

import crazypants.enderio.conduit.AbstractConduit;

@Mixin(value = AbstractConduit.class, remap = false)
public abstract class EioAbstractConduitMixin implements EioConduitTuning {

    @Unique
    private static final String GTNHTHING$TAG = "gtnhThingEioTuning";
    // Six bytes for intervals, two bits per side for flags. Only split ports need an array.
    @Unique
    private long gtnhthing$intervals;
    @Unique
    private int gtnhthing$flags;
    @Unique
    private int[] gtnhthing$cursors;

    @Unique
    private static boolean gtnhthing$valid(ForgeDirection dir) {
        return dir != null && dir.ordinal() < 6;
    }

    @Override
    public boolean eio$hasSleepOverrides() {
        return (gtnhthing$flags & 0x555) != 0;
    }

    @Override
    public boolean eio$hasIntervals() {
        return gtnhthing$intervals != 0;
    }

    @Override
    public int getExtractInterval(ForgeDirection dir) {
        return gtnhthing$valid(dir) ? (int) (gtnhthing$intervals >>> (dir.ordinal() * 8)) & 255 : 0;
    }

    @Override
    public void setExtractInterval(ForgeDirection dir, int ticks) {
        if (!gtnhthing$valid(dir)) return;
        int shift = dir.ordinal() * 8;
        long value = Math.max(0, Math.min(EioOptConfig.MAX_INTERVAL, ticks));
        gtnhthing$intervals = (gtnhthing$intervals & ~(255L << shift)) | (value << shift);
    }

    @Override
    public boolean isSleepDisabled(ForgeDirection dir) {
        return gtnhthing$valid(dir) && (gtnhthing$flags & (1 << (dir.ordinal() * 2))) != 0;
    }

    @Override
    public void setSleepDisabled(ForgeDirection dir, boolean disabled) {
        if (!gtnhthing$valid(dir)) return;
        int bit = 1 << (dir.ordinal() * 2);
        gtnhthing$flags = disabled ? gtnhthing$flags | bit : gtnhthing$flags & ~bit;
    }

    @Override
    public boolean isMathSplit(ForgeDirection dir) {
        return gtnhthing$valid(dir) && (gtnhthing$flags & (2 << (dir.ordinal() * 2))) != 0;
    }

    @Override
    public void setMathSplit(ForgeDirection dir, boolean enabled) {
        if (!gtnhthing$valid(dir)) return;
        int bit = 2 << (dir.ordinal() * 2);
        gtnhthing$flags = enabled ? gtnhthing$flags | bit : gtnhthing$flags & ~bit;
        if (!enabled) setSplitCursor(dir, 0);
    }

    @Override
    public int getSplitCursor(ForgeDirection dir) {
        return gtnhthing$cursors == null || !gtnhthing$valid(dir) ? 0 : gtnhthing$cursors[dir.ordinal()];
    }

    @Override
    public void setSplitCursor(ForgeDirection dir, int cursor) {
        if (!gtnhthing$valid(dir)) return;
        if (gtnhthing$cursors == null) {
            if (cursor <= 0) return;
            gtnhthing$cursors = new int[6];
        }
        gtnhthing$cursors[dir.ordinal()] = Math.max(0, cursor);
    }

    @Inject(method = "writeToNBT", at = @At("TAIL"))
    private void gtnhthing$writeTuning(NBTTagCompound root, CallbackInfo ci) {
        if (gtnhthing$intervals == 0 && gtnhthing$flags == 0) {
            root.removeTag(GTNHTHING$TAG);
            return;
        }
        NBTTagCompound tag = new NBTTagCompound();
        int[] values = new int[6];
        byte[] flags = new byte[6];
        for (ForgeDirection d : ForgeDirection.VALID_DIRECTIONS) {
            values[d.ordinal()] = getExtractInterval(d);
            flags[d.ordinal()] = (byte) ((gtnhthing$flags >>> (2 * d.ordinal())) & 3);
        }
        tag.setIntArray("intervals", values);
        tag.setByteArray("flags", flags);
        if (gtnhthing$cursors != null) tag.setIntArray("cursors", gtnhthing$cursors.clone());
        root.setTag(GTNHTHING$TAG, tag);
    }

    @Inject(method = "readFromNBT", at = @At("TAIL"))
    private void gtnhthing$readTuning(NBTTagCompound root, short version, CallbackInfo ci) {
        gtnhthing$intervals = 0;
        gtnhthing$flags = 0;
        gtnhthing$cursors = null;
        if (!root.hasKey(GTNHTHING$TAG, 10)) return;
        NBTTagCompound tag = root.getCompoundTag(GTNHTHING$TAG);
        int[] values = tag.getIntArray("intervals");
        byte[] flags = tag.getByteArray("flags");
        int[] cursors = tag.getIntArray("cursors");
        for (ForgeDirection d : ForgeDirection.VALID_DIRECTIONS) {
            int i = d.ordinal();
            if (i < values.length) setExtractInterval(d, values[i]);
            if (i < flags.length) gtnhthing$flags |= (flags[i] & 3) << (2 * i);
            if (i < cursors.length && isMathSplit(d)) setSplitCursor(d, cursors[i]);
        }
    }
}
