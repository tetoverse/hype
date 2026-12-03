package com.hype.mixin;

import com.hype.client.ui.HypeWorldListBadgeHelper;
import com.hype.client.ui.HypeWorldsScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects Vanilla SelectWorldScreen to hype's pixel-studio HypeWorldsScreen hub
 * when studio theme and activation are active, while keeping cache invalidation.
 */
@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {
    @Shadow
    @Final
    protected Screen parent;

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void hype$refreshWorldBadgeCache(CallbackInfo ci) {
        HypeWorldListBadgeHelper.invalidateCache();
        if (HypeWorldsScreen.tryRedirectFromVanilla((SelectWorldScreen) (Object) this, this.parent)) {
            ci.cancel();
        }
    }
}
