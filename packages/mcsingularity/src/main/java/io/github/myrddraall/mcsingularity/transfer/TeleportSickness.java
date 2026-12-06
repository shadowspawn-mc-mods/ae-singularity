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

/** Teleportation sickness: blocks the next teleport for a while, optionally with nausea. */
public final class TeleportSickness {
    private TeleportSickness() {}

    /**
     * Entity data key for non-living entities (items, minecarts, ...), which cannot hold effects: the
     * game time at which their sickness ends.
     */
    private static final String SICK_UNTIL = "mcsingularity:teleport_sick_until";

    /** Entity data key: teleports taken while nauseous since the nausea started (sets its level). */
    private static final String STACKS = "mcsingularity:teleport_sick_stacks";

    /** True if pads must not teleport {@code entity} yet. */
    public static boolean isSick(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            return living.hasEffect(ModRegistries.TELEPORT_SICKNESS);
        }
        var data = entity.getPersistentData();
        if (!data.contains(SICK_UNTIL)) {
            return false;
        }
        if (entity.level().getGameTime() < data.getLong(SICK_UNTIL)) {
            return true;
        }
        data.remove(SICK_UNTIL);
        return false;
    }

    /** Ender pearls, chorus fruit and ender entities (endermen, shulkers); commands are never blocked. */
    public static void onTeleport(EntityTeleportEvent event) {
        boolean blockable = event instanceof EntityTeleportEvent.EnderPearl
                || event instanceof EntityTeleportEvent.ChorusFruit
                || event instanceof EntityTeleportEvent.EnderEntity;
        if (blockable && Config.SICKNESS_BLOCKS_OTHER_TELEPORTS.get() && isSick(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Nether and end portals. */
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (Config.SICKNESS_BLOCKS_PORTALS.get() && isSick(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Makes every entity in {@code teleported} sick, if sickness is enabled. */
    public static void apply(List<Entity> teleported) {
        int duration = Config.SICKNESS_DURATION.get();
        if (duration <= 0 || teleported == null) {
            return;
        }
        boolean nausea = Config.SICKNESS_NAUSEA.get();
        int nauseaTicks = (int) Math.min(Integer.MAX_VALUE,
                Math.round(duration * Config.SICKNESS_NAUSEA_LENGTH.get()));
        int maxAmplifier = Config.SICKNESS_NAUSEA_MAX_LEVEL.get() - 1;
        for (var e : teleported) {
            if (e == null || !e.isAlive()) {
                continue;
            }
            if (e instanceof LivingEntity living) {
                int amplifier = 0;
                if (nausea && nauseaTicks > 0) {
                    // Each teleport while still nauseous is a stack; every N stacks is one level up.
                    var data = living.getPersistentData();
                    int stacks = living.hasEffect(MobEffects.CONFUSION) ? data.getInt(STACKS) + 1 : 0;
                    data.putInt(STACKS, stacks);
                    amplifier = Math.min(stacks / Config.SICKNESS_TELEPORTS_PER_LEVEL.get(), maxAmplifier);
                    living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, nauseaTicks, amplifier));
                    // Slowness I from the configured level, one more per level above it.
                    int slowFrom = Config.SICKNESS_SLOWNESS_LEVEL.get();
                    int level = amplifier + 1;
                    if (slowFrom > 0 && level >= slowFrom) {
                        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, nauseaTicks,
                                level - slowFrom));
                    }
                }
                // Same level as the nausea, so the sickness icon shows how far it has stacked.
                living.addEffect(new MobEffectInstance(ModRegistries.TELEPORT_SICKNESS, duration, amplifier));
            } else {
                e.getPersistentData().putLong(SICK_UNTIL, e.level().getGameTime() + duration);
            }
        }
    }
}
