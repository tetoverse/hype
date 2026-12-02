package com.hype.mixin;

import com.hype.client.ui.HypeContainerTextHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tracks when a vanilla container (HandledScreen) is actively rendering so dark-on-dark
 * 0x404040 titles automatically brighten against matte #1A1A20 surfaces.
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void hype$enterDarkContainerPass(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HypeContainerTextHelper.beginDarkContainerPass();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void hype$exitDarkContainerPass(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HypeContainerTextHelper.endDarkContainerPass();
    }
}
