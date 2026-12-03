package com.hype.client.ui;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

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

    /**
     * Draws a crisp alpha-blended texture/icon safely after ctx.fill() calls (which disable GL blend).
     */
    public static void drawIcon(DrawContext ctx, Identifier tex, int x, int y, int w, int h, int texW, int texH) {
        if (ctx == null || tex == null || w <= 0 || h <= 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(tex, x, y, w, h, 0, 0, texW, texH, texW, texH);
        RenderSystem.disableBlend();
    }

    public static void drawIcon16(DrawContext ctx, Identifier tex, int x, int y, int w, int h) {
        drawIcon(ctx, tex, x, y, w, h, 16, 16);
    }

    /**
     * Batches multiple alpha-blended texture region draws under a single GL blend state.
     */
    public static void withAlphaBlend(Runnable action) {
        if (action == null) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            action.run();
        } finally {
            RenderSystem.disableBlend();
        }
    }

    /**
     * Draws a rectangular UV sub-region of a texture assuming the caller already enabled GL blend via withAlphaBlend().
     */
    public static void drawTextureRegionUnblended(
        DrawContext ctx, Identifier tex,
        int x, int y, int w, int h,
        float u, float v, int regionW, int regionH,
        int texW, int texH
    ) {
        if (ctx == null || tex == null || w <= 0 || h <= 0) return;
        ctx.drawTexture(tex, x, y, w, h, u, v, regionW, regionH, texW, texH);
    }

    /**
     * Draws an alpha-blended rectangular UV sub-region of a texture (e.g. skin parts) cleanly after fills.
     */
    public static void drawTextureRegion(
        DrawContext ctx, Identifier tex,
        int x, int y, int w, int h,
        float u, float v, int regionW, int regionH,
        int texW, int texH
    ) {
        if (ctx == null || tex == null || w <= 0 || h <= 0) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(tex, x, y, w, h, u, v, regionW, regionH, texW, texH);
        RenderSystem.disableBlend();
    }

    /**
     * High-performance stepped horizontal pixel sky bands with smooth 2px mid-blend seams
     * and sparse pixel notches (cuts ~1400 per-frame quads down to ~25 quads; zero gradients).
     */
    public static void drawPixelSkyBands(DrawContext ctx, int x, int y, int w, int h, int[] bandColors) {
        if (ctx == null || w <= 0 || h <= 0 || bandColors == null || bandColors.length == 0) return;
        int n = bandColors.length;
        if (n == 1) {
            ctx.fill(x, y, x + w, y + h, bandColors[0]);
            return;
        }
        int prevY = y;
        for (int i = 0; i < n; i++) {
            int nextY = (i == n - 1) ? (y + h) : (y + Math.round(((i + 1) * (float) h) / n));
            if (nextY > prevY) {
                ctx.fill(x, prevY, x + w, nextY, bandColors[i]);
            }
            if (i < n - 1 && nextY - prevY >= 6 && nextY < y + h) {
                int c0 = bandColors[i];
                int c1 = bandColors[i + 1];
                int mid = (0xFF << 24)
                    | (((((c0 >> 16) & 0xFF) + ((c1 >> 16) & 0xFF)) >> 1) << 16)
                    | (((((c0 >> 8) & 0xFF) + ((c1 >> 8) & 0xFF)) >> 1) << 8)
                    | (((c0 & 0xFF) + (c1 & 0xFF)) >> 1);
                ctx.fill(x, nextY - 2, x + w, nextY, mid);
                for (int dx = (i * 12) % 28; dx < w; dx += 28) {
                    int px1 = Math.min(x + w, x + dx + 4);
                    ctx.fill(x + dx, nextY - 3, px1, nextY - 2, mid);
                    ctx.fill(x + dx, nextY, px1, nextY + 1, mid);
                }
            }
            prevY = nextY;
        }
    }

    public static void drawPanel(DrawContext ctx, int x, int y, int w, int h, int bgArgb, int borderArgb) {
        ctx.fill(x, y, x + w, y + h, bgArgb);
        drawBorder(ctx, x, y, w, h, borderArgb);
    }

    /**
     * Pixel-chamfered (octagonal) filled rectangle with stepped integer-pixel corners.
     */
    public static void drawChamferedRect(DrawContext ctx, int x, int y, int w, int h, int cut, int col) {
        if (w <= 0 || h <= 0) return;
        if (cut <= 0 || w < cut * 2 + 2 || h < cut * 2 + 2) {
            ctx.fill(x, y, x + w, y + h, col);
            return;
        }
        for (int r = 0; r < cut; r++) {
            int inset = cut - r;
            ctx.fill(x + inset, y + r, x + w - inset, y + r + 1, col);
            ctx.fill(x + inset, y + h - 1 - r, x + w - inset, y + h - r, col);
        }
        ctx.fill(x, y + cut, x + w, y + h - cut, col);
    }

    /**
     * Crisp 1px pixel-chamfered border matching {@link #drawChamferedRect}.
     */
    public static void drawChamferedBorder(DrawContext ctx, int x, int y, int w, int h, int cut, int col) {
        if (w <= 1 || h <= 1) return;
        if (cut <= 0 || w < cut * 2 + 2 || h < cut * 2 + 2) {
            drawBorder(ctx, x, y, w, h, col);
            return;
        }
        ctx.fill(x + cut, y, x + w - cut, y + 1, col);
        ctx.fill(x + cut, y + h - 1, x + w - cut, y + h, col);
        ctx.fill(x, y + cut, x + 1, y + h - cut, col);
        ctx.fill(x + w - 1, y + cut, x + w, y + h - cut, col);
        for (int r = 1; r < cut; r++) {
            int inset = cut - r;
            ctx.fill(x + inset, y + r, x + inset + 1, y + r + 1, col);
            ctx.fill(x + w - 1 - inset, y + r, x + w - inset, y + r + 1, col);
            ctx.fill(x + inset, y + h - 1 - r, x + inset + 1, y + h - r, col);
            ctx.fill(x + w - 1 - inset, y + h - 1 - r, x + w - inset, y + h - r, col);
        }
    }

    /**
     * Z-layered pixel-chamfered filled rectangle (for tooltips and elevated overlays).
     */
    public static void drawChamferedRectZ(DrawContext ctx, int x, int y, int w, int h, int cut, int z, int col) {
        if (ctx == null || w <= 0 || h <= 0) return;
        if (cut <= 0 || w < cut * 2 + 2 || h < cut * 2 + 2) {
            ctx.fill(x, y, x + w, y + h, z, col);
            return;
        }
        for (int r = 0; r < cut; r++) {
            int inset = cut - r;
            ctx.fill(x + inset, y + r, x + w - inset, y + r + 1, z, col);
            ctx.fill(x + inset, y + h - 1 - r, x + w - inset, y + h - r, z, col);
        }
        ctx.fill(x, y + cut, x + w, y + h - cut, z, col);
    }

    /**
     * Z-layered 1px pixel-chamfered border matching {@link #drawChamferedRectZ}.
     */
    public static void drawChamferedBorderZ(DrawContext ctx, int x, int y, int w, int h, int cut, int z, int col) {
        if (ctx == null || w <= 1 || h <= 1) return;
        if (cut <= 0 || w < cut * 2 + 2 || h < cut * 2 + 2) {
            ctx.fill(x, y, x + w, y + 1, z, col);
            ctx.fill(x, y + h - 1, x + w, y + h, z, col);
            ctx.fill(x, y + 1, x + 1, y + h - 1, z, col);
            ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, z, col);
            return;
        }
        ctx.fill(x + cut, y, x + w - cut, y + 1, z, col);
        ctx.fill(x + cut, y + h - 1, x + w - cut, y + h, z, col);
        ctx.fill(x, y + cut, x + 1, y + h - cut, z, col);
        ctx.fill(x + w - 1, y + cut, x + w, y + h - cut, z, col);
        for (int r = 1; r < cut; r++) {
            int inset = cut - r;
            ctx.fill(x + inset, y + r, x + inset + 1, y + r + 1, z, col);
            ctx.fill(x + w - 1 - inset, y + r, x + w - inset, y + r + 1, z, col);
            ctx.fill(x + inset, y + h - 1 - r, x + inset + 1, y + h - r, z, col);
            ctx.fill(x + w - 1 - inset, y + h - 1 - r, x + w - inset, y + h - r, z, col);
        }
    }

    /**
     * Swallowtail / notched pixel ribbon banner (V-cut stepped pixel ends, zero gradients).
     */
    public static void drawRibbonBanner(DrawContext ctx, int x, int y, int w, int h, int notch, int bgArgb, int borderArgb, int accentArgb) {
        if (w <= 4 || h <= 4) return;
        int n = Math.max(1, Math.min(notch, Math.min(h / 2 - 1, w / 6)));
        double halfSpan = Math.max(1.0, (h - 1) / 2.0);
        // Top & bottom outer dark silhouette
        ctx.fill(x - 1, y - 1, x + w + 1, y, 0xD807070A);
        ctx.fill(x - 1, y + h, x + w + 1, y + h + 1, 0xD807070A);
        for (int row = 0; row < h; row++) {
            int distFromEdge = Math.min(row, h - 1 - row);
            int inset = Math.max(0, (int) Math.round((distFromEdge / halfSpan) * n));
            int rx0 = x + inset;
            int rx1 = x + w - inset;
            if (rx1 <= rx0) continue;
            // Outer dark silhouette
            ctx.fill(rx0 - 1, y + row, rx0, y + row + 1, 0xD807070A);
            ctx.fill(rx1, y + row, rx1 + 1, y + row + 1, 0xD807070A);
            ctx.fill(rx0, y + row, rx1, y + row + 1, bgArgb);
            if (row == 0 || row == h - 1) {
                ctx.fill(rx0, y + row, rx1, y + row + 1, borderArgb);
            } else {
                ctx.fill(rx0, y + row, rx0 + 1, y + row + 1, borderArgb);
                ctx.fill(rx1 - 1, y + row, rx1, y + row + 1, borderArgb);
                if (h >= 6 && row == 1 && rx1 - rx0 > 2) {
                    ctx.fill(rx0 + 1, y + row, rx1 - 1, y + row + 1, 0x24FFFFFF);
                } else if (h >= 6 && row == h - 2 && rx1 - rx0 > 2) {
                    ctx.fill(rx0 + 1, y + row, rx1 - 1, y + row + 1, 0x2E000000);
                }
            }
        }
        if (accentArgb != 0 && h >= 8) {
            ctx.fill(x + n + 2, y + 2, x + n + 4, y + h - 2, accentArgb);
            ctx.fill(x + w - n - 4, y + 2, x + w - n - 2, y + h - 2, accentArgb);
        }
    }

    /**
     * Studio telemetry card: stepped pixel-chamfered silhouette, matte panel fill, 1px pixel bevel border,
     * subtle top-left highlight / bottom-right shadow rim, optional left accent rail and corner studs (zero gradients).
     */
    public static void drawStudioCard(
        DrawContext ctx, int x, int y, int w, int h,
        int bgArgb, int borderArgb, int accentRailArgb, boolean cornerBrackets
    ) {
        int cut = (w >= 28 && h >= 22) ? 3 : ((w >= 14 && h >= 12) ? 2 : 1);
        // Hard stepped pixel drop shadow + outer dark silhouette (authentic MC pixel edge)
        drawChamferedRect(ctx, x - 1, y - 1, w + 2, h + 2, cut + 1, 0xD807070A);
        drawChamferedRect(ctx, x + 1, y + 1, w + 1, h + 1, cut, 0x99040406);
        drawChamferedRect(ctx, x, y, w, h, cut, bgArgb);
        drawChamferedBorder(ctx, x, y, w, h, cut, borderArgb);
        if (w > cut * 2 + 4 && h > cut * 2 + 4) {
            // Crisp top-left inner highlight & bottom-right shadow bevel
            ctx.fill(x + cut + 1, y + 1, x + w - cut - 1, y + 2, 0x26FFFFFF);
            ctx.fill(x + 1, y + cut + 1, x + 2, y + h - cut - 1, 0x16FFFFFF);
            ctx.fill(x + cut + 1, y + h - 2, x + w - cut - 1, y + h - 1, 0x30000000);
        }
        if (accentRailArgb != 0 && w >= 6 && h >= cut * 2 + 4) {
            ctx.fill(x, y + cut, x + 3, y + h - cut, accentRailArgb);
            if (cut >= 2) {
                ctx.fill(x + 1, y + 1, x + 3, y + cut, accentRailArgb);
                ctx.fill(x + 1, y + h - cut, x + 3, y + h - 1, accentRailArgb);
            }
            ctx.fill(x + 3, y + cut, x + 4, y + h - cut, 0x36000000);
        }
        if (cornerBrackets && w >= 18 && h >= 14) {
            int bCol = accentRailArgb != 0 ? accentRailArgb : borderArgb;
            // Stepped pixel brackets & corner rivets
            ctx.fill(x + w - 7, y, x + w - cut, y + 1, bCol);
            ctx.fill(x + w - 1, y + cut, x + w, y + 7, bCol);
            ctx.fill(x + w - 7, y + h - 1, x + w - cut, y + h, bCol);
            ctx.fill(x + w - 1, y + h - 7, x + w, y + h - cut, bCol);
            ctx.fill(x + w - 4, y + 2, x + w - 3, y + 3, 0x77FFFFFF);
            ctx.fill(x + w - 4, y + h - 3, x + w - 3, y + h - 2, 0x55FFFFFF);
        }
    }

    /**
     * Crisp 5x4 pixel-art heart sprite.
     */
    public static void drawPixelHeart(DrawContext ctx, int x, int y, int col) {
        ctx.fill(x + 1, y, x + 2, y + 1, col);
        ctx.fill(x + 3, y, x + 4, y + 1, col);
        ctx.fill(x, y + 1, x + 5, y + 2, col);
        ctx.fill(x + 1, y + 2, x + 4, y + 3, col);
        ctx.fill(x + 2, y + 3, x + 3, y + 4, col);
    }

    /**
     * Crisp 7x5 pixel-art crown sprite with optional center glint.
     */
    public static void drawPixelCrown(DrawContext ctx, int x, int y, int col, int jewelCol) {
        ctx.fill(x, y, x + 1, y + 4, col);
        ctx.fill(x + 3, y, x + 4, y + 4, col);
        ctx.fill(x + 6, y, x + 7, y + 4, col);
        ctx.fill(x + 1, y + 2, x + 6, y + 4, col);
        ctx.fill(x, y + 4, x + 7, y + 5, col);
        ctx.fill(x + 3, y + 2, x + 4, y + 3, jewelCol);
    }

    /**
     * Animated 5x6 pixel flame sprite.
     */
    public static void drawPixelFlame(DrawContext ctx, int x, int y, long nowMs, int outerCol, int coreCol) {
        int frame = (int) ((nowMs / 110L) % 3L);
        int tipShift = frame == 1 ? -1 : (frame == 2 ? 1 : 0);
        ctx.fill(x + 2 + tipShift, y, x + 3 + tipShift, y + 2, outerCol);
        ctx.fill(x + 1, y + 2, x + 4, y + 5, outerCol);
        ctx.fill(x, y + 3, x + 5, y + 5, outerCol);
        ctx.fill(x + 1, y + 5, x + 4, y + 6, outerCol);
        ctx.fill(x + 2, y + 3, x + 3, y + 5, coreCol);
    }

    /**
     * Crisp 5x7 pixel-art lightning bolt sprite.
     */
    public static void drawPixelBolt(DrawContext ctx, int x, int y, int col) {
        if (ctx == null) return;
        ctx.fill(x + 2, y, x + 5, y + 1, col);
        ctx.fill(x + 1, y + 1, x + 4, y + 2, col);
        ctx.fill(x, y + 2, x + 3, y + 3, col);
        ctx.fill(x, y + 3, x + 5, y + 4, col);
        ctx.fill(x + 2, y + 4, x + 4, y + 5, col);
        ctx.fill(x + 1, y + 5, x + 3, y + 6, col);
        ctx.fill(x, y + 6, x + 2, y + 7, col);
    }

    /**
     * Crisp 7x6 pixel-art trophy sprite with highlight glint.
     */
    public static void drawPixelTrophy(DrawContext ctx, int x, int y, int col, int glintCol) {
        if (ctx == null) return;
        ctx.fill(x + 1, y, x + 6, y + 3, col);
        ctx.fill(x, y + 1, x + 1, y + 2, col);
        ctx.fill(x + 6, y + 1, x + 7, y + 2, col);
        ctx.fill(x + 2, y + 3, x + 5, y + 4, col);
        ctx.fill(x + 3, y + 4, x + 4, y + 5, col);
        ctx.fill(x + 1, y + 5, x + 6, y + 6, col);
        ctx.fill(x + 2, y + 1, x + 3, y + 2, glintCol);
    }

    /**
     * Animated 3-chevron pixel momentum pulse (11x5) stepping cleanly on integer pixels.
     */
    public static void drawPixelChevronPulse(DrawContext ctx, int x, int y, long nowMs, int baseCol, int litCol) {
        if (ctx == null) return;
        int activeIdx = (int) ((nowMs / 170L) % 3L);
        for (int i = 0; i < 3; i++) {
            int cx = x + i * 4;
            int col = (i == activeIdx) ? litCol : baseCol;
            ctx.fill(cx, y, cx + 1, y + 1, col);
            ctx.fill(cx + 1, y + 1, cx + 2, y + 2, col);
            ctx.fill(cx + 2, y + 2, cx + 3, y + 3, col);
            ctx.fill(cx + 1, y + 3, cx + 2, y + 4, col);
            ctx.fill(cx, y + 4, cx + 1, y + 5, col);
        }
    }

    /**
     * Classic Minecraft alternating 1px pixel dither divider rule.
     */
    public static void drawPixelDitherRule(DrawContext ctx, int x, int y, int w, int colorA, int colorB) {
        for (int dx = 0; dx < w; dx += 2) {
            ctx.fill(x + dx, y, x + dx + 1, y + 1, colorA);
            if (dx + 1 < w) {
                ctx.fill(x + dx + 1, y, x + dx + 2, y + 1, colorB);
            }
        }
    }

    /**
     * Animated Minecraft pixel equalizer bars (4 crisp 2px columns stepping purely on integer pixels).
     */
    public static void drawPixelEqBars(DrawContext ctx, int x, int y, int maxH, long nowMs, int activityBoost, int baseCol, int peakCol) {
        int bars = 4;
        long step = nowMs / (activityBoost > 1 ? 85L : 140L);
        for (int i = 0; i < bars; i++) {
            long phase = (step + i * 3L) % 6L;
            int raw = (int) (phase <= 3 ? phase : (6 - phase));
            int h = Math.max(2, Math.min(maxH, 2 + raw * (activityBoost > 0 ? 2 : 1)));
            int bx = x + i * 3;
            int by = y + maxH - h;
            ctx.fill(bx, by, bx + 2, y + maxH, h >= maxH - 1 ? peakCol : baseCol);
            ctx.fill(bx, by, bx + 2, by + 1, 0xFFE8E8F0);
        }
    }

    /**
     * Authentic Minecraft pixel cross star sparkles (+ twinkle cycling crisply on integer coordinates).
     */
    public static void drawPixelSparkles(DrawContext ctx, int x, int y, int w, int h, long nowMs, int count, int colA, int colB) {
        if (w < 12 || h < 10 || count <= 0) return;
        for (int i = 0; i < count; i++) {
            long cycle = ((nowMs + i * 310L) % 1400L);
            if (cycle > 820L) continue;
            // Deterministic border/corner positions around box
            int sx = x + 3 + ((i * 53 + (int) ((nowMs / 1400L) * 17L)) % Math.max(6, w - 7));
            int sy = (i % 2 == 0) ? (y + 1 + (i % 3)) : (y + h - 3 - (i % 2));
            int col = (i % 2 == 0) ? colA : colB;
            if (cycle < 220L || cycle > 600L) {
                // Single crisp twinkle pixel
                ctx.fill(sx, sy, sx + 1, sy + 1, col);
            } else {
                // 3x3 pixel '+' star sparkle (respects col alpha for smooth fade-out)
                int coreCol = (col & 0xFF000000) | 0x00F8F8FA;
                ctx.fill(sx, sy, sx + 1, sy + 1, coreCol);
                ctx.fill(sx - 1, sy, sx, sy + 1, col);
                ctx.fill(sx + 1, sy, sx + 2, sy + 1, col);
                ctx.fill(sx, sy - 1, sx + 1, sy, col);
                ctx.fill(sx, sy + 1, sx + 1, sy + 2, col);
            }
        }
    }

    /**
     * Chasing stadium pixel marquee along card border for urgent timers, goals, and mega alerts.
     */
    public static void drawAnimatedMarqueeBorder(DrawContext ctx, int x, int y, int w, int h, long nowMs, int litCol) {
        if (w < 8 || h < 8) return;
        int phase = (int) ((nowMs / 75L) % 6L);
        for (int dx = 0; dx < w; dx += 2) {
            if (((dx / 2 + phase) % 3) == 0) {
                ctx.fill(x + dx, y, Math.min(x + w, x + dx + 2), y + 1, litCol);
            }
            if ((((w - dx) / 2 + phase) % 3) == 0) {
                ctx.fill(x + dx, y + h - 1, Math.min(x + w, x + dx + 2), y + h, litCol);
            }
        }
        for (int dy = 1; dy < h - 1; dy += 2) {
            if (((dy / 2 + phase) % 3) == 0) {
                ctx.fill(x + w - 1, y + dy, x + w, Math.min(y + h - 1, y + dy + 2), litCol);
            }
            if ((((h - dy) / 2 + phase) % 3) == 0) {
                ctx.fill(x, y + dy, x + 1, Math.min(y + h - 1, y + dy + 2), litCol);
            }
        }
    }

    /**
     * Subtle 2px bright pixel shine sweep traveling across a card header strip every 2.8s.
     */
    public static void drawHeaderSweepGlint(DrawContext ctx, int x, int y, int w, int h, long nowMs) {
        long mod = nowMs % 2800L;
        if (mod > 520L || w < 20 || h < 4) return;
        int sx = x + (int) Math.round((mod / 520.0) * (w - 4));
        ctx.fill(sx, y, Math.min(x + w, sx + 2), y + Math.max(1, h - 1), 0x26FFFFFF);
        ctx.fill(Math.min(x + w - 1, sx + 2), y + 1, Math.min(x + w, sx + 3), y + h, 0x16FFFFFF);
    }

    /**
     * Compact integer-pixel sparkline histogram (columns inside a bordered mini well).
     */
    public static void drawPixelSparkline(DrawContext ctx, int x, int y, int w, int h, int[] buckets, int lowCol, int highCol) {
        if (buckets == null || buckets.length == 0 || w < 10 || h < 4) return;
        int maxVal = 2;
        for (int v : buckets) {
            if (v > maxVal) maxVal = v;
        }
        int colW = Math.max(1, (w - (buckets.length - 1)) / buckets.length);
        int step = colW + 1;
        for (int i = 0; i < buckets.length; i++) {
            int cx = x + i * step;
            if (cx + colW > x + w) break;
            int v = buckets[i];
            int bh = v == 0 ? 1 : Math.max(2, Math.round((h * Math.min(maxVal, v)) / (float) maxVal));
            int col = v == 0 ? 0xFF282834 : (bh >= h - 1 ? highCol : lowCol);
            ctx.fill(cx, y + h - bh, cx + colW, y + h, col);
        }
    }

    /**
     * Crisp 4-frame rotating Minecraft pixel spinner for active queues.
     */
    public static void drawPixelSpinner(DrawContext ctx, int x, int y, long nowMs, int col) {
        int frame = (int) ((nowMs / 130L) % 4L);
        int coreCol = (col & 0xFF000000) | 0x00F4F4F6;
        ctx.fill(x + 2, y + 2, x + 4, y + 4, coreCol);
        switch (frame) {
            case 0 -> { ctx.fill(x + 2, y, x + 4, y + 2, col); ctx.fill(x + 2, y + 4, x + 4, y + 6, col); }
            case 1 -> { ctx.fill(x + 4, y, x + 6, y + 2, col); ctx.fill(x, y + 4, x + 2, y + 6, col); }
            case 2 -> { ctx.fill(x + 4, y + 2, x + 6, y + 4, col); ctx.fill(x, y + 2, x + 2, y + 4, col); }
            default -> { ctx.fill(x, y, x + 2, y + 2, col); ctx.fill(x + 4, y + 4, x + 6, y + 6, col); }
        }
    }

    public static void drawMetricWell(DrawContext ctx, int x, int y, int w, int h) {
        drawChamferedRect(ctx, x, y, w, h, 1, 0xFF0E0E13);
        drawChamferedBorder(ctx, x, y, w, h, 1, 0xFF23232C);
    }

    /**
     * Stepped pixel-hexagonal badge (non-rectangular 2px-stepped ends) with optional border and top glint.
     */
    public static void drawPixelHexBadge(DrawContext ctx, int x, int y, int w, int h, int bgCol, int borderCol) {
        if (ctx == null || w < 8 || h < 6) return;
        int cap = Math.max(2, Math.min(4, Math.min((h - 1) / 2, w / 5)));
        double halfH = Math.max(1.0, (h - 1) / 2.0);
        int bgAlpha = (bgCol >>> 24) & 0xFF;
        int glintAlpha = (0x24 * bgAlpha) / 255;
        int glintCol = (glintAlpha << 24) | 0x00FFFFFF;
        for (int row = 0; row < h; row++) {
            boolean centerRow = (row == h / 2) || (h % 2 == 0 && row == h / 2 - 1);
            double dist = Math.abs(row - halfH) / halfH;
            int inset = centerRow ? 0 : (int) Math.round(dist * cap);
            int rx0 = x + inset;
            int rx1 = x + w - inset;
            if (rx1 <= rx0) continue;
            ctx.fill(rx0, y + row, rx1, y + row + 1, bgCol);
            if (row == 0 || row == h - 1) {
                ctx.fill(rx0, y + row, rx1, y + row + 1, borderCol);
            } else {
                ctx.fill(rx0, y + row, rx0 + 1, y + row + 1, borderCol);
                ctx.fill(rx1 - 1, y + row, rx1, y + row + 1, borderCol);
                if (row == 1 && rx1 - rx0 > 2 && glintAlpha > 0) {
                    ctx.fill(rx0 + 1, y + row, rx1 - 1, y + row + 1, glintCol);
                }
            }
        }
    }

    /**
     * Pixel-hexagonal text pill matching drawPill's return-width API.
     */
    public static int drawHexPill(DrawContext ctx, TextRenderer tr, int x, int y, String text, int bgCol, int borderCol, int textCol) {
        if (tr == null || text == null) return 0;
        int w = tr.getWidth(text) + 12;
        if (ctx == null) return w;
        drawPixelHexBadge(ctx, x, y, w, 13, bgCol, borderCol);
        ctx.drawText(tr, text, x + 6, y + 3, textCol, false);
        return w;
    }

    /**
     * Chamfered pixel scrollbar track + notched thumb with center grip ticks.
     */
    public static void drawPixelScrollbar(
        DrawContext ctx, int x, int y, int w, int trackH,
        int scrollY, int maxScroll, int viewH, int totalH, boolean hoveredOrDragging, int accentCol
    ) {
        if (ctx == null || maxScroll <= 0 || trackH < 12 || w < 3) return;
        drawChamferedRect(ctx, x, y, w, trackH, 1, 0xFF111116);
        drawChamferedBorder(ctx, x, y, w, trackH, 1, 0xFF23232C);
        int thumbH = Math.max(16, Math.min(trackH, (int) ((double) viewH * trackH / Math.max(1, totalH))));
        int thumbSpan = Math.max(1, trackH - thumbH);
        int thumbY = y + (int) Math.round(((double) scrollY / Math.max(1, maxScroll)) * thumbSpan);
        int thumbBg = hoveredOrDragging ? accentCol : 0xFF565668;
        int thumbBd = hoveredOrDragging ? 0xFFF2F2F6 : 0xFF7E7E92;
        drawChamferedRect(ctx, x, thumbY, w, thumbH, 1, thumbBg);
        ctx.fill(x, thumbY, x + w, thumbY + 1, thumbBd);
        if (thumbH >= 12) {
            int mid = thumbY + thumbH / 2;
            ctx.fill(x + 1, mid - 2, x + w - 1, mid - 1, 0x880B0B0E);
            ctx.fill(x + 1, mid + 1, x + w - 1, mid + 2, 0x880B0B0E);
        }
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

    /**
     * Minecraft-crisp discrete pixel-cell bar with stepped sweep glint & 25/50/75% notches (zero gradients).
     */
    public static void drawSegmentedBar(DrawContext ctx, int x, int y, int w, int h, double progress, int trackColor, int fillColor, int borderColor) {
        ctx.fill(x, y, x + w, y + h, trackColor);
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        int innerW = Math.max(0, w - 2);
        int fillW = (int) Math.round(innerW * clamped);
        if (fillW > 0) {
            // Discrete 3px pixel cells separated by 1px dark joints when bar is wide enough
            int sweepOffset = (int) ((System.currentTimeMillis() / 70L) % Math.max(12, innerW + 10));
            if (innerW >= 24 && h >= 6) {
                for (int dx = 0; dx < fillW; dx += 4) {
                    int cw = Math.min(3, fillW - dx);
                    int cellX = x + 1 + dx;
                    boolean glint = (dx >= sweepOffset - 2 && dx <= sweepOffset + 2);
                    int col = glint ? 0xFFF2F2F6 : fillColor;
                    ctx.fill(cellX, y + 1, cellX + cw, y + h - 1, col);
                    if (!glint && h >= 6) {
                        ctx.fill(cellX, y + 1, cellX + cw, y + 2, 0x2CFFFFFF);
                    }
                }
            } else {
                ctx.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, fillColor);
            }
            if (fillW >= 2 && h >= 5) {
                int capX = x + fillW;
                ctx.fill(capX, y + 1, capX + 1, y + h - 1, 0xFFF4F4F6);
            }
        }
        if (innerW >= 32 && h >= 6) {
            for (int q = 1; q <= 3; q++) {
                int tx = x + 1 + (innerW * q) / 4;
                ctx.fill(tx, y + 1, tx + 1, y + h - 1, 0x7709090D);
            }
        }
        drawBorder(ctx, x, y, w, h, borderColor);
    }

    public static int drawPill(DrawContext ctx, TextRenderer tr, int x, int y, String text, int bgColor, int borderColor, int textColor) {
        String s = text == null ? "" : text;
        int pw = tr.getWidth(s) + 8;
        drawChamferedRect(ctx, x, y, pw, 12, 1, bgColor);
        drawChamferedBorder(ctx, x, y, pw, 12, 1, borderColor);
        if (pw > 6) {
            ctx.fill(x + 2, y + 1, x + pw - 2, y + 2, 0x1AFFFFFF);
        }
        ctx.drawText(tr, s, x + 4, y + 2, textColor, false);
        return pw;
    }

    /**
     * Crisp 5x5 studio status indicator dot with optional stepped pulse ring.
     */
    public static void drawStatusDot(DrawContext ctx, int x, int y, int color, boolean pulse) {
        ctx.fill(x, y, x + 5, y + 5, 0xFF0A0A0E);
        ctx.fill(x + 1, y + 1, x + 4, y + 4, color);
        if (pulse && ((System.currentTimeMillis() / 650L) & 1L) == 0L) {
            ctx.fill(x + 1, y, x + 4, y + 1, color);
            ctx.fill(x + 1, y + 4, x + 4, y + 5, color);
            ctx.fill(x, y + 1, x + 1, y + 4, color);
            ctx.fill(x + 4, y + 1, x + 5, y + 4, color);
        }
    }

    /**
     * Studio section header banner with notched pixel ribbon tail, left accent rail, title, and pixel dither rule.
     */
    public static void drawSectionBanner(DrawContext ctx, TextRenderer tr, int x, int y, int w, String title, int accentCol) {
        drawChamferedRect(ctx, x, y, w, 14, 2, panel());
        ctx.fill(x, y + 2, x + 2, y + 12, accentCol);
        ctx.fill(x + 2, y + 1, x + w - 2, y + 2, 0x14FFFFFF);
        // Right-side decorative notched pixel chevrons
        if (w > 40) {
            ctx.fill(x + w - 8, y + 5, x + w - 6, y + 9, accentCol);
            ctx.fill(x + w - 12, y + 6, x + w - 10, y + 8, border());
        }
        drawPixelDitherRule(ctx, x + 2, y + 13, w - 4, border(), 0xFF121217);
        String shown = tr.getWidth(title) > Math.max(20, w - 22)
            ? tr.trimToWidth(title, Math.max(12, w - 28)) + ".."
            : title;
        ctx.drawText(tr, shown, x + 6, y + 3, textPrimary(), false);
    }

    /**
     * Flat matte studio toggle switch (chamfered pixel track + chamfered thumb block + ON/OFF label).
     */
    public static void drawStudioToggleSwitch(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, boolean on, boolean hovered, boolean active) {
        drawStudioToggleSwitch(ctx, tr, x, y, w, h, on, hovered, active, on ? 1.0f : 0.0f);
    }

    /**
     * Animated flat matte studio toggle switch with interpolated thumb position [0.0 = OFF .. 1.0 = ON].
     */
    public static void drawStudioToggleSwitch(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, boolean on, boolean hovered, boolean active, float thumbPos) {
        float t = Math.max(0.0f, Math.min(1.0f, thumbPos));
        int trackBg = !active ? 0xFF131318 : (on ? 0xFF162C1F : 0xFF16161C);
        int trackBd = !active ? 0xFF22222A : (on ? accentPositive() : (hovered ? 0xFF525262 : border()));
        drawChamferedRect(ctx, x, y, w, h, 2, trackBg);
        drawChamferedBorder(ctx, x, y, w, h, 2, trackBd);
        if (active && w > 6 && h > 4) {
            ctx.fill(x + 2, y + 1, x + w - 2, y + 2, 0x16FFFFFF);
        }
        int thumbW = Math.max(12, Math.min(20, w / 3));
        int thumbH = Math.max(6, h - 4);
        int minThumbX = x + 2;
        int maxThumbX = x + w - thumbW - 2;
        int thumbX = minThumbX + Math.round((maxThumbX - minThumbX) * t);
        int thumbY = y + 2;
        int thumbBg = !active ? 0xFF2A2A34 : (on ? accentPositive() : (hovered ? 0xFF4A4A58 : 0xFF343440));
        int thumbBd = !active ? 0xFF363642 : (on ? 0xFF6CD490 : 0xFF565666);
        drawChamferedRect(ctx, thumbX, thumbY, thumbW, thumbH, 1, thumbBg);
        drawChamferedBorder(ctx, thumbX, thumbY, thumbW, thumbH, 1, thumbBd);
        if (active) {
            ctx.fill(thumbX + 1, thumbY + 1, thumbX + thumbW - 1, thumbY + 2, 0x30FFFFFF);
        }
        String lbl = on ? "ON" : "OFF";
        int lw = tr.getWidth(lbl);
        int lx = on ? (x + Math.max(4, (w - thumbW - 4 - lw) / 2)) : (x + thumbW + 4 + Math.max(2, (w - thumbW - 6 - lw) / 2));
        int ly = y + (h - 8) / 2;
        int lCol = !active ? 0xFF5A5A66 : (on ? 0xFF9DE6B7 : textSecondary());
        ctx.drawText(tr, lbl, lx, ly, lCol, false);
    }

    /**
     * Crisp flat matte studio tooltip box clamped inside screen bounds (zero gradients).
     */
    public static void drawTooltipBox(DrawContext ctx, TextRenderer tr, int mouseX, int mouseY, int screenW, int screenH, java.util.List<String> lines, int accentCol) {
        if (lines == null || lines.isEmpty()) return;
        int maxW = 0;
        for (String line : lines) {
            if (line != null) {
                maxW = Math.max(maxW, tr.getWidth(line));
            }
        }
        int boxW = maxW + 14;
        int boxH = lines.size() * 10 + 8;
        int bx = mouseX + 10;
        int by = mouseY - boxH - 4;
        if (bx + boxW > screenW - 4) bx = Math.max(4, mouseX - boxW - 8);
        if (by < 4) by = Math.min(screenH - boxH - 4, mouseY + 14);
        drawStudioCard(ctx, bx, by, boxW, boxH, 0xF2121217, border(), accentCol != 0 ? accentCol : accentWarn(), false);
        int ly = by + 4;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line != null) {
                ctx.drawText(tr, line, bx + 7, ly, i == 0 ? textPrimary() : textSecondary(), false);
            }
            ly += 10;
        }
    }
}
