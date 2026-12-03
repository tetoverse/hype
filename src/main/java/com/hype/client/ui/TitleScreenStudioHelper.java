package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.resource.InputSupplier;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Helper holding custom studio branding textures, TitleScreen/SplashOverlay wordmarks,
 * GLFW window icon streams, and pause header badges outside com.hype.mixin.*.
 */
public final class TitleScreenStudioHelper {
    public static final Identifier WORDMARK_TEX = Identifier.of(HypeMod.MOD_ID, "textures/gui/hype_wordmark.png");
    public static final Identifier MARK_LIGHT_TEX = Identifier.of(HypeMod.MOD_ID, "textures/gui/hype_mark_light.png");
    public static final Identifier BADGE_TEX = Identifier.of(HypeMod.MOD_ID, "textures/gui/hype_badge.png");
    private static final int[] WINDOW_ICON_SIZES = {16, 32, 48, 128, 256};
    private static volatile List<byte[]> cachedWindowIcons;

    private TitleScreenStudioHelper() {}

    public static boolean isCustomThemeEnabled() {
        return ConfigManager.get().config().system.customMenuThemeEnabled;
    }

    public static void drawBrandHeaderLogo(DrawContext ctx, int x, int y, boolean withTag) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(WORDMARK_TEX, x, y - 1, 40, 16, 0, 0, 1024, 416, 1024, 416);
        RenderSystem.disableBlend();
        if (withTag) {
            TextRenderer tr = MinecraftClient.getInstance().textRenderer;
            if (tr != null) {
                ctx.drawText(tr, "STUDIO", x + 44, y + 3, HypeUiTheme.textSecondary(), false);
            }
        }
    }

    public static void renderTitleWordmarkLogo(DrawContext ctx, int screenWidth, float alpha, int y) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, alpha);

        // Exact 1024:416 (2.4615:1) ratio sized to stay clear of Singleplayer button even at 427x240
        int logoW = 148;
        int logoH = 60;
        int lx = (screenWidth - logoW) / 2;
        int ly = Math.max(28, y - 2);
        ctx.drawTexture(WORDMARK_TEX, lx, ly, logoW, logoH, 0, 0, 1024, 416, 1024, 416);

        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        if (tr != null && alpha > 0.25f) {
            String sub = "STUDIO  •  TIKTOK LIVE";
            int sw = tr.getWidth(sub) + 12;
            int sx = (screenWidth - sw) / 2;
            int sy = ly + logoH + 2;
            ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            HypeUiTheme.drawChamferedRect(ctx, sx, sy, sw, 12, 2, HypeUiTheme.withAlpha(0x16161C, alpha));
            HypeUiTheme.drawChamferedBorder(ctx, sx, sy, sw, 12, 2, HypeUiTheme.withAlpha(0x2E2E36, alpha));
            ctx.fill(sx + 1, sy + 3, sx + 2, sy + 9, HypeUiTheme.withAlpha(HypeUiTheme.accentLive(), alpha));
            ctx.fill(sx + sw - 2, sy + 3, sx + sw - 1, sy + 9, HypeUiTheme.withAlpha(HypeUiTheme.accentLive(), alpha));
            int textCol = HypeUiTheme.withAlpha(0xC9923A, alpha);
            ctx.drawText(tr, sub, sx + 6, sy + 2, textCol, false);
        }

        ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
    }

    public static HypeConfig.StudioThemePreset nextThemePreset(HypeConfig.StudioThemePreset current) {
        HypeConfig.StudioThemePreset[] all = HypeConfig.StudioThemePreset.values();
        if (current == null) return all[0];
        return all[(current.ordinal() + 1) % all.length];
    }

    public static HypeConfig.StudioSkyMood nextSkyMood(HypeConfig.StudioSkyMood current) {
        HypeConfig.StudioSkyMood[] all = HypeConfig.StudioSkyMood.values();
        if (current == null) return all[0];
        return all[(current.ordinal() + 1) % all.length];
    }

    public static HypeConfig.PitStadiumTheme nextStadiumTheme(HypeConfig.PitStadiumTheme current) {
        HypeConfig.PitStadiumTheme[] all = HypeConfig.PitStadiumTheme.values();
        if (current == null) return all[0];
        return all[(current.ordinal() + 1) % all.length];
    }

    public static HypeConfig.SkyDifficulty nextSkyDifficulty(HypeConfig.SkyDifficulty current) {
        HypeConfig.SkyDifficulty[] all = HypeConfig.SkyDifficulty.values();
        if (current == null) return all[0];
        return all[(current.ordinal() + 1) % all.length];
    }

    public static String formatSplashPercent(float progress) {
        if (Float.isNaN(progress) || Float.isInfinite(progress)) return "0%";
        int pct = Math.max(0, Math.min(100, Math.round(progress * 100.0f)));
        return pct + "%";
    }

    public static void renderSplashWordmark(DrawContext ctx) {
        int sw = ctx.getScaledWindowWidth();
        int sh = ctx.getScaledWindowHeight();
        int w = Math.max(120, Math.min(230, sw - 48));
        int h = Math.max(48, Math.round(w * 416f / 1024f));
        int x = (sw - w) / 2;
        int y = (sh - h) / 2 - 16;

        float[] shaderCol = RenderSystem.getShaderColor();
        float alpha = (shaderCol != null && shaderCol.length >= 4)
            ? Math.max(0.0f, Math.min(1.0f, shaderCol[3]))
            : 1.0f;

        long nowMs = System.currentTimeMillis();
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);

        // Subtle architectural studio grid + corner framing crop marks fading smoothly with splash alpha
        if (alpha > 0.02f) {
            int gridCol = HypeUiTheme.withAlpha(0x181820, alpha * 0.72f);
            for (int gx = 0; gx < sw; gx += 32) {
                ctx.fill(gx, 0, gx + 1, sh, gridCol);
            }
            for (int gy = 0; gy < sh; gy += 32) {
                ctx.fill(0, gy, sw, gy + 1, gridCol);
            }

            int markCol = HypeUiTheme.withAlpha(0x343444, alpha);
            int accentCol = HypeUiTheme.withAlpha(0xC94040, alpha);
            ctx.fill(14, 14, 34, 15, markCol);
            ctx.fill(14, 14, 15, 34, markCol);
            ctx.fill(sw - 34, 14, sw - 14, 15, markCol);
            ctx.fill(sw - 15, 14, sw - 14, 34, markCol);
            ctx.fill(14, sh - 15, 34, sh - 14, markCol);
            ctx.fill(14, sh - 34, 15, sh - 14, markCol);
            ctx.fill(sw - 34, sh - 15, sw - 14, sh - 14, markCol);
            ctx.fill(sw - 15, sh - 34, sw - 14, sh - 14, markCol);
            ctx.fill(0, 0, sw, 2, accentCol);
            ctx.fill(0, sh - 2, sw, sh, HypeUiTheme.withAlpha(0x282834, alpha));
        }

        // Re-enable GL blending AFTER ctx.fill() (RenderLayer.getGui().endDrawing() disables blend)
        // so transparent PNG pixels around ||hype never draw as a black box and fade smoothly with alpha.
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, alpha);
        ctx.drawTexture(WORDMARK_TEX, x, y, w, h, 0, 0, 1024, 416, 1024, 416);
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();

        if (alpha > 0.12f) {
            HypeUiTheme.drawPixelSparkles(
                ctx, x - 6, y - 4, w + 12, h + 8, nowMs, 5,
                HypeUiTheme.withAlpha(0xC94040, alpha),
                HypeUiTheme.withAlpha(0xD4A338, alpha)
            );
            MinecraftClient mc = MinecraftClient.getInstance();
            TextRenderer tr = mc != null ? mc.textRenderer : null;
            if (tr != null) {
                String tag = "STUDIO  •  TIKTOK LIVE  •  v" + HypeMod.MOD_VERSION;
                int tw = tr.getWidth(tag) + 16;
                int tx = (sw - tw) / 2;
                int ty = y + h + 8;
                HypeUiTheme.drawPixelHexBadge(
                    ctx, tx, ty, tw, 13,
                    HypeUiTheme.withAlpha(0x16161D, alpha),
                    HypeUiTheme.withAlpha(0x363646, alpha)
                );
                ctx.drawText(tr, tag, tx + 8, ty + 3, HypeUiTheme.withAlpha(0xD4A338, alpha), false);
            }
        }

        // Restore vanilla SplashOverlay expected GL state & shader alpha after the redirected logo draw
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(770, 1);
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, alpha);
    }

    public static void renderSplashProgressBar(DrawContext ctx, int minX, int minY, int maxX, int maxY, float progress, float opacity) {
        int bw = Math.max(40, maxX - minX);
        int bh = Math.max(8, maxY - minY);
        float clamped = Math.max(0.0f, Math.min(1.0f, progress));
        float a = Math.max(0.0f, Math.min(1.0f, opacity));
        if (a <= 0.02f) return;

        int trackBg = HypeUiTheme.withAlpha(0x14141B, a);
        int border = HypeUiTheme.withAlpha(0x363644, a);
        int fill = HypeUiTheme.withAlpha(0xC94040, a);
        int glintCol = HypeUiTheme.withAlpha(0xF4F4F6, a);
        int notchCol = HypeUiTheme.withAlpha(0x0A0A0E, a * 0.65f);

        HypeUiTheme.drawChamferedRect(ctx, minX, minY, bw, bh, 2, trackBg);
        HypeUiTheme.drawChamferedBorder(ctx, minX, minY, bw, bh, 2, border);

        int innerW = Math.max(0, bw - 4);
        int fillW = Math.round(innerW * clamped);
        long nowMs = System.currentTimeMillis();
        if (fillW > 0) {
            int sweep = (int) ((nowMs / 60L) % Math.max(14, innerW + 12));
            for (int dx = 0; dx < fillW; dx += 4) {
                int cw = Math.min(3, fillW - dx);
                int cx = minX + 2 + dx;
                boolean lit = (dx >= sweep - 2 && dx <= sweep + 2);
                ctx.fill(cx, minY + 2, cx + cw, minY + bh - 2, lit ? glintCol : fill);
            }
            if (fillW >= 2) {
                ctx.fill(minX + 1 + fillW, minY + 2, minX + 2 + fillW, minY + bh - 2, glintCol);
            }
        }
        if (innerW >= 32) {
            for (int q = 1; q <= 3; q++) {
                int qx = minX + 2 + (innerW * q) / 4;
                ctx.fill(qx, minY + 2, qx + 1, minY + bh - 2, notchCol);
            }
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc != null ? mc.textRenderer : null;
        if (tr != null && bw >= 96 && minY >= 16) {
            int statusY = minY - 11;
            HypeUiTheme.drawPixelSpinner(ctx, minX + 2, statusY + 1, nowMs, HypeUiTheme.withAlpha(0xD4A338, a));
            String label = clamped >= 0.99f
                ? HypeText.tr("STÜDYO HAZIR", "STUDIO READY")
                : HypeText.tr("STÜDYO HAZIRLANIYOR...", "INITIALIZING STUDIO...");
            ctx.drawText(tr, label, minX + 12, statusY, HypeUiTheme.withAlpha(0xA6A6B6, a), false);
            String pct = formatSplashPercent(clamped);
            ctx.drawText(tr, pct, minX + bw - tr.getWidth(pct) - 2, statusY, HypeUiTheme.withAlpha(0xF0F0F4, a), false);
        }
    }

    public static List<InputSupplier<InputStream>> getWindowIcons() {
        List<byte[]> iconBytes = getOrLoadWindowIconBytes();
        if (iconBytes == null) {
            return null;
        }
        List<InputSupplier<InputStream>> out = new ArrayList<>(iconBytes.size());
        for (byte[] bytes : iconBytes) {
            out.add(() -> new ByteArrayInputStream(bytes));
        }
        return out;
    }

    private static List<byte[]> getOrLoadWindowIconBytes() {
        List<byte[]> cached = cachedWindowIcons;
        if (cached != null) {
            return cached;
        }
        synchronized (TitleScreenStudioHelper.class) {
            if (cachedWindowIcons != null) {
                return cachedWindowIcons;
            }
            List<byte[]> loaded = new ArrayList<>(WINDOW_ICON_SIZES.length);
            for (int sz : WINDOW_ICON_SIZES) {
                String resPath = "/assets/hype/textures/icons/icon_" + sz + "x" + sz + ".png";
                try (InputStream is = TitleScreenStudioHelper.class.getResourceAsStream(resPath)) {
                    if (is == null) {
                        return null;
                    }
                    loaded.add(is.readAllBytes());
                } catch (IOException e) {
                    return null;
                }
            }
            cachedWindowIcons = List.copyOf(loaded);
            return cachedWindowIcons;
        }
    }

    public static void renderBackdrop(DrawContext ctx, int width, int height, TextRenderer tr) {
        // Deep flat matte studio canvas (#101014)
        ctx.fill(0, 0, width, height, 0xFF101014);

        // Architectural 32px matte studio grid
        int gridColor = 0xFF16161C;
        for (int x = 0; x < width; x += 32) {
            ctx.fill(x, 28, x + 1, height - 20, gridColor);
        }
        for (int y = 28; y < height - 20; y += 32) {
            ctx.fill(0, y, width, y + 1, gridColor);
        }

        // Studio crop marks (subtle framing corners inside canvas)
        int markCol = 0xFF282834;
        ctx.fill(12, 38, 28, 39, markCol);
        ctx.fill(12, 38, 13, 54, markCol);
        ctx.fill(width - 28, 38, width - 12, 39, markCol);
        ctx.fill(width - 13, 38, width - 12, 54, markCol);
        ctx.fill(12, height - 30, 28, height - 29, markCol);
        ctx.fill(12, height - 45, 13, height - 29, markCol);
        ctx.fill(width - 28, height - 30, width - 12, height - 29, markCol);
        ctx.fill(width - 13, height - 45, width - 12, height - 29, markCol);

        // Top studio header strip with authentic brand mark + wordmark
        ctx.fill(0, 0, width, 28, HypeUiTheme.panel());
        ctx.fill(0, 27, width, 28, HypeUiTheme.border());
        ctx.fill(0, 0, 3, 28, HypeUiTheme.accentLive());
        drawBrandHeaderLogo(ctx, 10, 7, false);

        // Bottom studio status footer
        ctx.fill(0, height - 20, width, height, HypeUiTheme.bg());
        ctx.fill(0, height - 20, width, height - 19, HypeUiTheme.border());

        if (tr != null) {
            int rightReserve = titleSettingsWidth() + (LicenseManager.isActivated() ? 104 : 16) + 16;
            int maxLeftX = Math.max(60, width - rightReserve);
            int bx = 58;
            String badge = "TikTok LIVE";
            int bw = tr.getWidth(badge) + 12;
            if (bx + bw <= maxLeftX) {
                bx += HypeUiTheme.drawHexPill(ctx, tr, bx, 8, badge, 0xFF1E1E26, HypeUiTheme.border(), HypeUiTheme.accentWarn()) + 6;
                GameModeType mode = ConfigManager.get().config().system.activeGameMode;
                if (mode != null) {
                    String modeLbl = mode.label(HypeText.isTurkish());
                    int mw = tr.getWidth(modeLbl) + 12;
                    if (bx + mw <= maxLeftX) {
                        HypeUiTheme.drawHexPill(ctx, tr, bx, 8, modeLbl, 0xFF191921, HypeUiTheme.border(), HypeUiTheme.textSecondary());
                    }
                }
            }

            String licStatus = LicenseManager.isActivated()
                ? (HypeText.tr("Lisans: ", "License: ") + LicenseManager.formatPlanLabel(HypeText.isTurkish()) + " (" + LicenseManager.formatRemainingTime(HypeText.isTurkish()) + ")")
                : HypeText.tr("Aktivasyon Gerekli", "Unlicensed");
            String foot = "hype studio v" + HypeMod.MOD_VERSION + "  •  Fabric 1.21.1  •  " + licStatus;
            ctx.drawText(tr, foot, 10, height - 13, 0xFF7D7D8C, false);
        }
    }

    public static void renderPauseHeader(DrawContext ctx, int width, TextRenderer tr) {
        if (!isCustomThemeEnabled() || tr == null) return;
        long now = System.currentTimeMillis();
        LiveSessionState liveSt = LiveService.get().getState();
        boolean live = liveSt.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = liveSt.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        String status = live ? HypeText.get("status.connected")
            : (connecting ? HypeText.get("status.connecting") : HypeText.get("status.disconnected"));
        GameModeType mode = ConfigManager.get().config().system.activeGameMode;
        String modeTxt = mode != null ? mode.label(HypeText.isTurkish()) : "";
        String liveStats = live
            ? (liveSt.getViewers() + " " + HypeText.tr("izl", "live") + " • " + liveSt.getTotalLikes() + " " + HypeText.tr("bğn", "likes"))
            : "";

        int brandW = 44;
        int extraW = (live ? 14 + tr.getWidth(liveStats) + 8 : (connecting ? 12 : 0));
        int contentW = brandW + tr.getWidth(status) + (modeTxt.isEmpty() ? 0 : tr.getWidth(modeTxt) + 18) + extraW + 34;
        int pillW = Math.min(width - 16, contentW);
        int x = 8;
        int y = 8;
        HypeUiTheme.drawStudioCard(
            ctx, x, y, pillW, 20,
            HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.94f),
            HypeUiTheme.border(),
            live ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive()),
            false
        );
        HypeUiTheme.drawHeaderSweepGlint(ctx, x + 4, y + 2, pillW - 8, 10, now);
        drawBrandHeaderLogo(ctx, x + 7, y + 4, false);
        int sx = x + 7 + brandW + 4;
        sx += HypeUiTheme.drawHexPill(
            ctx, tr, sx, y + 4, status,
            live ? 0xFF183022 : (connecting ? 0xFF282214 : 0xFF1B1B22),
            live ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.border()),
            live ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary())
        ) + 5;
        if (live && sx + 12 <= x + pillW - 6) {
            HypeUiTheme.drawPixelEqBars(ctx, sx, y + 6, 8, now, 1, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
            sx += 13;
        } else if (connecting && sx + 10 <= x + pillW - 6) {
            HypeUiTheme.drawPixelSpinner(ctx, sx, y + 7, now, HypeUiTheme.accentWarn());
            sx += 11;
        }
        if (!modeTxt.isEmpty() && sx + tr.getWidth(modeTxt) + 10 <= x + pillW - 4) {
            ctx.drawText(tr, modeTxt, sx, y + 6, HypeUiTheme.textSecondary(), false);
            sx += tr.getWidth(modeTxt) + 8;
        }
        if (live && !liveStats.isEmpty() && sx + tr.getWidth(liveStats) + 6 <= x + pillW - 4) {
            ctx.drawText(tr, liveStats, sx, y + 6, HypeUiTheme.accentPositive(), false);
        }
    }

    private static int titleSettingsWidth() {
        return LicenseManager.isAdmin() ? 128 : 116;
    }

    public static PressableWidget createTitleSettingsButton(Screen parent, int width) {
        int bw = Math.min(titleSettingsWidth(), Math.max(88, width - 16));
        int bx = Math.max(8, width - bw - 8);
        int by = 4;
        return new HypeSettingsButton(bx, by, bw, 20, () -> {
            if (LicenseManager.isActivated()) {
                MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(parent, false));
            }
        });
    }

    public static PressableWidget createResumeLastWorldButton(Screen parent, int width) {
        if (!LicenseManager.isActivated() || width < 480) return null;
        String latest = HypeWorldListBadgeHelper.findMostRecentStudioWorld().orElse(null);
        if (latest == null) return null;

        int settingsW = titleSettingsWidth();
        int settingsX = Math.max(8, width - settingsW - 8);

        String label = HypeText.tr("Son Stüdyo", "Resume Studio");
        MinecraftClient mcClient = MinecraftClient.getInstance();
        TextRenderer tr = mcClient != null ? mcClient.textRenderer : null;
        int labelWidth = tr != null ? tr.getWidth(label) : label.length() * 6;
        int rw = Math.max(88, labelWidth + 24);
        int rx = settingsX - rw - 6;
        if (rx < 220) return null;

        return new FlatButton(rx, 4, rw, 20, Text.literal(label), () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                mc.createIntegratedServerLoader().start(latest, () -> mc.setScreen(parent));
            }
        }).icon(Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/clock.png"))
          .accent(HypeUiTheme.accentPositive());
    }

    public static PressableWidget createReturnToStudioButton(int width) {
        if (!isCustomThemeEnabled() || !LicenseManager.isActivated() || width < 260) return null;
        int settingsW = titleSettingsWidth();
        int settingsX = Math.max(8, width - settingsW - 8);
        String label = width >= 440
            ? HypeText.tr("Stüdyo Menü", "Studio Menu")
            : HypeText.tr("Stüdyo", "Studio");
        MinecraftClient mcClient = MinecraftClient.getInstance();
        TextRenderer tr = mcClient != null ? mcClient.textRenderer : null;
        int rw = Math.max(58, (tr != null ? tr.getWidth(label) : label.length() * 6) + 20);
        int rx = settingsX - rw - 6;
        if (rx < 58) return null;
        return new FlatButton(rx, 4, rw, 20, Text.literal(label), () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                HypeTitleScreen.clearBypass();
                mc.setScreen(new HypeTitleScreen());
            }
        }).icon(Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/bolt.png"))
          .accent(HypeUiTheme.accentLive());
    }

    public static PressableWidget createPauseSettingsButton(Screen parent, int bx, int by, int bw, int bh) {
        return new HypeSettingsButton(bx, by, bw, bh, () ->
            MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(parent, true))
        );
    }
}
