package io.github.myrddraall.mcsingularity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import io.github.myrddraall.mcsingularity.ae.AreaOutlines;
import io.github.myrddraall.mcsingularity.core.Box;
import org.jetbrains.annotations.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws the outline of each pad area that is switched on; on a ship it moves and turns with the ship. Blue: the cube
 * that moves. When only part of the area swaps (a spatial pad paired with a smaller one), the whole area is drawn
 * dashed in orange around the blue cube.
 */
public final class AreaOutlineRenderer {
    private static final int BLUE = 0xFF73D9FF, ORANGE = 0xFFFF9A1F;
    /** Dash and gap length, in blocks. */
    private static final double DASH = 0.25;
    /** Corner index pairs of a box's 12 edges; bit 0 = x, bit 1 = y, bit 2 = z. */
    private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    private AreaOutlineRenderer() {
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || AreaOutlines.shown().isEmpty()) {
            return;
        }
        var mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var cam = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = event.getPoseStack().last();

        for (var part : AreaOutlines.shown()) {
            var box = part.getClientOutline();
            var host = part.getHost();
            // Not host.isInWorld(): AE2 only adds cable buses to the world on the server.
            if (box == null || host == null || host.getBlockEntity().isRemoved()
                    || host.getPart(part.getSide()) != part || part.getLevel() != mc.level) {
                continue;
            }
            var pos = host.getBlockEntity().getBlockPos();
            var ship = SableCompanion.INSTANCE.getContainingClient(pos);
            var shipPose = ship == null ? null : ship.renderPose(partialTick);
            var active = part.getClientActive();
            if (active == null) {
                box(lines, pose, box, shipPose, cam, BLUE, false);
            } else {
                box(lines, pose, active, shipPose, cam, BLUE, false);
                box(lines, pose, box, shipPose, cam, ORANGE, true);
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void box(VertexConsumer lines, PoseStack.Pose pose, Box box, @Nullable Pose3dc shipPose, Vec3 cam,
            int color, boolean dashed) {
        var corners = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            var c = new Vec3((i & 1) == 0 ? box.minX() : box.maxX(), (i & 2) == 0 ? box.minY() : box.maxY(),
                    (i & 4) == 0 ? box.minZ() : box.maxZ());
            corners[i] = (shipPose == null ? c : shipPose.transformPosition(c)).subtract(cam);
        }
        for (var e : EDGES) {
            var a = corners[e[0]];
            var b = corners[e[1]];
            if (!dashed) {
                line(lines, pose, a, b, color);
                continue;
            }
            double length = a.distanceTo(b);
            int dashes = Math.max(1, (int) Math.round(length / (2 * DASH)));
            double step = 1.0 / dashes;
            for (int d = 0; d < dashes; d++) {
                line(lines, pose, a.lerp(b, d * step), a.lerp(b, (d + 0.5) * step), color);
            }
        }
    }

    private static void line(VertexConsumer lines, PoseStack.Pose pose, Vec3 a, Vec3 b, int color) {
        var n = b.subtract(a).normalize();
        lines.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(color)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
        lines.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(color)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }
}
