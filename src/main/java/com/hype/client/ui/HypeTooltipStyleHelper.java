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

        int bg = 0xF0121217;
        int outer = 0xFF0A0A0E;
        int border = HypeUiTheme.border();
        int topAccent = HypeUiTheme.accentLive();

        // Outer silhouette + vertical/horizontal side strips matching MC tooltip geometry
        ctx.fill(ix, iy - 1, ix + iw, iy + ih + 1, z, bg);
        ctx.fill(ix - 1, iy, ix + iw + 1, iy + ih, z, bg);

        // Crisp 1px outer dark edge + hairline studio border
        ctx.fill(ix - 1, iy - 1, ix + iw + 1, iy, z, outer);
        ctx.fill(ix - 1, iy + ih, ix + iw + 1, iy + ih + 1, z, outer);
        ctx.fill(ix - 1, iy, ix, iy + ih, z, outer);
        ctx.fill(ix + iw, iy, ix + iw + 1, iy + ih, z, outer);

        // Inner hairline frame
        ctx.fill(ix, iy, ix + iw, iy + 1, z, topAccent);
        ctx.fill(ix, iy + ih - 1, ix + iw, iy + ih, z, border);
        ctx.fill(ix, iy + 1, ix + 1, iy + ih - 1, z, border);
        ctx.fill(ix + iw - 1, iy + 1, ix + iw, iy + ih - 1, z, border);
        return true;
    }
}
