package io.github.myrddraall.mcsingularity.core;

/** Link status shown on a pad. */
public enum PadStatus {
    /** Not powered, no channel, or not on a grid. */
    OFFLINE,
    NO_SINGULARITY,
    /** The partner singularity is not in any pad on this grid. */
    PARTNER_MISSING,
    /** More than two pads on the grid hold the same singularity pair. */
    ERROR_FULL,
    /** Linked, but neither pad can send (both receive-only). */
    NO_LINK_MODE,
    /** Linked across dimensions; cross-dimension transfer arrives in Phase 2. */
    DIFFERENT_DIMENSION,
    LINKED
}
