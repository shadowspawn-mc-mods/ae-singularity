package io.github.myrddraall.mcsingularity.core;

/** Redstone control for receiving. */
public enum ReceiveMode {
    IGNORE, HIGH_SIGNAL, LOW_SIGNAL;

    public boolean allows(boolean powered) {
        return switch (this) {
            case IGNORE -> true;
            case HIGH_SIGNAL -> powered;
            case LOW_SIGNAL -> !powered;
        };
    }
}
