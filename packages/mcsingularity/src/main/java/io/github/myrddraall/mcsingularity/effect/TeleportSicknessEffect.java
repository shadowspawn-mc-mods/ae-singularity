package io.github.myrddraall.mcsingularity.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Teleportation sickness, given to mobs and players a pad moves. Early in it they cannot be teleported
 * again; its level drives the client visuals and slowness. See
 * {@link io.github.myrddraall.mcsingularity.transfer.TeleportSickness}.
 */
public class TeleportSicknessEffect extends MobEffect {
    public TeleportSicknessEffect() {
        super(MobEffectCategory.HARMFUL, 0x7B3FBF);
    }
}
