package io.github.myrddraall.mcsingularity.ae;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import io.github.myrddraall.mcsingularity.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Where each end of every singularity pair was last seen: which pad, where, and whether it is placed or riding a
 * contraption. Each end is a pad holding a singularity, known by an id kept in the pad's NBT, so a pad that a Create
 * contraption picks up and puts down elsewhere is the same end. Not the source of truth for links: the live grid is.
 */
public final class SingularityRegistry extends SavedData {
    private static final String NAME = "mcsingularity_singularities";
    private static final Factory<SingularityRegistry> FACTORY = new Factory<>(SingularityRegistry::new,
            SingularityRegistry::load, null);
    /** How often placed pads refresh their record, in ticks; ships move. */
    private static final int REFRESH_TICKS = 20;
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public enum State {
        /** In a pad in the world; its chunk may be unloaded. */
        PLACED,
        /** Its pad left the world without dropping the singularity: picked up by a contraption. */
        IN_TRANSIT
    }

    /** One end: the pad's block position and its world position (they differ on a ship). */
    public record End(UUID id, long freq, ResourceKey<Level> dimension, BlockPos pos, Vec3d world, State state,
            long lastSeen) {
        boolean isAt(Level level, BlockPos at) {
            return dimension.equals(level.dimension()) && pos.equals(at);
        }
    }

    /** Server pads in the world right now. Not saved. */
    private static final Set<TeleporterPadPart> LIVE = new HashSet<>();
    /** Live pads by frequency and by end id, rebuilt when a pad comes, goes or changes singularity; null: stale. */
    @Nullable
    private static Map<Long, Integer> liveCounts;
    @Nullable
    private static Map<UUID, TeleporterPadPart> liveById;
    /** Pads that left the world this tick, checked at the end of it. */
    private static final List<Left> LEFT = new ArrayList<>();

    private record Left(UUID id, ServerLevel level, BlockPos pos) {
    }

    /**
     * Pads whose end the registry has as placed somewhere else: moved there, or a copy of a pad that is still there
     * (/clone, a schematic). Which one is settled at the end of the tick, once moves are done.
     */
    private static final Set<TeleporterPadPart> CLAIMS = new LinkedHashSet<>();

    private final Map<UUID, End> ends = new LinkedHashMap<>();
    /** {@link #ends} by frequency. */
    private final Map<Long, Map<UUID, End>> byFreq = new HashMap<>();

    @Nullable
    private End put(End end) {
        byFreq.computeIfAbsent(end.freq(), f -> new LinkedHashMap<>()).put(end.id(), end);
        var old = ends.put(end.id(), end);
        if (old != null && old.freq() != end.freq()) {
            unindex(old);
        }
        return old;
    }

    @Nullable
    private End remove(UUID id) {
        var old = ends.remove(id);
        if (old != null) {
            unindex(old);
        }
        return old;
    }

    private void unindex(End end) {
        var pair = byFreq.get(end.freq());
        if (pair != null) {
            pair.remove(end.id());
            if (pair.isEmpty()) {
                byFreq.remove(end.freq());
            }
        }
    }

    private Map<UUID, End> ofFreq(long freq) {
        return byFreq.getOrDefault(freq, Map.of());
    }

    private static void invalidate() {
        liveCounts = null;
        liveById = null;
    }

    // ---- Events from pads ----------------------------------------------------------------------

    static void added(TeleporterPadPart pad) {
        LIVE.add(pad);
        invalidate();
        record(pad);
    }

    /** The pad left the world: unloaded, broken, or picked up. Which one is decided at the end of the tick. */
    static void removed(TeleporterPadPart pad) {
        LIVE.remove(pad);
        invalidate();
        var id = pad.getEndId();
        var level = pad.getServerLevel();
        var pos = pad.getPos();
        if (id != null && level != null && pos != null) {
            LEFT.add(new Left(id, level, pos));
        }
    }

    /** The pad's singularity dropped as an item, or was taken out: that end is gone. */
    static void forget(TeleporterPadPart pad, @Nullable UUID id) {
        invalidate();
        var level = pad.getServerLevel();
        if (id != null && level != null) {
            var registry = get(level.getServer());
            var gone = registry.remove(id);
            if (gone != null) {
                LOG.debug("Singularity {} end {} left its pad at {}", Long.toHexString(gone.freq()), id, gone.pos());
                registry.setDirty();
            }
        }
    }

