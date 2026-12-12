package io.github.myrddraall.aesingularity.core;

/** What a pad can do, set by the component in its mode slot. */
public enum PadMode {
    /** Empty mode slot: only receives entities. */
    RECEIVE_ONLY(false, true, false, false),
    /** An entity component (1k-256k): sends and receives entities of every kind, players and items included. */
    ENTITY(true, true, false, false),
    /** A spatial cell component: swaps space, entities included. With a non-spatial partner it acts as {@link #ENTITY}. */
    SPATIAL(true, true, true, false),
    /** An AE2 cell component (1k-256k): sends only items (dropped items and XP orbs); receives anything. */
    ITEMS(true, true, false, true);

    public final boolean sendsEntities;
    public final boolean receivesEntities;
    public final boolean swapsSpace;
    /** Sends only dropped items and XP orbs. */
    public final boolean sendsOnlyItems;

    PadMode(boolean sendsEntities, boolean receivesEntities, boolean swapsSpace, boolean sendsOnlyItems) {
        this.sendsEntities = sendsEntities;
        this.receivesEntities = receivesEntities;
        this.swapsSpace = swapsSpace;
        this.sendsOnlyItems = sendsOnlyItems;
    }
}
