package com.hype.client.ui;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import net.minecraft.client.gui.DrawContext;

/**
 * Strictly flat, anti-AI-slop palette and drawing primitives.
 * Zero gradients, zero neon glow, crisp 1px borders.
 */
public final class HypeUiTheme {
    private HypeUiTheme() {}

    public static HypeConfig.HudConfig hud() {
        return ConfigManager.get().config().hud;
    }

    public static int parseHex(String hex, int fallbackRgb) {
        if (hex == null || hex.isBlank()) return 0xFF000000 | fallbackRgb;
        String clean = hex.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        try {
            if (clean.length() == 6) {
                return 0xFF000000 | Integer.parseInt(clean, 16);
            }
            if (clean.length() == 8) {
                return (int) Long.parseLong(clean, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return 0xFF000000 | fallbackRgb;
    }

    public static int withAlpha(int argb, float opacity) {
        int a = Math.max(0, Math.min(255, Math.round(opacity * 255f)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static int bg() {
        return parseHex(hud().bgColor, 0x141417);
    }

    public static int panel() {
        return parseHex(hud().panelColor, 0x1B1B1F);
    }

    public static int panelRaised() {
        return 0xFF232329;
    }

    public static int border() {
        return parseHex(hud().borderColor, 0x2E2E36);
    }

    public static int textPrimary() {
        return parseHex(hud().textPrimary, 0xF0F0F2);
    }

    public static int textSecondary() {
        return parseHex(hud().textSecondary, 0x9E9EA8);
    }

    public static int accentLive() {
        return parseHex(hud().accentLive, 0xC94040);
    }

    public static int accentPositive() {
        return parseHex(hud().accentPositive, 0x3FA363);
    }

    public static int accentWarn() {
        return parseHex(hud().accentWarn, 0xC9923A);
    }

    public static void drawPanel(DrawContext ctx, int x, int y, int w, int h, int bgArgb, int borderArgb) {
        ctx.fill(x, y, x + w, y + h, bgArgb);
        drawBorder(ctx, x, y, w, h, borderArgb);
    }

    public static void drawBorder(DrawContext ctx, int x, int y, int w, int h, int borderArgb) {
        ctx.fill(x, y, x + w, y + 1, borderArgb);
        ctx.fill(x, y + h - 1, x + w, y + h, borderArgb);
        ctx.fill(x, y + 1, x + 1, y + h - 1, borderArgb);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, borderArgb);
    }

    public static void drawFlatBar(DrawContext ctx, int x, int y, int w, int h, double progress, int trackColor, int fillColor, int borderColor) {
        ctx.fill(x, y, x + w, y + h, trackColor);
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        int fillW = (int) Math.round((w - 2) * clamped);
        if (fillW > 0) {
            ctx.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, fillColor);
        }
        drawBorder(ctx, x, y, w, h, borderColor);
    }
}
