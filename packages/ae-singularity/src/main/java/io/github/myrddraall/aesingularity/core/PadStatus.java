package io.github.myrddraall.aesingularity.core;

/** Link status shown on a pad. */
public enum PadStatus {
    /** Not placed, or not on a grid yet. */
    OFFLINE,
    /** The ME network has not finished starting up. */
    BOOTING,
    /** The ME network has no power. */
    NO_POWER,
    /** The ME network has no channel for the pad. */
    NO_CHANNEL,
    NO_SINGULARITY,
    /** The partner singularity is not in any pad. */
    PARTNER_MISSING,
    /** The partner is in a pad on another grid. */
    PARTNER_OFF_NETWORK,
    /** The partner's pad is in an unloaded chunk. */
    PARTNER_UNLOADED,
    /** The partner's pad is on this grid but offline; the detail is its status's ordinal. */
    PARTNER_OFFLINE,
    /** The partner's pad is riding a contraption. */
    PARTNER_IN_TRANSIT,
    /** More than two pads anywhere hold the same singularity pair; the detail is how many. */
    ERROR_FULL,
    /** Spatial: the swap cannot run; the detail holds the {@code INTERFERE_*} causes. */
    INTERFERENCE,
    /** Linked, but neither pad can send (both receive-only). */
    NO_LINK_MODE,
    LINKED;

    /** Interference causes, as bits of the status detail, from the pad's own point of view. */
    public static final int INTERFERE_OVERLAP = 1;
    public static final int INTERFERE_SELF_IN_PARTNER_AREA = 2;
    public static final int INTERFERE_PARTNER_IN_SELF_AREA = 4;
}
