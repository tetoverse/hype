package com.hype.client.avatar;

import com.hype.block.AvatarBlockEntity;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.live.LiveService;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

public class AvatarBlockEntityRenderer implements BlockEntityRenderer<AvatarBlockEntity> {
    public AvatarBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {}

    @Override
    public void render(AvatarBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay) {
        String url = resolveAvatarUrl(entity);
        Identifier texture = AvatarTextureCache.getOrRequest(url);

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(texture));

        // 6 faces of a unit cube [0..1]
        // North (z = 0)
        quad(vc, entry, light,
            1, 0, 0, 0, 1,
            0, 0, 0, 1, 1,
            0, 1, 0, 1, 0,
            1, 1, 0, 0, 0,
            0, 0, -1);
        // South (z = 1)
        quad(vc, entry, light,
            0, 0, 1, 0, 1,
            1, 0, 1, 1, 1,
            1, 1, 1, 1, 0,
            0, 1, 1, 0, 0,
            0, 0, 1);
        // West (x = 0)
        quad(vc, entry, light,
            0, 0, 0, 0, 1,
            0, 0, 1, 1, 1,
            0, 1, 1, 1, 0,
            0, 1, 0, 0, 0,
            -1, 0, 0);
        // East (x = 1)
        quad(vc, entry, light,
            1, 0, 1, 0, 1,
            1, 0, 0, 1, 1,
            1, 1, 0, 1, 0,
            1, 1, 1, 0, 0,
            1, 0, 0);
        // Top (y = 1)
        quad(vc, entry, light,
            0, 1, 1, 0, 1,
            1, 1, 1, 1, 1,
            1, 1, 0, 1, 0,
            0, 1, 0, 0, 0,
            0, 1, 0);
        // Bottom (y = 0)
        quad(vc, entry, light,
            0, 0, 0, 0, 1,
            1, 0, 0, 1, 1,
            1, 0, 1, 1, 0,
            0, 0, 1, 0, 0,
            0, -1, 0);

        matrices.pop();
    }

    private static String resolveAvatarUrl(AvatarBlockEntity entity) {
        if (ConfigManager.get().config().pit.avatarBlockMode == HypeConfig.AvatarBlockMode.GLOBAL) {
            String globalUrl = LiveService.get().getState().getLatestAvatarUrl();
            if (globalUrl != null && !globalUrl.isBlank()) {
                return globalUrl;
            }
        }
        return entity.getAvatarUrl();
    }

    private static void quad(
        VertexConsumer vc, MatrixStack.Entry entry, int light,
        float x0, float y0, float z0, float u0, float v0,
        float x1, float y1, float z1, float u1, float v1,
        float x2, float y2, float z2, float u2, float v2,
        float x3, float y3, float z3, float u3, float v3,
        float nx, float ny, float nz
    ) {
        vc.vertex(entry, x0, y0, z0).color(255, 255, 255, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x1, y1, z1).color(255, 255, 255, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x2, y2, z2).color(255, 255, 255, 255).texture(u2, v2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x3, y3, z3).color(255, 255, 255, 255).texture(u3, v3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
    }
}
