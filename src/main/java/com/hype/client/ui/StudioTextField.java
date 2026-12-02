package com.hype.client.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/**
 * Flat matte studio text field wrapping vanilla TextFieldWidget with crisp 1px borders,
 * hover feedback, and a left focus accent rail.
 */
public class StudioTextField extends TextFieldWidget {
    private int focusAccent = HypeUiTheme.accentWarn();

    public StudioTextField(TextRenderer textRenderer, int x, int y, int width, int height, Text text) {
        super(textRenderer, x, y, width, height, text);
    }

    public StudioTextField focusAccent(int argb) {
        this.focusAccent = argb;
        return this;
    }

    @Override
    public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderWidget(ctx, mouseX, mouseY, delta);
        if (!this.visible) return;
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        int border = !this.active
            ? 0xFF22222A
            : (this.isFocused() ? focusAccent : (this.isHovered() ? 0xFF525262 : HypeUiTheme.border()));
        // Chamfered 2px pixel-corner studio frame + top hairline + animated left focus rail
        HypeUiTheme.drawChamferedBorder(ctx, x, y, w, h, 2, border);
        if (w > 6) {
            ctx.fill(x + 2, y + 1, x + w - 2, y + 2, this.isFocused() ? HypeUiTheme.withAlpha(focusAccent, 0.25f) : 0x16FFFFFF);
        }
        if (this.isFocused() && h > 4) {
            boolean pulse = ((System.currentTimeMillis() / 320L) & 1L) == 0L;
            ctx.fill(x, y + 2, x + 2, y + h - 2, focusAccent);
            if (pulse) {
                ctx.fill(x + 1, y + 3, x + 2, y + h - 3, 0x99FFF8FA);
            }
        }
    }
}
