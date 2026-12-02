package com.hype.client.render;

import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.parkour.ParkourManager;
import com.hype.i18n.HypeText;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Renders a subtle translucent vertical studio beacon and distance marker over the next
 * active Spiral Parkour checkpoint or Finish crown so viewers and runners can spot the route.
 */
public final class ParkourVisualRenderer implements WorldRenderEvents.AfterTranslucent {
    private static final ParkourVisualRenderer INSTANCE = new ParkourVisualRenderer();
    private static final Identifier PURE_WHITE_TEX = Identifier.of("hype", "textures/misc/white.png");

    private ParkourVisualRenderer() {}

    public static ParkourVisualRenderer get() {
        return INSTANCE;
    }

    @Override
    public void afterTranslucent(WorldRenderContext context) {
        HypeConfig cfg = ConfigManager.get().config();
        if (cfg.system.activeGameMode != GameModeType.PARKOUR) {
            return;
        }
        ParkourManager pk = ParkourManager.get();
        boolean beaconsEnabled = pk.isSkyMode() ? cfg.parkour.skyBeaconsEnabled : cfg.parkour.worldBeaconsEnabled;
        if (!beaconsEnabled || !pk.isRunning()) {
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || context.consumers() == null || context.matrixStack() == null) {
            return;
        }

        List<HypeConfig.Pos3> rawCps = cfg.parkour.checkpoints;
        List<HypeConfig.Pos3> cps = rawCps != null ? List.copyOf(rawCps) : List.of();
        int cpIdx = pk.getCurrentCheckpoint();
        boolean isFinish = (cpIdx < 0 || cpIdx >= cps.size());
        HypeConfig.Pos3 target = isFinish ? cfg.parkour.finishPos : cps.get(cpIdx);
        if (target == null) return;

        double tx = target.x + 0.5;
        double ty = target.y + 0.2;
        double tz = target.z + 0.5;

        double distSq = mc.player.squaredDistanceTo(tx, ty, tz);
        if (distSq > 256.0 * 256.0) return;

        Camera cam = context.camera();
        Vec3d camPos = cam.getPos();
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();

        int r = isFinish ? 212 : 63;
        int g = isFinish ? 163 : 163;
        int b = isFinish ? 56 : 99;
        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        matrices.push();
        matrices.translate(tx - camPos.x, ty - camPos.y, tz - camPos.z);

        // Thin vertical matte translucent studio column (height = 9m) + animated rising pixel pulse ring
        float half = 0.10f;
        float beamH = 9.0f;
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucent(PURE_WHITE_TEX));
        beamColumn(vc, entry, fullLight, r, g, b, 105, half, beamH);

        double nowMs = System.currentTimeMillis();
        double ringPhase = (nowMs % 1600L) / 1600.0;
        float ringY = (float) (ringPhase * 4.5);
        float ringR = 0.34f + (float) (ringPhase * 0.22);
        int ringAlpha = Math.max(20, (int) Math.round(180 * (1.0 - ringPhase)));
        matrices.push();
        matrices.translate(0.0f, ringY, 0.0f);
        beamColumn(vc, matrices.peek(), fullLight, r, g, b, ringAlpha, ringR, 0.10f);
        matrices.pop();

        // Rotating solid 6-face pixel crystal cube hovering along the beacon spine
        float crystalBob = (float) Math.sin(nowMs * 0.004) * 0.16f;
        float crystalYaw = (float) ((nowMs * 0.09) % 360.0);
        matrices.push();
        matrices.translate(0.0f, 1.9f + crystalBob, 0.0f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(crystalYaw));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(35.26f));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(45.0f));
        crystalCube(vc, matrices.peek(), fullLight, r, g, b, 215, 0.16f);
        matrices.pop();

        // Floating billboard above target
        if (mc.textRenderer != null) {
            matrices.translate(0.0f, 3.0f, 0.0f);
            matrices.multiply(cam.getRotation());
            matrices.scale(-0.032f, -0.032f, 0.032f);

            int meters = Math.max(0, (int) Math.round(Math.sqrt(distSq)));
            String label = isFinish
                ? (HypeText.tr("BİTİŞ", "FINISH") + " • " + meters + "m")
                : ("CP " + (cpIdx + 1) + " • " + meters + "m");
            TextRenderer tr = mc.textRenderer;
            int w = tr.getWidth(label) + 10;
            Matrix4f mat = matrices.peek().getPositionMatrix();
            tr.draw(label, -tr.getWidth(label) * 0.5f, 0f, isFinish ? 0xFFD4A338 : 0xFF8BE2AD, true, mat, consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0xCC121217, fullLight);
        }

        matrices.pop();
    }

    private static void beamColumn(VertexConsumer vc, MatrixStack.Entry e, int light, int r, int g, int b, int a, float s, float h) {
        face(vc, e, light, r, g, b, a, -s, 0, s, s, 0, s, s, h, s, -s, h, s, 0, 0, 1);
        face(vc, e, light, r, g, b, a, s, 0, -s, -s, 0, -s, -s, h, -s, s, h, -s, 0, 0, -1);
        face(vc, e, light, r, g, b, a, -s, 0, -s, -s, 0, s, -s, h, s, -s, h, -s, -1, 0, 0);
        face(vc, e, light, r, g, b, a, s, 0, s, s, 0, -s, s, h, -s, s, h, s, 1, 0, 0);
    }

    private static void crystalCube(VertexConsumer vc, MatrixStack.Entry e, int light, int r, int g, int b, int a, float s) {
        face(vc, e, light, r, g, b, a, -s, -s, s, s, -s, s, s, s, s, -s, s, s, 0, 0, 1);
        face(vc, e, light, r, g, b, a, s, -s, -s, -s, -s, -s, -s, s, -s, s, s, -s, 0, 0, -1);
        face(vc, e, light, r, g, b, a, -s, -s, -s, -s, -s, s, -s, s, s, -s, s, -s, -1, 0, 0);
        face(vc, e, light, r, g, b, a, s, -s, s, s, -s, -s, s, s, -s, s, s, s, 1, 0, 0);
        face(vc, e, light, r, g, b, a, -s, s, s, s, s, s, s, s, -s, -s, s, -s, 0, 1, 0);
        face(vc, e, light, r, g, b, a, -s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s, 0, -1, 0);
    }

    private static void face(
        VertexConsumer vc, MatrixStack.Entry e, int light, int r, int g, int b, int a,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float x2, float y2, float z2,
        float x3, float y3, float z3,
        float nx, float ny, float nz
    ) {
        vc.vertex(e, x0, y0, z0).color(r, g, b, a).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x1, y1, z1).color(r, g, b, a).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x2, y2, z2).color(r, g, b, a).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, x3, y3, z3).color(r, g, b, a).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
    }
}
