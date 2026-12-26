package com.gtnhthing.eio;

/** One tunable conduit entry shown in the optimizer GUI. */
public final class EioTuneEntry {

    public final int kind;
    public int interval;
    public boolean sleepDisabled;
    public boolean mathSplit;

    public EioTuneEntry(final int kind, final int interval, final boolean sleepDisabled, final boolean mathSplit) {
        this.kind = kind;
        this.interval = interval;
        this.sleepDisabled = sleepDisabled;
        this.mathSplit = kind == EioOptConfig.KIND_ITEM && mathSplit;
    }

    public int flags() {
        int flags = 0;
        if (this.sleepDisabled) flags |= 1;
        if (this.mathSplit) flags |= 2;
        return flags;
    }
}
