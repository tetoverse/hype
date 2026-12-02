package com.hype.client.ui;

/**
 * Brightens dark-gray container headings (Mojang's 0x404040 shadowless text) during
 * dark matte HandledScreen renders so inventory, crafting, chest, anvil, and creative
 * labels remain crisp and readable against #1A1A20 surfaces.
 */
public final class HypeContainerTextHelper {
    private static final int VANILLA_CONTAINER_TEXT_RGB = 0x404040;
    private static final int LIGHT_CONTAINER_TEXT_RGB = 0xE2E2EA;

    private static final ThreadLocal<Integer> DARK_CONTAINER_DEPTH = ThreadLocal.withInitial(() -> 0);

    private HypeContainerTextHelper() {}

    public static void beginDarkContainerPass() {
        DARK_CONTAINER_DEPTH.set(DARK_CONTAINER_DEPTH.get() + 1);
    }

    public static void endDarkContainerPass() {
        int next = Math.max(0, DARK_CONTAINER_DEPTH.get() - 1);
        DARK_CONTAINER_DEPTH.set(next);
    }

    public static boolean isDarkContainerPass() {
        return DARK_CONTAINER_DEPTH.get() > 0 && TitleScreenStudioHelper.isCustomThemeEnabled();
    }

    public static int remapTextColor(int color, boolean shadow) {
        if (!shadow && isDarkContainerPass() && (color & 0x00FFFFFF) == VANILLA_CONTAINER_TEXT_RGB) {
            int alpha = (color >>> 24) == 0 ? 0xFF : (color >>> 24);
            return (alpha << 24) | LIGHT_CONTAINER_TEXT_RGB;
        }
        return color;
    }
}
