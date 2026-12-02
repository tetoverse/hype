package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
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

    public static void renderSplashWordmark(DrawContext ctx) {
        int sw = ctx.getScaledWindowWidth();
        int sh = ctx.getScaledWindowHeight();
        int w = Math.max(120, Math.min(230, sw - 48));
        int h = Math.max(48, Math.round(w * 416f / 1024f));
        int x = (sw - w) / 2;
        int y = (sh - h) / 2 - 12;

        // Preserve vanilla SplashOverlay fade alpha (already bound on ShaderColor), switch away from additive blend
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(WORDMARK_TEX, x, y, w, h, 0, 0, 1024, 416, 1024, 416);
    }

    public static void renderSplashProgressBar(DrawContext ctx, int minX, int minY, int maxX, int maxY, float progress, float opacity) {
        int bw = Math.max(40, maxX - minX);
        int bh = Math.max(6, maxY - minY);
        float clamped = Math.max(0.0f, Math.min(1.0f, progress));
        float a = Math.max(0.0f, Math.min(1.0f, opacity));

        int trackBg = HypeUiTheme.withAlpha(0x16161C, a);
        int border = HypeUiTheme.withAlpha(0x343440, a);
        int fill = HypeUiTheme.withAlpha(0xC94040, a);
        int cap = HypeUiTheme.withAlpha(0xF4F4F6, a);

        HypeUiTheme.drawChamferedRect(ctx, minX, minY, bw, bh, 1, trackBg);
        HypeUiTheme.drawChamferedBorder(ctx, minX, minY, bw, bh, 1, border);
        int innerW = Math.max(0, bw - 2);
        int fillW = Math.round(innerW * clamped);
        if (fillW > 0) {
            ctx.fill(minX + 1, minY + 1, minX + 1 + fillW, minY + bh - 1, fill);
            if (fillW >= 2) {
                ctx.fill(minX + fillW, minY + 1, minX + fillW + 1, minY + bh - 1, cap);
            }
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
        ctx.fill(0, 0, width, 28, 0xFF16161C);
        ctx.fill(0, 27, width, 28, HypeUiTheme.border());
        ctx.fill(0, 0, 3, 28, HypeUiTheme.accentLive());
        drawBrandHeaderLogo(ctx, 10, 8, false);

        // Bottom studio status footer
        ctx.fill(0, height - 20, width, height, 0xFF141419);
        ctx.fill(0, height - 20, width, height - 19, HypeUiTheme.border());

        if (tr != null) {
            int bx = 10 + 48;
            String badge = "TikTok LIVE";
            int bw = tr.getWidth(badge) + 12;
            if (bx + bw + 124 < width) {
                bx += HypeUiTheme.drawHexPill(ctx, tr, bx, 8, badge, 0xFF1E1E26, HypeUiTheme.border(), HypeUiTheme.accentWarn()) + 6;
                GameModeType mode = ConfigManager.get().config().system.activeGameMode;
                if (mode != null && bx + 110 < width) {
                    HypeUiTheme.drawHexPill(ctx, tr, bx, 8, mode.label(HypeText.isTurkish()), 0xFF191921, HypeUiTheme.border(), HypeUiTheme.textSecondary());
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
        boolean live = LiveService.get().getState().getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        String status = live ? HypeText.get("status.connected") : HypeText.get("status.disconnected");
        GameModeType mode = ConfigManager.get().config().system.activeGameMode;
        String modeTxt = mode != null ? mode.label(HypeText.isTurkish()) : "";

        int brandW = 44;
        int contentW = brandW + tr.getWidth(status) + (modeTxt.isEmpty() ? 0 : tr.getWidth(modeTxt) + 18) + 32;
        int pillW = Math.min(width - 16, contentW);
        int x = 8;
        int y = 8;
        HypeUiTheme.drawStudioCard(
            ctx, x, y, pillW, 20,
            HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.94f),
            HypeUiTheme.border(),
            live ? HypeUiTheme.accentLive() : HypeUiTheme.accentWarn(),
            false
        );
        drawBrandHeaderLogo(ctx, x + 7, y + 4, false);
        int sx = x + 7 + brandW + 4;
        sx += HypeUiTheme.drawHexPill(
            ctx, tr, sx, y + 4, status,
            live ? 0xFF183022 : 0xFF1B1B22,
            live ? HypeUiTheme.accentPositive() : HypeUiTheme.border(),
            live ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary()
        ) + 6;
        if (!modeTxt.isEmpty() && sx + tr.getWidth(modeTxt) + 10 <= x + pillW) {
            ctx.drawText(tr, modeTxt, sx, y + 6, HypeUiTheme.textSecondary(), false);
        }
    }

    private static int titleSettingsWidth() {
        return LicenseManager.isAdmin() ? 128 : 116;
    }

    public static PressableWidget createTitleSettingsButton(Screen parent, int width) {
        int bw = Math.min(titleSettingsWidth(), Math.max(88, width - 16));
        int bx = Math.max(8, width - bw - 8);
        int by = 6;
        return new HypeSettingsButton(bx, by, bw, 22, () -> {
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

        return new FlatButton(rx, 6, rw, 22, Text.literal(label), () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                mc.createIntegratedServerLoader().start(latest, () -> mc.setScreen(parent));
            }
        }).icon(Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/clock.png"))
          .accent(HypeUiTheme.accentPositive());
    }

    public static PressableWidget createPauseSettingsButton(Screen parent, int bx, int by, int bw, int bh) {
        return new HypeSettingsButton(bx, by, bw, bh, () ->
            MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(parent, true))
        );
    }
}
