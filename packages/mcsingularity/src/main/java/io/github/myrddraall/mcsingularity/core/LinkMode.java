package io.github.myrddraall.mcsingularity.core;

/** What a linked pair of pads does. A is the first pad of the pair, B the second. */
public enum LinkMode {
    NONE,
    ENTITY_ONEWAY_TO_A,
    ENTITY_ONEWAY_TO_B,
    ENTITY_TWOWAY,
    SPATIAL_TWOWAY
}
