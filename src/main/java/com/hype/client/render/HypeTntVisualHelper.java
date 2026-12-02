package com.hype.client.render;

import com.hype.config.ConfigManager;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.TntEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders a flat matte broadcast hologram above hype-spawned TNT entities showing
 * sender/gift label and an animated shrinking fuse progress bar.
 */
public final class HypeTntVisualHelper {
    private static final Identifier PURE_WHITE_TEX = Identifier.of("hype", "textures/misc/white.png");
    private static final int MAX_SEEN_FUSE = 512;
    private static final long STALE_FUSE_ENTRY_MS = 30_000L;

    private record FuseEntry(int maxFuse, long lastSeenMs) {}

    private static final Map<Integer, FuseEntry> SEEN_FUSE = new ConcurrentHashMap<>();

    private HypeTntVisualHelper() {}

    public static void clearCache() {
        SEEN_FUSE.clear();
    }

    public static boolean renderTntHologram(
        TntEntity tnt,
        float tickDelta,
        MatrixStack matrices,
        VertexConsumerProvider consumers,
        EntityRenderDispatcher dispatcher,
        TextRenderer textRenderer
    ) {
        if (!ConfigManager.get().config().pit.tntHologramHudEnabled) return false;
        if (tnt == null || !tnt.hasCustomName() || textRenderer == null || dispatcher == null) return false;
        if (dispatcher.getSquaredDistanceToCamera(tnt) > 4096.0) return false;

        Text customName = tnt.getCustomName();
        if (customName == null) return false;
        String label = customName.getString();
        if (label == null || label.isBlank()) return false;

        int fuse = Math.max(0, tnt.getFuse());
        int id = tnt.getId();
        long nowMs = System.currentTimeMillis();
        FuseEntry fuseEntry = SEEN_FUSE.compute(id, (k, prev) -> {
            int baseline = Math.max(18, fuse);
            int max = prev == null ? baseline : Math.max(prev.maxFuse(), baseline);
            return new FuseEntry(max, nowMs);
        });
        int maxFuse = fuseEntry.maxFuse();
        if (SEEN_FUSE.size() > MAX_SEEN_FUSE) {
            SEEN_FUSE.entrySet().removeIf(e -> e.getKey() != id && (nowMs - e.getValue().lastSeenMs()) > STALE_FUSE_ENTRY_MS);
            while (SEEN_FUSE.size() > MAX_SEEN_FUSE) {
                Integer oldestKey = null;
                long oldestTs = Long.MAX_VALUE;
                for (var e : SEEN_FUSE.entrySet()) {
                    if (e.getKey() == id) continue;
                    long ts = e.getValue().lastSeenMs();
                    if (ts < oldestTs) {
                        oldestTs = ts;
                        oldestKey = e.getKey();
                    }
                }
                if (oldestKey == null) break;
                SEEN_FUSE.remove(oldestKey);
            }
        }

        float smoothFuse = Math.max(0.0f, fuse - tickDelta);
        float progress = Math.max(0.0f, Math.min(1.0f, smoothFuse / Math.max(1.0f, maxFuse)));

        int barColor = progress > 0.55f ? 0xFFF0F0F2 : (progress > 0.25f ? 0xFFD4A338 : 0xFFC94040);

        matrices.push();
        matrices.translate(0.0f, tnt.getHeight() + 0.58f, 0.0f);
        matrices.multiply(dispatcher.getRotation());
        matrices.scale(0.025f, -0.025f, 0.025f);

        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        int textW = Math.min(130, textRenderer.getWidth(label));
        int boxW = Math.max(48, textW + 10);
        float x0 = -boxW * 0.5f;
        float x1 = boxW * 0.5f;

        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer bgVc = consumers.getBuffer(RenderLayer.getEntityTranslucent(PURE_WHITE_TEX));
        // Outer obsidian border & crisp matte body
        flatQuad(bgVc, entry, fullLight, 10, 10, 14, 240, x0 - 1f, -5f, x1 + 1f, 12f, 0.01f);
        flatQuad(bgVc, entry, fullLight, 20, 20, 26, 232, x0, -4f, x1, 11f, 0.0f);

        // Top hairline (crimson when near detonation, gold otherwise)
        int topR = progress <= 0.35f ? 201 : 212;
        int topG = progress <= 0.35f ? 64 : 163;
        int topB = progress <= 0.35f ? 64 : 56;
        flatQuad(bgVc, entry, fullLight, topR, topG, topB, 255, x0, -4f, x1, -3f, -0.01f);

        // Animated fuse track & active fill along bottom edge
        float bx0 = x0 + 2f;
        float bx1 = x1 - 2f;
        flatQuad(bgVc, entry, fullLight, 12, 12, 16, 255, bx0, 7.5f, bx1, 9.8f, -0.01f);
        float fillX = bx0 + (bx1 - bx0) * progress;
        if (fillX > bx0 + 0.25f) {
            int br = (barColor >> 16) & 0xFF;
            int bg = (barColor >> 8) & 0xFF;
            int bb = barColor & 0xFF;
            flatQuad(bgVc, entry, fullLight, br, bg, bb, 255, bx0, 7.5f, fillX, 9.8f, -0.02f);
        }

        // Sender label text
        Matrix4f mat = entry.getPositionMatrix();
        String shown = label.length() > 20 ? label.substring(0, 18) + ".." : label;
        float tx = -textRenderer.getWidth(shown) * 0.5f;
        textRenderer.draw(shown, tx, -2.0f, 0xFFF0F0F2, false, mat, consumers, TextRenderer.TextLayerType.NORMAL, 0, fullLight);

        matrices.pop();
        return true;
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
