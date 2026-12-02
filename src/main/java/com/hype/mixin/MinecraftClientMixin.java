package com.hype.mixin;

import com.hype.config.ConfigManager;
import com.hype.license.LicenseManager;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes right-click itemUseCooldown when studio fast-place is enabled so holding RMB places blocks continuously.
 */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Shadow
    private int itemUseCooldown;

    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void hype$fastPlaceZeroCooldown(CallbackInfo ci) {
        if (LicenseManager.isActivated() && ConfigManager.get().config().system.fastPlaceEnabled) {
            this.itemUseCooldown = 0;
        }
    }
}
