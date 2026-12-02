package com.hype.mixin;

import com.hype.client.ui.HypeContainerTextHelper;
import net.minecraft.client.gui.DrawContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Adjusts 0x404040 container text ink to legible matte off-white when inside HandledScreen renders.
 */
@Mixin(DrawContext.class)
public abstract class DrawContextMixin {
    @ModifyVariable(
        method = {
            "drawText(Lnet/minecraft/client/font/TextRenderer;Ljava/lang/String;IIIZ)I",
            "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/OrderedText;IIIZ)I",
            "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;IIIZ)I"
        },
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 2
    )
    private int hype$remapContainerDarkGrayText(int color) {
        return HypeContainerTextHelper.remapTextColor(color, false);
    }
}
