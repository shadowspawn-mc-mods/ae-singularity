package io.github.myrddraall.aesingularity.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import io.github.myrddraall.aesingularity.AESingularity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A script for a dev rig: a fixed list of steps (wait, act, wait until, check) played over server ticks, so a moving
 * rig does the same thing every time. Runs play side by side (each rig has its own space). Checks are logged
 * ({@code Testbed run <rig>: ...}); failures, and with {@link #loud()} every check and the summary, also go to chat. A
 * wait that times out fails and ends the run.
 */
public final class RigRun {
    private enum Kind { WAIT, ACT, AWAIT, CHECK }

    private record Step(Kind kind, String label, int ticks, Runnable act, BooleanSupplier test, Supplier<String> detail) {
    }

    private static final List<RigRun> ACTIVE = new ArrayList<>();
    private static boolean registered;

    private final String rig;
    private final List<Step> steps = new ArrayList<>();
    private int index;
    private int waited;
    private int passed;
    private int failed;
    private boolean loud;
    private boolean done;
    private Runnable cleanup;

    public RigRun(String rig) {
        this.rig = rig;
    }

    /** Reports every check and the summary in chat, not only failures. */
    public RigRun loud() {
        loud = true;
        return this;
    }

    /** Waits a number of ticks. */
    public RigRun waitTicks(int ticks) {
        steps.add(new Step(Kind.WAIT, "", ticks, null, null, null));
        return this;
    }

    /** Does something (no check). */
    public RigRun act(String label, Runnable act) {
        steps.add(new Step(Kind.ACT, label, 0, act, null, null));
        return this;
    }

    /** Waits until {@code test} holds, checked each tick; fails and ends the run after {@code timeout} ticks. */
    public RigRun await(String label, int timeout, BooleanSupplier test) {
        return await(label, timeout, test, () -> "");
    }

    /** As {@link #await(String, int, BooleanSupplier)}, reporting {@code detail} on a time-out. */
    public RigRun await(String label, int timeout, BooleanSupplier test, Supplier<String> detail) {
        steps.add(new Step(Kind.AWAIT, label, timeout, null, test, detail));
        return this;
    }

    /** Runs when the run ends, passed, failed or cancelled. */
    public RigRun onEnd(Runnable cleanup) {
        this.cleanup = cleanup;
        return this;
    }

    /** Checks {@code test} now; a failure is reported with {@code detail} and the run goes on. */
    public RigRun check(String label, BooleanSupplier test, Supplier<String> detail) {
        steps.add(new Step(Kind.CHECK, label, 0, null, test, detail));
        return this;
    }

    public RigRun check(String label, BooleanSupplier test) {
        return check(label, test, () -> "");
    }

    public boolean isDone() {
        return done;
    }

    public int failures() {
        return failed;
    }

    /** Starts this run on the next server tick. */
    public RigRun start(MinecraftServer server) {
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener(RigRun::onTick);
        }
        ACTIVE.add(this);
        if (loud) {
            say(server, ChatFormatting.AQUA, "start");
        } else {
            log("start");
        }
        return this;
    }

    /** Stops this run where it is (a rig reset). */
    public void cancel() {
        if (!done) {
            finish();
            log("cancelled");
        }
        ACTIVE.remove(this);
    }

    /** Stops every run: the server is stopping, and a run must not carry over into the next world. */
    public static void cancelAll() {
        for (var run : List.copyOf(ACTIVE)) {
            run.cancel();
        }
    }

    private static void onTick(ServerTickEvent.Post event) {
        for (var run : List.copyOf(ACTIVE)) {
            if (run.tick(event.getServer())) {
                ACTIVE.remove(run);
            }
        }
    }

    /** Plays steps until one has to wait for a later tick. Returns true when the run has ended. */
    private boolean tick(MinecraftServer server) {
        if (done) {
            return true;
        }
        while (index < steps.size()) {
            var step = steps.get(index);
            try {
                switch (step.kind()) {
                    case WAIT -> {
                        if (++waited < step.ticks()) {
                            return false;
                        }
                    }
                    case ACT -> {
                        step.act().run();
                        log("act: " + step.label());
                    }
                    case AWAIT -> {
                        if (!step.test().getAsBoolean()) {
                            if (++waited < step.ticks()) {
                                return false;
                            }
                            failed++;
                            var detail = step.detail().get();
                            say(server, ChatFormatting.RED, "FAIL " + step.label() + " (timed out after "
                                    + step.ticks() + " ticks)" + (detail.isEmpty() ? "" : ": " + detail));
                            return end(server);
                        }
                        log("ok: " + step.label() + " after " + waited + " ticks");
                    }
                    case CHECK -> {
                        if (step.test().getAsBoolean()) {
                            passed++;
                            if (loud) {
                                say(server, ChatFormatting.GREEN, "PASS " + step.label());
                            } else {
                                log("PASS " + step.label());
                            }
                        } else {
                            failed++;
                            var detail = step.detail().get();
                            say(server, ChatFormatting.RED, "FAIL " + step.label() + (detail.isEmpty() ? "" : ": " + detail));
                        }
                    }
                }
            } catch (RuntimeException e) {
                failed++;
                AESingularity.LOGGER.error("Testbed run {}: step {} threw", rig, step.label(), e);
                say(server, ChatFormatting.RED, "FAIL " + step.label() + " threw " + e);
                return end(server);
            }
            index++;
            waited = 0;
        }
        return end(server);
    }

    private boolean end(MinecraftServer server) {
        finish();
        var summary = "done: " + passed + " passed, " + failed + " failed";
        if (loud) {
            say(server, failed == 0 ? ChatFormatting.GREEN : ChatFormatting.RED, summary);
        } else {
            log(summary);
        }
        return true;
    }

    private void finish() {
        done = true;
        if (cleanup != null) {
            cleanup.run();
        }
    }

    private void log(String text) {
        AESingularity.LOGGER.info("Testbed run {}: {}", rig, text);
    }

    private void say(MinecraftServer server, ChatFormatting colour, String text) {
        log(text);
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[" + rig + "] " + text).withStyle(colour), false);
    }
}
