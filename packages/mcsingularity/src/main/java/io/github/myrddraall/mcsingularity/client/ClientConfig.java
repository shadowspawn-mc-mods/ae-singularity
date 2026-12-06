package io.github.myrddraall.mcsingularity.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player settings. */
public final class ClientConfig {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue CAMERA_SWAY = B
            .comment("Strength of the camera sway from teleportation sickness; it grows with the nausea level.",
                    "0 turns it off. Also scaled by Accessibility > Distortion Effects.")
            .defineInRange("cameraSway", 1.0, 0.0, 5.0);

    public static final ModConfigSpec SPEC = B.build();

    private ClientConfig() {}
}
