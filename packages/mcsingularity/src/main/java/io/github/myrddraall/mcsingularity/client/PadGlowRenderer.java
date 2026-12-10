package io.github.myrddraall.mcsingularity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import io.github.myrddraall.mcsingularity.MCSingularity;
import io.github.myrddraall.mcsingularity.ae.TeleporterPadPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Vector3f;

/** Draws a linked pad's centre glow each frame, so it can flash on a scan and fade over the cooldown. */
public final class PadGlowRenderer {
    private static final ResourceLocation GLOW = MCSingularity.id("part/teleporter_pad_glow");
    /** Just above the plate's top (model z = 1 of 16), under the ring. */
    private static final float DEPTH = 0.98f / 16;
    private static final float HALF = 4f / 16; // the glow covers 4..12 of 16

    private PadGlowRenderer() {}

    public static void render(TeleporterPadPart pad, float partialTicks, PoseStack poseStack,
            MultiBufferSource buffers) {
        float glow = pad.getClientGlow(partialTicks);
        var side = pad.getSide();
        if (glow <= 0 || side == null) {
            return;
        }
        var sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(GLOW);
        var buffer = buffers.getBuffer(RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS));
        var n = side.step();
        var center = new Vector3f(n).mul(0.5f - DEPTH).add(0.5f, 0.5f, 0.5f);
        // Two axes across the face, ordered so the quad faces out along the side.
        var u = side.getAxis() == net.minecraft.core.Direction.Axis.X ? new Vector3f(0, 0, 1) : new Vector3f(1, 0, 0);
        var v = side.getAxis() == net.minecraft.core.Direction.Axis.Y ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
        if (new Vector3f(u).cross(v).dot(n) < 0) {
            var t = u;
            u = v;
            v = t;
        }
        u.mul(HALF);
        v.mul(HALF);
        float u0 = sprite.getU(4f / 16), u1 = sprite.getU(12f / 16);
        float v0 = sprite.getV(4f / 16), v1 = sprite.getV(12f / 16);
        var pose = poseStack.last();
        vertex(buffer, pose, center, u, v, -1, -1, u0, v1, glow, n);
        vertex(buffer, pose, center, u, v, 1, -1, u1, v1, glow, n);
        vertex(buffer, pose, center, u, v, 1, 1, u1, v0, glow, n);
        vertex(buffer, pose, center, u, v, -1, 1, u0, v0, glow, n);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3f center, Vector3f u, Vector3f v,
            int su, int sv, float tu, float tv, float alpha, Vector3f n) {
        buffer.addVertex(pose, center.x + su * u.x + sv * v.x, center.y + su * u.y + sv * v.y,
                center.z + su * u.z + sv * v.z)
                .setColor(1f, 1f, 1f, alpha)
                .setUv(tu, tv)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, n.x, n.y, n.z);
    }
}
