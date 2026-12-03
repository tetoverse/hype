package com.hype.client;

import com.hype.HypeMod;
import com.hype.block.ModBlocks;
import com.hype.client.avatar.AvatarBlockEntityRenderer;
import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.avatar.MvpBillboardBlockEntityRenderer;
import com.hype.client.hud.HypeHudRenderer;
import com.hype.client.render.HypeTntVisualHelper;
import com.hype.client.render.ParkourVisualRenderer;
import com.hype.client.render.PitVisualRenderer;
import com.hype.client.ui.HypeSettingsScreen;
import com.hype.config.ConfigManager;
import com.hype.game.pit.PitArenaManager;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.media.TtsService;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class HypeClientMod implements ClientModInitializer {
    private static KeyBinding openSettingsKey;

    @Override
    public void onInitializeClient() {
        ConfigManager.get().initDefaultDir();
        LicenseManager.startupCheckAsync();
        FabricLoader.getInstance().getModContainer(HypeMod.MOD_ID).ifPresent(container ->
            ResourceManagerHelper.registerBuiltinResourcePack(
                Identifier.of(HypeMod.MOD_ID, "hype_studio_pack"),
                container,
                Text.literal("hype studio"),
                ResourcePackActivationType.DEFAULT_ENABLED
            )
        );
        BlockEntityRendererFactories.register(ModBlocks.AVATAR_BLOCK_ENTITY, AvatarBlockEntityRenderer::new);
        BlockEntityRendererFactories.register(ModBlocks.MVP_BILLBOARD_ENTITY, MvpBillboardBlockEntityRenderer::new);
        HudRenderCallback.EVENT.register(HypeHudRenderer.get());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ParkourVisualRenderer.get());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(PitVisualRenderer.get());

        openSettingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.hype.open_settings",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "category.hype.general"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            LicenseManager.tickPeriodicVerify();
            while (openSettingsKey.wasPressed()) {
                if (LicenseManager.isActivated() && client.player != null) {
                    client.setScreen(new HypeSettingsScreen(null, false));
                }
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!LicenseManager.isActivated()) return;
            var conn = ConfigManager.get().config().connection;
            if (LiveService.shouldAutoConnectOnJoin(conn, LiveService.get().getState())) {
                LiveService.get().connect();
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            HypeTntVisualHelper.clearCache();
            PitArenaManager.get().clearPopups();
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            LiveService.get().disconnect();
            AvatarTextureCache.clearCache();
            TtsService.get().shutdown();
        });

        HypeMod.LOGGER.info("hype client initialized");
    }
}
