package io.github.myrddraall.mcsingularity.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.brigadier.arguments.StringArgumentType;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.core.definitions.ItemDefinition;
import appeng.api.ids.AEComponents;
import appeng.blockentity.qnb.QuantumBridgeBlockEntity;
import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import io.github.myrddraall.mcsingularity.core.ReceiveMode;
import io.github.myrddraall.mcsingularity.core.SendMode;
import io.github.myrddraall.mcsingularity.registry.ModRegistries;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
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

/**
 * Dev-only test rigs, built into the overworld when the dev client loads a world. Each rig has a
 * version: bump it when the rig changes and it is rebuilt on the next load; new rigs appear on their
 * own. Rigs sit in a row of lanes from {@link #ORIGIN_X}, {@link #ORIGIN_Z} towards +Z, each with a
 * sign at its west end. {@code /mcsdev testbed rebuild [name]} rebuilds, {@code /mcsdev testbed tp}
 * goes there. Never runs outside the dev environment or in the GameTest server.
 */
public final class Testbed {
    private static final int ORIGIN_X = 16;
    private static final int ORIGIN_Z = 16;
    private static final int LANE = 5; // blocks between rigs
    private static final int LENGTH = 10; // cable length; pads at +2 and +7
    private static final long FREQ_BASE = 7_000_000L;

    private record Rig(String name, int version, String[] sign, Consumer<Ctx> build, String needsMod) {
    }

    /** Where a rig is being built: its lane's west end at ground level. */
    private record Ctx(ServerLevel level, BlockPos start, long freq) {
        BlockPos at(int dx) {
            return start.east(dx);
        }

        BlockPos padA() {
            return at(2);
        }

        BlockPos padB() {
            return at(7);
        }

