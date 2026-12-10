package io.github.myrddraall.mcsingularity.core;

/** Link status shown on a pad. */
public enum PadStatus {
    /** Not powered, no channel, or not on a grid. */
    OFFLINE,
    NO_SINGULARITY,
    /** The partner singularity is not in any pad. */
    PARTNER_MISSING,
    /** The partner is in a pad on another grid, or in an unloaded chunk. */
    PARTNER_OFF_NETWORK,
    /** The partner's pad is riding a contraption. */
    PARTNER_IN_TRANSIT,
    /** More than two pads anywhere hold the same singularity pair. */
    ERROR_FULL,
    /** Spatial: the areas overlap, or one holds the other pad, so the swap cannot run. */
    INTERFERENCE,
    /** Linked, but neither pad can send (both receive-only). */
    NO_LINK_MODE,
    LINKED
}
