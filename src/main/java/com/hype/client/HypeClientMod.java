package com.hype.client;

import com.hype.HypeMod;
import com.hype.block.ModBlocks;
import com.hype.client.avatar.AvatarBlockEntityRenderer;
import com.hype.client.hud.HypeHudRenderer;
import com.hype.config.ConfigManager;
import com.hype.license.LicenseManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;

public class HypeClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ConfigManager.get().initDefaultDir();
        LicenseManager.startupCheckAsync();
        BlockEntityRendererFactories.register(ModBlocks.AVATAR_BLOCK_ENTITY, AvatarBlockEntityRenderer::new);
        HudRenderCallback.EVENT.register(HypeHudRenderer.get());
        HypeMod.LOGGER.info("hype client initialized");
    }
}
