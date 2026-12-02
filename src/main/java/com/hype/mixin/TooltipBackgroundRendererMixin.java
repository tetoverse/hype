package com.hype.mixin;

import com.hype.client.ui.HypeTooltipStyleHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipBackgroundRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla's purple gradient tooltip border/background with flat matte studio chrome.
 */
@Mixin(TooltipBackgroundRenderer.class)
public final class TooltipBackgroundRendererMixin {
    private TooltipBackgroundRendererMixin() {}

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private static void hype$renderMatteTooltip(DrawContext ctx, int x, int y, int width, int height, int z, CallbackInfo ci) {
        if (HypeTooltipStyleHelper.renderMatteTooltip(ctx, x, y, width, height, z)) {
            ci.cancel();
        }
    }
}