    /** Writes the pad's current place, as a placed end. */
    static void record(TeleporterPadPart pad) {
        record(pad, false);
    }

    /** {@code settled}: a claim on another place's end was settled, so write this place. */
    private static void record(TeleporterPadPart pad, boolean settled) {
        invalidate();
        var level = pad.getServerLevel();
        var pos = pad.getPos();
        long freq = pad.getFrequency();
        if (level == null || pos == null || freq == 0) {
            return;
        }
        var id = pad.ensureEndId();
        var registry = get(level.getServer());
        var known = registry.ends.get(id);
        if (!settled && known != null && known.state() == State.PLACED && !known.isAt(level, pos)) {
            CLAIMS.add(pad);
            return;
        }
        var world = pad.getSpace().toWorld(new Vec3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
        var end = new End(id, freq, level.dimension(), pos.immutable(), world, State.PLACED, level.getGameTime());
        var old = registry.put(end);
        if (old == null || old.state() != State.PLACED || !old.pos().equals(pos)) {
            LOG.debug("Singularity {} end {} placed at {} {}", Long.toHexString(freq), id, level.dimension().location(), pos);
        }
        registry.prune(freq);
        // The once-a-second refresh of an unmoved pad changes only lastSeen: not worth a save.
        if (old == null || !old.equals(new End(old.id(), end.freq(), end.dimension(), end.pos(), end.world(),
                end.state(), old.lastSeen()))) {
            registry.setDirty();
        }
    }

    // ---- Queries -------------------------------------------------------------------------------

    /** Pads holding this pair that are in the world right now, on any grid. */
    public static int liveCount(long freq) {
        if (liveCounts == null) {
            var counts = new HashMap<Long, Integer>();
            for (var pad : LIVE) {
                counts.merge(pad.getFrequency(), 1, Integer::sum);
            }
            liveCounts = counts;
        }
        return liveCounts.getOrDefault(freq, 0);
    }

    /**
     * Ends of this pair the registry knows of: placed (loaded or not) or in transit. A pair has two; more means
     * copies, even ones in unloaded chunks.
     */
    public static int endCount(MinecraftServer server, long freq) {
        return get(server).ofFreq(freq).size();
    }

    /** The pad holding this end, if it is in the world right now (its chunk is loaded). */
    @Nullable
    public static TeleporterPadPart livePad(UUID id) {
        if (liveById == null) {
            var byId = new HashMap<UUID, TeleporterPadPart>();
            for (var pad : LIVE) {
                if (pad.getEndId() != null) {
                    byId.put(pad.getEndId(), pad);
                }
            }
            liveById = byId;
        }
        return liveById.get(id);
    }

    /** The other end of the pad's pair, preferring a placed one; null if its singularity is in no pad. */
    @Nullable
    public static End partnerOf(TeleporterPadPart pad) {
        var level = pad.getServerLevel();
        long freq = pad.getFrequency();
        if (level == null || freq == 0) {
            return null;
        }
        var id = pad.getEndId();
        End best = null;
        for (var end : get(level.getServer()).ofFreq(freq).values()) {
            if (!end.id().equals(id)
                    && (best == null || best.state() == State.IN_TRANSIT && end.state() == State.PLACED)) {
                best = end;
            }
        }
        return best;
    }

    public static List<End> all(MinecraftServer server) {
        return List.copyOf(get(server).ends.values());
    }

    // ---- Server events -------------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!LEFT.isEmpty()) {
            var registry = get(server);
            for (var left : LEFT) {
                var end = registry.ends.get(left.id());
                if (end == null || !end.pos().equals(left.pos()) || isLive(left.id())) {
                    continue; // dropped, already back elsewhere, or re-added in place
                }
                if (left.level().getChunkSource().getChunkNow(left.pos().getX() >> 4, left.pos().getZ() >> 4) == null) {
                    continue; // its chunk unloaded: still placed there
                }
                // The block is gone but the singularity was not dropped: a contraption took it.
                registry.put(new End(end.id(), end.freq(), end.dimension(), end.pos(), end.world(),
                        State.IN_TRANSIT, left.level().getGameTime()));
                LOG.debug("Singularity {} end {} in transit from {}", Long.toHexString(end.freq()), end.id(), end.pos());
                registry.setDirty();
            }
            LEFT.clear();
        }
        if (!CLAIMS.isEmpty()) {
            settleClaims(server);
        }
        if (server.getTickCount() % REFRESH_TICKS == 0) {
            for (var pad : List.copyOf(LIVE)) {
                record(pad);
            }
        }
    }

    /**
     * A pad claiming an end placed elsewhere is a copy if the original is still there: live, or in an unloaded chunk.
     * The copy becomes a new end, so it counts towards the pair's limit even after its chunk unloads. Otherwise the
     * pad moved (Create, Sable): the end follows it.
     */
    private static void settleClaims(MinecraftServer server) {
        var claims = List.copyOf(CLAIMS);
        CLAIMS.clear();
        var registry = get(server);
        for (var pad : claims) {
            var id = pad.getEndId();
            if (!LIVE.contains(pad) || id == null || pad.getServerLevel() == null || pad.getPos() == null) {
                continue;
            }
            var known = registry.ends.get(id);
            if (known != null && known.state() == State.PLACED && originalAt(server, known, pad)) {
                var fresh = pad.renewEndId();
                LOG.info("Pad at {} is a copy of the one at {}: it is now singularity {} end {}", pad.getPos(),
                        known.pos(), Long.toHexString(known.freq()), fresh);
            }
            record(pad, true);
        }
    }

    private static boolean originalAt(MinecraftServer server, End end, TeleporterPadPart claimant) {
        var level = server.getLevel(end.dimension());
        if (level == null || end.isAt(claimant.getServerLevel(), claimant.getPos())) {
            return false;
        }
        if (level.getChunkSource().getChunkNow(end.pos().getX() >> 4, end.pos().getZ() >> 4) == null) {
            return true;
        }
        for (var pad : LIVE) {
            if (pad != claimant && end.id().equals(pad.getEndId()) && pad.getServerLevel() == level
                    && end.pos().equals(pad.getPos())) {
                return true;
            }
        }
        return false;
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        LIVE.clear();
        LEFT.clear();
        CLAIMS.clear();
        invalidate();
    }

    private static boolean isLive(UUID id) {
        return livePad(id) != null;
    }

    /** A pair has two ends; drop stale in-transit ones (a contraption broke and its pad is gone). */
    private void prune(long freq) {
        var ofPair = new ArrayList<>(ofFreq(freq).values());
        ofPair.stream().filter(e -> e.state() == State.IN_TRANSIT)
                .sorted(Comparator.comparingLong(End::lastSeen))
                .limit(Math.max(0, ofPair.size() - 2))
                .forEach(e -> remove(e.id()));
    }

    // ---- Persistence ---------------------------------------------------------------------------

    private static SingularityRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    private static SingularityRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        var registry = new SingularityRegistry();
        for (var t : tag.getList("ends", Tag.TAG_COMPOUND)) {
            var e = (CompoundTag) t;
            var dim = ResourceLocation.tryParse(e.getString("dimension"));
            if (dim == null || !e.hasUUID("id")) {
                continue;
            }
            var id = e.getUUID("id");
            var state = "IN_TRANSIT".equals(e.getString("state")) ? State.IN_TRANSIT : State.PLACED;
            registry.put(new End(id, e.getLong("freq"), ResourceKey.create(Registries.DIMENSION, dim),
                    BlockPos.of(e.getLong("pos")), new Vec3d(e.getDouble("x"), e.getDouble("y"), e.getDouble("z")),
                    state, e.getLong("lastSeen")));
        }
        return registry;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var end : ends.values()) {
            var e = new CompoundTag();
            e.putUUID("id", end.id());
            e.putLong("freq", end.freq());
            e.putString("dimension", end.dimension().location().toString());
            e.putLong("pos", end.pos().asLong());
            e.putDouble("x", end.world().x());
            e.putDouble("y", end.world().y());
            e.putDouble("z", end.world().z());
            e.putString("state", end.state().name());
            e.putLong("lastSeen", end.lastSeen());
            list.add(e);
        }
        tag.put("ends", list);
        return tag;
    }
}
