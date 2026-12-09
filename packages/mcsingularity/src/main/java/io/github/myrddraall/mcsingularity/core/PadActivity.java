package io.github.myrddraall.mcsingularity.core;

/** What a pad's send or receive side is doing right now, given its redstone mode and signal. */
public enum PadActivity {
    /** Not applicable: a receive-only pad never sends. */
    NONE,
    /** Running: scanning to send, or accepting arrivals. */
    ACTIVE,
    /** Off until a redstone signal turns on (with-signal mode). */
    NEEDS_SIGNAL,
    /** Off while a redstone signal is on (without-signal mode). */
    SIGNAL_BLOCKS,
    /** A pulse mode, waiting for the signal to turn on. */
    WAITING_PULSE,
    /** A pulse is latched: send-on-pulse scans once as soon as it can; receive-on-pulse takes one arrival. */
    PULSE_READY,
    /** Set to never. */
    NEVER;

    /** Whether this side runs (apart from cooldown and energy). */
    public boolean isRunning() {
        return this == ACTIVE || this == PULSE_READY;
    }
}
