package io.github.myrddraall.aesingularity.effect;

import io.github.myrddraall.aesingularity.Config;
import io.github.myrddraall.aesingularity.AESingularity;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Teleportation sickness, given to mobs and players a pad moves. Early in it they cannot be teleported
 * again; its level drives the client visuals and, from {@code sicknessSlownessLevel}, slows them like
 * vanilla Slowness (15% per level) without a second effect. See
 * {@link io.github.myrddraall.aesingularity.transfer.TeleportSickness}.
 */
public class TeleportSicknessEffect extends MobEffect {
    /** Movement lost per slowness step, as vanilla Slowness. */
    public static final double SLOWNESS_PER_STEP = 0.15;

    public TeleportSicknessEffect() {
        super(MobEffectCategory.HARMFUL, 0x7B3FBF);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, AESingularity.id("teleportation_sickness_slowness"),
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, TeleportSicknessEffect::slowness);
    }

    /** Speed change at {@code amplifier}: none below the configured level, then -15% per level. */
    public static double slowness(int amplifier) {
        // Also called once while registering, before configs load.
        if (!Config.SPEC.isLoaded()) {
            return 0;
        }
        int from = Config.SICKNESS_SLOWNESS_LEVEL.get();
        int level = amplifier + 1;
        if (from <= 0 || level < from) {
            return 0;
        }
        return Math.max(-1.0, -SLOWNESS_PER_STEP * (level - from + 1));
    }
}
