package com.hype.client.ui;

import com.hype.config.ConfigManager;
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
        // Deep flat matte studio canvas (#111115)
        ctx.fill(0, 0, width, height, 0xFF111115);

        // Subtle architectural 32px matte grid
        int gridColor = 0xFF17171D;
        for (int x = 0; x < width; x += 32) {
            ctx.fill(x, 26, x + 1, height, gridColor);
        }
        for (int y = 26; y < height; y += 32) {
            ctx.fill(0, y, width, y + 1, gridColor);
        }

        // Top studio header strip
        ctx.fill(0, 0, width, 26, 0xFF16161B);
        ctx.fill(0, 25, width, 26, HypeUiTheme.border());
        ctx.fill(0, 0, 3, 26, HypeUiTheme.accentLive());

        if (tr != null) {
            ctx.drawText(tr, "hype studio", 10, 9, HypeUiTheme.textPrimary(), false);
            String badge = "TikTok LIVE";
            int bw = tr.getWidth(badge);
            int bx = 10 + tr.getWidth("hype studio") + 10;
            if (bx + bw + 120 < width) {
                HypeUiTheme.drawPanel(ctx, bx, 6, bw + 10, 14, 0xFF1E1E25, HypeUiTheme.border());
                ctx.drawText(tr, badge, bx + 5, 9, HypeUiTheme.accentWarn(), false);
            }
        }
    }

    public static void renderPauseHeader(DrawContext ctx, int width, TextRenderer tr) {
        if (!isCustomThemeEnabled() || tr == null) return;
        String brand = "hype studio";
        boolean live = LiveService.get().getState().getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        String status = live ? HypeText.get("status.connected") : HypeText.get("status.disconnected");
        int pillW = Math.min(width - 16, tr.getWidth(brand) + tr.getWidth(status) + 28);
        int x = 8;
        int y = 8;
        HypeUiTheme.drawPanel(ctx, x, y, pillW, 18, HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.94f), HypeUiTheme.border());
        ctx.fill(x, y, x + 3, y + 18, live ? HypeUiTheme.accentLive() : HypeUiTheme.accentWarn());
        ctx.drawText(tr, brand, x + 8, y + 5, HypeUiTheme.textPrimary(), false);
        int sx = x + 16 + tr.getWidth(brand);
        ctx.drawText(tr, status, sx, y + 5, live ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary(), false);
    }

    public static ButtonWidget createTitleSettingsButton(Screen parent, int width) {
        String label = HypeText.get("settings.button");
        int bw = Math.max(96, Math.min(126, label.length() * 6 + 20));
        int bx = Math.max(8, width - bw - 8);
        int by = 3;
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
