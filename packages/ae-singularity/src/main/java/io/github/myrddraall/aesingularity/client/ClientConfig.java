package io.github.myrddraall.aesingularity.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player settings. */
public final class ClientConfig {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue CAMERA_SWAY = B
            .comment("Strength of the camera sway from teleportation sickness; it grows with the sickness level.",
                    "0 turns it off. Also scaled by Accessibility > Distortion Effects.")
            .defineInRange("cameraSway", 1.0, 0.0, 5.0);

    public static final ModConfigSpec.DoubleValue SCREEN_WARP = B
            .comment("Strength of the breathing FOV warp from teleportation sickness; grows with the level.",
                    "0 turns it off. Also scaled by Accessibility > Distortion Effects.")
            .defineInRange("screenWarp", 1.0, 0.0, 5.0);

    public static final ModConfigSpec.IntValue BLINDNESS_FLASH_LEVEL = B
            .comment("Sickness level from which teleportation sickness causes short blindness flashes (more often",
                    "one level above). 0 turns them off. Also scaled by Accessibility > Darkness Effect.")
            .defineInRange("blindnessFlashLevel", 4, 0, 256);

    public static final ModConfigSpec SPEC = B.build();

    private ClientConfig() {}
}
