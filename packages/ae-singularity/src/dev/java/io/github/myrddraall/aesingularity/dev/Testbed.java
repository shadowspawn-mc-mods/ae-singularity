package io.github.myrddraall.aesingularity.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.brigadier.arguments.StringArgumentType;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.api.ids.AEComponents;
import appeng.blockentity.qnb.QuantumBridgeBlockEntity;
import io.github.myrddraall.aesingularity.AESingularity;
import io.github.myrddraall.aesingularity.ae.SingularityRegistry;
import io.github.myrddraall.aesingularity.ae.TeleporterPadPart;
import io.github.myrddraall.aesingularity.core.PadStatus;
import io.github.myrddraall.aesingularity.transfer.ShipReach;
import net.minecraft.nbt.ListTag;
import io.github.myrddraall.aesingularity.core.ReceiveMode;
import io.github.myrddraall.aesingularity.core.SendMode;
import io.github.myrddraall.aesingularity.registry.ModRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import io.github.myrddraall.aesingularity.transfer.TeleportSickness;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.LevelResource;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Minecart;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Dev-only test rigs, built into the overworld when the dev client loads a world. Each rig has a
 * version: bump it when the rig changes and it is rebuilt on the next load; new rigs appear on their
 * own. Rigs sit in a row of lanes from {@link #ORIGIN_X}, {@link #ORIGIN_Z} towards +Z, each with a
 * sign at its west end. {@code /aesdev testbed rebuild [name]} rebuilds, {@code /aesdev testbed tp}
 * goes there. Never runs outside the dev environment or in the GameTest server.
 */
public final class Testbed {
    private static final int ORIGIN_X = 16;
    private static final int ORIGIN_Z = 16;
    private static final int LANE = 5; // blocks between rigs
    private static final int LENGTH = 10; // cable length; pads at +2 and +7
    private static final long FREQ_BASE = 7_000_000L;

    /**
     * A rig. With a {@code cycle} it is a moving rig, built only in the {@link #MOVING_WORLD} world, with a Loop lever, a
     * Reset button and a second sign ({@code expect}: what should happen); the others are built in any other world.
     */
    private record Rig(String name, int version, String[] sign, Consumer<Ctx> build, String needsMod,
            BiConsumer<Ctx, RigRun> cycle, String[] expect) {
        boolean moving() {
            return cycle != null;
        }
    }

    /** The dev world (save folder) for moving rigs: ./gradlew runClient -PwithShips -PquickPlay="Moving Rigs". */
    static final String MOVING_WORLD = "Moving Rigs";
    private static final int SPACING = 40; // blocks between moving rigs
    private static final double NEAR = 64; // a loop starts a cycle only with a player this close

    /** Where a rig is being built: its lane's west end at ground level. */
    private record Ctx(ServerLevel level, BlockPos start, long freq, RigRun run) {
        BlockPos at(int dx) {
            return start.east(dx);
        }

        BlockPos padA() {
            return at(2);
        }

        BlockPos padB() {
            return at(7);
        }

        TeleporterPadPart pad(BlockPos pos, ItemLike component) {
            return pad(pos, Direction.UP, component, freq);
        }

        TeleporterPadPart pad(BlockPos pos, Direction side, ItemLike component, long freq) {
            var pad = PartHelper.setPart(level, pos, side, null, ModRegistries.TELEPORTER_PAD.get());
            if (pad == null) {
                throw new IllegalStateException("could not place a pad at " + pos);
            }
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
            pad.getSingularityInventory().insertItem(0, singularity, false);
            if (component != null) {
                pad.getModeInventory().insertItem(0, new ItemStack(component), false);
            }
            return pad;
        }

        /** A floor button (or lever) on the walkway side of {@code pos}, powering its cable bus. */
        void button(BlockPos pos) {
            level.setBlock(pos.north(), Blocks.STONE_BUTTON.defaultBlockState()
                    .setValue(ButtonBlock.FACE, AttachFace.FLOOR), 3);
        }

        void lever(BlockPos pos) {
            level.setBlock(pos.north(), Blocks.LEVER.defaultBlockState()
                    .setValue(LeverBlock.FACE, AttachFace.FLOOR), 3);
        }
    }

    // Lanes follow this order: always add new rigs at the end, or the rigs after it change lanes.
    private static final List<Rig> RIGS = new ArrayList<>();

    static {
        rig("always_on", 2, new String[] { "Always on", "Step on west pad", "-> east pad", "" }, c -> {
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            c.pad(c.padB(), null);
        });
        rig("two_way", 2, new String[] { "Two-way", "Both pads send", "and receive", "" }, c -> {
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K);
        });
        rig("send_on_pulse", 2, new String[] { "Send on pulse", "Stand on west,", "press button:", "one scan" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.PULSE, ReceiveMode.NEVER);
            c.button(c.padA());
            c.pad(c.padB(), null);
        });
        rig("scan_on_pulse", 2, new String[] { "Scan on pulse", "Press button,", "then step on:", "scans till sent" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.SCAN_ON_PULSE, ReceiveMode.NEVER);
            c.button(c.padA());
            c.pad(c.padB(), null);
        });
        rig("receive_on_pulse", 2, new String[] { "Receive on pulse", "Stand on west,", "press east", "button" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.IGNORE, ReceiveMode.NEVER);
            var b = c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(b, SendMode.NEVER, ReceiveMode.PULSE);
            c.button(c.padB());
        });
        rig("high_signal", 2, new String[] { "High signal", "Lever on:", "west pad sends", "" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.HIGH_SIGNAL, ReceiveMode.NEVER);
            c.lever(c.padA());
            c.pad(c.padB(), null);
        });
        rig("plate_pulse", 2, new String[] { "Plate pulse", "Walk onto the", "plate on west", "pad" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.PULSE, ReceiveMode.NEVER);
            c.level().setBlock(c.padA().above(), Blocks.STONE_PRESSURE_PLATE.defaultBlockState(), 3);
            c.pad(c.padB(), null);
        });
        rig("never", 2, new String[] { "Never modes", "West never sends", "east never", "receives" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(a, SendMode.NEVER, ReceiveMode.IGNORE);
            var b = c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K);
            redstone(b, SendMode.IGNORE, ReceiveMode.NEVER);
        });
        rig("upgrades", 2, new String[] { "Cards + cells", "Open both pads,", "compare the", "tooltips" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            var up = a.getUpgrades();
            up.insertItem(0, AEItems.SPEED_CARD.stack(4), false);
            up.insertItem(1, AEItems.ENERGY_CARD.stack(2), false);
            up.insertItem(2, AEItems.CAPACITY_CARD.stack(3), false);
            up.insertItem(3, AEItems.EQUAL_DISTRIBUTION_CARD.stack(3), false);
            a.getEnergyInventory().insertItem(0, AEBlocks.DENSE_ENERGY_CELL.stack(4), false);
            var b = c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K);
            b.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(1), false);
        });
        rig("area_3x3", 3, new String[] { "3x3 area (4k)", "Both pads send", "a 3x3x3 area", "" }, c -> {
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_4K);
            c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_4K);
        });
        rig("boosted", 4, new String[] { "3 Wireless", "Boosters: area", "3 blocks up.", "Climb, step on" }, c -> {
            var a = c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            a.getUpgrades().insertItem(0, AEItems.WIRELESS_BOOSTER.stack(3), false);
            a.toggleShowArea();
            var level = c.level();
            level.setBlock(c.padA().above(3), Blocks.GLASS.defaultBlockState(), 3);
            for (int dy = 0; dy <= 3; dy++) {
                level.setBlock(c.padA().north().above(dy), Blocks.SCAFFOLDING.defaultBlockState(), 3);
            }
            c.pad(c.padB(), null);
        });
        rig("nether", 2, new String[] { "To the Nether", "via a Quantum", "Bridge. Both", "pads send" }, c -> {
            var level = c.level();
            var nether = level.getServer().getLevel(Level.NETHER);
            if (nether == null) {
                return;
            }
            // Overworld: pad A, and a bridge ring standing on the far side of the lane.
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            var linkA = c.at(5).above(2).south(2);
            PartHelper.setPart(level, c.at(5).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, c.at(5).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            bridgeRing(level, linkA);

            // Nether: a glass room at the same x/z with an energy cell, cable, a ring and pad B. Its
            // chunk stays loaded, or the bridge would drop whenever nobody is in the Nether.
            var base = new BlockPos(c.start().getX(), 70, c.start().getZ());
            var chunk = new ChunkPos(base);
            nether.setChunkForced(chunk.x, chunk.z, true);
            for (int dx = -2; dx <= LENGTH + 1; dx++) {
                for (int dz = -2; dz <= 3; dz++) {
                    for (int dy = -1; dy <= 5; dy++) {
                        boolean shell = dy == -1 || dy == 5 || dx == -2 || dx == LENGTH + 1 || dz == -2 || dz == 3;
                        replace(nether, base.offset(dx, dy, dz), (dy == -1 ? Blocks.SMOOTH_STONE
                                : shell ? Blocks.GLASS : Blocks.AIR).defaultBlockState());
                    }
                }
            }
            clearItems(nether, AABB.encapsulatingFullBlocks(base.offset(-2, -1, -2), base.offset(LENGTH + 1, 5, 3)));
            nether.setBlock(base, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int dx = 1; dx < LENGTH; dx++) {
                PartHelper.setPart(nether, base.east(dx), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            }
            PartHelper.setPart(nether, base.east(5).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(nether, base.east(5).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            var linkB = base.east(5).above(2).south(2);
            bridgeRing(nether, linkB);
            new Ctx(nether, base, c.freq(), null).pad(base.east(2), ModRegistries.ENTITY_COMPONENT_1K);
            sign(nether, base.west(1).north(1), new String[] { "Back to the", "Overworld: step", "on the pad", "" });

            // The rings form over the next ticks; give both chambers the same singularity after.
            var server = level.getServer();
            server.tell(new TickTask(server.getTickCount() + 10, () -> {
                var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
                QuantumBridgeBlockEntity.assignFrequency(singularity);
                for (var end : new Object[][] { { level, linkA }, { nether, linkB } }) {
                    if (((ServerLevel) end[0]).getBlockEntity((BlockPos) end[1]) instanceof QuantumBridgeBlockEntity core) {
                        core.getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
                    }
                }
            }));
        });
        // Needs the ship mods: ./gradlew runClient -PwithShips. Glue the raft with Super Glue, then hold
        // right-click on the Physics Assembler and pull its lever: pad B is then on a Sable ship.
        rig("ship", 3, new String[] { "Ship: glue the", "raft east, use", "the Physics", "Assembler" }, "sable", c -> {
            var level = c.level();
            // Ground: pad A and a bridge ring, as in the Nether rig.
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            var linkA = c.at(5).above(2).south(2);
            PartHelper.setPart(level, c.at(5).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, c.at(5).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            bridgeRing(level, linkA);

            // The raft, east of the lane: planks with an energy cell, cable, pad B, a ring and the assembler.
            var raft = c.at(LENGTH + 3);
            for (int dx = -1; dx <= 7; dx++) {
                for (int dz = -2; dz <= 3; dz++) {
                    replace(level, raft.offset(dx, -1, dz), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int dy = 0; dy <= 5; dy++) {
                        replace(level, raft.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            for (int dx = 0; dx <= 6; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlock(raft.offset(dx, 0, dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                }
            }
            var deck = raft.above();
            level.setBlock(deck, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int dx = 1; dx <= 5; dx++) {
                PartHelper.setPart(level, deck.east(dx), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            }
            PartHelper.setPart(level, deck.east(4).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, deck.east(4).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            var linkB = deck.east(4).above(2).south(2);
            bridgeRing(level, linkB);
            c.pad(deck.east(2), ModRegistries.ENTITY_COMPONENT_1K).toggleShowArea();
            BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("simulated:physics_assembler"))
                    .ifPresent(b -> level.setBlock(deck.offset(6, 0, -2), b.defaultBlockState(), 3));

            var server = level.getServer();
            server.tell(new TickTask(server.getTickCount() + 10, () -> {
                var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
                QuantumBridgeBlockEntity.assignFrequency(singularity);
                for (var link : new BlockPos[] { linkA, linkB }) {
                    if (level.getBlockEntity(link) instanceof QuantumBridgeBlockEntity core) {
                        core.getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
                    }
                }
            }));
        });
        // Needs Create (./gradlew runClient -PwithShips). Pad B rides a Create piston up and down beside a
        // cable column, so it is back on the grid at both stops. The lever reverses the motor.
        rig("contraption", 2, new String[] { "Create piston:", "flip the lever", "to move pad B;", "watch status" }, "create", c -> {
            var level = c.level();
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            var lift = c.padB().south(2); // pad B's block, carried 3 up and back
            for (int dy = 0; dy <= 3; dy++) {
                PartHelper.setPart(level, c.padB().south(1).above(dy), null, null,
                        AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                if (dy > 0) {
                    replace(level, lift.above(dy), Blocks.AIR.defaultBlockState());
                }
            }
            PartHelper.setPart(level, lift, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            c.pad(lift, null);
            // Underground: piston facing up with 3 poles behind it; gearshift and creative motor to the east.
            level.setBlock(lift.below(), create("mechanical_piston", "facing", "up", "axis_along_first", "true"), 3);
            for (int dy = 2; dy <= 4; dy++) {
                level.setBlock(lift.below(dy), create("piston_extension_pole", "facing", "up"), 3);
            }
            level.setBlock(lift.below().east(), create("gearshift", "axis", "x"), 3);
            level.setBlock(lift.below().east(2), create("creative_motor", "facing", "west"), 3);
            level.setBlock(lift.east(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR), 3);
        });
        // Spatial: both pads swap 3x3x3 cubes. Pad A swaps on its button; pad B never starts one. v2: a loose pad.
        rig("spatial", 2, new String[] { "Spatial 3x3x3:", "press button to", "swap the cubes", "above the pads" }, c -> {
            var level = c.level();
            var a = c.pad(c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT);
            var b = c.pad(c.padB(), AEItems.SPATIAL_16_CELL_COMPONENT);
            for (var pad : new TeleporterPadPart[] { a, b }) {
                pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
            }
            redstone(a, SendMode.PULSE, ReceiveMode.IGNORE);
            redstone(b, SendMode.NEVER, ReceiveMode.IGNORE);
            c.button(c.padA());
            // Cube A: a chest with diamonds on stone bricks, glass and a fence. Cube B: hay and a lantern.
            var cubeA = c.padA().above();
            level.setBlock(cubeA.west().south(), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            level.setBlock(cubeA.west().south().above(), Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(cubeA.west().south().above()) instanceof ChestBlockEntity chest) {
                chest.setItem(0, new ItemStack(Items.DIAMOND, 12));
            }
            level.setBlock(cubeA.east().south(), Blocks.GLASS.defaultBlockState(), 3);
            level.setBlock(cubeA.east().north(), Blocks.OAK_FENCE.defaultBlockState(), 3);
            // A loose pad (not the pair) rides along with cube A.
            PartHelper.setPart(level, cubeA.east(), Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
            var cubeB = c.padB().above();
            level.setBlock(cubeB.east().south(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            level.setBlock(cubeB.west().north(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            level.setBlock(cubeB.west().north().above(), Blocks.LANTERN.defaultBlockState(), 3);
        });
        // Spatial overlap: two 3x3x3 pads 2 blocks apart share a column of their cubes (glass marks it), so both show
        // "Blocked" and the button does nothing. Move pad B further east and they swap.
        rig("spatial_overlap", 1, new String[] { "Spatial overlap:", "cubes share the", "glass column, so", "no swap" }, c -> {
            var level = c.level();
            var a = c.pad(c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT);
            var b = c.pad(c.at(4), AEItems.SPATIAL_16_CELL_COMPONENT);
            for (var pad : new TeleporterPadPart[] { a, b }) {
                pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
            }
            redstone(a, SendMode.PULSE, ReceiveMode.IGNORE);
            redstone(b, SendMode.NEVER, ReceiveMode.IGNORE);
            c.button(c.padA());
            for (int dy = 1; dy <= 3; dy++) {
                level.setBlock(c.at(3).above(dy).south(), Blocks.GLASS.defaultBlockState(), 3);
            }
            level.setBlock(c.padA().above().west(), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            level.setBlock(c.at(4).above().east(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
        });
        // Swivel ship (needs -PwithShips): a glued platform with pad B on a Simulated swivel bearing lying on its side,
        // so the ship tilts. Pad A on the lane swaps 3x3x3 cubes with it on its button. The drive is east of the lane:
        // a creative motor at 2 RPM, a clutch (lever on: stopped) and a gearshift (lever: reverse), up a shaft to the
        // bearing's cog. The first turn assembles the ship; stopping holds its angle (the bearing locks unpowered).
        rig("swivel_ship", 3, new String[] { "Swivel ship:", "east levers turn", "it (low: go/stop", "high: reverse)" }, "simulated", c -> {
            var level = c.level();
            // Lane: pad A swaps on its button, a bridge ring links the lane's grid to the ship's.
            var a = c.pad(c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT);
            a.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
            redstone(a, SendMode.PULSE, ReceiveMode.IGNORE);
            a.toggleShowArea();
            c.button(c.padA());
            var cubeA = c.padA().above();
            level.setBlock(cubeA.west().south(), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            level.setBlock(cubeA.west().south().above(), Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(cubeA.west().south().above()) instanceof ChestBlockEntity chest) {
                chest.setItem(0, new ItemStack(Items.DIAMOND, 12));
            }
            level.setBlock(cubeA.east().north(), Blocks.OAK_FENCE.defaultBlockState(), 3);
            var linkA = c.at(5).above(2).south(2);
            PartHelper.setPart(level, c.at(5).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, c.at(5).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            bridgeRing(level, linkA);

            // East of the lane, clear of it while the ship turns: r is the ground under the bearing's axis.
            var r = c.at(LENGTH + 10);
            int h = 6; // axis height: the platform reaches 5 blocks from it
            removeShips(level, AABB.encapsulatingFullBlocks(r.offset(-6, -1, -5), r.offset(6, h + 6, 3)).inflate(8));
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -5; dz <= 3; dz++) {
                    replace(level, r.offset(dx, -1, dz), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int dy = 0; dy <= h + 6; dy++) {
                        replace(level, r.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            clearItems(level, AABB.encapsulatingFullBlocks(r.offset(-6, -1, -5), r.offset(6, h + 6, 3)));
            var axis = r.above(h);
            // Platform: planks x -3..3, z -1..2 south of the bearing, which faces it from the north.
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -1; dz <= 2; dz++) {
                    level.setBlock(axis.offset(dx, 0, dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                }
            }
            var deck = axis.above();
            level.setBlock(deck.west(3), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int dx = -2; dx <= 2; dx++) {
                PartHelper.setPart(level, deck.east(dx), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            }
            PartHelper.setPart(level, deck.east(2).south(1), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            PartHelper.setPart(level, deck.east(2).south(2), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            var linkB = deck.east(2).above(2).south(2);
            bridgeRing(level, linkB);
            var padB = deck.west(1);
            var b = c.pad(padB, AEItems.SPATIAL_16_CELL_COMPONENT);
            b.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
            redstone(b, SendMode.NEVER, ReceiveMode.IGNORE);
            b.toggleShowArea();
            // Pad B's cube: hay and glass on the cable row, so glue joins them to the ship (glue only joins
            // blocks that touch another glued block; a floating one stays behind).
            var cubeB = padB.above();
            level.setBlock(cubeB.west(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            level.setBlock(cubeB.east(), Blocks.GLASS.defaultBlockState(), 3);
            level.setBlock(cubeB.east().above(), Blocks.GLASS.defaultBlockState(), 3);
            glue(level, axis.offset(-3, 0, -1), axis.offset(3, 4, 2));

            // Bearing on its side (axis north-south), its cog turned by the cogwheel east of it.
            var bearing = axis.north(2);
            level.setBlock(bearing, modBlock("simulated", "swivel_bearing", "facing", "south"), 3);
            level.setBlock(bearing.east(), create("cogwheel", "axis", "z"), 3);
            // Drive: gearbox north of the cogwheel, fed by a shaft from the motor on the ground.
            var column = bearing.east().north();
            level.setBlock(column, create("gearbox", "axis", "x"), 3);
            level.setBlock(column.atY(r.getY()), create("creative_motor", "facing", "up"), 3);
            scrollValue(level, column.atY(r.getY()), 2);
            level.setBlock(column.atY(r.getY() + 1), create("clutch", "axis", "y", "powered", "true"), 3);
            level.setBlock(column.atY(r.getY() + 2), create("shaft", "axis", "y"), 3);
            level.setBlock(column.atY(r.getY() + 3), create("gearshift", "axis", "y"), 3);
            for (int y = r.getY() + 4; y < column.getY(); y++) {
                level.setBlock(column.atY(y), create("shaft", "axis", "y"), 3);
            }
            // Levers on the west side: the low one starts on, so nothing turns until it is flipped.
            level.setBlock(column.atY(r.getY() + 1).west(), Blocks.LEVER.defaultBlockState()
                    .setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.WEST)
                    .setValue(BlockStateProperties.POWERED, true), 3);
            level.setBlock(column.atY(r.getY() + 3).west(), Blocks.LEVER.defaultBlockState()
                    .setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.WEST), 3);

            var server = level.getServer();
            server.tell(new TickTask(server.getTickCount() + 10, () -> {
                var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
                QuantumBridgeBlockEntity.assignFrequency(singularity);
                for (var link : new BlockPos[] { linkA, linkB }) {
                    if (level.getBlockEntity(link) instanceof QuantumBridgeBlockEntity core) {
                        core.getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
                    }
                }
            }));
        });
        // Phase 6 polish: the pad's own model and its lights. Pads at 2 and 7 are linked (fluix glow), the one at 4 is
        // powered with no singularity ("on"), the one south of it has no cable ("off"). The chest holds one recipe's
        // ingredients, beside a crafting table.
        rig("polish", 2, new String[] { "Lights: ends", "linked, middle", "on, south off.", "Chest: recipe" }, c -> {
            var level = c.level();
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            c.pad(c.padB(), null);
            PartHelper.setPart(level, c.at(4), Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
            PartHelper.setPart(level, c.at(4).south(2), Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
            level.setBlock(c.at(5).north(), Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
            level.setBlock(c.at(6).north(), Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(c.at(6).north()) instanceof ChestBlockEntity chest) {
                var items = new ItemStack[] { AEItems.FLUIX_PEARL.stack(2), AEItems.ENGINEERING_PROCESSOR.stack(),
                        AEItems.CALCULATION_PROCESSOR.stack(2), AEBlocks.QUANTUM_LINK.stack(),
                        AEItems.ITEM_CELL_HOUSING.stack(), AEParts.GLASS_CABLE.stack(AEColor.TRANSPARENT, 1),
                        AEBlocks.ENERGY_ACCEPTOR.stack() };
                for (int k = 0; k < items.length; k++) {
                    chest.setItem(k, items[k]);
                }
            }
        });
        // Spatial pads of different sizes: pad A (3x3x3) and pad B (1x1x1) swap B's size. A's outline shows the
        // 1x1x1 that swaps in blue and the rest of its area in half-transparent orange. The stone swaps with B's hay; the glass in
        // A's corners stays.
        rig("spatial_sizes", 1, new String[] { "Spatial sizes:", "button swaps the", "smaller (blue)", "cube only" }, c -> {
            var level = c.level();
            var a = c.pad(c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT);
            var b = c.pad(c.padB(), AEItems.SPATIAL_2_CELL_COMPONENT);
            for (var pad : new TeleporterPadPart[] { a, b }) {
                pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
                pad.toggleShowArea();
            }
            redstone(a, SendMode.PULSE, ReceiveMode.IGNORE);
            redstone(b, SendMode.NEVER, ReceiveMode.IGNORE);
            c.button(c.padA());
            level.setBlock(c.padA().above(), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(c.padA().above().west().north(), Blocks.GLASS.defaultBlockState(), 3);
            level.setBlock(c.padA().above().east().south(), Blocks.GLASS.defaultBlockState(), 3);
            level.setBlock(c.padB().above(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
        });
        // Entity pads of different sizes: whatever steps into pad A's 3x3x3 lands on pad B's 1x1x1, and back onto
        // A's, positions scaled to fit.
        rig("entity_sizes", 2, new String[] { "Entity sizes:", "step anywhere in", "A's 3x3x3: land", "on B's 1x1x1" }, c -> {
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_4K).toggleShowArea();
            c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K).toggleShowArea();
        });
        // Items only: pad A holds an AE2 storage component, so it sends only dropped items and XP orbs; whoever steps
        // on it stays. Pad B (an entity component) sends everything back.
        rig("items_only", 1, new String[] { "Items only (AE2", "component): drop", "items on west pad", "you stay" }, c -> {
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            c.pad(c.padB(), ModRegistries.ENTITY_COMPONENT_1K);
        });
        // Moving rigs (Phase 7). Each shows one case. A lever by the signs loops it; the button resets (rebuilds) it.
        // The second sign says what should happen. Cranes are Aeronautics booms on Simulated swivel bearings facing up,
        // turned by Create Sequenced Gearshifts; a boom becomes a ship on its first turn.

        // Crane pile: crane X's pad, under its boom tip facing down, swaps a pile on a stand with lane pad A's cube.
        motionRig("crane_pile", 1, "simulated", new String[] { "Crane pile", "Lever: loop", "Button: reset", "" },
                new String[] { "Crane swings out", "pile on stand", "<-> pad A cube,", "swings back" }, c -> {
            var level = c.level();
            clearRegion(level, c.at(12).offset(0, 0, -6), c.at(30).offset(0, 11, 8));
            laneSpatial(c, c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT, c.freq(), SendMode.PULSE);
            laneCube(level, c.padA().above());
            var linkA = laneRing(c);
            var x = tallCrane(c, c.at(20), new int[] { 180, 0, -180 }, c.freq());
            pileStand(level, c.at(14)); // under X's tip once it has turned 180
            linkBridges(level, linkA, x.link());
        }, (c, run) -> {
            var level = c.level();
            var x = craneAt(c.at(20), 6);
            var lane = cube(c.padA().above(), 3);
            var stand = cube(c.at(14).above(4), 3);
            run.await("pad A linked and cooled down", 400, () -> ready(level, c.padA()),
                            () -> "pad A: " + status(level, c.padA()))
                    .act("crane out", () -> press(level, x.button()))
                    .await("crane out", 400, () -> step(level, x.sequencer()) == 1).waitTicks(40)
                    .act("pad A swaps", () -> press(level, c.padA().north()))
                    .waitTicks(20)
                    .check("one chest of 12 diamonds, on the stand or at pad A", () -> chests(level, lane, 12)
                            + chests(level, stand, 12) == 1, () -> "stand: " + describe(level, stand) + "; pad A: "
                            + describe(level, lane))
                    .act("crane back", () -> press(level, x.button()))
                    .await("crane back", 400, () -> step(level, x.sequencer()) == -1).waitTicks(40);
        });

        // Ship pass: crane Y's boom turns a full circle; back home, pad W (hanging over its tip, facing down) swaps the
        // block on the tip with lane pad B's.
        motionRig("ship_pass", 1, "simulated", new String[] { "Ship pass", "Lever: loop", "Button: reset", "" },
                new String[] { "Boom turns 360;", "glass on its tip", "<-> lapis at", "pad B each pass" }, c -> {
            var level = c.level();
            clearRegion(level, c.at(12).offset(0, 0, -6), c.at(30).offset(0, 8, 8));
            laneSpatial(c, c.padB(), AEItems.SPATIAL_2_CELL_COMPONENT, c.freq(), SendMode.PULSE);
            level.setBlock(c.padB().above(), Blocks.LAPIS_BLOCK.defaultBlockState(), 3);
            var y = lowCrane(c, c.at(20), new int[] { 360 });
            level.setBlock(y.tip().above(2), Blocks.GLASS.defaultBlockState(), 3);
            // Pad W over the tip, on a cable post out of the boom's reach, cabled to the lane.
            cable(level, c.at(9).south(1));
            for (int dx = 9; dx <= 28; dx++) {
                cable(level, c.at(dx).south(2));
            }
            for (int dy = 1; dy <= 6; dy++) {
                cable(level, c.at(28).south(2).above(dy));
            }
            cable(level, c.at(28).south(1).above(6));
            cable(level, c.at(28).above(6));
            cable(level, c.at(27).above(6));
            var w = c.at(26).above(6);
            cable(level, w);
            var pad = c.pad(w, Direction.DOWN, AEItems.SPATIAL_2_CELL_COMPONENT, c.freq());
            pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
            redstone(pad, SendMode.NEVER, ReceiveMode.IGNORE);
            pad.toggleShowArea();
        }, (c, run) -> {
            var level = c.level();
            var y = craneAt(c.at(20), 2);
            var w = c.at(26).above(6);
            var tip = new BlockPos[1];
            var steady = new int[1];
            run.act("reset", () -> {
                tip[0] = null;
                steady[0] = 0;
            }).await("pad B linked and cooled down", 400, () -> ready(level, c.padB()),
                            () -> "pad B: " + status(level, c.padB()))
                    .act("boom turns", () -> press(level, y.button()))
                    .await("boom turning", 40, () -> step(level, y.sequencer()) >= 0)
                    .await("boom home", 600, () -> step(level, y.sequencer()) == -1)
                    // The ship rocks a little as it stops: wait until the cell under W has held the same block of
                    // the tip for 10 ticks, then swap in that same tick.
                    .await("the boom's tip steady under pad W", 300, () -> {
                        var slot = ShipReach.of(level, w).slot(w.below());
                        if (level.getBlockState(slot).isAir() || !slot.equals(tip[0])) {
                            tip[0] = slot;
                            steady[0] = 0;
                            return false;
                        }
                        if (++steady[0] < 10) {
                            return false;
                        }
                        press(level, c.padB().north()); // pad B swaps
                        return true;
                    })
                    .waitTicks(20)
                    .check("glass and lapis traded places", () -> {
                        var atB = level.getBlockState(c.padB().above());
                        var atTip = level.getBlockState(tip[0]);
                        return atB.is(Blocks.GLASS) && atTip.is(Blocks.LAPIS_BLOCK)
                                || atB.is(Blocks.LAPIS_BLOCK) && atTip.is(Blocks.GLASS);
                    }, () -> {
                        var now = ShipReach.of(level, w).slot(w.below());
                        return "pad B: " + level.getBlockState(c.padB().above()) + ", tip " + tip[0].toShortString() + ": "
                                + level.getBlockState(tip[0]) + ", now " + now.toShortString() + ": " + level.getBlockState(now)
                                + ", world under W: " + level.getBlockState(w.below());
                    });
        });

        // Ship to ship: low crane Y swings under tall crane X; X's pad (facing down) swaps Y's cargo with lane pad A's
        // cube, then Y swings back. X turns a full circle each loop, so it is a ship too.
        motionRig("ship_to_ship", 2, "simulated", new String[] { "Ship to ship", "Lever: loop", "Button: reset", "" },
                new String[] { "Low boom swings", "under high one;", "its cargo <->", "pad A cube" }, c -> {
            var level = c.level();
            clearRegion(level, c.at(12).offset(0, 0, -6), c.at(40).offset(0, 11, 8));
            laneSpatial(c, c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT, c.freq(), SendMode.PULSE);
            // Cargo only in cells that land on the low boom (east of the centre: the boom side), so all of it joins
            // the boom; a cell past its tip would be outside every ship and go to the world.
            level.setBlock(c.padA().above().east(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            level.setBlock(c.padA().above().east().above(), Blocks.LANTERN.defaultBlockState(), 3);
            var linkA = laneRing(c);
            var x = tallCrane(c, c.at(20), new int[] { 360 }, c.freq());
            var y = lowCrane(c, c.at(32), new int[] { 180, 0, -180 });
            level.setBlock(y.tip().above(2), Blocks.LAPIS_BLOCK.defaultBlockState(), 3);
            linkBridges(level, linkA, x.link());
        }, (c, run) -> {
            var level = c.level();
            var x = craneAt(c.at(20), 6);
            var y = craneAt(c.at(32), 2);
            var lane = cube(c.padA().above(), 3);
            run.await("pad A linked and cooled down", 400, () -> ready(level, c.padA()),
                            () -> "pad A: " + status(level, c.padA()))
                    .act("both turn", () -> {
                        press(level, x.button());
                        press(level, y.button());
                    })
                    .await("low boom under", 600, () -> step(level, y.sequencer()) == 1
                            && step(level, x.sequencer()) == -1).waitTicks(40)
                    .act("pad A swaps", () -> press(level, c.padA().north()))
                    .waitTicks(20)
                    .check("gold is at pad A or on the low boom", () -> {
                        int atA = count(level, lane, Blocks.GOLD_BLOCK);
                        return atA == 1 || atA == 0 && count(level, lane, Blocks.HAY_BLOCK) == 1;
                    }, () -> "pad A: " + describe(level, lane))
                    .act("low boom back", () -> press(level, y.button()))
                    .await("low boom back", 400, () -> step(level, y.sequencer()) == -1).waitTicks(40)
                    // What the tall crane sent onto the low boom joined it: none of it was left hanging in the world.
                    .check("no cargo left floating", () -> floating(level, c) == 0,
                            () -> "floating: " + floatingWhere(level, c) + " (low tip " + y.tip().subtract(c.start())
                                    + ", tall tip " + x.tip().subtract(c.start()) + ")");
        });

        // Bearing swap (Create): pads A and B swap 3x3x3 cubes; a mechanical bearing turning a plank arm sits in cube
        // A's corner. Moving the bearing away from its arm would delete the arm, so it stays.
        motionRig("bearing_swap", 1, "create", new String[] { "Bearing swap", "Lever: loop", "Button: reset", "" },
                new String[] { "Cubes swap", "every 5 s; the", "bearing + arm", "stay at A" }, c -> {
            var level = c.level();
            laneSpatial(c, c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT, c.freq(), SendMode.PULSE);
            laneSpatial(c, c.padB(), AEItems.SPATIAL_16_CELL_COMPONENT, c.freq(), SendMode.NEVER);
            bearing(level, c.at(1).above().north(), Direction.EAST);
            level.setBlock(c.padA().above().offset(1, 2, 1), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(c.padB().above().offset(-1, 0, 1), Blocks.HAY_BLOCK.defaultBlockState(), 3);
        }, (c, run) -> {
            var level = c.level();
            var bearing = c.at(1).above().north();
            var near = AABB.encapsulatingFullBlocks(bearing.offset(-3, -1, -3), bearing.offset(3, 3, 3));
            run.await("pads linked and cooled down", 400, () -> ready(level, c.padA()) && ready(level, c.padB()))
                    .act("pad A swaps", () -> press(level, c.padA().north()))
                    .waitTicks(20)
                    .check("the bearing stayed", () -> level.getBlockState(bearing).getBlock() == create("mechanical_bearing")
                            .getBlock(), () -> "at the bearing: " + level.getBlockState(bearing))
                    .check("its arm is still there", () -> contraptions(level, near) == 1)
                    .waitTicks(80);
        });

        // Arm in field (Create): an armor stand goes between entity pads E and F (3x3x3); a bearing turns a plank arm
        // through E's area. Create's contraptions never teleport, so the arm stays.
        motionRig("arm_field", 2, "create", new String[] { "Arm in field", "Lever: loop", "Button: reset", "" },
                new String[] { "Armor stand goes", "E <-> F; the", "turning arm", "stays at E" }, c -> {
            var level = c.level();
            clearRegion(level, c.at(-2).offset(0, 0, 3), c.at(11).offset(0, 5, 7));
            for (var old : level.getEntitiesOfClass(ArmorStand.class,
                    AABB.encapsulatingFullBlocks(c.at(-2).north(2), c.at(11).south(2)).inflate(0, 4, 0))) {
                old.discard();
            }
            for (var pad : new BlockPos[] { c.padA(), c.padB() }) {
                var p = c.pad(pad, Direction.UP, ModRegistries.ENTITY_COMPONENT_4K, c.freq());
                redstone(p, SendMode.PULSE, ReceiveMode.IGNORE);
                c.button(pad);
                p.toggleShowArea();
            }
            bearing(level, c.padA().above().south(3), Direction.NORTH);
            // North of the pad, clear of the arm's sweep (it would push the stand out of the area).
            level.addFreshEntity(new ArmorStand(level, c.padA().getX() + 1.5, c.padA().getY() + 1, c.padA().getZ() - 0.5));
        }, (c, run) -> {
            var level = c.level();
            var nearE = AABB.encapsulatingFullBlocks(c.padA().offset(-3, 0, -1), c.padA().offset(3, 3, 6));
            var areaA = AABB.encapsulatingFullBlocks(c.padA().offset(-1, 0, -1), c.padA().offset(1, 3, 1));
            var areaB = AABB.encapsulatingFullBlocks(c.padB().offset(-1, 0, -1), c.padB().offset(1, 3, 1));
            run.await("pads linked and cooled down", 400, () -> ready(level, c.padA()) && ready(level, c.padB()))
                    .act("the pad with the stand sends", () -> press(level,
                            (level.getEntitiesOfClass(ArmorStand.class, areaA).isEmpty() ? c.padB() : c.padA()).north()))
                    .waitTicks(20)
                    .check("the stand is on one pad", () -> level.getEntitiesOfClass(ArmorStand.class, areaA).size()
                            + level.getEntitiesOfClass(ArmorStand.class, areaB).size() == 1)
                    .check("the arm stayed at E", () -> contraptions(level, nearE) == 1
                            && contraptions(level, areaB) == 0)
                    .waitTicks(60);
        });

        // Minecart (Create): a chest rides a minecart contraption between entity pads G and H (3x3x3). Each has a cart
        // assembler on a stone block: the loop powers the near one (it mounts the chest), G or H sends the cart, and
        // the far one (unpowered) puts the chest down.
        motionRig("minecart", 2, "create", new String[] { "Minecart", "Lever: loop", "Button: reset", "" },
                new String[] { "Chest rides a", "cart G <-> H,", "lands with its", "3 diamonds" }, c -> {
            var level = c.level();
            clearItems(level, AABB.encapsulatingFullBlocks(c.at(-2).north(2), c.at(11).south(2)).inflate(0, 4, 0));
            for (var old : level.getEntitiesOfClass(AbstractMinecart.class,
                    AABB.encapsulatingFullBlocks(c.at(-2).north(2), c.at(11).south(2)).inflate(0, 4, 0))) {
                old.discard();
            }
            var assembler = create("cart_assembler", "rail_type", "regular", "shape", "east_west");
            for (var pad : new BlockPos[] { c.padA(), c.padB() }) {
                var p = c.pad(pad, Direction.UP, ModRegistries.ENTITY_COMPONENT_4K, c.freq());
                redstone(p, SendMode.PULSE, ReceiveMode.IGNORE);
                c.button(pad);
                level.setBlock(pad.above(), Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(pad.above(2), assembler, 3);
            }
            level.setBlock(c.padA().above(3), Blocks.CHEST.defaultBlockState(), 3);
            if (level.getBlockEntity(c.padA().above(3)) instanceof ChestBlockEntity chest) {
                chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
            }
            var cart = new Minecart(EntityType.MINECART, level);
            cart.setPos(c.padA().getX() + 0.5, c.padA().getY() + 2.0625, c.padA().getZ() + 0.5);
            level.addFreshEntity(cart);
        }, (c, run) -> {
            var level = c.level();
            var ends = new BlockPos[2]; // from, to
            run.await("pads linked and cooled down", 400, () -> ready(level, c.padA()) && ready(level, c.padB()))
                    .act("pick a side", () -> {
                        boolean atA = level.getBlockState(c.padA().above(3)).is(Blocks.CHEST);
                        ends[0] = atA ? c.padA() : c.padB();
                        ends[1] = atA ? c.padB() : c.padA();
                    })
                    .act("power the near assembler", () -> level.setBlock(ends[0].above(2).north(),
                            Blocks.REDSTONE_BLOCK.defaultBlockState(), 3))
                    .await("the chest is on the cart", 100, () -> cartWithContraption(level, ends[0]) != null)
                    // Send while the assembler is still powered: unpowered, it takes the chest back off the cart.
                    // A cart that just arrived is teleport-immune for a while (teleport sickness): wait it out.
                    .await("the cart can teleport again", 200, () -> {
                        var cart = cartWithContraption(level, ends[0]);
                        return cart != null && !TeleportSickness.isTeleportBlocked(cart);
                    })
                    .act("send", () -> press(level, ends[0].north()))
                    .waitTicks(5)
                    // The redstone block is in the pad's area, so it went across with the cart: unpower both sides.
                    .act("unpower it", () -> {
                        level.setBlock(c.padA().above(2).north(), Blocks.AIR.defaultBlockState(), 3);
                        level.setBlock(c.padB().above(2).north(), Blocks.AIR.defaultBlockState(), 3);
                    })
                    .await("the chest landed on the far side with its 3 diamonds", 200,
                            () -> level.getBlockEntity(ends[1].above(3)) instanceof ChestBlockEntity chest
                                    && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 3,
                            () -> "near " + cartSide(level, ends[0]) + "; far " + cartSide(level, ends[1]))
                    .waitTicks(40);
        });
        // Ship grab: one crane carries both pads on its own grid: pad X under its boom tip (facing down) and pad H over
        // a hold on its deck (facing up, cube inside the ship). Swung out over a stand, X swaps the pile (blocks, a
        // chest, items) into the hold, and the crane carries it home; the next loop puts it back on the stand.
        motionRig("ship_grab", 1, "simulated", new String[] { "Ship grab", "Lever: loop", "Button: reset", "" },
                new String[] { "Crane swings out", "and takes the", "pile into its", "hold (glass)" }, c -> {
            var level = c.level();
            clearRegion(level, c.at(12).offset(0, 0, -6), c.at(30).offset(0, 12, 8));
            var base = c.at(20);
            var crane = crane(level, base, 6, 6, new int[] { 180, 0, -180 });
            var boom = crane.boom();
            for (int k = 0; k <= 5; k++) {
                level.setBlock(boom.east(k), Blocks.OAK_PLANKS.defaultBlockState(), 3);
            }
            // The hold's floor: 3x3 of planks at k 1..3, and a glass post at its corner so the ship's bounds hold it.
            for (int k = 1; k <= 4; k++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlock(boom.east(k).south(dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                }
            }
            for (int dy = 1; dy <= 4; dy++) {
                level.setBlock(boom.east(4).north().above(dy), Blocks.GLASS.defaultBlockState(), 3);
            }
            level.setBlock(boom.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int k = 1; k <= 6; k++) {
                cable(level, boom.east(k).above());
            }
            cable(level, crane.tip());
            var x = c.pad(crane.tip(), Direction.DOWN, AEItems.SPATIAL_16_CELL_COMPONENT, c.freq());
            var h = c.pad(boom.east(2).above(), Direction.UP, AEItems.SPATIAL_16_CELL_COMPONENT, c.freq());
            for (var pad : new TeleporterPadPart[] { x, h }) {
                pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
                pad.toggleShowArea();
            }
            redstone(x, SendMode.PULSE, ReceiveMode.IGNORE);
            redstone(h, SendMode.NEVER, ReceiveMode.IGNORE);
            glue(level, boom.north(), crane.tip().above(5).south());
            pileStand(level, c.at(14));
        }, (c, run) -> {
            var level = c.level();
            var crane = craneAt(c.at(20), 6);
            var stand = cube(c.at(14).above(4), 3);
            var held = new BlockPos[1];
            run.act("crane out", () -> press(level, crane.button()))
                    .await("crane out", 400, () -> step(level, crane.sequencer()) == 1).waitTicks(40)
                    .await("pad X cooled down", 400, () -> {
                        var x = livePad(level, c.freq(), Direction.DOWN);
                        return x != null && x.getCooldown() == 0;
                    })
                    .act("pad X swaps", () -> {
                        var x = livePad(level, c.freq(), Direction.DOWN);
                        var h = livePad(level, c.freq(), Direction.UP);
                        if (x == null || h == null) {
                            throw new IllegalStateException("crane pads not found");
                        }
                        held[0] = h.getPos().above();
                        level.setBlock(x.getPos().north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                    })
                    .waitTicks(4)
                    .act("pulse off", () -> {
                        var x = livePad(level, c.freq(), Direction.DOWN);
                        if (x != null) {
                            level.setBlock(x.getPos().north(), Blocks.AIR.defaultBlockState(), 3);
                        }
                    })
                    .waitTicks(20)
                    .check("one chest of 12 diamonds, on the stand or in the hold", () -> chests(level, stand, 12)
                            + chests(level, cube(held[0], 3), 12) == 1, () -> "stand: " + describe(level, stand)
                            + "; hold: " + describe(level, cube(held[0], 3)))
                    .act("crane back", () -> press(level, crane.button()))
                    .await("crane back", 400, () -> step(level, crane.sequencer()) == -1).waitTicks(40);
        });

        // Review fixes (2026-12-11). Safe landing: B's arrival cube has a floor of bottom slabs; whatever A sends lands
        // on top of them, never inside.
        rig("safe_landing", 1, new String[] { "Safe landing:", "step in A's 3x3:", "land ON B's slabs", "not in them" }, c -> {
            var level = c.level();
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_4K).toggleShowArea();
            c.pad(c.padB(), null);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlock(c.padB().offset(dx, 1, dz), Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 3);
                }
            }
        });
        // Spatial edges: the torch in A's cube hangs on a stone just outside it, so on the swap it drops as an item;
        // the item frame hangs on a stone inside the cube, so it goes with it, diamond and all.
        rig("spatial_edges", 1, new String[] { "Spatial edges:", "button: torch", "drops, the frame", "goes with wall" }, c -> {
            var level = c.level();
            var a = c.pad(c.padA(), AEItems.SPATIAL_16_CELL_COMPONENT);
            var b = c.pad(c.padB(), AEItems.SPATIAL_16_CELL_COMPONENT);
            for (var pad : new TeleporterPadPart[] { a, b }) {
                pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
                pad.toggleShowArea();
            }
            redstone(a, SendMode.PULSE, ReceiveMode.IGNORE);
            redstone(b, SendMode.NEVER, ReceiveMode.IGNORE);
            c.button(c.padA());
            var torch = c.padA().above(2).north();
            level.setBlock(torch.north(), Blocks.STONE.defaultBlockState(), 3); // outside the cube
            level.setBlock(torch, Blocks.WALL_TORCH.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, Direction.SOUTH), 3);
            var wall = c.padA().above().east();
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 3); // inside the cube
            var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, wall.west(), Direction.WEST);
            frame.setItem(new ItemStack(Items.DIAMOND), false);
            level.addFreshEntity(frame);
        });
        // Item frames stay: an entity pad leaves the frame on the wall in its area; whoever steps on goes.
        rig("frames_stay", 1, new String[] { "Item frames stay:", "step on A: you", "go, the frame", "on the wall stays" }, c -> {
            var level = c.level();
            c.pad(c.padA(), ModRegistries.ENTITY_COMPONENT_1K);
            c.pad(c.padB(), null);
            var wall = c.padA().above().south();
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
            var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, c.padA().above(), Direction.NORTH);
            frame.setItem(new ItemStack(Items.DIAMOND), false);
            level.addFreshEntity(frame);
        });
    }

    private Testbed() {
    }

    /** A crane: a swivel bearing facing up, its boom row above it, driven by a Sequenced Gearshift with a button. */
    private record Crane(BlockPos bearing, BlockPos sequencer, BlockPos button, BlockPos boom, BlockPos tip) {
        /** A tall crane's bridge link chamber, on top of its boom. */
        BlockPos link() {
            return boom.east(3).above(3);
        }
    }

    /** Where a crane built at {@code ground} with its bearing {@code height} up has its parts (boom length 6). */
    private static Crane craneAt(BlockPos ground, int height) {
        var bearing = ground.above(height);
        var sequencer = ground.west().above();
        var boom = bearing.above();
        return new Crane(bearing, sequencer, sequencer.north(), boom, boom.east(6));
    }

    /**
     * A tall crane (bearing 6 up): a plank boom with cable, an energy cell and a bridge ring on top, and a 3x3x3
     * spatial pad under its tip facing down (never starts a swap).
     */
    private static Crane tallCrane(Ctx c, BlockPos ground, int[] program, long freq) {
        var level = c.level();
        var crane = crane(level, ground, 6, 6, program);
        var boom = crane.boom();
        for (int k = 0; k < 6; k++) {
            level.setBlock(boom.east(k), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        }
        for (int k = 1; k <= 6; k++) {
            cable(level, boom.east(k).above());
        }
        cable(level, crane.tip());
        level.setBlock(boom.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
        bridgeRing(level, crane.link());
        var pad = c.pad(crane.tip(), Direction.DOWN, AEItems.SPATIAL_16_CELL_COMPONENT, freq);
        pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
        redstone(pad, SendMode.NEVER, ReceiveMode.IGNORE);
        pad.toggleShowArea();
        glue(level, boom.north(), crane.tip().above(4).south());
        return crane;
    }

    /** A low crane (bearing 2 up): a plank boom with a gold block on its tip; the glue reaches 2 above the tip. */
    private static Crane lowCrane(Ctx c, BlockPos ground, int[] program) {
        var level = c.level();
        var crane = crane(level, ground, 2, 6, program);
        for (int k = 0; k <= 6; k++) {
            level.setBlock(crane.boom().east(k), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        }
        level.setBlock(crane.tip().above(), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
        glue(level, crane.boom(), crane.tip().above(2));
        return crane;
    }

    /** A stand 3 up at {@code base} (on a stone-brick pillar) with a pile: stone bricks, a chest of 12 diamonds, 5 emeralds. */
    private static void pileStand(ServerLevel level, BlockPos base) {
        var pile = base.above(4);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(pile.below().offset(dx, 0, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            }
        }
        for (int dy = 0; dy < 3; dy++) {
            level.setBlock(base.above(dy), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        level.setBlock(pile.west(), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(pile, Blocks.CHEST.defaultBlockState(), 3);
        if (level.getBlockEntity(pile) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(Items.DIAMOND, 12));
        }
        var emerald = new ItemEntity(level, pile.getX() + 1.5, pile.getY() + 0.1, pile.getZ() + 0.5,
                new ItemStack(Items.EMERALD, 5));
        emerald.setDeltaMovement(0, 0, 0);
        emerald.setUnlimitedLifetime();
        level.addFreshEntity(emerald);
    }

    /** A lane spatial pad with a creative cell, the given send mode (a floor button if it is a pulse), area shown. */
    private static TeleporterPadPart laneSpatial(Ctx c, BlockPos pos, ItemLike component, long freq, SendMode send) {
        var pad = c.pad(pos, Direction.UP, component, freq);
        pad.getEnergyInventory().insertItem(0, AEBlocks.CREATIVE_ENERGY_CELL.stack(), false);
        redstone(pad, send, ReceiveMode.IGNORE);
        if (send == SendMode.PULSE) {
            c.button(pos);
        }
        pad.toggleShowArea();
        return pad;
    }

    /** Hay, stone and a lantern in the 3x3x3 cube whose bottom centre is {@code centre}. */
    private static void laneCube(ServerLevel level, BlockPos centre) {
        level.setBlock(centre.west(), Blocks.HAY_BLOCK.defaultBlockState(), 3);
        level.setBlock(centre.east(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(centre.east().above(), Blocks.LANTERN.defaultBlockState(), 3);
    }

    /** A bridge ring south of the lane at x+5, cabled to it; returns its link chamber. */
    private static BlockPos laneRing(Ctx c) {
        cable(c.level(), c.at(5).south(1));
        cable(c.level(), c.at(5).south(2));
        var link = c.at(5).above(2).south(2);
        bridgeRing(c.level(), link);
        return link;
    }

    /** Puts one new entangled pair into two bridge link chambers (once their block entities are ready). */
    private static void linkBridges(ServerLevel level, BlockPos a, BlockPos b) {
        var server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + 10, () -> {
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            QuantumBridgeBlockEntity.assignFrequency(singularity);
            for (var link : new BlockPos[] { a, b }) {
                if (level.getBlockEntity(link) instanceof QuantumBridgeBlockEntity core) {
                    core.getExposedInventoryForSide(Direction.SOUTH).addItems(singularity.copy());
                }
            }
        }));
    }

    private static void cable(ServerLevel level, BlockPos pos) {
        PartHelper.setPart(level, pos, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
    }

    /** The corners of the 3x3x3 cube whose bottom centre is {@code centre}. */
    private static BlockPos[] cube(BlockPos centre, int size) {
        int h = size / 2;
        return new BlockPos[] { centre.offset(-h, 0, -h), centre.offset(h, size - 1, h) };
    }

    /** Chests holding exactly {@code diamonds} diamonds in their first slot, in {@code box}. */
    private static int chests(ServerLevel level, BlockPos[] box, int diamonds) {
        int n = 0;
        for (var pos : BlockPos.betweenClosed(box[0], box[1])) {
            if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getItem(0).is(Items.DIAMOND)
                    && chest.getItem(0).getCount() == diamonds) {
                n++;
            }
        }
        return n;
    }

    /** The live pad holding one end of pair {@code freq} on the given side (a ship's pad is in its plot). */
    private static TeleporterPadPart livePad(ServerLevel level, long freq, Direction side) {
        for (var end : SingularityRegistry.all(level.getServer())) {
            if (end.freq() != freq) {
                continue;
            }
            var pad = SingularityRegistry.livePad(end.id());
            if (pad != null && pad.getSide() == side) {
                return pad;
            }
        }
        return null;
    }

    /**
     * Empties a moving rig's space (air above a smooth-stone floor at {@code from}'s height), with the ships, glue,
     * contraptions, carts, armor stands and items left in it.
     */
    private static void clearRegion(ServerLevel level, BlockPos from, BlockPos to) {
        clearRegion(level, from, to, 8);
    }

    /** Clears blocks and rig entities in a region, and ships within {@code shipMargin} blocks of it. */
    private static void clearRegion(ServerLevel level, BlockPos from, BlockPos to, int shipMargin) {
        var region = AABB.encapsulatingFullBlocks(from.below(), to);
        removeShips(level, region.inflate(shipMargin));
        for (var e : level.getEntities((Entity) null, region, e -> e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                || e instanceof AbstractMinecart || e instanceof ArmorStand || e instanceof ItemEntity
                || e.getType().toString().contains("super_glue"))) {
            e.discard();
        }
        for (var pos : BlockPos.betweenClosed(from.below(), to)) {
            replace(level, pos, pos.getY() < from.getY() ? Blocks.SMOOTH_STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState());
        }
    }

    /**
     * Builds a crane at {@code ground} (first air): a stone-brick tower with the bearing {@code height} up, and west
     * of it a creative motor (8 RPM) under a Sequenced Gearshift and shafts up to a cogwheel beside the bearing. The
     * program is degrees per step (+ forward, - back, 0 a stop that waits for the next pulse); it ends with a stop.
     * The caller fills the boom row (from {@code boom}, {@code length} east to {@code tip}) and glues it: it becomes
     * a ship on its first turn.
     */
    private static Crane crane(ServerLevel level, BlockPos ground, int height, int length, int[] program) {
        var bearing = ground.above(height);
        for (int dy = 0; dy < height; dy++) {
            level.setBlock(ground.above(dy), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        level.setBlock(bearing, modBlock("simulated", "swivel_bearing", "facing", "up"), 3);
        var column = ground.west();
        level.setBlock(column, create("creative_motor", "facing", "up"), 3);
        scrollValue(level, column, 8);
        var sequencer = column.above();
        level.setBlock(sequencer, create("sequenced_gearshift", "vertical", "true", "axis", "x"), 3);
        var be = level.getBlockEntity(sequencer);
        if (be != null) {
            var list = new ListTag();
            for (int degrees : program) {
                var step = new CompoundTag();
                step.putString("Type", degrees == 0 ? "AWAIT" : "TURN_ANGLE");
                step.putString("Modifier", degrees < 0 ? "BACK" : "FORWARD");
                step.putInt("Value", Math.abs(degrees));
                list.add(step);
            }
            var end = new CompoundTag();
            end.putString("Type", "END");
            end.putString("Modifier", "FORWARD");
            end.putInt("Value", 0);
            list.add(end);
            var tag = be.saveWithoutMetadata(level.registryAccess());
            tag.put("Instructions", list);
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
        }
        var button = sequencer.north();
        level.setBlock(button, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL)
                .setValue(ButtonBlock.FACING, Direction.NORTH), 3);
        for (int y = sequencer.getY() + 1; y < bearing.getY(); y++) {
            level.setBlock(column.atY(y), create("shaft", "axis", "y"), 3);
        }
        level.setBlock(column.atY(bearing.getY()), create("cogwheel", "axis", "y"), 3);
        var boom = bearing.above();
        return new Crane(bearing, sequencer, button, boom, boom.east(length));
    }

    /**
     * A mechanical bearing facing up at {@code pos} on a creative motor (2 RPM), turning a glued 3-long plank arm that
     * starts out towards {@code arm}. It assembles on its own once it turns.
     */
    private static void bearing(ServerLevel level, BlockPos pos, Direction arm) {
        level.setBlock(pos.below(), create("creative_motor", "facing", "up"), 3);
        scrollValue(level, pos.below(), 2);
        level.setBlock(pos, create("mechanical_bearing", "facing", "up"), 3);
        var front = pos.above();
        for (int k = 0; k < 3; k++) {
            level.setBlock(front.relative(arm, k), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        }
        glue(level, front, front.relative(arm, 2));
    }

    /** Force-loads the chunks from {@code from} to {@code to}; returns them, to release later. */
    private static List<ChunkPos> forceLoad(ServerLevel level, BlockPos from, BlockPos to) {
        var chunks = new ArrayList<ChunkPos>();
        for (int cx = Math.min(from.getX(), to.getX()) >> 4; cx <= Math.max(from.getX(), to.getX()) >> 4; cx++) {
            for (int cz = Math.min(from.getZ(), to.getZ()) >> 4; cz <= Math.max(from.getZ(), to.getZ()) >> 4; cz++) {
                chunks.add(new ChunkPos(cx, cz));
                level.setChunkForced(cx, cz, true);
            }
        }
        return chunks;
    }

    /**
     * Create contraptions (entities that cannot teleport, as Create tags them) whose position is in {@code box}: their
     * bounding boxes cover their whole sweep, so they would be counted in neighbouring boxes too.
     */
    private static int contraptions(ServerLevel level, AABB box) {
        return level.getEntities((Entity) null, box.inflate(8), e -> e.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                && box.contains(e.position())).size();
    }

    /** A minecart on the cart assembler 2 above {@code pad} carrying a contraption, or null. */
    /** What a minecart pad holds: its area's blocks and the carts near it, with their riders. */
    private static String cartSide(ServerLevel level, BlockPos pad) {
        var out = new StringBuilder("[" + describe(level, new BlockPos[] { pad.offset(-1, 1, -1), pad.offset(1, 3, 1) }));
        for (var cart : level.getEntitiesOfClass(AbstractMinecart.class, new AABB(pad).inflate(3))) {
            out.append(String.format(" cart@%.1f,%.1f,%.1f v%.2f", cart.getX() - pad.getX(), cart.getY() - pad.getY(),
                    cart.getZ() - pad.getZ(), cart.getDeltaMovement().length()));
            cart.getPassengers().forEach(r -> out.append(" +").append(r.getType().toShortString()));
        }
        return out.append(']').toString();
    }

    private static AbstractMinecart cartWithContraption(ServerLevel level, BlockPos pad) {
        for (var cart : level.getEntitiesOfClass(AbstractMinecart.class, new AABB(pad.above(2)).inflate(0.5))) {
            for (var rider : cart.getPassengers()) {
                if (rider.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)) {
                    return cart;
                }
            }
        }
        return null;
    }

    /** Presses a button (as a player would), or gives a pad's bus a one-tick pulse through the block at {@code pos}. */
    private static void press(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ButtonBlock button) {
            button.press(state, level, pos, null);
        }
    }

    /** A Sequenced Gearshift's current step (-1: idle). */
    private static int step(ServerLevel level, BlockPos sequencer) {
        var be = level.getBlockEntity(sequencer);
        return be == null ? -2 : be.saveWithoutMetadata(level.registryAccess()).getInt("InstructionIndex");
    }

    /** Whether the pad at {@code pos} is linked and off cooldown, so a press sends. */
    private static boolean ready(ServerLevel level, BlockPos pos) {
        return PartHelper.getPart(level, pos, Direction.UP) instanceof TeleporterPadPart pad
                && pad.getStatus() == PadStatus.LINKED && pad.getCooldown() == 0;
    }

    private static PadStatus status(ServerLevel level, BlockPos pos) {
        var part = PartHelper.getPart(level, pos, Direction.UP);
        return part instanceof TeleporterPadPart pad ? pad.getStatus() : null;
    }

    /** Lane cargo and low-boom cargo blocks in the world east of ship_to_ship's lane (where the cranes swing). */
    private static int floating(ServerLevel level, Ctx c) {
        var box = new BlockPos[] { c.at(12).offset(0, 1, -8), c.at(42).offset(0, 12, 8) };
        int n = 0;
        for (var block : new Block[] { Blocks.GOLD_BLOCK, Blocks.LAPIS_BLOCK, Blocks.HAY_BLOCK, Blocks.LANTERN }) {
            n += count(level, box, block);
        }
        return n;
    }

    private static String floatingWhere(ServerLevel level, Ctx c) {
        var out = new StringBuilder();
        for (var pos : BlockPos.betweenClosed(c.at(12).offset(0, 1, -8), c.at(42).offset(0, 12, 8))) {
            var state = level.getBlockState(pos);
            if (state.is(Blocks.GOLD_BLOCK) || state.is(Blocks.LAPIS_BLOCK) || state.is(Blocks.HAY_BLOCK)
                    || state.is(Blocks.LANTERN)) {
                out.append(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append('@')
                        .append(pos.subtract(c.start()).toShortString()).append(' ');
            }
        }
        return out.toString().trim();
    }

    private static int count(ServerLevel level, BlockPos[] box, Block block) {
        int n = 0;
        for (var pos : BlockPos.betweenClosed(box[0], box[1])) {
            n += level.getBlockState(pos).is(block) ? 1 : 0;
        }
        return n;
    }

    private static String describe(ServerLevel level, BlockPos[] box) {
        var out = new StringBuilder();
        for (var pos : BlockPos.betweenClosed(box[0], box[1])) {
            var state = level.getBlockState(pos);
            if (!state.isAir()) {
                out.append(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append(' ');
            }
        }
        return out.toString().trim();
    }

    /** A Create block with the given properties (name, value, ...); air if Create is missing. */
    private static BlockState create(String name, String... properties) {
        return modBlock("create", name, properties);
    }

    /** A block from another mod with the given properties (name, value, ...); air if the mod is missing. */
    private static BlockState modBlock(String mod, String name, String... properties) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(mod, name));
        if (block.isEmpty()) {
            return Blocks.AIR.defaultBlockState();
        }
        var state = block.get().defaultBlockState();
        for (int i = 0; i + 1 < properties.length; i += 2) {
            state = with(state, properties[i], properties[i + 1]);
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, String name, String value) {
        @SuppressWarnings("unchecked")
        var property = (Property<T>) state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }

    /**
     * Create Super Glue over the blocks from {@code from} to {@code to}, replacing any glue already there (a
     * rebuild). Create is only on the runtime classpath, so the entity is made by reflection.
     */
    private static void glue(ServerLevel level, BlockPos from, BlockPos to) {
        try {
            var type = Class.forName("com.simibubi.create.content.contraptions.glue.SuperGlueEntity");
            var box = AABB.encapsulatingFullBlocks(from, to);
            // Only glue over this same box: a wider sweep would remove a neighbouring rig part's glue.
            for (var old : level.getEntitiesOfClass(Entity.class, box.deflate(0.25), type::isInstance)) {
                old.discard();
            }
            level.addFreshEntity((Entity) type.getConstructor(Level.class, AABB.class).newInstance(level, box));
        } catch (ReflectiveOperationException e) {
            AESingularity.LOGGER.warn("Testbed: could not glue {} to {}", from, to, e);
        }
    }

    /**
     * Removes every Sable ship (sub-level) whose bounds meet {@code area}, as {@code /sable sub_level remove} does, so a
     * rebuilt rig does not overlap the ship assembled from its last build. Sable is only on the runtime classpath, so
     * this goes through reflection; without it there is nothing to remove. Only loaded ships are found: when the
     * server starts, the rig's chunks (and the ships in them) are not loaded yet, so rebuild it from nearby.
     */
    private static void removeShips(ServerLevel level, AABB area) {
        try {
            var containerType = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
            var container = containerType.getMethod("getContainer", ServerLevel.class).invoke(null, level);
            if (container == null) {
                return;
            }
            var subLevelType = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            var reasonType = Class.forName("dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason");
            var removed = reasonType.getField("REMOVED").get(null);
            var bounds = subLevelType.getMethod("boundingBox");
            var remove = containerType.getMethod("removeSubLevel", subLevelType, reasonType);
            var box = new BoundingBox3d(area);
            var ships = List.copyOf((List<?>) containerType.getMethod("getAllSubLevels").invoke(container));
            int count = 0;
            for (var ship : ships) {
                if (((BoundingBox3dc) bounds.invoke(ship)).intersects(box)) {
                    remove.invoke(container, ship, removed);
                    count++;
                }
            }
            AESingularity.LOGGER.info("Testbed: removed {} of {} loaded ship(s) in {}", count, ships.size(), area);
            for (var player : level.players()) {
                if (count > 0 && area.inflate(64).contains(player.position())) {
                    player.sendSystemMessage(Component.literal("Testbed: removed " + count + " old ship(s)"));
                }
            }
        } catch (ClassNotFoundException e) {
            // No Sable: no ships.
        } catch (ReflectiveOperationException | RuntimeException e) {
            AESingularity.LOGGER.warn("Testbed: could not remove ships in {}", area, e);
        }
    }

    /** Sets a Create kinetic block's scroll value (a creative motor's RPM) before its network first ticks. */
    private static void scrollValue(ServerLevel level, BlockPos pos, int value) {
        var be = level.getBlockEntity(pos);
        if (be != null) {
            var tag = be.saveWithoutMetadata(level.registryAccess());
            tag.putInt("ScrollValue", value);
            be.loadWithComponents(tag, level.registryAccess());
        }
    }

    /** A Quantum Network Bridge: a link chamber with 8 rings around it in the x-y plane. */
    private static void bridgeRing(ServerLevel level, BlockPos link) {
        level.setBlock(link, AEBlocks.QUANTUM_LINK.block().defaultBlockState(), 3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    level.setBlock(link.offset(dx, dy, 0), AEBlocks.QUANTUM_RING.block().defaultBlockState(), 3);
                }
            }
        }
    }

    private static void rig(String name, int version, String[] sign, Consumer<Ctx> build) {
        RIGS.add(new Rig(name, version, sign, build, null, null, null));
    }

    /** A rig built only while {@code modId} is loaded (it is built later, once it is). */
    private static void rig(String name, int version, String[] sign, String modId, Consumer<Ctx> build) {
        RIGS.add(new Rig(name, version, sign, build, modId, null, null));
    }

    /**
     * A moving rig: {@code cycle} adds one loop of its script to a run (it must leave the rig ready for the next loop).
     * The Loop lever by its signs plays the cycle over and over; the Reset button rebuilds it.
     */
    private static void motionRig(String name, int version, String modId, String[] sign, String[] expect,
            Consumer<Ctx> build, BiConsumer<Ctx, RigRun> cycle) {
        RIGS.add(new Rig(name, version, sign, build, modId, cycle, expect));
    }

    /** Adds a Redstone Card and cycles to the given modes. */
    private static void redstone(TeleporterPadPart pad, SendMode send, ReceiveMode receive) {
        pad.getUpgrades().addItems(AEItems.REDSTONE_CARD.stack());
        for (int i = 0; i < SendMode.values().length && pad.getSendMode() != send; i++) {
            pad.cycleSendMode();
        }
        for (int i = 0; i < ReceiveMode.values().length && pad.getReceiveMode() != receive; i++) {
            pad.cycleReceiveMode();
        }
    }

    public static void register() {
        if (FMLEnvironment.production) {
            return;
        }
        NeoForge.EVENT_BUS.addListener(Testbed::onServerStarted);
        NeoForge.EVENT_BUS.addListener(Testbed::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(Testbed::onServerTick);
        NeoForge.EVENT_BUS.addListener(Testbed::onServerStopping);
    }

    /** Leaving the world ends its runs and loops, so none of them acts on the next world. Public for the GameTests. */
    public static void onServerStopping(ServerStoppingEvent event) {
        RigRun.cancelAll();
        LOOPS.clear();
        PRESSED.clear();
    }

    private static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server instanceof GameTestServer) {
            return;
        }
        int built = build(server.overworld(), null, false);
        if (built > 0) {
            AESingularity.LOGGER.info("Testbed: built {} rig(s) at {} {}", built, ORIGIN_X, ORIGIN_Z);
        }
        clearOldMovingRigs(server.overworld());
        var auto = System.getProperty("ae_singularity.testbedRun", "");
        if (!auto.isBlank()) {
            // Once the world has settled and the player is in.
            new RigRun("auto").waitTicks(100).act(auto, () -> {
                for (var name : auto.split(",")) {
                    var parts = name.trim().split("\\*");
                    run(server, parts[0], parts.length > 1 ? Integer.parseInt(parts[1]) : 1);
                }
            }).start(server);
        }
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("aesdev").then(Commands.literal("testbed")
                .then(Commands.literal("tp").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var level = ctx.getSource().getServer().overworld();
                    int y = groundY(level);

                    player.teleportTo(level, ORIGIN_X - 3 + 0.5, y, ORIGIN_Z - 2 + 0.5, -90, 0);
                    return 1;
                }))
                .then(Commands.literal("run")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    RIGS.forEach(r -> b.suggest(r.name()));
                                    return b.buildFuture();
                                })
                                .executes(ctx -> run(ctx.getSource().getServer(),
                                        StringArgumentType.getString(ctx, "name"), 1))))
                .then(Commands.literal("rebuild")
                        .executes(ctx -> rebuild(ctx.getSource(), null))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    RIGS.forEach(r -> b.suggest(r.name()));
                                    return b.buildFuture();
                                })
                                .executes(ctx -> rebuild(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))));
    }

    /**
     * Rebuilds a moving rig and plays one loop of it, reporting every check (see {@link RigRun}); any other rig is only
     * rebuilt. The dev client does this on its own with {@code -PtestbedRun=name[*cycles][,name...]}.
     */
    private static int run(MinecraftServer server, String name, int cycles) {
        int index = -1;
        for (int i = 0; i < RIGS.size(); i++) {
            if (RIGS.get(i).name().equals(name)) {
                index = i;
            }
        }
        var level = server.overworld();
        if (index < 0 || build(level, name, true) == 0) {
            server.getPlayerList().broadcastSystemMessage(Component.literal("No rig " + name + " here (moving rigs live in the \"" + MOVING_WORLD
                    + "\" world, the rest elsewhere; or its mod is missing)"),
                    false);
            return 0;
        }
        var rig = RIGS.get(index);
        if (rig.cycle() == null) {
            return 1;
        }
        // Once the rebuilt rig has settled: one loop, every check reported.
        var run = new RigRun(name).loud().waitTicks(60);
        for (int k = 0; k < cycles; k++) {
            rig.cycle().accept(new Ctx(level, start(level, index), FREQ_BASE + index, null), run);
        }
        LOOPS.put(name, run.start(server));
        return 1;
    }

    private static int rebuild(CommandSourceStack source, String name) {
        int built = build(source.getServer().overworld(), name, true);
        source.sendSuccess(() -> Component.literal("Rebuilt " + built + " rig(s)"), false);
        return built;
    }

    /** Builds rigs that are new or out of date ({@code force}: all, or just {@code only}). */
    /**
     * Once per world: moving rigs used to be built past the stationary ones in every world; outside the
     * {@link #MOVING_WORLD} world, clears what they left (blocks, ships, contraptions, carts, stands) once its chunks
     * have loaded.
     */
    private static void clearOldMovingRigs(ServerLevel level) {
        var data = data(level);
        if (movingWorld(level) || data.tag.getBoolean("@movingCleared")) {
            return;
        }
        int stationary = (int) RIGS.stream().filter(r -> !r.moving()).count();
        int y = groundY(level);
        int z = ORIGIN_Z + stationary * LANE; // where the first moving rig started
        // Up to 16 lane slots of moving rigs; cranes reached 6 blocks north of their lane, east of the last rig's.
        var from = new BlockPos(ORIGIN_X - 4, y, z - 2);
        var to = new BlockPos(ORIGIN_X + 44, y + 14, z + 16 * LANE + 8);
        var northFrom = new BlockPos(ORIGIN_X + 12, y, z - 6);
        var northTo = new BlockPos(ORIGIN_X + 44, y + 14, z - 3);
        var chunks = forceLoad(level, northFrom.offset(-16, 0, -8), to.offset(8, 0, 8));
        new RigRun("cleanup").waitTicks(60).act("clear the old moving rigs", () -> {
            // No ship margin: swivel_ship's platform turns just north of here.
            clearRegion(level, from, to, 0);
            clearRegion(level, northFrom, northTo, 0);
            chunks.forEach(c -> level.setChunkForced(c.x, c.z, false));
            data.tag.putBoolean("@movingCleared", true);
            data.setDirty();
            AESingularity.LOGGER.info("Testbed: cleared the old moving rigs from {} to {}", from, to);
        }).start(level.getServer());
    }

    private static int build(ServerLevel level, String only, boolean force) {
        return build(level, only, force, null);
    }

    private static int build(ServerLevel level, String only, boolean force, RigRun run) {
        var data = data(level);
        int y = groundY(level);
        int built = 0;
        for (int i = 0; i < RIGS.size(); i++) {
            var rig = RIGS.get(i);
            if (only != null && !only.equals(rig.name())) {
                continue;
            }
            var loop = LOOPS.remove(rig.name());
            if (loop != null) {
                loop.cancel();
            }
            if (rig.needsMod() != null && !ModList.get().isLoaded(rig.needsMod())) {
                continue;
            }
            if (!force && data.tag.getInt(rig.name()) >= rig.version()) {
                continue;
            }
            if (rig.moving() != movingWorld(level)) {
                continue;
            }
            var start = start(level, i);
            clear(level, start);
            level.setBlock(start, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int dx = 1; dx < LENGTH; dx++) {
                PartHelper.setPart(level, start.east(dx), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            }
            sign(level, start.west(1).north(1), rig.sign());
            if (rig.cycle() != null) {
                level.setBlock(start.west(1), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR), 3);
                level.setBlock(start.west(1).south(1), Blocks.STONE_BUTTON.defaultBlockState()
                        .setValue(ButtonBlock.FACE, AttachFace.FLOOR), 3);
                sign(level, start.west(1).south(2), rig.expect());
            }
            rig.build().accept(new Ctx(level, start, FREQ_BASE + i, run));
            data.tag.putInt(rig.name(), rig.version());
            data.setDirty();
            built++;
        }
        return built;
    }

    /**
     * Where rig {@code index}'s lane starts: a lane every {@link #LANE} blocks for the stationary rigs, every
     * {@link #SPACING} blocks for the moving ones (in their own world).
     */
    private static BlockPos start(ServerLevel level, int index) {
        var rig = RIGS.get(index);
        int slot = 0;
        for (int i = 0; i < index; i++) {
            slot += RIGS.get(i).moving() == rig.moving() ? 1 : 0;
        }
        return new BlockPos(ORIGIN_X, groundY(level), ORIGIN_Z + slot * (rig.moving() ? SPACING : LANE));
    }

    /** Whether this is the moving rigs' world (by its save folder's name). */
    private static boolean movingWorld(ServerLevel level) {
        var folder = level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        return folder != null && MOVING_WORLD.equals(folder.toString());
    }

    /** Running loops of moving rigs, and whether each rig's Reset button was down last tick. */
    private static final java.util.Map<String, RigRun> LOOPS = new java.util.HashMap<>();
    private static final java.util.Set<String> PRESSED = new java.util.HashSet<>();

    /** Plays a moving rig's cycle again while its Loop lever is on; rebuilds it when its Reset button is pressed. */
    private static void onServerTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server instanceof GameTestServer) {
            return;
        }
        var level = server.overworld();
        if (!movingWorld(level)) {
            return;
        }
        var data = data(level);
        for (int i = 0; i < RIGS.size(); i++) {
            var rig = RIGS.get(i);
            if (rig.cycle() == null || data.tag.getInt(rig.name()) < 1
                    || rig.needsMod() != null && !ModList.get().isLoaded(rig.needsMod())) {
                continue;
            }
            var start = start(level, i);
            var lever = start.west(1);
            var reset = start.west(1).south(1);
            if (!level.isLoaded(lever)) {
                continue;
            }
            var buttonState = level.getBlockState(reset);
            boolean pressed = buttonState.hasProperty(BlockStateProperties.POWERED)
                    && buttonState.getValue(BlockStateProperties.POWERED);
            if (pressed && PRESSED.add(rig.name())) {
                build(level, rig.name(), true);
                server.getPlayerList().broadcastSystemMessage(Component.literal("[" + rig.name() + "] reset"), false);
                continue;
            } else if (!pressed) {
                PRESSED.remove(rig.name());
            }
            var leverState = level.getBlockState(lever);
            boolean on = leverState.hasProperty(BlockStateProperties.POWERED) && leverState.getValue(BlockStateProperties.POWERED);
            var loop = LOOPS.get(rig.name());
            var centre = Vec3.atCenterOf(start.east(16));
            boolean near = level.players().stream().anyMatch(p -> p.position().closerThan(centre, NEAR));
            // A cycle that has started finishes; a new one only starts with someone near (so its chunks are loaded).
            if (on && near && (loop == null || loop.isDone())) {
                var run = new RigRun(rig.name());
                rig.cycle().accept(new Ctx(level, start, FREQ_BASE + i, null), run);
                LOOPS.put(rig.name(), run.start(server));
            }
        }
    }

    private static Built data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Built.FACTORY, "ae_singularity_testbed");
    }

    /** Ground height at the origin, measured once before anything is built there and kept. */
    private static int groundY(ServerLevel level) {
        var data = data(level);
        if (!data.tag.contains("@y")) {
            data.tag.putInt("@y", level.getHeight(Heightmap.Types.WORLD_SURFACE, ORIGIN_X, ORIGIN_Z));
            data.setDirty();
        }
        return data.tag.getInt("@y");
    }

    /** Empties a rig's lane and paves it, so a rebuild starts clean. */
    private static void clear(ServerLevel level, BlockPos start) {
        for (int dx = -2; dx <= LENGTH + 1; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                replace(level, start.offset(dx, -1, dz), (dz == -2 ? Blocks.POLISHED_ANDESITE
                        : Blocks.SMOOTH_STONE).defaultBlockState());
                for (int dy = 0; dy < 5; dy++) {
                    replace(level, start.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        clearItems(level, AABB.encapsulatingFullBlocks(start.offset(-2, -1, -2), start.offset(LENGTH + 1, 4, 2)));
    }

    /**
     * Replaces a block without drops or neighbour updates, as a rebuild clears whole volumes. The block entity goes
     * first: AE2 drops a block entity's contents whenever its block is replaced (Create moves blocks the same way).
     */
    private static void replace(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos) != null) {
            level.removeBlockEntity(pos);
        }
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** Removes dropped items in a cleared volume (left by an older build, or by blocks around it). */
    private static void clearItems(ServerLevel level, AABB area) {
        for (var item : level.getEntitiesOfClass(ItemEntity.class, area.inflate(2))) {
            item.discard();
        }
    }

    private static void sign(ServerLevel level, BlockPos pos, String[] lines) {
        level.setBlock(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8), 3);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            var text = sign.getFrontText();
            for (int i = 0; i < 4 && i < lines.length; i++) {
                text = text.setMessage(i, Component.literal(lines[i]));
            }
            sign.setText(text, true);
            sign.setWaxed(true);
        }
    }

    /** Which rig versions this world has built. */
    private static final class Built extends SavedData {
        static final SavedData.Factory<Built> FACTORY = new SavedData.Factory<>(Built::new, Built::load, null);

        final CompoundTag tag;

        Built() {
            this(new CompoundTag());
        }

        private Built(CompoundTag tag) {
            this.tag = tag;
        }

        static Built load(CompoundTag tag, HolderLookup.Provider registries) {
            return new Built(tag.getCompound("rigs").copy());
        }

        @Override
        public CompoundTag save(CompoundTag out, HolderLookup.Provider registries) {
            out.put("rigs", tag.copy());
            return out;
        }
    }
}
