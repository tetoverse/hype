package com.hype.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.function.Supplier;

/**
 * Clean flat matte button with subtle top highlight, bottom bevel shadow,
 * optional left accent rail, optional 8x8 icon, right badge, and hover tooltip.
 */
public class FlatButton extends PressableWidget {
    private final Runnable onPress;
    private final Supplier<Boolean> selectedSupplier;
    private int accentBorder = 0;
    private Identifier iconTex = null;
    private String badgeText = null;
    private int badgeBg = 0xFF282834;
    private int badgeTextCol = 0xFFF0F0F2;
    private String tooltipText = null;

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

    public FlatButton badge(String text, int bgCol, int textCol) {
        this.badgeText = text;
        this.badgeBg = bgCol;
        this.badgeTextCol = textCol;
        return this;
    }

    public FlatButton tooltip(String text) {
        this.tooltipText = text;
        return this;
    }

    public String getTooltipText() {
        return tooltipText;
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
            bg = 0xFF131318;
        } else if (selected) {
            bg = 0xFF282834;
        } else if (this.isHovered()) {
            bg = HypeUiTheme.panelRaised();
        } else {
            bg = HypeUiTheme.panel();
        }

        int border = !this.active
            ? 0xFF22222A
            : (accentBorder != 0
                ? accentBorder
                : (selected || this.isHovered() ? 0xFF565666 : HypeUiTheme.border()));

        HypeUiTheme.drawPanel(ctx, getX(), getY(), getWidth(), getHeight(), bg, border);
        if (this.active && getWidth() > 4 && getHeight() > 4) {
            ctx.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + 2, selected ? 0x24FFFFFF : 0x16FFFFFF);
            ctx.fill(getX() + 1, getY() + getHeight() - 2, getX() + getWidth() - 1, getY() + getHeight() - 1, 0x26000000);
        }
        if ((selected || accentBorder != 0) && getHeight() > 2) {
            int rail = !this.active ? 0xFF3A3A46 : (accentBorder != 0 ? accentBorder : HypeUiTheme.accentLive());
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

        int badgePad = 0;
        if (badgeText != null && !badgeText.isBlank() && getWidth() >= 68 && getHeight() >= 14) {
            int bw = tr.getWidth(badgeText) + 6;
            if (bw + 24 + iconPad < getWidth()) {
                int bx = getX() + getWidth() - bw - 4;
                int by = getY() + (getHeight() - 10) / 2;
                HypeUiTheme.drawPanel(ctx, bx, by, bw, 10, badgeBg, border);
                ctx.drawText(tr, badgeText, bx + 3, by + 1, badgeTextCol, false);
                badgePad = bw + 6;
            }
        }

        int maxTextW = Math.max(8, getWidth() - 8 - iconPad - badgePad);
        String raw = getMessage().getString();
        String shown = tr.getWidth(raw) <= maxTextW
            ? raw
            : tr.trimToWidth(raw, Math.max(4, maxTextW - 6)) + "..";
        int tw = tr.getWidth(shown);
        int tx = iconPad > 0
            ? (getX() + 6 + iconPad)
            : (getX() + Math.max(4, (getWidth() - badgePad - tw) / 2));
        int ty = getY() + (getHeight() - 8) / 2;
        ctx.drawText(tr, shown, tx, ty, textColor, false);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        this.appendDefaultNarrations(builder);
    }
}
