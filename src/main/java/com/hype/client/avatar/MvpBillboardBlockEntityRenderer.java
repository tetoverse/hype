package com.hype.client.avatar;

import com.hype.block.MvpBillboardBlockEntity;
import com.hype.client.ui.TitleScreenStudioHelper;
import com.hype.i18n.HypeText;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

/**
 * Renders giant South-facing (+Z) 3D studio MVP monoliths across the TNT Pit.
 * Uses a pure white quad texture for untinted Gold/Silver/Bronze trim,
 * physical 3D cabinet depth, strictly 1:1 square profile portraits, and shadowed 3D labels.
 */
public class MvpBillboardBlockEntityRenderer implements BlockEntityRenderer<MvpBillboardBlockEntity> {
    private static final Identifier PURE_WHITE_TEX = Identifier.of("hype", "textures/misc/white.png");

    private final TextRenderer textRenderer;

    public MvpBillboardBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public boolean rendersOutsideBoundingBox(MvpBillboardBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getRenderDistance() {
        return 160;
    }

    @Override
    public void render(MvpBillboardBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay) {
        int rank = entity.getRank();
        float W = entity.getWidthBlocks();
        if (rank == 0) {
            renderStadiumMarquee(W, entity.getHeightBlocks(), matrices, vertexConsumers);
            return;
        }

        // Strictly 1:1 square portrait inside cabinet
        float photoSize = W - 0.28f;
        float px0 = 0.14f;
        float px1 = px0 + photoSize;
        float py0 = 0.56f;
        float py1 = py0 + photoSize;

        float cabX0 = -0.14f;
        float cabX1 = W + 0.14f;
        float cabY0 = -0.12f;
        float cabY1 = py1 + 0.56f;
        float cabZ0 = 0.0f;
        float cabZ1 = 0.92f;

        int rankColor = switch (rank) {
            case 1 -> 0xFFD4A338; // Studio gold
            case 2 -> 0xFFB8BEC8; // Studio silver
            default -> 0xFFC27D48; // Studio bronze
        };
        int rr = (rankColor >> 16) & 0xFF;
        int rg = (rankColor >> 8) & 0xFF;
        int rb = rankColor & 0xFF;

        String url = entity.getAvatarUrl();
        String name = entity.getViewerName();
        boolean hasViewer = name != null && !name.isBlank();
        String effectiveUrl = (url != null && !url.isBlank()) ? url : (hasViewer ? "sim://" + name : "");
        Identifier avatarTex = effectiveUrl.isEmpty()
            ? AvatarTextureCache.DEFAULT_TEXTURE
            : AvatarTextureCache.getOrRequest(effectiveUrl);

        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer solidVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(PURE_WHITE_TEX));

        // 1. Solid 3D cabinet monolith (front + top + bottom + left + right)
        boxCabinet(solidVc, entry, fullLight, cabX0, cabY0, cabZ0, cabX1, cabY1, cabZ1);

        // 2. Top rank crown bar & bottom trim line
        frontQuad(solidVc, entry, fullLight, rr, rg, rb,
            cabX0, cabY1 - 0.14f, cabX1, cabY1, 0.93f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb,
            cabX0 + 0.04f, cabY0 + 0.04f, cabX1 - 0.04f, cabY0 + 0.09f, 0.93f);

        // 3. Recessed portrait bezel + corner telemetry L-brackets
        frontQuad(solidVc, entry, fullLight, 38, 38, 48,
            px0 - 0.06f, py0 - 0.06f, px1 + 0.06f, py1 + 0.06f, 0.93f);
        float brLen = 0.34f;
        // Top-left & Top-right brackets
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px0 - 0.06f, py1 + 0.01f, px0 - 0.06f + brLen, py1 + 0.065f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px0 - 0.06f, py1 - brLen + 0.065f, px0 - 0.005f, py1 + 0.065f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px1 + 0.06f - brLen, py1 + 0.01f, px1 + 0.06f, py1 + 0.065f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px1 + 0.005f, py1 - brLen + 0.065f, px1 + 0.06f, py1 + 0.065f, 0.942f);
        // Bottom-left & Bottom-right brackets
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px0 - 0.06f, py0 - 0.065f, px0 - 0.06f + brLen, py0 - 0.01f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px0 - 0.06f, py0 - 0.065f, px0 - 0.005f, py0 + brLen - 0.065f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px1 + 0.06f - brLen, py0 - 0.065f, px1 + 0.06f, py0 - 0.01f, 0.942f);
        frontQuad(solidVc, entry, fullLight, rr, rg, rb, px1 + 0.005f, py0 - 0.065f, px1 + 0.06f, py0 + brLen - 0.065f, 0.942f);

        // 4. Recessed nameplate plinth under portrait
        frontQuad(solidVc, entry, fullLight, 15, 15, 20,
            cabX0 + 0.08f, cabY0 + 0.09f, cabX1 - 0.08f, py0 - 0.08f, 0.932f);

        // 5. Giant crisp full-bright 1:1 square profile photo (or crisp 'h' emblem while waiting)
        VertexConsumer avatarVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(avatarTex));
        texturedFrontQuad(avatarVc, entry, fullLight, px0, py0, px1, py1, 0.952f);

        // 6. Shadowed 3D world-space crisp typography
        if (textRenderer != null) {
            float headerScale = Math.max(0.024f, W * 0.0092f);
            String rankLabel = rank == 1 ? "#1 MVP" : ("#" + rank);
            drawShadowedWorldText(matrices, vertexConsumers, fullLight,
                rankLabel, W * 0.5f, cabY1 - 0.21f, 0.968f, headerScale, rankColor);

            float bodyScale = Math.max(0.019f, W * 0.0072f);
            String viewerShown = hasViewer ? trimText(name, 14) : HypeText.tr("Bekleniyor...", "Waiting...");
            drawShadowedWorldText(matrices, vertexConsumers, fullLight,
                viewerShown, W * 0.5f, py0 - 0.14f, 0.968f, bodyScale, 0xFFF4F4F6);

            String scoreShown = hasViewer
                ? entity.getDestroyedBlocks() + " " + HypeText.tr("blok", "blk")
                : "hype";
            float subScale = bodyScale * 0.85f;
            drawShadowedWorldText(matrices, vertexConsumers, fullLight,
                scoreShown, W * 0.5f, py0 - 0.36f, 0.968f, subScale, rankColor);
        }

        matrices.pop();
    }

    private static void renderStadiumMarquee(float W, float H, MatrixStack matrices, VertexConsumerProvider vertexConsumers) {
        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        float cabX0 = -0.12f;
        float cabX1 = W + 0.12f;
        float cabY0 = -0.06f;
        float cabY1 = H + 0.08f;

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer solidVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(PURE_WHITE_TEX));

        // Dark 3D marquee cabinet + crimson top bar & gold accent rails + corner studs
        boxCabinet(solidVc, entry, fullLight, cabX0, cabY0, 0.0f, cabX1, cabY1, 0.92f);
        frontQuad(solidVc, entry, fullLight, 201, 64, 64, cabX0, cabY1 - 0.09f, cabX1, cabY1, 0.93f);
        frontQuad(solidVc, entry, fullLight, 212, 163, 56, cabX0 + 0.04f, cabY0 + 0.03f, cabX1 - 0.04f, cabY0 + 0.07f, 0.93f);
        frontQuad(solidVc, entry, fullLight, 244, 244, 246, cabX0 + 0.06f, cabY1 - 0.22f, cabX0 + 0.14f, cabY1 - 0.14f, 0.94f);
        frontQuad(solidVc, entry, fullLight, 244, 244, 246, cabX1 - 0.14f, cabY1 - 0.22f, cabX1 - 0.06f, cabY1 - 0.14f, 0.94f);

        // Divider bar between 'h' badge and ||hype wordmark
        float badgeSize = Math.min(1.36f, H - 0.56f);
        float bx0 = 0.36f;
        float by0 = (H - badgeSize) * 0.5f;
        float divX = bx0 + badgeSize + 0.22f;
        frontQuad(solidVc, entry, fullLight, 54, 54, 68, divX, 0.34f, divX + 0.04f, H - 0.34f, 0.935f);

        // Left square prism 'h' badge
        VertexConsumer badgeVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(TitleScreenStudioHelper.BADGE_TEX));
        texturedFrontQuad(badgeVc, entry, fullLight, bx0, by0, bx0 + badgeSize, by0 + badgeSize, 0.95f);

        // Right transparent crisp ||hype wordmark preserving 1024:416 aspect ratio
        float wordX0 = divX + 0.24f;
        float availW = Math.max(1.0f, W - wordX0 - 0.30f);
        float maxH = Math.max(0.6f, H - 0.52f);
        float aspect = 1024f / 416f;
        float wordH = Math.min(maxH, availW / aspect);
        float wordW = wordH * aspect;
        float wy0 = (H - wordH) * 0.5f;
        float wx0 = wordX0 + (availW - wordW) * 0.5f;

        VertexConsumer wordVc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(TitleScreenStudioHelper.WORDMARK_TEX));
        texturedFrontQuad(wordVc, entry, fullLight, wx0, wy0, wx0 + wordW, wy0 + wordH, 0.955f);

        matrices.pop();
    }

    private void drawShadowedWorldText(MatrixStack matrices, VertexConsumerProvider vc, int light,
                                       String text, float cx, float y, float z, float scale, int color) {
        if (text == null || text.isEmpty()) return;
        float tw = textRenderer.getWidth(text);
        // Dark drop shadow slightly behind & offset
        matrices.push();
        matrices.translate(cx + 0.018f, y - 0.018f, z - 0.006f);
        matrices.scale(scale, -scale, scale);
        textRenderer.draw(
            text, -tw * 0.5f, 0f, 0xFF0A0A0D, false,
            matrices.peek().getPositionMatrix(), vc,
            TextRenderer.TextLayerType.NORMAL, 0, light
        );
        matrices.pop();

        // Crisp foreground text
        matrices.push();
        matrices.translate(cx, y, z);
        matrices.scale(scale, -scale, scale);
        textRenderer.draw(
            text, -tw * 0.5f, 0f, color, false,
            matrices.peek().getPositionMatrix(), vc,
            TextRenderer.TextLayerType.NORMAL, 0, light
        );
        matrices.pop();
    }

    private static String trimText(String s, int maxLen) {
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen - 2) + "..";
    }

    private static void boxCabinet(VertexConsumer vc, MatrixStack.Entry entry, int light,
                                   float x0, float y0, float z0, float x1, float y1, float z1) {
        // Front (+Z): #141419
        frontQuad(vc, entry, light, 20, 20, 26, x0, y0, x1, y1, z1);
        // Left (-X): #101015
        quad(vc, entry, light, 16, 16, 21,
            x0, y0, z0, 0, 1,
            x0, y0, z1, 1, 1,
            x0, y1, z1, 1, 0,
            x0, y1, z0, 0, 0,
            -1, 0, 0);
        // Right (+X): #101015
        quad(vc, entry, light, 16, 16, 21,
            x1, y0, z1, 0, 1,
            x1, y0, z0, 1, 1,
            x1, y1, z0, 1, 0,
            x1, y1, z1, 0, 0,
            1, 0, 0);
        // Top (+Y): #22222B
        quad(vc, entry, light, 34, 34, 43,
            x0, y1, z1, 0, 1,
            x1, y1, z1, 1, 1,
            x1, y1, z0, 1, 0,
            x0, y1, z0, 0, 0,
            0, 1, 0);
        // Bottom (-Y): #0E0E12
        quad(vc, entry, light, 14, 14, 18,
            x0, y0, z0, 0, 1,
            x1, y0, z0, 1, 1,
            x1, y0, z1, 1, 0,
            x0, y0, z1, 0, 0,
            0, -1, 0);
    }

    private static void frontQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
                                  int r, int g, int b,
                                  float x0, float y0, float x1, float y1, float z) {
        quad(vc, entry, light, r, g, b,
            x0, y0, z, 0, 1,
            x1, y0, z, 1, 1,
            x1, y1, z, 1, 0,
            x0, y1, z, 0, 0,
            0, 0, 1);
    }

    private static void texturedFrontQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
                                          float x0, float y0, float x1, float y1, float z) {
        frontQuad(vc, entry, light, 255, 255, 255, x0, y0, x1, y1, z);
    }

    private static void quad(
        VertexConsumer vc, MatrixStack.Entry entry, int light, int r, int g, int b,
        float x0, float y0, float z0, float u0, float v0,
        float x1, float y1, float z1, float u1, float v1,
        float x2, float y2, float z2, float u2, float v2,
        float x3, float y3, float z3, float u3, float v3,
        float nx, float ny, float nz
    ) {
        vc.vertex(entry, x0, y0, z0).color(r, g, b, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x1, y1, z1).color(r, g, b, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x2, y2, z2).color(r, g, b, 255).texture(u2, v2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x3, y3, z3).color(r, g, b, 255).texture(u3, v3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
    }
}
