package io.github.myrddraall.aesingularity.transfer;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import io.github.myrddraall.aesingularity.Config;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;

/**
 * Teleportation sickness: one effect, set to its full length by each teleport. For the first
 * {@code sicknessImmunity} ticks of it the entity cannot be teleported again; its level (raised by
 * teleporting while still sick) drives the client visuals and slowness. Items and other entities
 * that cannot hold effects only get the immunity, kept in their data.
 */
public final class TeleportSickness {
    private TeleportSickness() {}

    /** Entity data key for non-living entities: the game time their immunity ends. */
    private static final String IMMUNE_UNTIL = "ae_singularity:teleport_immune_until";

    /** Entity data key: teleports taken while sick since the sickness started (sets its level). */
    private static final String STACKS = "ae_singularity:teleport_sick_stacks";

    /** True while {@code entity} must not be teleported: early in its sickness. */
    public static boolean isTeleportBlocked(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            return isImmune(living.getEffect(ModRegistries.TELEPORT_SICKNESS));
        }
        var data = entity.getPersistentData();
        if (!data.contains(IMMUNE_UNTIL)) {
            return false;
        }
        if (entity.level().getGameTime() < data.getLong(IMMUNE_UNTIL)) {
            return true;
        }
        data.remove(IMMUNE_UNTIL);
        return false;
    }

    /**
     * True if this sickness still gives teleport immunity: more than (length - immunity) ticks are
     * left, i.e. it is in its first {@code sicknessImmunity} ticks. Also used by the client icon
     * (server configs are synced to clients).
     */
    public static boolean isImmune(@Nullable MobEffectInstance effect) {
        if (effect == null || !Config.SPEC.isLoaded()) {
            return false;
        }
        if (effect.isInfiniteDuration()) {
            return true;
        }
        int length = Config.SICKNESS_LENGTH.get();
        int immunity = Math.min(Config.SICKNESS_IMMUNITY.get(), length);
        return immunity > 0 && effect.getDuration() > length - immunity;
    }

    /** Ender pearls, chorus fruit and ender entities (endermen, shulkers); commands are never blocked. */
    public static void onTeleport(EntityTeleportEvent event) {
        boolean blockable = event instanceof EntityTeleportEvent.EnderPearl
                || event instanceof EntityTeleportEvent.ChorusFruit
                || event instanceof EntityTeleportEvent.EnderEntity;
        if (blockable && Config.SICKNESS_BLOCKS_OTHER_TELEPORTS.get() && isTeleportBlocked(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Nether and end portals. */
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (Config.SICKNESS_BLOCKS_PORTALS.get() && isTeleportBlocked(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /**
     * The sickness at {@code amplifier} for {@code length} ticks, then wearing off {@code wearOff}
     * levels at a time, each lower level lasting {@code tierLength} ticks (no immunity: that only
     * exists while more than {@code tierLength} ticks are left). Built as vanilla's chain of hidden
     * effects, which take over in turn when the one above runs out. Hidden effects tick down at the
     * same time as the visible one, so each lasts until the end of its own tier.
     */
    static MobEffectInstance withWearOff(int amplifier, int length, int tierLength, int wearOff) {
        MobEffectInstance below = null;
        if (wearOff > 0 && tierLength > 0) {
            int tiers = amplifier / wearOff; // levels left after the top one runs out, in steps
            for (int i = tiers; i >= 1; i--) {
                below = new MobEffectInstance(ModRegistries.TELEPORT_SICKNESS, length + i * tierLength,
                        amplifier - i * wearOff, false, true, true, below);
            }
        }
        return new MobEffectInstance(ModRegistries.TELEPORT_SICKNESS, length, amplifier, false, true, true, below);
    }

    /** Makes every entity in {@code teleported} sick, if sickness is enabled. */
    public static void apply(List<Entity> teleported) {
        int length = Config.SICKNESS_LENGTH.get();
        if (length <= 0 || teleported == null) {
            return;
        }
        int immunity = Math.min(Config.SICKNESS_IMMUNITY.get(), length);
        int maxAmplifier = Config.SICKNESS_MAX_LEVEL.get() - 1;
        int perLevel = Config.SICKNESS_TELEPORTS_PER_LEVEL.get();
        int wearOff = Config.SICKNESS_WEAR_OFF.get();
        for (var e : teleported) {
            if (e == null || !e.isAlive()) {
                continue;
            }
            if (e instanceof LivingEntity living) {
                // Each teleport while still sick is a stack; every `perLevel` stacks is one level up. The
                // stored count is capped to the current level, which may have worn down since.
                var data = living.getPersistentData();
                var current = living.getEffect(ModRegistries.TELEPORT_SICKNESS);
                int stacks = current == null ? 0
                        : Math.min(data.getInt(STACKS), (current.getAmplifier() + 1) * perLevel - 1) + 1;
                data.putInt(STACKS, stacks);
                int amplifier = Math.min(stacks / perLevel, maxAmplifier);
                // Replace rather than merge: vanilla's merge would keep the old instance's own chain.
                // The effect itself slows from sicknessSlownessLevel (see TeleportSicknessEffect).
                living.removeEffect(ModRegistries.TELEPORT_SICKNESS);
                living.addEffect(withWearOff(amplifier, length, length - immunity, wearOff));
            } else if (immunity > 0) {
                e.getPersistentData().putLong(IMMUNE_UNTIL, e.level().getGameTime() + immunity);
            }
        }
    }
}
