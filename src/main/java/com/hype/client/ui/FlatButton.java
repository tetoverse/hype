package com.hype.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;

import java.util.function.Supplier;

/**
 * Clean flat matte button without vanilla textures, gradients, or glow.
 */
public class FlatButton extends PressableWidget {
    private final Runnable onPress;
    private final Supplier<Boolean> selectedSupplier;
    private int accentBorder = 0;

    public FlatButton(int x, int y, int width, int height, Text message, Runnable onPress) {
        this(x, y, width, height, message, onPress, () -> false);
    }

    public FlatButton(int x, int y, int width, int height, Text message, Runnable onPress, Supplier<Boolean> selectedSupplier) {
        super(x, y, width, height, message);
        this.onPress = onPress;
        this.selectedSupplier = selectedSupplier;
    }

    public FlatButton accent(int argb) {
        this.accentBorder = argb;
        return this;
    }

    @Override
    public void onPress() {
        if (this.active && this.onPress != null) {
            this.onPress.run();
        }
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        boolean selected = selectedSupplier != null && Boolean.TRUE.equals(selectedSupplier.get());
        int bg;
        if (!this.active) {
            bg = 0xFF16161A;
        } else if (selected) {
            bg = 0xFF282830;
        } else if (this.isHovered()) {
            bg = HypeUiTheme.panelRaised();
        } else {
            bg = HypeUiTheme.panel();
        }

        int border = accentBorder != 0
            ? accentBorder
            : (selected || this.isHovered() ? 0xFF4A4A56 : HypeUiTheme.border());

        HypeUiTheme.drawPanel(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);

        int textColor = !this.active
            ? 0xFF62626E
            : (selected ? HypeUiTheme.textPrimary() : (this.isHovered() ? HypeUiTheme.textPrimary() : 0xFFD6D6DC));

        var tr = MinecraftClient.getInstance().textRenderer;
        int maxTextW = Math.max(8, getWidth() - 8);
        String raw = getMessage().getString();
        String shown = tr.getWidth(raw) <= maxTextW
            ? raw
            : tr.trimToWidth(raw, Math.max(4, getWidth() - 14)) + "..";
        int tw = tr.getWidth(shown);
        int tx = getX() + Math.max(4, (getWidth() - tw) / 2);
        int ty = getY() + (getHeight() - 8) / 2;
        ctx.drawText(tr, shown, tx, ty, textColor, false);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        this.appendDefaultNarrations(builder);
    }
}
