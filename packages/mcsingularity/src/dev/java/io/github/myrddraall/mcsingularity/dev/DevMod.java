package io.github.myrddraall.mcsingularity.dev;

import io.github.myrddraall.mcsingularity.MCSingularity;
import net.neoforged.fml.common.Mod;

/**
 * The dev runs' half of the mod: the testbed rigs and the GameTests (found through their {@code @GameTestHolder}).
 * This source set is never in the published jar.
 */
@Mod(MCSingularity.MODID)
public final class DevMod {
    public DevMod() {
        Testbed.register();
    }
}
