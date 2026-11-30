package com.hype.mixin;

import com.hype.client.ui.TitleScreenStudioHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.LogoDrawer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the vanilla Minecraft title logo with the crisp ||hype wordmark when studio menu theme is active.
 */
@Mixin(LogoDrawer.class)
public abstract class LogoDrawerMixin {
    @Inject(method = "draw(Lnet/minecraft/client/gui/DrawContext;IFI)V", at = @At("HEAD"), cancellable = true)
    private void hype$drawWordmark(DrawContext context, int screenWidth, float alpha, int y, CallbackInfo ci) {
        if (TitleScreenStudioHelper.isCustomThemeEnabled()) {
            TitleScreenStudioHelper.renderTitleWordmarkLogo(context, screenWidth, alpha, y);
            ci.cancel();
        }
    }
}
