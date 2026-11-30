package com.hype.mixin;

import com.hype.client.ui.TitleScreenStudioHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the Mojang loading splash backdrop & split logo with obsidian matte dark + centered ||hype wordmark.
 */
@Mixin(SplashOverlay.class)
public abstract class SplashOverlayMixin {
    @Shadow
    @Mutable
    @Final
    private static int MOJANG_RED;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void hype$studioSplashBg(CallbackInfo ci) {
        MOJANG_RED = 0xFF101014;
    }

    @Redirect(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTexture(Lnet/minecraft/util/Identifier;IIIIFFIIII)V"
        )
    )
    private void hype$replaceSplashLogo(
        DrawContext context, Identifier texture,
        int x, int y, int width, int height,
        float u, float v, int regionWidth, int regionHeight,
        int textureWidth, int textureHeight
    ) {
        // Only draw our unified wordmark on the first half call (v == 0.0f); skip the second split pass.
        if (v == 0.0f) {
            TitleScreenStudioHelper.renderSplashWordmark(context);
        }
    }
}
