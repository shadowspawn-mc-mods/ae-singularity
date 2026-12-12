package io.github.myrddraall.mcsingularity;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config, synced to clients. Defaults carried over from mc-ae-quantum for balance reference. Costs are AE per
 * block, times the volume to the power {@code costExponent}; cooldowns are fixed numbers of ticks, shortened by
 * Acceleration Cards.
 */
public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    static { B.push("teleporter"); }

    public static final ModConfigSpec.IntValue SEND_COST = B
            .comment("AE per block to send entities, paid by the sender on its own area",
                    "Every cost is perBlock x volume^costExponent")
            .defineInRange("sendCost", 120, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SCAN_COST = B
            .comment("AE per block of a pad's area for each scan, whether or not it finds anything")
            .defineInRange("scanCost", 1, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.DoubleValue COST_EXPONENT = B
            .comment("Exponent on the volume in every cost: above 1 grows faster than the area (AE2 spatial without pylons uses 1.35)")
            .defineInRange("costExponent", 1.35, 0.0, 4.0);
    public static final ModConfigSpec.IntValue RECEIVE_COST = B
            .comment("AE per block of the sender's area, paid by the pad that receives entities")
            .defineInRange("receiveCost", 40, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SPATIAL_SWAP_COST = B
            .comment("AE cost per block of volume to swap space (spatial mode)")
            .defineInRange("spatialSwapCost", 5000, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SCAN_COOLDOWN = B
            .comment("Base scan cooldown in ticks")
            .defineInRange("scanCooldown", 20, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SEND_COOLDOWN = B
            .comment("Base send cooldown in ticks")
            .defineInRange("sendCooldown", 40, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SPATIAL_COOLDOWN = B
            .comment("Base spatial swap cooldown in ticks")
            .defineInRange("spatialCooldown", 200, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.DoubleValue COOLDOWN_REDUCTION_PER_CARD = B
            .comment("Cooldown reduction per Acceleration Card (0.2 = 20%); each card also raises scan and send costs")
            .defineInRange("cooldownReductionPerCard", 0.20, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue SPEED_CARD_COST_INCREASE = B
            .comment("Scan and send cost increase per Acceleration Card (0.25 = +25%)")
            .defineInRange("speedCardCostIncrease", 0.25, 0.0, 16.0);
    public static final ModConfigSpec.DoubleValue ENERGY_CARD_DISCOUNT = B
            .comment("Cost reduction per Energy Card on everything the pad pays (0.15 = 15%)")
            .defineInRange("energyCardDiscount", 0.15, 0.0, 1.0);
    public static final ModConfigSpec.IntValue UPGRADE_CARD_STACK = B
            .comment("How many cards of one type stack in a single upgrade slot")
            .defineInRange("upgradeCardStack", 4, 1, 64);
    public static final ModConfigSpec.IntValue BASE_ENERGY_CELLS = B
            .comment("Energy Cells or Dense Energy Cells the energy slot takes with no Capacity Card (same charge only)")
            .defineInRange("baseEnergyCells", 1, 1, 64);
    public static final ModConfigSpec.IntValue CELLS_PER_CAPACITY_CARD = B
            .comment("Extra cells the energy slot takes per Capacity Card")
            .defineInRange("cellsPerCapacityCard", 1, 0, 64);
    public static final ModConfigSpec.IntValue ENERGY_CELL_CHARGE_RATE = B
            .comment("AE per tick an Energy Cell charges at (AE2's own rate); cells charge one at a time,",
                    "each Equal Distribution Card adds one more at once. The internal buffer counts as one more cell.")
            .defineInRange("energyCellChargeRate", 800, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue DENSE_ENERGY_CELL_CHARGE_RATE = B
            .comment("AE per tick a Dense Energy Cell charges at (AE2's own rate)")
            .defineInRange("denseEnergyCellChargeRate", 1600, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue CHARGE_RATE = B
            .comment("AE per tick the internal buffer charges at with no cells inserted (with cells, it takes their rate)")
            .defineInRange("chargeRate", 200, 0, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue INTERNAL_BUFFER = B
            .comment("Internal AE buffer of a pad with no cells inserted; with cells, it is the size of one of them")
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

    public static final ModConfigSpec.BooleanValue PLAYERS_MUST_SNEAK = B
            .comment("Entity pads send a player only while they sneak (and a vehicle only if every player on it sneaks),",
                    "so nobody is moved by a pad they just walked over. Spatial swaps are not affected.")
            .define("playersMustSneak", false);

    static { B.pop(); }

    public static final ModConfigSpec SPEC = B.build();

    private Config() {}
}
