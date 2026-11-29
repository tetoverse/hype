package com.hype.mixin;

import com.hype.client.ui.ActivationScreen;
import com.hype.license.LicenseManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Enforces mandatory activation before accessing Minecraft menus.
 */
@Mixin(MinecraftClient.class)
public abstract class TitleScreenMixin {
    @Shadow
    public abstract void setScreen(@Nullable Screen screen);

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void hype$enforceActivation(@Nullable Screen screen, CallbackInfo ci) {
        if (!LicenseManager.isActivated() && screen != null && !(screen instanceof ActivationScreen)) {
            ci.cancel();
            this.setScreen(new ActivationScreen());
        }
    }
}
