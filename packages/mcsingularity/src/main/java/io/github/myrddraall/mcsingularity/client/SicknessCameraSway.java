package io.github.myrddraall.mcsingularity.client;

import io.github.myrddraall.mcsingularity.core.SwayMath;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Sways the camera while the player has nausea from teleportation sickness, more strongly at each
 * nausea level. Only the view moves; where the player aims is unchanged.
 */
public final class SicknessCameraSway {
    /** Seconds to ease to a new strength, so the sway fades in, out and between levels. */
    private static final double EASE_SECONDS = 1.5;

    /** The current nausea came with teleportation sickness (a pufferfish's does not sway). */
    private static boolean fromTeleport;
    private static double amplitude;
    private static long lastNanos;

    private SicknessCameraSway() {}

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        double target = 0;
        if (player == null) {
            fromTeleport = false;
        } else {
            var nausea = player.getEffect(MobEffects.CONFUSION);
            if (nausea == null) {
                fromTeleport = false;
            } else {
                if (player.hasEffect(ModRegistries.TELEPORT_SICKNESS)) {
                    fromTeleport = true;
                }
                if (fromTeleport) {
                    double strength = ClientConfig.CAMERA_SWAY.get() * mc.options.screenEffectScale().get();
                    target = SwayMath.amplitude(nausea.getAmplifier() + 1, strength);
                }
            }
        }

        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0 : Math.min(0.25, (now - lastNanos) / 1e9);
        lastNanos = now;
        amplitude += (target - amplitude) * Math.min(1.0, dt / EASE_SECONDS * 3.0);
        if (target == 0 && amplitude < 0.01) {
            amplitude = 0;
        }
        if (player == null || amplitude == 0) {
            return;
        }

        double[] o = SwayMath.offsets(player.tickCount + event.getPartialTick(), amplitude);
        event.setRoll((float) (event.getRoll() + o[0]));
        event.setYaw((float) (event.getYaw() + o[1]));
        event.setPitch((float) (event.getPitch() + o[2]));
    }
}
