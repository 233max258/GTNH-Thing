package com.gtnhthing.eio;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.eio.network.PacketEioTuneState;

import crazypants.enderio.conduit.IConduit;

/** Server-side read/apply helpers for the EnderIO conduit optimizer. */
public final class EioTuneServer {

    /** 64 blocks is generous enough for any GUI interaction while still rejecting remote spoofing. */
    public static final double MAX_REACH_SQ = 64.0 * 64.0;

    private EioTuneServer() {}

    public static boolean canReach(final net.minecraft.entity.player.EntityPlayerMP player, final int x, final int y,
        final int z) {
        if (player == null || player.worldObj == null) return false;
        if (!player.worldObj.blockExists(x, y, z)) return false;
        return player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= MAX_REACH_SQ;
    }

    public static PacketEioTuneState snapshot(final World world, final int x, final int y, final int z,
        final ForgeDirection side) {
        final PacketEioTuneState state = new PacketEioTuneState(x, y, z, side == null ? 0 : side.ordinal());
        if (world == null || side == null) return state;
        final TileEntity te = world.getTileEntity(x, y, z);
        final boolean[] seen = new boolean[3];
        for (final Object raw : EioBundleAccess.conduits(te)) {
            if (!(raw instanceof IConduit)) continue;
            final int kind = EioConduitKinds.kindOf((IConduit) raw);
            if (kind < 0 || kind >= seen.length || seen[kind]) continue;
            if (!(raw instanceof EioConduitTuning)) continue;
            final EioConduitTuning tuning = (EioConduitTuning) raw;
            seen[kind] = true;
            state.entries.add(
                new EioTuneEntry(
                    kind,
                    tuning.getExtractInterval(side),
                    EioOptConfig.sleepLimit(kind, tuning.isSleepDisabled(side)) == 0,
                    kind == EioOptConfig.KIND_ITEM && tuning.isMathSplit(side)));
        }
        return state;
    }

    public static boolean apply(final World world, final int x, final int y, final int z, final ForgeDirection side,
        final int kind, final int interval, final boolean sleepDisabled, final boolean mathSplit) {
        if (world == null || side == null || kind < 0 || kind > 2) return false;
        final TileEntity te = world.getTileEntity(x, y, z);
        for (final Object raw : EioBundleAccess.conduits(te)) {
            if (!(raw instanceof IConduit)) continue;
            if (EioConduitKinds.kindOf((IConduit) raw) != kind) continue;
            if (!(raw instanceof EioConduitTuning)) return false;
            final EioConduitTuning tuning = (EioConduitTuning) raw;
            if (EioOptConfig.customFrequencyEnabled(kind))
                tuning.setExtractInterval(side, EioOptConfig.normalizeInterval(kind, interval));
            if (EioOptConfig.smartSleepToggle() && EioOptConfig.maxSleep(kind) > 0)
                tuning.setSleepDisabled(side, sleepDisabled);
            tuning.setMathSplit(side, kind == EioOptConfig.KIND_ITEM && mathSplit);
            te.markDirty();
            return true;
        }
        return false;
    }

    public static List<EioTuneEntry> entries(final PacketEioTuneState state) {
        return new ArrayList<>(state.entries);
    }
}
