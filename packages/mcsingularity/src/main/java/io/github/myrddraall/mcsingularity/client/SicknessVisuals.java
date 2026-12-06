package io.github.myrddraall.mcsingularity.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import io.github.myrddraall.mcsingularity.core.SwayMath;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;

/**
 * What teleportation sickness looks like to the sick player, growing with the nausea level: camera
 * sway (mostly roll), a breathing FOV warp, and at the top levels short blindness flashes. Only
 * nausea that came with a teleport counts (a pufferfish's does not). Only the view changes; where
 * the player aims is unchanged.
 */
public final class SicknessVisuals {
    /** Seconds to ease to a new strength, so effects fade in, out and between levels. */
    private static final double EASE_SECONDS = 1.5;
    private static final RandomSource RANDOM = RandomSource.create();

    /** The current nausea came with teleportation sickness. */
    private static boolean fromTeleport;
    /** Nausea level (1 = I) while it counts, else 0. Updated each client tick. */
    private static int level;
    /** Eased 0..1 factor applied to sway and warp. */
    private static double ease;
    private static long lastNanos;

    private static long tick;
    private static long flashStart = -1;
    private static int flashLength;
    private static long nextFlash = -1;

    private SicknessVisuals() {}

    public static void onClientTick(ClientTickEvent.Post event) {
        tick++;
        var player = Minecraft.getInstance().player;
        var nausea = player == null ? null : player.getEffect(MobEffects.CONFUSION);
        if (nausea == null) {
            fromTeleport = false;
        } else if (player.hasEffect(ModRegistries.TELEPORT_SICKNESS)) {
            fromTeleport = true;
        }
        level = fromTeleport && nausea != null ? nausea.getAmplifier() + 1 : 0;
        scheduleFlashes();
    }

    private static void scheduleFlashes() {
        int minLevel = ClientConfig.BLINDNESS_FLASH_LEVEL.get();
        if (minLevel <= 0 || level < minLevel) {
            nextFlash = -1;
            return;
        }
        // Gaps shrink at higher levels: 80-160 ticks at the first flashing level, 40-100 above it.
        boolean worse = level > minLevel;
        int minGap = worse ? 40 : 80, spread = worse ? 60 : 80;
        if (nextFlash < 0) {
            nextFlash = tick + minGap / 2 + RANDOM.nextInt(spread);
        } else if (tick >= nextFlash) {
            flashStart = tick;
            flashLength = 12 + RANDOM.nextInt(10);
            nextFlash = tick + flashLength + minGap + RANDOM.nextInt(spread);
        }
    }

    /** Eases {@link #ease} toward 1 while sick and 0 otherwise; call once per frame. */
    private static double easedFactor() {
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0 : Math.min(0.25, (now - lastNanos) / 1e9);
        lastNanos = now;
        double target = level > 0 ? 1 : 0;
        ease += (target - ease) * Math.min(1.0, dt / EASE_SECONDS * 3.0);
        if (target == 0 && ease < 0.01) {
            ease = 0;
        }
        return ease;
    }

    /** Level used for sway and warp: the current one, or the last while easing out. */
    private static int lastLevel = 1;

    private static int effectiveLevel() {
        if (level > 0) {
            lastLevel = level;
        }
        return lastLevel;
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double factor = easedFactor();
        if (factor == 0) {
            return;
        }
        double strength = ClientConfig.CAMERA_SWAY.get() * mc.options.screenEffectScale().get() * factor;
        double amp = SwayMath.amplitude(effectiveLevel(), strength);
        if (amp == 0) {
            return;
        }
        double[] o = SwayMath.offsets(mc.player.tickCount + event.getPartialTick(), amp);
        event.setRoll((float) (event.getRoll() + o[0]));
        event.setYaw((float) (event.getYaw() + o[1]));
        event.setPitch((float) (event.getPitch() + o[2]));
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || ease == 0 || !event.usedConfiguredFov()) {
            return;
        }
        double strength = ClientConfig.SCREEN_WARP.get() * mc.options.screenEffectScale().get() * ease;
        double warp = SwayMath.warp(effectiveLevel(), strength);
        if (warp > 0) {
            event.setFOV(event.getFOV()
                    * SwayMath.fovMultiplier(mc.player.tickCount + event.getPartialTick(), warp));
        }
    }

    /** GUI layer above everything: the blindness flash. */
    public static void renderFlash(GuiGraphics graphics, DeltaTracker delta) {
        if (flashStart < 0) {
            return;
        }
        double t = tick - flashStart + delta.getGameTimeDeltaPartialTick(true);
        double alpha = SwayMath.flashAlpha(t, flashLength)
                * Minecraft.getInstance().options.darknessEffectScale().get() * 0.95;
        if (t >= flashLength) {
            flashStart = -1;
        }
        int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        if (a > 0) {
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), a << 24);
        }
    }
}
