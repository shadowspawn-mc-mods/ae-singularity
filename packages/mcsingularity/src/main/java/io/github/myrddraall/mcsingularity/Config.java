package io.github.myrddraall.mcsingularity;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config. Defaults carried over from mc-ae-quantum for balance reference.
 * Costs are AE per block of scanned volume; cooldowns are ticks per block.
 */
public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    static { B.push("teleporter"); }

    public static final ModConfigSpec.IntValue SEND_COST = B
            .comment("AE cost per block of volume to send entities")
            .defineInRange("sendCost", 2000, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue RECEIVE_COST = B
            .comment("AE cost per block of volume to receive entities (receive-only pads)")
            .defineInRange("receiveCost", 500, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SPATIAL_SWAP_COST = B
            .comment("AE cost per block of volume to swap space (spatial mode)")
            .defineInRange("spatialSwapCost", 5000, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SCAN_INTERVAL = B
            .comment("Ticks an idle pad waits before scanning again after a scan that found nothing")
            .defineInRange("scanInterval", 20, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SEND_COOLDOWN = B
            .comment("Base send cooldown in ticks")
            .defineInRange("sendCooldown", 40, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue RECEIVE_COOLDOWN = B
            .comment("Base receive cooldown in ticks")
            .defineInRange("receiveCooldown", 10, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SPATIAL_COOLDOWN = B
            .comment("Base spatial swap cooldown in ticks")
            .defineInRange("spatialCooldown", 200, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.DoubleValue COOLDOWN_REDUCTION_PER_CARD = B
            .comment("Cooldown reduction per Acceleration Card (0.2 = 20%)")
            .defineInRange("cooldownReductionPerCard", 0.20, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue COST_REDUCTION_PER_CARD = B
            .comment("Energy cost reduction per Energy Card (0.25 = 25%)")
            .defineInRange("costReductionPerCard", 0.25, 0.0, 1.0);
    public static final ModConfigSpec.IntValue CHARGE_RATE = B
            .comment("AE per tick the pad draws from the grid to charge its buffer")
            .defineInRange("chargeRate", 200, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue INTERNAL_BUFFER = B
            .comment("Internal AE buffer of a pad")
            .defineInRange("internalBuffer", 50000, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SICKNESS_LENGTH = B
            .comment("Teleportation sickness length in ticks. Each teleport sets it to the full length; the level",
                    "drives the camera sway, screen warp, blindness flashes and slowness. 0 turns sickness off.")
            .defineInRange("sicknessLength", 200, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SICKNESS_IMMUNITY = B
            .comment("Ticks at the start of the sickness during which pads (and, see below, other teleports)",
                    "will not move the entity. Items and minecarts get the same pause. 0 = no pause.")
            .defineInRange("sicknessImmunity", 100, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SICKNESS_TELEPORTS_PER_LEVEL = B
            .comment("Teleports while still sick needed to raise the sickness one level")
            .defineInRange("sicknessTeleportsPerLevel", 1, 1, 100);
    public static final ModConfigSpec.IntValue SICKNESS_MAX_LEVEL = B
            .comment("Highest level stacking can reach. 1 = no stacking.")
            .defineInRange("sicknessMaxLevel", 5, 1, 256);
    public static final ModConfigSpec.IntValue SICKNESS_WEAR_OFF = B
            .comment("Levels the sickness drops each time it runs out, instead of ending. Each lower level lasts",
                    "sicknessLength - sicknessImmunity ticks and gives no teleport immunity. 0 = ends at once.")
            .defineInRange("sicknessWearOff", 1, 0, 256);
    public static final ModConfigSpec.IntValue SICKNESS_SLOWNESS_LEVEL = B
            .comment("Sickness level from which the sickness also slows mobs and players: 15% at this level,",
                    "15% more for each level above (like Slowness I, II, ...). 0 turns it off.")
            .defineInRange("sicknessSlownessLevel", 3, 0, 256);
    public static final ModConfigSpec.BooleanValue SICKNESS_BLOCKS_OTHER_TELEPORTS = B
            .comment("The immunity also stops ender pearls, chorus fruit and endermen/shulkers teleporting.",
                    "Commands (/tp, /spreadplayers) always work.")
            .define("sicknessBlocksOtherTeleports", true);
    public static final ModConfigSpec.BooleanValue SICKNESS_BLOCKS_PORTALS = B
            .comment("The immunity also stops nether and end portals")
            .define("sicknessBlocksPortals", false);

    static { B.pop(); }

    public static final ModConfigSpec SPEC = B.build();

    private Config() {}
}
