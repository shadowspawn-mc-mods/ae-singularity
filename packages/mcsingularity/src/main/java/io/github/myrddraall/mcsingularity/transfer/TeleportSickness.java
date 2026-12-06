package io.github.myrddraall.mcsingularity.transfer;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import io.github.myrddraall.mcsingularity.Config;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
    private static final String IMMUNE_UNTIL = "mcsingularity:teleport_immune_until";

    /** Entity data key: teleports taken while sick since the sickness started (sets its level). */
    private static final String STACKS = "mcsingularity:teleport_sick_stacks";

    /** True while {@code entity} must not be teleported: early in its sickness. */
    public static boolean isTeleportBlocked(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            var effect = living.getEffect(ModRegistries.TELEPORT_SICKNESS);
            if (effect == null) {
                return false;
            }
            if (effect.isInfiniteDuration()) {
                return true;
            }
            // Immune while more than (length - immunity) ticks are left, i.e. for the first `immunity` ticks.
            int length = Config.SICKNESS_LENGTH.get();
            int immunity = Math.min(Config.SICKNESS_IMMUNITY.get(), length);
            return immunity > 0 && effect.getDuration() > length - immunity;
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

    /** Makes every entity in {@code teleported} sick, if sickness is enabled. */
    public static void apply(List<Entity> teleported) {
        int length = Config.SICKNESS_LENGTH.get();
        if (length <= 0 || teleported == null) {
            return;
        }
        int immunity = Math.min(Config.SICKNESS_IMMUNITY.get(), length);
        int maxAmplifier = Config.SICKNESS_MAX_LEVEL.get() - 1;
        int perLevel = Config.SICKNESS_TELEPORTS_PER_LEVEL.get();
        int slowFrom = Config.SICKNESS_SLOWNESS_LEVEL.get();
        for (var e : teleported) {
            if (e == null || !e.isAlive()) {
                continue;
            }
            if (e instanceof LivingEntity living) {
                // Each teleport while still sick is a stack; every `perLevel` stacks is one level up.
                var data = living.getPersistentData();
                int stacks = living.hasEffect(ModRegistries.TELEPORT_SICKNESS) ? data.getInt(STACKS) + 1 : 0;
                data.putInt(STACKS, stacks);
                int amplifier = Math.min(stacks / perLevel, maxAmplifier);
                living.addEffect(new MobEffectInstance(ModRegistries.TELEPORT_SICKNESS, length, amplifier));
                int level = amplifier + 1;
                if (slowFrom > 0 && level >= slowFrom) {
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, length, level - slowFrom));
                }
            } else if (immunity > 0) {
                e.getPersistentData().putLong(IMMUNE_UNTIL, e.level().getGameTime() + immunity);
            }
        }
    }
}
