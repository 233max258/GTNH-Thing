package com.gtnhthing.eio;

import net.minecraftforge.common.util.ForgeDirection;

/**
 * Per-side tunables added to EnderIO 1.7.10 conduits by this mod.
 *
 * <p>
 * Implemented by a Mixin on {@code AbstractConduit}, so every conduit (item, liquid and gas) carries
 * the data and persists it in its own NBT without touching EnderIO's classes on disk.
 */
public interface EioConduitTuning {

    boolean eio$hasIntervals();

    boolean eio$hasSleepOverrides();

    /** Extraction interval in ticks; {@code 0} keeps EnderIO's native pacing. */
    int getExtractInterval(ForgeDirection dir);

    void setExtractInterval(ForgeDirection dir, int ticks);

    /** When true this side never backs off after a failed extraction. */
    boolean isSleepDisabled(ForgeDirection dir);

    void setSleepDisabled(ForgeDirection dir, boolean disabled);

    /** Split extracted items evenly across all valid outputs in one extraction (item conduits only). */
    boolean isMathSplit(ForgeDirection dir);

    void setMathSplit(ForgeDirection dir, boolean enabled);

    /** Rotating start index used by the even-split distributor. */
    int getSplitCursor(ForgeDirection dir);

    void setSplitCursor(ForgeDirection dir, int cursor);
}
