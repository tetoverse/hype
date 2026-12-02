package com.hype.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.function.Supplier;

/**
 * Pixel-chamfered matte button with hover/press depth animation, glint sweep,
 * click particle burst, optional left accent rail, 8x8 icon, right badge, and hover tooltip.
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
    private float hoverAnim = 0f;
    private long pressUntilMs = 0L;
    private long lastRenderNs = 0L;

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
        if (this.active) {
            this.pressUntilMs = System.currentTimeMillis() + 120L;
            int burstCol = accentBorder != 0 ? accentBorder : HypeUiTheme.accentWarn();
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI,
                getX() + getWidth() * 0.5,
                getY() + getHeight() * 0.5,
                Math.max(10, Math.min(22, getHeight() + 4)),
                burstCol,
                6,
                new int[]{burstCol, HypeUiTheme.textPrimary(), HypeUiTheme.accentPositive()},
                0.42
            );
            if (this.onPress != null) {
                this.onPress.run();
            }
        }
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long nowNs = System.nanoTime();
        double dt = lastRenderNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastRenderNs) / 1_000_000_000.0));
        lastRenderNs = nowNs;

        boolean selected = selectedSupplier != null && Boolean.TRUE.equals(selectedSupplier.get());
        boolean hovered = this.active && this.isHovered();
        float targetHover = hovered ? 1f : 0f;
        hoverAnim += (targetHover - hoverAnim) * (float) Math.min(1.0, dt * 14.0);

        long nowMs = System.currentTimeMillis();
        boolean pressed = nowMs < pressUntilMs;
        int yOff = pressed ? 1 : 0;
        int x = getX();
        int y = getY() + yOff;
        int w = getWidth();
        int h = getHeight();
        int cut = h >= 16 ? 2 : 1;

        int bg;
        if (!this.active) {
            bg = 0xFF131318;
        } else if (selected) {
            bg = 0xFF282834;
        } else if (hovered || hoverAnim > 0.45f) {
            bg = HypeUiTheme.panelRaised();
        } else {
            bg = HypeUiTheme.panel();
        }

        int border = !this.active
            ? 0xFF22222A
            : (accentBorder != 0
                ? accentBorder
                : (selected || hovered ? 0xFF626276 : HypeUiTheme.border()));

        // Subtle pixel drop shadow when not pressed
        if (!pressed && w > 6 && h > 6) {
            HypeUiTheme.drawChamferedRect(ctx, x + 1, y + 1, w, h, cut, 0x88050508);
        }
        HypeUiTheme.drawChamferedRect(ctx, x, y, w, h, cut, bg);
        HypeUiTheme.drawChamferedBorder(ctx, x, y, w, h, cut, border);

        if (this.active && w > cut * 2 + 4 && h > 6) {
            ctx.fill(x + cut + 1, y + 1, x + w - cut - 1, y + 2, selected || hovered ? 0x2CFFFFFF : 0x16FFFFFF);
            ctx.fill(x + cut + 1, y + h - 2, x + w - cut - 1, y + h - 1, 0x2A000000);
        }
        if ((selected || hovered) && this.active && w >= 24 && h >= 12) {
            HypeUiTheme.drawHeaderSweepGlint(ctx, x + cut, y + 1, w - cut * 2, h - 2, nowMs);
            if (hovered && w >= 36 && h >= 14) {
                int bracketCol = accentBorder != 0 ? accentBorder : 0xFFF4F4F6;
                ctx.fill(x + w - 6, y + 1, x + w - 2, y + 2, bracketCol);
                ctx.fill(x + w - 2, y + 2, x + w - 1, y + 5, bracketCol);
                ctx.fill(x + w - 6, y + h - 2, x + w - 2, y + h - 1, bracketCol);
                ctx.fill(x + w - 2, y + h - 5, x + w - 1, y + h - 2, bracketCol);
            }
        }
        if ((selected || accentBorder != 0) && h > cut * 2 + 2) {
            int rail = !this.active ? 0xFF3A3A46 : (accentBorder != 0 ? accentBorder : HypeUiTheme.accentLive());
            ctx.fill(x, y + cut, x + 2, y + h - cut, rail);
        }

        int textColor = !this.active
            ? 0xFF62626E
            : (selected ? HypeUiTheme.textPrimary() : (hovered ? HypeUiTheme.textPrimary() : 0xFFD6D6DC));

        var tr = MinecraftClient.getInstance().textRenderer;
        int iconPad = (iconTex != null && w >= 48) ? 12 : 0;
        if (iconPad > 0) {
            int iy = y + (h - 8) / 2;
            ctx.drawTexture(iconTex, x + 6, iy, 8, 8, 0, 0, 16, 16, 16, 16);
        }

        int badgePad = 0;
        if (badgeText != null && !badgeText.isBlank() && w >= 68 && h >= 14) {
            int bw = tr.getWidth(badgeText) + 6;
            if (bw + 24 + iconPad < w) {
                int bx = x + w - bw - 4;
                int by = y + (h - 10) / 2;
                HypeUiTheme.drawChamferedRect(ctx, bx, by, bw, 10, 1, badgeBg);
                HypeUiTheme.drawChamferedBorder(ctx, bx, by, bw, 10, 1, border);
                ctx.drawText(tr, badgeText, bx + 3, by + 1, badgeTextCol, false);
                badgePad = bw + 6;
            }
        }

        int maxTextW = Math.max(8, w - 8 - iconPad - badgePad);
        String raw = getMessage().getString();
        String shown = tr.getWidth(raw) <= maxTextW
            ? raw
            : tr.trimToWidth(raw, Math.max(4, maxTextW - 6)) + "..";
        int tw = tr.getWidth(shown);
        int tx = iconPad > 0
            ? (x + 6 + iconPad)
            : (x + Math.max(4, (w - badgePad - tw) / 2));
        int ty = y + (h - 8) / 2;
        ctx.drawText(tr, shown, tx, ty, textColor, false);
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        this.appendDefaultNarrations(builder);
    }
}
