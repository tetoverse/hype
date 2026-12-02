package com.hype.mixin;

import com.hype.client.ui.HypeVanillaHudChromeHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Styles the chat input bar with the flat matte studio border and crimson left rail.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    protected ChatScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void hype$renderChatBarFrame(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HypeVanillaHudChromeHelper.renderChatInputFrame(ctx, this.width, this.height);
    }
}
