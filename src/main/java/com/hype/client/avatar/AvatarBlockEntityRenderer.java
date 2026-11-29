package com.hype.client.avatar;

import com.hype.block.AvatarBlockEntity;
import com.hype.block.ModBlocks;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.live.LiveService;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class AvatarBlockEntityRenderer implements BlockEntityRenderer<AvatarBlockEntity> {
    public AvatarBlockEntityRenderer(BlockEntityRendererFactory.Context ctx) {}

    @Override
    public int getRenderDistance() {
        return 128;
    }

    @Override
    public void render(AvatarBlockEntity entity, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, int overlay) {
        World world = entity.getWorld();
        BlockPos pos = entity.getPos();

        boolean drawNorth = shouldDrawFace(world, pos, Direction.NORTH);
        boolean drawSouth = shouldDrawFace(world, pos, Direction.SOUTH);
        boolean drawWest = shouldDrawFace(world, pos, Direction.WEST);
        boolean drawEast = shouldDrawFace(world, pos, Direction.EAST);
        boolean drawTop = shouldDrawFace(world, pos, Direction.UP);
        boolean drawBottom = shouldDrawFace(world, pos, Direction.DOWN);

        if (!drawNorth && !drawSouth && !drawWest && !drawEast && !drawTop && !drawBottom) {
            return;
        }

        String url = resolveAvatarUrl(entity);
        Identifier texture = AvatarTextureCache.getOrRequest(url);
        boolean fullBright = ConfigManager.get().config().pit.avatarFullBright;

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(texture));

        // Subtle Minecraft directional shading so cube faces stay legible even at max brightness
        if (drawNorth) {
            int northL = faceLight(fullBright, world, pos, Direction.NORTH, light);
            quad(vc, entry, northL, 235,
                1, 0, 0, 0, 1,
                0, 0, 0, 1, 1,
                0, 1, 0, 1, 0,
                1, 1, 0, 0, 0,
                0, 0, -1);
        }
        if (drawSouth) {
            int southL = faceLight(fullBright, world, pos, Direction.SOUTH, light);
            quad(vc, entry, southL, 235,
                0, 0, 1, 0, 1,
                1, 0, 1, 1, 1,
                1, 1, 1, 1, 0,
                0, 1, 1, 0, 0,
                0, 0, 1);
        }
        if (drawWest) {
            int westL = faceLight(fullBright, world, pos, Direction.WEST, light);
            quad(vc, entry, westL, 215,
                0, 0, 0, 0, 1,
                0, 0, 1, 1, 1,
                0, 1, 1, 1, 0,
                0, 1, 0, 0, 0,
                -1, 0, 0);
        }
        if (drawEast) {
            int eastL = faceLight(fullBright, world, pos, Direction.EAST, light);
            quad(vc, entry, eastL, 215,
                1, 0, 1, 0, 1,
                1, 0, 0, 1, 1,
                1, 1, 0, 1, 0,
                1, 1, 1, 0, 0,
                1, 0, 0);
        }
        if (drawTop) {
            int topL = faceLight(fullBright, world, pos, Direction.UP, light);
            quad(vc, entry, topL, 255,
                0, 1, 1, 0, 1,
                1, 1, 1, 1, 1,
                1, 1, 0, 1, 0,
                0, 1, 0, 0, 0,
                0, 1, 0);
        }
        if (drawBottom) {
            int bottomL = faceLight(fullBright, world, pos, Direction.DOWN, light);
            quad(vc, entry, bottomL, 185,
                0, 0, 0, 0, 1,
                1, 0, 0, 1, 1,
                1, 0, 1, 1, 0,
                0, 0, 1, 0, 0,
                0, -1, 0);
        }

        matrices.pop();
    }

    private static boolean shouldDrawFace(World world, BlockPos pos, Direction dir) {
        if (world == null || pos == null) return true;
        BlockPos neighborPos = pos.offset(dir);
        BlockState neighborState = world.getBlockState(neighborPos);
        return !(neighborState.isOf(ModBlocks.AVATAR_BLOCK) || neighborState.isOpaqueFullCube(world, neighborPos));
    }

    private static int faceLight(boolean fullBright, World world, BlockPos pos, Direction dir, int fallback) {
        if (fullBright) {
            return LightmapTextureManager.MAX_LIGHT_COORDINATE;
        }
        if (world != null && pos != null) {
            return WorldRenderer.getLightmapCoordinates(world, pos.offset(dir));
        }
        return fallback > 0 ? fallback : LightmapTextureManager.MAX_LIGHT_COORDINATE;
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
        VertexConsumer vc, MatrixStack.Entry entry, int light, int shade,
        float x0, float y0, float z0, float u0, float v0,
        float x1, float y1, float z1, float u1, float v1,
        float x2, float y2, float z2, float u2, float v2,
        float x3, float y3, float z3, float u3, float v3,
        float nx, float ny, float nz
    ) {
        vc.vertex(entry, x0, y0, z0).color(shade, shade, shade, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x1, y1, z1).color(shade, shade, shade, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x2, y2, z2).color(shade, shade, shade, 255).texture(u2, v2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x3, y3, z3).color(shade, shade, shade, 255).texture(u3, v3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
    }
}
