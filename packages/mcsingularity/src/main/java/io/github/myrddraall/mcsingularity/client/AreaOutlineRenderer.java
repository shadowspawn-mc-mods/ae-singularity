package io.github.myrddraall.mcsingularity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.companion.SableCompanion;
import io.github.myrddraall.mcsingularity.ae.AreaOutlines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Draws the outline of each pad area that is switched on; on a ship it moves and turns with the ship. */
public final class AreaOutlineRenderer {
    private static final float R = 0.45f, G = 0.85f, B = 1f, A = 1f;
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
            var corners = new Vec3[8];
            for (int i = 0; i < 8; i++) {
                var c = new Vec3((i & 1) == 0 ? box.minX() : box.maxX(), (i & 2) == 0 ? box.minY() : box.maxY(),
                        (i & 4) == 0 ? box.minZ() : box.maxZ());
                corners[i] = (shipPose == null ? c : shipPose.transformPosition(c)).subtract(cam);
            }
            for (var e : EDGES) {
                line(lines, pose, corners[e[0]], corners[e[1]]);
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void line(VertexConsumer lines, PoseStack.Pose pose, Vec3 a, Vec3 b) {
        var n = b.subtract(a).normalize();
        lines.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(R, G, B, A)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
        lines.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(R, G, B, A)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }
}
