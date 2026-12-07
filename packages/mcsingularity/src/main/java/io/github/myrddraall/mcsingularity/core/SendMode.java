package io.github.myrddraall.mcsingularity.core;

/** Redstone control for sending. */
public enum SendMode {
    IGNORE, HIGH_SIGNAL, LOW_SIGNAL,
    /** Send on pulse: each pulse gives one scan, whatever it finds. */
    PULSE,
    /** Scan on pulse: a pulse starts scanning, which goes on until something is sent. */
    SCAN_ON_PULSE,
    NEVER;

    /** @param pendingPulse a rising edge was latched and not yet used up */
    public boolean allows(boolean powered, boolean pendingPulse) {
        return activity(powered, pendingPulse).isRunning();
    }

    /** True for the modes armed by a rising edge. */
    public boolean isPulsed() {
        return this == PULSE || this == SCAN_ON_PULSE;
    }

    /** What sending is doing in this mode, given the signal and any latched pulse. */
    public PadActivity activity(boolean powered, boolean pendingPulse) {
        return switch (this) {
            case IGNORE -> PadActivity.ACTIVE;
            case HIGH_SIGNAL -> powered ? PadActivity.ACTIVE : PadActivity.NEEDS_SIGNAL;
            case LOW_SIGNAL -> powered ? PadActivity.SIGNAL_BLOCKS : PadActivity.ACTIVE;
            case PULSE -> pendingPulse ? PadActivity.PULSE_READY : PadActivity.WAITING_PULSE;
            case SCAN_ON_PULSE -> pendingPulse ? PadActivity.ACTIVE : PadActivity.WAITING_PULSE;
            case NEVER -> PadActivity.NEVER;
        };
    }
}
