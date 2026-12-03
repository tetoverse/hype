package com.hype.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Asymmetric angled esports-launcher navigation button for the left studio spine.
 * Features a stepped diagonal right-cut silhouette parallel to the studio wing,
 * frame-rate-independent hover glide, glowing left laser rail, chamfered keycap badge,
 * optional subtitle on tall rows, and burst feedback (zero gradients).
 */
public class StudioSpineNavButton extends PressableWidget {
    private final Runnable onPress;
    private Identifier iconTex = null;
    private int accentColor = HypeUiTheme.accentLive();
    private String hotkeyTag = null;
    private String subtitleText = null;
    private String badgeText = null;
    private int badgeBg = 0;
    private int badgeFg = 0;
    private String tooltipText = null;

    private float hoverT = 0f;
    private long pressUntilMs = 0L;
    private long lastNs = 0L;

    public StudioSpineNavButton(int x, int y, int width, int height, Text message, Runnable onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    public StudioSpineNavButton icon(Identifier tex) {
        this.iconTex = tex;
        return this;
    }

    public StudioSpineNavButton accent(int argb) {
        this.accentColor = argb;
        return this;
    }

    public StudioSpineNavButton hotkey(String key) {
        this.hotkeyTag = key;
        return this;
    }

    public StudioSpineNavButton subtitle(String sub) {
        this.subtitleText = sub;
        return this;
    }

    public StudioSpineNavButton badge(String text, int bgArgb, int fgArgb) {
        this.badgeText = text;
        this.badgeBg = bgArgb;
        this.badgeFg = fgArgb;
        return this;
    }

    public StudioSpineNavButton tooltip(String tip) {
        this.tooltipText = tip;
        return this;
    }

    public String getTooltipText() {
        return tooltipText;
    }

    @Override
    public void onPress() {
        if (!this.active) return;
        this.pressUntilMs = System.currentTimeMillis() + 120L;
        int col = accentColor != 0 ? accentColor : HypeUiTheme.accentWarn();
        HypePixelParticles.spawnBurst(
            HypePixelParticles.CHANNEL_UI,
            getX() + Math.min(24, getWidth() * 0.25),
            getY() + getHeight() * 0.5,
            10,
            new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()},
            18.0, 56.0, 28.0, 0.42,
            HypePixelParticles.Shape.SPARK
        );
        if (onPress != null) onPress.run();
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long nowNs = System.nanoTime();
        double dt = lastNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastNs) / 1_000_000_000.0));
        lastNs = nowNs;

        boolean hov = this.active && (this.isHovered() || this.isFocused());
        float target = hov ? 1f : 0f;
        hoverT += (target - hoverT) * (float) Math.min(1.0, dt * 16.0);

        int accent = accentColor != 0 ? accentColor : HypeUiTheme.accentLive();
        long nowMs = System.currentTimeMillis();
        boolean pressed = pressUntilMs > nowMs;
        int slidePx = Math.round(hoverT * 5f) + (pressed ? 1 : 0);

        int x = getX() + slidePx;
        int y = getY();
        int w = Math.max(24, getWidth() - 6);
        int h = getHeight();

        int bg = !this.active ? 0xFF14151B : (pressed ? 0xFF232533 : (hov ? HypeUiTheme.panelRaised() : 0xEB13141C));
        int bd = !this.active ? 0xFF22232D : (hov ? accent : HypeUiTheme.border());

        // Stepped diagonal right-cut polygon silhouette parallel to the left studio wing
        int stepH = Math.max(4, h / 4);
        int topCut = 0;
        int botCut = Math.min(5, Math.max(2, h / 5));
        for (int ry = 0; ry < h; ry += stepH) {
            int ry1 = Math.min(h, ry + stepH);
            float t = ry / Math.max(1f, (float) h);
            int inset = Math.round(topCut + (botCut - topCut) * t);
            int rx1 = x + w - inset;
            // Drop shadow + matte fill
            ctx.fill(x + 1, y + ry + 1, rx1 + 1, y + ry1 + 1, 0x66040407);
            ctx.fill(x, y + ry, rx1, y + ry1, bg);
            // Stepped right border bevel
            ctx.fill(rx1 - 1, y + ry, rx1, y + ry1, bd);
        }
        // Top, bottom, and left borders
        ctx.fill(x, y, x + w - topCut, y + 1, bd);
        ctx.fill(x, y + h - 1, x + w - botCut, y + h, bd);
        ctx.fill(x, y, x + 1, y + h, bd);
        if (hov && w > 12) {
            ctx.fill(x + 2, y + 1, x + w - topCut - 2, y + 2, 0x26FFFFFF);
        }

        // Glowing left laser bar
        int barW = hov ? 3 : 2;
        ctx.fill(x, y + 1, x + barW, y + h - 1, this.active ? (hov ? accent : HypeUiTheme.withAlpha(accent, 0.72f)) : 0xFF333542);
        if (hov) {
            HypeUiTheme.drawHeaderSweepGlint(ctx, x + 3, y + 1, Math.max(8, w - 10), Math.max(4, h - 2), nowMs * 2L);
        }

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        if (tr == null) return;

        // Right-side hotkey keycap + optional count badge
        int rightEdge = x + w - botCut - 5;
        if (hotkeyTag != null && !hotkeyTag.isBlank() && w >= 92) {
            int kw = Math.max(13, tr.getWidth(hotkeyTag) + 6);
            int kx = rightEdge - kw;
            int ky = y + (h - 11) / 2;
            HypeUiTheme.drawChamferedRect(ctx, kx, ky, kw, 11, 1, hov ? 0xFF1D202C : 0xFF101118);
            HypeUiTheme.drawChamferedBorder(ctx, kx, ky, kw, 11, 1, hov ? accent : HypeUiTheme.border());
            ctx.drawText(tr, hotkeyTag, kx + (kw - tr.getWidth(hotkeyTag)) / 2, ky + 2, hov ? accent : 0xFF7B7F94, false);
            rightEdge = kx - 4;
        }

        if (badgeText != null && !badgeText.isBlank() && rightEdge - x > 68) {
            int bw = tr.getWidth(badgeText) + 8;
            int bx = rightEdge - bw;
            int by = y + (h - 11) / 2;
            int bFill = badgeBg != 0 ? badgeBg : 0xFF28181D;
            int bText = badgeFg != 0 ? badgeFg : HypeUiTheme.textPrimary();
            HypeUiTheme.drawChamferedRect(ctx, bx, by, bw, 11, 1, bFill);
            HypeUiTheme.drawChamferedBorder(ctx, bx, by, bw, 11, 1, HypeUiTheme.border());
            ctx.drawText(tr, badgeText, bx + 4, by + 2, bText, false);
            rightEdge = bx - 4;
        }

        // Left icon
        int tx = x + 7;
        if (iconTex != null && w >= 48) {
            int iy = y + (h - 8) / 2;
            HypeUiTheme.drawIcon16(ctx, iconTex, tx, iy, 8, 8);
            tx += 12;
        }

        int maxTextW = Math.max(16, rightEdge - tx);
        String raw = this.getMessage().getString();
        String titleShown = tr.getWidth(raw) <= maxTextW
            ? raw
            : tr.trimToWidth(raw, Math.max(4, maxTextW - 6)) + "..";

        boolean showSub = subtitleText != null && !subtitleText.isBlank() && h >= 26 && maxTextW >= 54;
        int titleCol = !this.active ? 0xFF555666 : (hov ? 0xFFF8F8FA : HypeUiTheme.textPrimary());
        if (showSub) {
            ctx.drawText(tr, titleShown, tx, y + 4, titleCol, false);
            String subShown = tr.getWidth(subtitleText) <= maxTextW
                ? subtitleText
                : tr.trimToWidth(subtitleText, Math.max(4, maxTextW - 6)) + "..";
            ctx.drawText(tr, subShown, tx, y + h - 10, hov ? accent : 0xFF7B7E92, false);
        } else {
            ctx.drawText(tr, titleShown, tx, y + (h - 8) / 2, titleCol, false);
        }
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        this.appendDefaultNarrations(builder);
    }
}
