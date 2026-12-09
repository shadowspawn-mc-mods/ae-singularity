package io.github.myrddraall.mcsingularity.core;

/** What a pad can do, set by the component in its mode slot. */
public enum PadMode {
    /** Empty mode slot: only receives entities. */
    RECEIVE_ONLY(false, true, false),
    /** A 1k-256k cell component: sends and receives entities. */
    ENTITY(true, true, false),
    /** A spatial cell component: swaps space (Phase 5) and also sends/receives entities. */
    SPATIAL(true, true, true);

    public final boolean sendsEntities;
    public final boolean receivesEntities;
    public final boolean swapsSpace;

    PadMode(boolean sendsEntities, boolean receivesEntities, boolean swapsSpace) {
        this.sendsEntities = sendsEntities;
        this.receivesEntities = receivesEntities;
        this.swapsSpace = swapsSpace;
    }
}
