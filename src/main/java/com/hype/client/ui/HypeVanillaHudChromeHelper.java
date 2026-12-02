package com.hype.client.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * Clean matte chrome accents for vanilla in-game chat input and screen overlays.
 * Never alters vanilla video settings screen.
 */
public final class HypeVanillaHudChromeHelper {
    private HypeVanillaHudChromeHelper() {}

    public static void renderChatInputFrame(DrawContext ctx, int width, int height) {
        if (!TitleScreenStudioHelper.isCustomThemeEnabled()) return;
        int x1 = 2;
        int y1 = height - 15;
        int x2 = width - 2;
        int y2 = height - 1;
        HypeUiTheme.drawPanel(ctx, x1, y1, x2 - x1, y2 - y1, 0xEC111116, HypeUiTheme.border());
        ctx.fill(x1 + 1, y1 + 1, x1 + 3, y2 - 1, HypeUiTheme.accentLive());
    }
}
