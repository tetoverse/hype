package com.hype.client.render;

import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.game.pit.PitArenaManager;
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
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Renders rising flat-matte 3D billboard damage/deflect popups in the TNT Pit
 * (e.g. "-24 BLOK!", "KALKAN!") without spawning heavy server entities.
 */
public final class PitVisualRenderer implements WorldRenderEvents.AfterTranslucent {
    private static final PitVisualRenderer INSTANCE = new PitVisualRenderer();
    private static final Identifier PURE_WHITE_TEX = Identifier.of("hype", "textures/misc/white.png");

    private PitVisualRenderer() {}

    public static PitVisualRenderer get() {
        return INSTANCE;
    }

    @Override
    public void afterTranslucent(WorldRenderContext context) {
        var cfg = ConfigManager.get().config();
        if (cfg.system.activeGameMode != GameModeType.PIT_TNT || !cfg.pit.floatingDamagePopupsEnabled) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.textRenderer == null
            || context.consumers() == null || context.matrixStack() == null) {
            return;
        }

        List<PitArenaManager.FloatingPopup> popups = PitArenaManager.get().getActivePopups();
        if (popups.isEmpty()) {
            return;
        }

        Camera cam = context.camera();
        Vec3d camPos = cam.getPos();
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        TextRenderer tr = mc.textRenderer;
        long now = System.currentTimeMillis();
        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        for (PitArenaManager.FloatingPopup popup : popups) {
            double dx = popup.x() - camPos.x;
            double dyBase = popup.y() - camPos.y;
            double dz = popup.z() - camPos.z;
            if ((dx * dx + dyBase * dyBase + dz * dz) > 128.0 * 128.0) {
                continue;
            }

            double progress = Math.max(0.0, Math.min(1.0,
                (double) (now - popup.createdAtMs()) / Math.max(1L, popup.durationMs())));
            double riseY = (1.0 - Math.pow(1.0 - progress, 2)) * 2.4;
            float alpha = progress > 0.7 ? (float) Math.max(0.05, (1.0 - progress) / 0.3) : 1.0f;

            int aBg = Math.max(16, Math.round(230f * alpha));
            int aBorder = Math.max(20, Math.round(240f * alpha));
            int aAccent = Math.max(24, Math.round(255f * alpha));
            int aMain = Math.max(24, Math.round(255f * alpha));
            int aSub = Math.max(20, Math.round(235f * alpha));

            int accentRgb = popup.accentArgb() & 0x00FFFFFF;
            int ar = (accentRgb >> 16) & 0xFF;
            int ag = (accentRgb >> 8) & 0xFF;
            int ab = accentRgb & 0xFF;

            String main = popup.mainText();
            String sub = popup.subText() == null ? "" : popup.subText();
            boolean hasSub = !sub.isBlank();

            int mainW = tr.getWidth(main);
            int subW = hasSub ? tr.getWidth(sub) : 0;
            int cardW = Math.max(36, Math.max(mainW, subW) + 12);
            int cardH = hasSub ? 24 : 14;
            float x0 = -cardW * 0.5f;
            float x1 = cardW * 0.5f;
            float y0 = -cardH * 0.5f;
            float y1 = cardH * 0.5f;

            matrices.push();
            matrices.translate(dx, popup.y() + riseY - camPos.y, dz);
            matrices.multiply(cam.getRotation());
            float popScale = progress < 0.14 ? (float) (1.28 - 0.28 * (progress / 0.14)) : 1.0f;
            float s = 0.030f * popScale;
            matrices.scale(-s, -s, s);

            MatrixStack.Entry entry = matrices.peek();
            VertexConsumer bgVc = consumers.getBuffer(RenderLayer.getEntityTranslucent(PURE_WHITE_TEX));
            // Stepped pixel-chamfered 3D billboard silhouette (non-overlapping strips to avoid translucent alpha double-blending)
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, x0 + 1.5f, y0 - 1f, x1 - 1.5f, y0 + 2f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, x0 - 1.5f, y0 + 2f, x1 + 1.5f, y1 - 2f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, x0 + 1.5f, y1 - 2f, x1 - 1.5f, y1 + 1f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 20, 20, 26, aBg, x0 + 1f, y0, x1 - 1f, y0 + 2f, 0.0f);
            flatQuad(bgVc, entry, fullLight, 20, 20, 26, aBg, x0 - 0.5f, y0 + 2f, x1 + 0.5f, y1 - 2f, 0.0f);
            flatQuad(bgVc, entry, fullLight, 20, 20, 26, aBg, x0 + 1f, y1 - 2f, x1 - 1f, y1, 0.0f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, x0 + 1f, y0, x1 - 1f, y0 + 1.5f, -0.01f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, x0 - 1f, y0 + 3f, x0, y1 - 3f, -0.01f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, x1, y0 + 3f, x1 + 1f, y1 - 3f, -0.01f);
            // Stepped pixel-diamond crest above popup card (non-overlapping quads to avoid Z-fighting)
            float crestY = y0 - 4.0f;
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, -2.5f, crestY - 0.5f, 2.5f, crestY + 0.5f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, -1.5f, crestY - 1.5f, 1.5f, crestY - 0.5f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, -1.5f, crestY + 0.5f, 1.5f, crestY + 1.5f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, -0.5f, crestY - 2.0f, 0.5f, crestY - 1.5f, 0.01f);
            flatQuad(bgVc, entry, fullLight, 16, 16, 20, aBorder, -0.5f, crestY + 1.5f, 0.5f, crestY + 2.0f, 0.01f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, -2.0f, crestY - 0.5f, 2.0f, crestY + 0.5f, -0.01f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, -1.0f, crestY - 1.5f, 1.0f, crestY - 0.5f, -0.01f);
            flatQuad(bgVc, entry, fullLight, ar, ag, ab, aAccent, -1.0f, crestY + 0.5f, 1.0f, crestY + 1.5f, -0.01f);
            flatQuad(bgVc, entry, fullLight, 248, 248, 250, aAccent, -0.5f, crestY - 0.5f, 0.5f, crestY + 0.5f, -0.02f);

            Matrix4f mat = entry.getPositionMatrix();
            int mainColor = (aMain << 24) | accentRgb;
            tr.draw(main, -mainW * 0.5f, y0 + 3.5f, mainColor, false, mat, consumers,
                TextRenderer.TextLayerType.SEE_THROUGH, 0, fullLight);

            if (hasSub) {
                int subColor = (aSub << 24) | 0x00D2D2DC;
                tr.draw(sub, -subW * 0.5f, y0 + 13.5f, subColor, false, mat, consumers,
                    TextRenderer.TextLayerType.SEE_THROUGH, 0, fullLight);
            }

            matrices.pop();
        }
    }

    private static void flatQuad(
        VertexConsumer vc, MatrixStack.Entry entry, int light,
        int r, int g, int b, int a,
        float x0, float y0, float x1, float y1, float z
    ) {
        vc.vertex(entry, x0, y1, z).color(r, g, b, a).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, -1f);
        vc.vertex(entry, x1, y1, z).color(r, g, b, a).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, -1f);
        vc.vertex(entry, x1, y0, z).color(r, g, b, a).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, -1f);
        vc.vertex(entry, x0, y0, z).color(r, g, b, a).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, -1f);
    }
}
