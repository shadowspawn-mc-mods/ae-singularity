package io.github.myrddraall.mcsingularity.core;

/** Camera sway for teleportation sickness: offsets in degrees. No Minecraft types, for unit tests. */
public final class SwayMath {
    /** Peak roll at level I and strength 1; level n sways n squared times as much. */
    public static final double DEGREES_AT_LEVEL_ONE = 0.4;

    private SwayMath() {}

    /**
     * Peak sway in degrees. Grows with the square of the level (1 = level I), so the first levels
     * barely sway and the last ones a lot: 0.4, 1.6, 3.6, 6.4, 10 degrees for I to V at strength 1.
     * 0 for level 0 or strength 0.
     */
    public static double amplitude(int level, double strength) {
        if (level <= 0 || strength <= 0) {
            return 0;
        }
        return DEGREES_AT_LEVEL_ONE * level * level * strength;
    }

    /** FOV warp at level I and strength 1, as a fraction of the FOV; level n warps n squared as much. */
    public static final double WARP_AT_LEVEL_ONE = 0.004;

    /** Peak FOV warp as a fraction (0.1 = +-10%): 0.4% at level I up to 10% at level V; 0 if off. */
    public static double warp(int level, double strength) {
        if (level <= 0 || strength <= 0) {
            return 0;
        }
        return WARP_AT_LEVEL_ONE * level * level * strength;
    }

    /** FOV multiplier at time {@code ticks}: a slow breathing zoom of +-{@code warp}. */
    public static double fovMultiplier(double ticks, double warp) {
        return 1 + Math.sin(ticks * 0.13) * warp;
    }

    /** Ticks a blindness flash takes to fade in and to fade out. */
    public static final double FLASH_FADE_IN = 4, FLASH_FADE_OUT = 8;

    /**
     * Opacity (0..1) of a blindness flash {@code t} ticks after it started, lasting {@code length}
     * ticks in all: fades in, holds, fades out. 0 before and after.
     */
    public static double flashAlpha(double t, double length) {
        if (t <= 0 || t >= length) {
            return 0;
        }
        double in = Math.min(1, t / FLASH_FADE_IN);
        double out = Math.min(1, (length - t) / FLASH_FADE_OUT);
        return Math.min(in, out);
    }

    /**
     * Roll, yaw and pitch offsets at time {@code ticks} for a sway of {@code amplitude} degrees. Three
     * slow sines at unrelated rates, so the motion never quite repeats; roll is the strongest.
     */
    public static double[] offsets(double ticks, double amplitude) {
        return new double[] {
                Math.sin(ticks * 0.11) * amplitude,
                Math.sin(ticks * 0.07 + 1.3) * amplitude * 0.35,
                Math.sin(ticks * 0.09 + 2.1) * amplitude * 0.25,
        };
    }
}
