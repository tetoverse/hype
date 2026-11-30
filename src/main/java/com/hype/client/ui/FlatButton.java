package com.hype.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.function.Supplier;

/**
 * Clean flat matte button with subtle top highlight, optional left accent rail, and optional 8x8 icon.
 */
public class FlatButton extends PressableWidget {
    private final Runnable onPress;
    private final Supplier<Boolean> selectedSupplier;
    private int accentBorder = 0;
    private Identifier iconTex = null;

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

    public FlatButton icon(Identifier tex) {
        this.iconTex = tex;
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
            bg = 0xFF15151A;
        } else if (selected) {
            bg = 0xFF282832;
        } else if (this.isHovered()) {
            bg = HypeUiTheme.panelRaised();
        } else {
            bg = HypeUiTheme.panel();
        }

        int border = accentBorder != 0
            ? accentBorder
            : (selected || this.isHovered() ? 0xFF525260 : HypeUiTheme.border());

        HypeUiTheme.drawPanel(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);
        if (this.active && getWidth() > 4 && getHeight() > 4) {
            ctx.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + 2, 0x16FFFFFF);
        }
        if ((selected || accentBorder != 0) && getHeight() > 2) {
            int rail = accentBorder != 0 ? accentBorder : HypeUiTheme.accentLive();
            ctx.fill(getX(), getY(), getX() + 2, getY() + getHeight(), rail);
        }

        int textColor = !this.active
            ? 0xFF62626E
            : (selected ? HypeUiTheme.textPrimary() : (this.isHovered() ? HypeUiTheme.textPrimary() : 0xFFD6D6DC));

        var tr = MinecraftClient.getInstance().textRenderer;
        int iconPad = (iconTex != null && getWidth() >= 48) ? 12 : 0;
        if (iconPad > 0) {
            int iy = getY() + (getHeight() - 8) / 2;
            ctx.drawTexture(iconTex, getX() + 6, iy, 8, 8, 0, 0, 16, 16, 16, 16);
        }

        int maxTextW = Math.max(8, getWidth() - 8 - iconPad);
        String raw = getMessage().getString();
        String shown = tr.getWidth(raw) <= maxTextW
            ? raw
            : tr.trimToWidth(raw, Math.max(4, maxTextW - 6)) + "..";
        int tw = tr.getWidth(shown);
        int tx = iconPad > 0
            ? (getX() + 6 + iconPad)
            : (getX() + Math.max(4, (getWidth() - tw) / 2));
        int ty = getY() + (getHeight() - 8) / 2;
        ctx.drawText(tr, shown, tx, ty, textColor, false);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        this.appendDefaultNarrations(builder);
    }
}
