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
        int w = x2 - x1;
        int h = y2 - y1;
        HypeUiTheme.drawChamferedRect(ctx, x1, y1, w, h, 2, 0xEC111116);
        HypeUiTheme.drawChamferedBorder(ctx, x1, y1, w, h, 2, HypeUiTheme.border());
        ctx.fill(x1 + 2, y1 + 1, x2 - 2, y1 + 2, 0x16FFFFFF);
        ctx.fill(x1, y1 + 2, x1 + 2, y2 - 2, HypeUiTheme.accentLive());
    }
}
