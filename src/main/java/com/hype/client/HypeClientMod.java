package com.hype.client;

import com.hype.HypeMod;
import com.hype.block.ModBlocks;
import com.hype.client.avatar.AvatarBlockEntityRenderer;
import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.hud.HypeHudRenderer;
import com.hype.client.ui.HypeSettingsScreen;
import com.hype.config.ConfigManager;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.media.TtsService;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class HypeClientMod implements ClientModInitializer {
    private static KeyBinding openSettingsKey;

    @Override
    public void onInitializeClient() {
        ConfigManager.get().initDefaultDir();
        LicenseManager.startupCheckAsync();
        BlockEntityRendererFactories.register(ModBlocks.AVATAR_BLOCK_ENTITY, AvatarBlockEntityRenderer::new);
        HudRenderCallback.EVENT.register(HypeHudRenderer.get());

        openSettingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.hype.open_settings",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "category.hype.general"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openSettingsKey.wasPressed()) {
                if (LicenseManager.isActivated() && client.player != null) {
                    client.setScreen(new HypeSettingsScreen(null, false));
                }
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!LicenseManager.isActivated()) return;
            var conn = ConfigManager.get().config().connection;
            if (conn.autoConnectOnJoin && !conn.username.isBlank()) {
                LiveService.get().connect();
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            LiveService.get().disconnect();
            AvatarTextureCache.clearCache();
            TtsService.get().shutdown();
        });

        HypeMod.LOGGER.info("hype client initialized");
    }
}
