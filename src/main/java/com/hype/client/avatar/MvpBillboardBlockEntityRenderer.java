package com.hype.client.avatar;

import com.hype.block.MvpBillboardBlockEntity;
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
 * Renders giant South-facing (+Z) studio MVP profile billboards directly across the TNT Pit.
 * Displays full-bright avatar portrait, dark architectural frame, rank crown trim, and 3D world labels.
 */
public class MvpBillboardBlockEntityRenderer implements BlockEntityRenderer<MvpBillboardBlockEntity> {
    private static final Identifier STUDIO_FRAME_TEX = Identifier.of("hype", "textures/block/avatar_default.png");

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
        float H = entity.getHeightBlocks();

        int rankColor = switch (rank) {
            case 1 -> 0xFFD4A338; // Matte gold
            case 2 -> 0xFFB8BEC8; // Matte silver
            default -> 0xFFC27D48; // Matte bronze
        };
        int rr = (rankColor >> 16) & 0xFF;
        int rg = (rankColor >> 8) & 0xFF;
        int rb = rankColor & 0xFF;

        String url = entity.getAvatarUrl();
        String name = entity.getViewerName();
        boolean hasViewer = name != null && !name.isBlank();
        String effectiveUrl = (url != null && !url.isBlank()) ? url : (hasViewer ? "sim://" + name : "sim://MVP" + rank);
        Identifier avatarTex = AvatarTextureCache.getOrRequest(effectiveUrl);

        int fullLight = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();

        // Dark matte architectural frame backing (+Z front face)
        VertexConsumer frameVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(STUDIO_FRAME_TEX));
        solidQuad(frameVc, entry, fullLight, 20, 20, 25,
            -0.15f, -0.15f, W + 0.15f, H + 0.55f, 0.90f);

        // Rank trim top bar
        solidQuad(frameVc, entry, fullLight, rr, rg, rb,
            -0.15f, H + 0.45f, W + 0.15f, H + 0.58f, 0.92f);

        // Bottom caption strip
        solidQuad(frameVc, entry, fullLight, 17, 17, 22,
            -0.08f, -0.10f, W + 0.08f, 0.44f, 0.92f);

        // Giant crisp full-bright profile photo
        VertexConsumer avatarVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(avatarTex));
        texturedQuad(avatarVc, entry, fullLight,
            0.08f, 0.48f, W - 0.08f, H - 0.06f, 0.94f);

        // 3D world-space crisp typography
        if (textRenderer != null) {
            float headerScale = Math.max(0.022f, W * 0.0085f);
            String rankLabel = rank == 1 ? "#1 MVP" : ("#" + rank);
            drawCenteredWorldText(matrices, vertexConsumers, fullLight,
                rankLabel, W * 0.5f, H + 0.36f, 0.97f, headerScale, rankColor);

            float bodyScale = Math.max(0.018f, W * 0.0068f);
            String viewerShown = hasViewer ? trimText(name, 14) : HypeText.tr("Bekleniyor...", "Waiting...");
            drawCenteredWorldText(matrices, vertexConsumers, fullLight,
                viewerShown, W * 0.5f, 0.34f, 0.97f, bodyScale, 0xFFF0F0F2);

            String scoreShown = hasViewer
                ? entity.getDestroyedBlocks() + " " + HypeText.tr("blok", "blk")
                : "-";
            float subScale = bodyScale * 0.85f;
            drawCenteredWorldText(matrices, vertexConsumers, fullLight,
                scoreShown, W * 0.5f, 0.14f, 0.97f, subScale, rankColor);
        }

        matrices.pop();
    }

    private void drawCenteredWorldText(MatrixStack matrices, VertexConsumerProvider vc, int light,
                                       String text, float cx, float y, float z, float scale, int color) {
        if (text == null || text.isEmpty()) return;
        matrices.push();
        matrices.translate(cx, y, z);
        matrices.scale(scale, -scale, scale);
        float tw = textRenderer.getWidth(text);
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

    private static void solidQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
                                  int r, int g, int b,
                                  float x0, float y0, float x1, float y1, float z) {
        vc.vertex(entry, x0, y0, z).color(r, g, b, 255).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x1, y0, z).color(r, g, b, 255).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x1, y1, z).color(r, g, b, 255).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x0, y1, z).color(r, g, b, 255).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
    }

    private static void texturedQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
                                     float x0, float y0, float x1, float y1, float z) {
        vc.vertex(entry, x0, y0, z).color(255, 255, 255, 255).texture(0f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x1, y0, z).color(255, 255, 255, 255).texture(1f, 1f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x1, y1, z).color(255, 255, 255, 255).texture(1f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
        vc.vertex(entry, x0, y1, z).color(255, 255, 255, 255).texture(0f, 0f).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 0f, 1f);
    }
}
