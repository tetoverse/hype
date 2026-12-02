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
        HypeUiTheme.drawBorder(ctx, x, y, w, h, border);
        if (this.isFocused() && h > 2) {
            ctx.fill(x, y, x + 2, y + h, focusAccent);
        }
    }
}
