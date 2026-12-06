package io.github.myrddraall.mcsingularity.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Given to mobs and players after a pad teleports them. While it lasts, pads will not teleport
 * them again. It does nothing else by itself; nausea is added separately if configured. Entities
 * that cannot hold effects (items, minecarts) get the same block through
 * {@link io.github.myrddraall.mcsingularity.transfer.TeleportSickness}.
 */
public class TeleportSicknessEffect extends MobEffect {
    public TeleportSicknessEffect() {
        super(MobEffectCategory.HARMFUL, 0x7B3FBF);
    }
}
