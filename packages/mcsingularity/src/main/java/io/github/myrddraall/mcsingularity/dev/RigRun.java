package io.github.myrddraall.mcsingularity.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import io.github.myrddraall.mcsingularity.MCSingularity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A scripted run of a dev rig: a fixed list of steps (wait, act, wait until, check) played one per server tick, so a
 * moving rig does the same thing every time. Each check is reported as PASS or FAIL in chat and in the log
 * ({@code Testbed run <rig>: ...}), then a summary. A wait that times out fails and ends the run. Runs queue: one at a
 * time.
 */
public final class RigRun {
    private enum Kind { WAIT, ACT, AWAIT, CHECK }

    private record Step(Kind kind, String label, int ticks, Runnable act, BooleanSupplier test, Supplier<String> detail) {
    }

    private static final ArrayDeque<RigRun> QUEUE = new ArrayDeque<>();
    private static boolean registered;

    private final String rig;
    private final List<Step> steps = new ArrayList<>();
    private int index;
    private int waited;
    private int passed;
    private int failed;
    private Runnable cleanup;

    public RigRun(String rig) {
        this.rig = rig;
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

    /** Runs when the run ends, passed or not (to release force-loaded chunks). */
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

    /** Queues this run; it starts once the runs before it end. */
    public void start(MinecraftServer server) {
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener(RigRun::onTick);
        }
        QUEUE.add(this);
        say(server, ChatFormatting.AQUA, "start (" + steps.size() + " steps)");
    }

    private static void onTick(ServerTickEvent.Post event) {
        var run = QUEUE.peek();
        if (run != null && run.tick(event.getServer())) {
            QUEUE.poll();
        }
    }

    /** Plays steps until one has to wait for a later tick. Returns true when the run has ended. */
    private boolean tick(MinecraftServer server) {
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
                            say(server, ChatFormatting.GREEN, "PASS " + step.label());
                        } else {
                            failed++;
                            var detail = step.detail().get();
                            say(server, ChatFormatting.RED, "FAIL " + step.label() + (detail.isEmpty() ? "" : ": " + detail));
                        }
                    }
                }
            } catch (RuntimeException e) {
                failed++;
                MCSingularity.LOGGER.error("Testbed run {}: step {} threw", rig, step.label(), e);
                say(server, ChatFormatting.RED, "FAIL " + step.label() + " threw " + e);
                return end(server);
            }
            index++;
            waited = 0;
        }
        return end(server);
    }

    private boolean end(MinecraftServer server) {
        if (cleanup != null) {
            cleanup.run();
        }
        say(server, failed == 0 ? ChatFormatting.GREEN : ChatFormatting.RED,
                "done: " + passed + " passed, " + failed + " failed");
        return true;
    }

    private void log(String text) {
        MCSingularity.LOGGER.info("Testbed run {}: {}", rig, text);
    }

    private void say(MinecraftServer server, ChatFormatting colour, String text) {
        log(text);
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[" + rig + "] " + text).withStyle(colour), false);
    }
}
