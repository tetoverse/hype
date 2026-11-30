package com.hype.mixin;

import com.hype.client.ui.TitleScreenStudioHelper;
import net.minecraft.client.util.Icons;
import net.minecraft.resource.InputSupplier;
import net.minecraft.resource.ResourcePack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.InputStream;
import java.util.List;

/**
 * Supplies hype's multi-resolution 'h' emblem icons to Minecraft's GLFW window/taskbar icon setter.
 */
@Mixin(Icons.class)
public abstract class IconsMixin {
    @Inject(method = "getIcons", at = @At("HEAD"), cancellable = true)
    private void hype$provideWindowIcons(ResourcePack resourcePack, CallbackInfoReturnable<List<InputSupplier<InputStream>>> cir) {
        List<InputSupplier<InputStream>> icons = TitleScreenStudioHelper.getWindowIcons();
        if (icons != null && !icons.isEmpty()) {
            cir.setReturnValue(icons);
        }
    }
}
