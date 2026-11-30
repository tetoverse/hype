package com.hype.mixin;

import com.hype.client.ui.TitleScreenStudioHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a clean `hype settings` button and studio status badge to the ESC pause menu.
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
        int by = maxY == 0 ? (this.height / 4 + 128) : (maxY + 8);

        boolean collides = (by + bh) > (this.height - 6);
        if (!collides) {
            for (var child : this.children()) {
                if (child instanceof ClickableWidget cw) {
                    boolean overlapX = bx < cw.getX() + cw.getWidth() + 2 && bx + bw + 2 > cw.getX();
                    boolean overlapY = by < cw.getY() + cw.getHeight() + 2 && by + bh + 2 > cw.getY();
                    if (overlapX && overlapY) {
                        collides = true;
                        break;
                    }
                }
            }
        }
        if (collides) {
            bw = 104;
            bx = Math.max(8, this.width - bw - 8);
            by = 8;
        }

        this.addDrawableChild(TitleScreenStudioHelper.createPauseSettingsButton(this, bx, by, bw, bh));
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void hype$renderPauseStudioHeader(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        TitleScreenStudioHelper.renderPauseHeader(ctx, this.width, this.textRenderer);
    }
}
