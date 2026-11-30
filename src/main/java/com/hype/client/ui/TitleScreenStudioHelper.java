package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * Helper holding all custom studio menu backdrop and header drawing outside com.hype.mixin.*.
 */
public final class TitleScreenStudioHelper {
    private TitleScreenStudioHelper() {}

    public static boolean isCustomThemeEnabled() {
        return ConfigManager.get().config().system.customMenuThemeEnabled;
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

        // Top studio header strip
        ctx.fill(0, 0, width, 28, 0xFF16161C);
        ctx.fill(0, 27, width, 28, HypeUiTheme.border());
        ctx.fill(0, 0, 3, 28, HypeUiTheme.accentLive());

        // Bottom studio status footer
        ctx.fill(0, height - 20, width, height, 0xFF141419);
        ctx.fill(0, height - 20, width, height - 19, HypeUiTheme.border());

        if (tr != null) {
            ctx.drawText(tr, "hype studio", 10, 10, HypeUiTheme.textPrimary(), false);
            int bx = 10 + tr.getWidth("hype studio") + 10;
            String badge = "TikTok LIVE";
            int bw = tr.getWidth(badge) + 8;
            if (bx + bw + 124 < width) {
                bx += HypeUiTheme.drawPill(ctx, tr, bx, 8, badge, 0xFF1E1E26, HypeUiTheme.border(), HypeUiTheme.accentWarn()) + 6;
                GameModeType mode = ConfigManager.get().config().system.activeGameMode;
                if (mode != null && bx + 110 < width) {
                    HypeUiTheme.drawPill(ctx, tr, bx, 8, mode.label(HypeText.isTurkish()), 0xFF191921, HypeUiTheme.border(), HypeUiTheme.textSecondary());
                }
            }

            String foot = "hype studio v" + HypeMod.MOD_VERSION + "  •  Fabric 1.21.1  •  " +
                (LicenseManager.isActivated() ? HypeText.tr("Lisans Aktif", "Licensed") : HypeText.tr("Aktivasyon Gerekli", "Unlicensed"));
            ctx.drawText(tr, foot, 10, height - 13, 0xFF7D7D8C, false);
        }
    }

    public static void renderPauseHeader(DrawContext ctx, int width, TextRenderer tr) {
        if (!isCustomThemeEnabled() || tr == null) return;
        String brand = "hype studio";
        boolean live = LiveService.get().getState().getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        String status = live ? HypeText.get("status.connected") : HypeText.get("status.disconnected");
        GameModeType mode = ConfigManager.get().config().system.activeGameMode;
        String modeTxt = mode != null ? mode.label(HypeText.isTurkish()) : "";

        int contentW = tr.getWidth(brand) + tr.getWidth(status) + (modeTxt.isEmpty() ? 0 : tr.getWidth(modeTxt) + 18) + 34;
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
        ctx.drawText(tr, brand, x + 8, y + 6, HypeUiTheme.textPrimary(), false);
        int sx = x + 14 + tr.getWidth(brand);
        sx += HypeUiTheme.drawPill(
            ctx, tr, sx, y + 4, status,
            live ? 0xFF183022 : 0xFF1B1B22,
            live ? HypeUiTheme.accentPositive() : HypeUiTheme.border(),
            live ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary()
        ) + 6;
        if (!modeTxt.isEmpty() && sx + tr.getWidth(modeTxt) + 10 <= x + pillW) {
            ctx.drawText(tr, modeTxt, sx, y + 6, HypeUiTheme.textSecondary(), false);
        }
    }

    public static ButtonWidget createTitleSettingsButton(Screen parent, int width) {
        String label = HypeText.get("settings.button");
        int bw = Math.max(96, Math.min(126, label.length() * 6 + 20));
        int bx = Math.max(8, width - bw - 8);
        int by = 4;
        return ButtonWidget.builder(Text.literal(label), btn -> {
            if (LicenseManager.isActivated()) {
                MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(parent, false));
            }
        }).dimensions(bx, by, bw, 20).build();
    }

    public static ButtonWidget createPauseSettingsButton(Screen parent, int bx, int by, int bw, int bh) {
        return ButtonWidget.builder(Text.literal(HypeText.get("settings.button")), btn ->
            MinecraftClient.getInstance().setScreen(new HypeSettingsScreen(parent, true))
        ).dimensions(bx, by, bw, bh).build();
    }
}