        TeleporterPadPart pad(BlockPos pos, ItemDefinition<?> component) {
            var pad = PartHelper.setPart(level, pos, Direction.UP, null, ModRegistries.TELEPORTER_PAD.get());
            if (pad == null) {
                throw new IllegalStateException("could not place a pad at " + pos);
            }
            var singularity = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, freq);
            pad.getSingularityInventory().insertItem(0, singularity, false);
            if (component != null) {
                pad.getModeInventory().insertItem(0, component.stack(), false);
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
        rig("always_on", 1, new String[] { "Always on", "Step on west pad", "-> east pad", "" }, c -> {
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            c.pad(c.padB(), null);
        });
        rig("two_way", 1, new String[] { "Two-way", "Both pads send", "and receive", "" }, c -> {
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            c.pad(c.padB(), AEItems.CELL_COMPONENT_1K);
        });
        rig("send_on_pulse", 1, new String[] { "Send on pulse", "Stand on west,", "press button:", "one scan" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.PULSE, ReceiveMode.NEVER);
            c.button(c.padA());
            c.pad(c.padB(), null);
        });
        rig("scan_on_pulse", 1, new String[] { "Scan on pulse", "Press button,", "then step on:", "scans till sent" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.SCAN_ON_PULSE, ReceiveMode.NEVER);
            c.button(c.padA());
            c.pad(c.padB(), null);
        });
        rig("receive_on_pulse", 1, new String[] { "Receive on pulse", "Stand on west,", "press east", "button" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.IGNORE, ReceiveMode.NEVER);
            var b = c.pad(c.padB(), AEItems.CELL_COMPONENT_1K);
            redstone(b, SendMode.NEVER, ReceiveMode.PULSE);
            c.button(c.padB());
        });
        rig("high_signal", 1, new String[] { "High signal", "Lever on:", "west pad sends", "" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.HIGH_SIGNAL, ReceiveMode.NEVER);
            c.lever(c.padA());
            c.pad(c.padB(), null);
        });
        rig("plate_pulse", 1, new String[] { "Plate pulse", "Walk onto the", "plate on west", "pad" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.PULSE, ReceiveMode.NEVER);
            c.level().setBlock(c.padA().above(), Blocks.STONE_PRESSURE_PLATE.defaultBlockState(), 3);
            c.pad(c.padB(), null);
        });
        rig("never", 1, new String[] { "Never modes", "West never sends", "east never", "receives" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            redstone(a, SendMode.NEVER, ReceiveMode.IGNORE);
            var b = c.pad(c.padB(), AEItems.CELL_COMPONENT_1K);
            redstone(b, SendMode.IGNORE, ReceiveMode.NEVER);
        });
        rig("upgrades", 1, new String[] { "Cards + cells", "Open both pads,", "compare the", "tooltips" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            var up = a.getUpgrades();
            up.insertItem(0, AEItems.SPEED_CARD.stack(4), false);
            up.insertItem(1, AEItems.ENERGY_CARD.stack(2), false);
            up.insertItem(2, AEItems.CAPACITY_CARD.stack(3), false);
            up.insertItem(3, AEItems.EQUAL_DISTRIBUTION_CARD.stack(3), false);
            a.getEnergyInventory().insertItem(0, AEBlocks.DENSE_ENERGY_CELL.stack(4), false);
            var b = c.pad(c.padB(), AEItems.CELL_COMPONENT_1K);
            b.getEnergyInventory().insertItem(0, AEBlocks.ENERGY_CELL.stack(1), false);
        });
        rig("area_3x3", 2, new String[] { "3x3 area (4k)", "Both pads send", "a 3x3x3 area", "" }, c -> {
            c.pad(c.padA(), AEItems.CELL_COMPONENT_4K);
            c.pad(c.padB(), AEItems.CELL_COMPONENT_4K);
        });
        rig("boosted", 3, new String[] { "3 Wireless", "Boosters: area", "3 blocks up.", "Climb, step on" }, c -> {
            var a = c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
            a.getUpgrades().insertItem(0, AEItems.WIRELESS_BOOSTER.stack(3), false);
            a.toggleShowArea();
            var level = c.level();
            level.setBlock(c.padA().above(3), Blocks.GLASS.defaultBlockState(), 3);
            for (int dy = 0; dy <= 3; dy++) {
                level.setBlock(c.padA().north().above(dy), Blocks.SCAFFOLDING.defaultBlockState(), 3);
            }
            c.pad(c.padB(), null);
        });
        rig("nether", 1, new String[] { "To the Nether", "via a Quantum", "Bridge. Both", "pads send" }, c -> {
            var level = c.level();
            var nether = level.getServer().getLevel(Level.NETHER);
            if (nether == null) {
                return;
            }
            // Overworld: pad A, and a bridge ring standing on the far side of the lane.
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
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
            new Ctx(nether, base, c.freq()).pad(base.east(2), AEItems.CELL_COMPONENT_1K);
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
        rig("ship", 2, new String[] { "Ship: glue the", "raft east, use", "the Physics", "Assembler" }, "sable", c -> {
            var level = c.level();
            // Ground: pad A and a bridge ring, as in the Nether rig.
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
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
            c.pad(deck.east(2), AEItems.CELL_COMPONENT_1K).toggleShowArea();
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
        rig("contraption", 1, new String[] { "Create piston:", "flip the lever", "to move pad B;", "watch status" }, "create", c -> {
            var level = c.level();
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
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
        rig("polish", 1, new String[] { "Lights: ends", "linked, middle", "on, south off.", "Chest: recipe" }, c -> {
            var level = c.level();
            c.pad(c.padA(), AEItems.CELL_COMPONENT_1K);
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
    }

    private Testbed() {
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
            for (var old : level.getEntitiesOfClass(Entity.class, box.inflate(8), type::isInstance)) {
                old.discard();
            }
            level.addFreshEntity((Entity) type.getConstructor(Level.class, AABB.class).newInstance(level, box));
        } catch (ReflectiveOperationException e) {
            MCSingularity.LOGGER.warn("Testbed: could not glue {} to {}", from, to, e);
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
            MCSingularity.LOGGER.info("Testbed: removed {} of {} loaded ship(s) in {}", count, ships.size(), area);
            for (var player : level.players()) {
                if (count > 0 && area.inflate(64).contains(player.position())) {
                    player.sendSystemMessage(Component.literal("Testbed: removed " + count + " old ship(s)"));
                }
            }
        } catch (ClassNotFoundException e) {
            // No Sable: no ships.
        } catch (ReflectiveOperationException | RuntimeException e) {
            MCSingularity.LOGGER.warn("Testbed: could not remove ships in {}", area, e);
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
        RIGS.add(new Rig(name, version, sign, build, null));
    }

    /** A rig built only while {@code modId} is loaded (it is built later, once it is). */
    private static void rig(String name, int version, String[] sign, String modId, Consumer<Ctx> build) {
        RIGS.add(new Rig(name, version, sign, build, modId));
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
    }

    private static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server instanceof GameTestServer) {
            return;
        }
        int built = build(server.overworld(), null, false);
        if (built > 0) {
            MCSingularity.LOGGER.info("Testbed: built {} rig(s) at {} {}", built, ORIGIN_X, ORIGIN_Z);
        }
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mcsdev").then(Commands.literal("testbed")
                .then(Commands.literal("tp").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var level = ctx.getSource().getServer().overworld();
                    int y = groundY(level);

                    player.teleportTo(level, ORIGIN_X - 3 + 0.5, y, ORIGIN_Z - 2 + 0.5, -90, 0);
                    return 1;
                }))
                .then(Commands.literal("rebuild")
                        .executes(ctx -> rebuild(ctx.getSource(), null))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    RIGS.forEach(r -> b.suggest(r.name()));
                                    return b.buildFuture();
                                })
                                .executes(ctx -> rebuild(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))));
    }

    private static int rebuild(CommandSourceStack source, String name) {
        int built = build(source.getServer().overworld(), name, true);
        source.sendSuccess(() -> Component.literal("Rebuilt " + built + " rig(s)"), false);
        return built;
    }

    /** Builds rigs that are new or out of date ({@code force}: all, or just {@code only}). */
    private static int build(ServerLevel level, String only, boolean force) {
        var data = data(level);
        int y = groundY(level);
        int built = 0;
        for (int i = 0; i < RIGS.size(); i++) {
            var rig = RIGS.get(i);
            if (only != null && !only.equals(rig.name())) {
                continue;
            }
            if (rig.needsMod() != null && !ModList.get().isLoaded(rig.needsMod())) {
                continue;
            }
            if (!force && data.tag.getInt(rig.name()) >= rig.version()) {
                continue;
            }
            var start = new BlockPos(ORIGIN_X, y, ORIGIN_Z + i * LANE);
            clear(level, start);
            level.setBlock(start, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState(), 3);
            for (int dx = 1; dx < LENGTH; dx++) {
                PartHelper.setPart(level, start.east(dx), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            }
            sign(level, start.west(1).north(1), rig.sign());
            rig.build().accept(new Ctx(level, start, FREQ_BASE + i));
            data.tag.putInt(rig.name(), rig.version());
            data.setDirty();
            built++;
        }
        return built;
    }

    private static Built data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Built.FACTORY, "mcsingularity_testbed");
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
