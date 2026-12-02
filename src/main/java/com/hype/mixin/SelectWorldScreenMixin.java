package com.hype.mixin;

import com.hype.client.ui.HypeWorldListBadgeHelper;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Refreshes cached world-mode badge metadata whenever SelectWorldScreen opens.
 */
@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {
    @Inject(method = "init", at = @At("HEAD"))
    private void hype$refreshWorldBadgeCache(CallbackInfo ci) {
        HypeWorldListBadgeHelper.invalidateCache();
    }
}
