package io.github.myrddraall.mcsingularity.core;

/** Redstone control for sending. */
public enum SendMode {
    IGNORE, HIGH_SIGNAL, LOW_SIGNAL, PULSE;

    /** @param pendingPulse a rising edge was latched since the last send attempt */
    public boolean allows(boolean powered, boolean pendingPulse) {
        return switch (this) {
            case IGNORE -> true;
            case HIGH_SIGNAL -> powered;
            case LOW_SIGNAL -> !powered;
            case PULSE -> pendingPulse;
        };
    }
}
