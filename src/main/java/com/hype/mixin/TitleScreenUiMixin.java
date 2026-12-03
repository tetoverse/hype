package com.hype.mixin;

import com.hype.client.ui.HypeTitleScreen;
import com.hype.client.ui.TitleScreenStudioHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SplashTextRenderer;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects vanilla TitleScreen to the custom pixel-studio HypeTitleScreen broadcast hub
 * when studio menus and license activation are active, while keeping a resize-safe classic
 * vanilla escape hatch with studio backdrop, settings, and return-to-studio controls.
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenUiMixin extends Screen {
    @Shadow
    @Nullable
    private SplashTextRenderer splashText;

    protected TitleScreenUiMixin(Text title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void hype$redirectToStudioTitle(CallbackInfo ci) {
        if (HypeTitleScreen.tryRedirectFromVanilla((TitleScreen) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void hype$hideSplashOverLogo(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (TitleScreenStudioHelper.isCustomThemeEnabled()) {
            this.splashText = null;
        }
    }

    @Inject(method = "renderPanoramaBackground", at = @At("HEAD"), cancellable = true)
    private void hype$renderStudioBackdrop(DrawContext ctx, float delta, CallbackInfo ci) {
        if (TitleScreenStudioHelper.isCustomThemeEnabled()) {
            TitleScreenStudioHelper.renderBackdrop(ctx, this.width, this.height, this.textRenderer);
            ci.cancel();
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void hype$addTitleSettingsButton(CallbackInfo ci) {
        this.addDrawableChild(TitleScreenStudioHelper.createTitleSettingsButton(this, this.width));
        var studioBtn = TitleScreenStudioHelper.createReturnToStudioButton(this.width);
        if (studioBtn != null) {
            this.addDrawableChild(studioBtn);
        } else {
            var resumeBtn = TitleScreenStudioHelper.createResumeLastWorldButton(this, this.width);
            if (resumeBtn != null) {
                this.addDrawableChild(resumeBtn);
            }
        }
    }
}
