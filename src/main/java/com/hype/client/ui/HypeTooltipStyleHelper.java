package com.hype.client.ui;

import net.minecraft.client.gui.DrawContext;

/**
 * Replaces vanilla's purple gradient tooltip chrome with the flat matte hype studio frame.
 * Zero gradients, zero inner classes inside mixins.
 */
public final class HypeTooltipStyleHelper {
    private HypeTooltipStyleHelper() {}

    public static boolean renderMatteTooltip(DrawContext ctx, int x, int y, int width, int height, int z) {
        if (!TitleScreenStudioHelper.isCustomThemeEnabled()) {
            return false;
        }
        int ix = x - 3;
        int iy = y - 3;
        int iw = Math.max(8, width + 6);
        int ih = Math.max(8, height + 6);

        int bg = 0xF2121217;
        int outer = 0xE007070A;
        int border = HypeUiTheme.border();
        int topAccent = HypeUiTheme.accentLive();
        int cut = (iw >= 14 && ih >= 14) ? 2 : 1;

        // Chamfered pixel silhouette + matte studio fill + crisp 1px chamfered border
        HypeUiTheme.drawChamferedRectZ(ctx, ix - 1, iy - 1, iw + 2, ih + 2, cut + 1, z, outer);
        HypeUiTheme.drawChamferedRectZ(ctx, ix, iy, iw, ih, cut, z, bg);
        HypeUiTheme.drawChamferedBorderZ(ctx, ix, iy, iw, ih, cut, z, border);

        // Top highlight hairline & left accent rail inside chamfered bounds
        if (iw > cut * 2 + 2) {
            ctx.fill(ix + cut, iy, ix + iw - cut, iy + 1, z, topAccent);
            ctx.fill(ix + cut + 1, iy + 1, ix + iw - cut - 1, iy + 2, z, 0x1EFFFFFF);
        }
        if (ih > cut * 2 + 2) {
            ctx.fill(ix, iy + cut, ix + 2, iy + ih - cut, z, topAccent);
        }
        return true;
    }
}
