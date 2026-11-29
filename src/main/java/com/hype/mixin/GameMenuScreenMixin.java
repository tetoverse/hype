package com.hype.mixin;

import com.hype.client.ui.HypeSettingsScreen;
import com.hype.i18n.HypeText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a clean `hype settings` button to the ESC pause menu.
 */
@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
    protected GameMenuScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "initWidgets", at = @At("TAIL"))
    private void hype$addPauseButton(CallbackInfo ci) {
        int maxY = 0;
        for (var child : this.children()) {
            if (child instanceof ClickableWidget cw) {
                int bottom = cw.getY() + cw.getHeight();
                if (bottom > maxY) {
                    maxY = bottom;
                }
            }
        }
        int bw = 204;
        int bh = 20;
        int bx = (this.width - bw) / 2;
        int by = Math.min(this.height - 26, maxY + 8);
        if (maxY == 0) {
            by = this.height / 4 + 128;
        }
        this.addDrawableChild(
            ButtonWidget.builder(Text.literal(HypeText.get("settings.button")), btn ->
                MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(this, true))
            ).dimensions(bx, by, bw, bh).build()
        );
    }
}
