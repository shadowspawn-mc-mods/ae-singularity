package io.github.myrddraall.mcsingularity.core;

/** Redstone control for sending. */
public enum SendMode {
    IGNORE, HIGH_SIGNAL, LOW_SIGNAL, PULSE, NEVER;

    /** @param pendingPulse a rising edge was latched since the last send attempt */
    public boolean allows(boolean powered, boolean pendingPulse) {
        return activity(powered, pendingPulse).isRunning();
    }

    /** What sending is doing in this mode, given the signal and any latched pulse. */
    public PadActivity activity(boolean powered, boolean pendingPulse) {
        return switch (this) {
            case IGNORE -> PadActivity.ACTIVE;
            case HIGH_SIGNAL -> powered ? PadActivity.ACTIVE : PadActivity.NEEDS_SIGNAL;
            case LOW_SIGNAL -> powered ? PadActivity.SIGNAL_BLOCKS : PadActivity.ACTIVE;
            case PULSE -> pendingPulse ? PadActivity.PULSE_READY : PadActivity.WAITING_PULSE;
            case NEVER -> PadActivity.NEVER;
        };
    }
}
