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
    private static final Identifier PURE_WHITE_TEX = Identifier.of("hype", "textures/misc/white.png");
    private static final float BEVEL = 0.038f;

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
        HypeConfig.PitConfig pitCfg = ConfigManager.get().config().pit;
        boolean fullBright = pitCfg.avatarFullBright;
        boolean bevel = pitCfg.avatarTileBevel;

        matrices.push();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(texture));
        VertexConsumer bevelVc = bevel ? vertexConsumers.getBuffer(RenderLayer.getEntitySolid(PURE_WHITE_TEX)) : null;

        if (drawNorth) {
            int northL = faceLight(fullBright, world, pos, Direction.NORTH, light);
            drawTileFace(vc, bevelVc, entry, northL, 235, bevel,
                1, 0, 0, 0, 1,
                0, 0, 0, 1, 1,
                0, 1, 0, 1, 0,
                1, 1, 0, 0, 0,
                0, 0, -1);
        }
        if (drawSouth) {
            int southL = faceLight(fullBright, world, pos, Direction.SOUTH, light);
            drawTileFace(vc, bevelVc, entry, southL, 235, bevel,
                0, 0, 1, 0, 1,
                1, 0, 1, 1, 1,
                1, 1, 1, 1, 0,
                0, 1, 1, 0, 0,
                0, 0, 1);
        }
        if (drawWest) {
            int westL = faceLight(fullBright, world, pos, Direction.WEST, light);
            drawTileFace(vc, bevelVc, entry, westL, 215, bevel,
                0, 0, 0, 0, 1,
                0, 0, 1, 1, 1,
                0, 1, 1, 1, 0,
                0, 1, 0, 0, 0,
                -1, 0, 0);
        }
        if (drawEast) {
            int eastL = faceLight(fullBright, world, pos, Direction.EAST, light);
            drawTileFace(vc, bevelVc, entry, eastL, 215, bevel,
                1, 0, 1, 0, 1,
                1, 0, 0, 1, 1,
                1, 1, 0, 1, 0,
                1, 1, 1, 0, 0,
                1, 0, 0);
        }
        if (drawTop) {
            int topL = faceLight(fullBright, world, pos, Direction.UP, light);
            drawTileFace(vc, bevelVc, entry, topL, 255, bevel,
                0, 1, 1, 0, 1,
                1, 1, 1, 1, 1,
                1, 1, 0, 1, 0,
                0, 1, 0, 0, 0,
                0, 1, 0);
        }
        if (drawBottom) {
            int bottomL = faceLight(fullBright, world, pos, Direction.DOWN, light);
            drawTileFace(vc, bevelVc, entry, bottomL, 185, bevel,
                0, 0, 0, 0, 1,
                1, 0, 0, 1, 1,
                1, 0, 1, 1, 0,
                0, 0, 1, 0, 0,
                0, -1, 0);
        }

        matrices.pop();
    }

    private static void drawTileFace(
        VertexConsumer avatarVc, VertexConsumer bevelVc, MatrixStack.Entry entry,
        int light, int shade, boolean bevel,
        float x0, float y0, float z0, float u0, float v0,
        float x1, float y1, float z1, float u1, float v1,
        float x2, float y2, float z2, float u2, float v2,
        float x3, float y3, float z3, float u3, float v3,
        float nx, float ny, float nz
    ) {
        if (!bevel || bevelVc == null) {
            quad(avatarVc, entry, light, shade,
                x0, y0, z0, u0, v0,
                x1, y1, z1, u1, v1,
                x2, y2, z2, u2, v2,
                x3, y3, z3, u3, v3,
                nx, ny, nz);
            return;
        }
        // Bilinear interpolation helper using face corners (0=BL, 1=BR, 2=TR, 3=TL)
        float b = BEVEL;
        float e = 1.0f - BEVEL;
        // Center portrait (inset smoothly by BEVEL with zero overlap)
        quad(avatarVc, entry, light, shade,
            bilerp(x0, x1, x2, x3, b, b), bilerp(y0, y1, y2, y3, b, b), bilerp(z0, z1, z2, z3, b, b), b, e,
            bilerp(x0, x1, x2, x3, e, b), bilerp(y0, y1, y2, y3, e, b), bilerp(z0, z1, z2, z3, e, b), e, e,
            bilerp(x0, x1, x2, x3, e, e), bilerp(y0, y1, y2, y3, e, e), bilerp(z0, z1, z2, z3, e, e), e, b,
            bilerp(x0, x1, x2, x3, b, e), bilerp(y0, y1, y2, y3, b, e), bilerp(z0, z1, z2, z3, b, e), b, b,
            nx, ny, nz);

        int frameShade = Math.max(18, Math.round(shade * 0.14f));
        // Bottom strip (v: 0..b)
        quadColor(bevelVc, entry, light, frameShade,
            x0, y0, z0, x1, y1, z1,
            bilerp(x0, x1, x2, x3, 1, b), bilerp(y0, y1, y2, y3, 1, b), bilerp(z0, z1, z2, z3, 1, b),
            bilerp(x0, x1, x2, x3, 0, b), bilerp(y0, y1, y2, y3, 0, b), bilerp(z0, z1, z2, z3, 0, b),
            nx, ny, nz);
        // Top strip (v: e..1)
        quadColor(bevelVc, entry, light, frameShade,
            bilerp(x0, x1, x2, x3, 0, e), bilerp(y0, y1, y2, y3, 0, e), bilerp(z0, z1, z2, z3, 0, e),
            bilerp(x0, x1, x2, x3, 1, e), bilerp(y0, y1, y2, y3, 1, e), bilerp(z0, z1, z2, z3, 1, e),
            x2, y2, z2, x3, y3, z3,
            nx, ny, nz);
        // Left strip (u: 0..b, v: b..e)
        quadColor(bevelVc, entry, light, frameShade,
            bilerp(x0, x1, x2, x3, 0, b), bilerp(y0, y1, y2, y3, 0, b), bilerp(z0, z1, z2, z3, 0, b),
            bilerp(x0, x1, x2, x3, b, b), bilerp(y0, y1, y2, y3, b, b), bilerp(z0, z1, z2, z3, b, b),
            bilerp(x0, x1, x2, x3, b, e), bilerp(y0, y1, y2, y3, b, e), bilerp(z0, z1, z2, z3, b, e),
            bilerp(x0, x1, x2, x3, 0, e), bilerp(y0, y1, y2, y3, 0, e), bilerp(z0, z1, z2, z3, 0, e),
            nx, ny, nz);
        // Right strip (u: e..1, v: b..e)
        quadColor(bevelVc, entry, light, frameShade,
            bilerp(x0, x1, x2, x3, e, b), bilerp(y0, y1, y2, y3, e, b), bilerp(z0, z1, z2, z3, e, b),
            bilerp(x0, x1, x2, x3, 1, b), bilerp(y0, y1, y2, y3, 1, b), bilerp(z0, z1, z2, z3, 1, b),
            bilerp(x0, x1, x2, x3, 1, e), bilerp(y0, y1, y2, y3, 1, e), bilerp(z0, z1, z2, z3, 1, e),
            bilerp(x0, x1, x2, x3, e, e), bilerp(y0, y1, y2, y3, e, e), bilerp(z0, z1, z2, z3, e, e),
            nx, ny, nz);
    }

    private static float bilerp(float c0, float c1, float c2, float c3, float u, float v) {
        float bot = c0 + (c1 - c0) * u;
        float top = c3 + (c2 - c3) * u;
        return bot + (top - bot) * v;
    }

    private static void quadColor(
        VertexConsumer vc, MatrixStack.Entry entry, int light, int shade,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float x2, float y2, float z2,
        float x3, float y3, float z3,
        float nx, float ny, float nz
    ) {
        quad(vc, entry, light, shade,
            x0, y0, z0, 0f, 0f,
            x1, y1, z1, 1f, 0f,
            x2, y2, z2, 1f, 1f,
            x3, y3, z3, 0f, 1f,
            nx, ny, nz);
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
