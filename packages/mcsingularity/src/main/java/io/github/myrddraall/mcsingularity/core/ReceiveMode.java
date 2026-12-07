package io.github.myrddraall.mcsingularity.core;

/** Redstone control for receiving. */
public enum ReceiveMode {
    IGNORE, HIGH_SIGNAL, LOW_SIGNAL, NEVER;

    public boolean allows(boolean powered) {
        return activity(powered).isRunning();
    }

    /** What receiving is doing in this mode, given the signal. */
    public PadActivity activity(boolean powered) {
        return switch (this) {
            case IGNORE -> PadActivity.ACTIVE;
            case HIGH_SIGNAL -> powered ? PadActivity.ACTIVE : PadActivity.NEEDS_SIGNAL;
            case LOW_SIGNAL -> powered ? PadActivity.SIGNAL_BLOCKS : PadActivity.ACTIVE;
            case NEVER -> PadActivity.NEVER;
        };
    }
}
