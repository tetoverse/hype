package com.hype;

import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HudLayoutPresetTest {

    private static final Map<String, int[]> WORST_CASE_BASE_SIZES = Map.ofEntries(
        Map.entry("live_bar", new int[]{244, 38}),
        Map.entry("game_bar", new int[]{234, 60}),
        Map.entry("hype_meter", new int[]{164, 28}),
        Map.entry("queue_pill", new int[]{164, 22}),
        Map.entry("gift_guide", new int[]{192, 108}),
        Map.entry("goal_bar", new int[]{192, 40}),
        Map.entry("event_feed", new int[]{190, 99}),
        Map.entry("leaderboard", new int[]{190, 99}),
        Map.entry("parkour_altimeter", new int[]{52, 122}),
        Map.entry("studio_banner", new int[]{222, 50}),
        Map.entry("brand_mark", new int[]{74, 24})
    );

    @Test
    void horizontalAndVerticalPresetsHaveZeroOverlapAtCommonResolutions() {
        int[][] resolutions = {{640, 360}, {960, 540}};
        HypeConfig.HudPreset[] presets = {
            HypeConfig.HudPreset.HORIZONTAL_16_9,
            HypeConfig.HudPreset.VERTICAL_9_16
        };

        for (HypeConfig.HudPreset preset : presets) {
            Map<String, HypeConfig.WidgetLayout> widgets = HypeConfig.HudConfig.buildPreset(preset);
            assertTrue(widgets.containsKey("studio_banner"), preset + " must include movable studio_banner widget");
            for (int[] res : resolutions) {
                int sw = res[0];
                int sh = res[1];
                Map<String, int[]> boxes = new LinkedHashMap<>();
                for (var entry : widgets.entrySet()) {
                    String id = entry.getKey();
                    HypeConfig.WidgetLayout wl = entry.getValue();
                    int[] base = WORST_CASE_BASE_SIZES.get(id);
                    assertNotNull(base, "Missing base size for widget: " + id);
                    float scale = Math.max(0.5f, Math.min(2.0f, wl.scale));
                    int w = Math.round(base[0] * scale);
                    int h = Math.round(base[1] * scale);
                    int px = Math.max(2, Math.min(Math.max(2, sw - w - 2), (int) Math.round(wl.x * sw)));
                    int py = Math.max(2, Math.min(Math.max(2, sh - h - 2), (int) Math.round(wl.y * sh)));
                    boxes.put(id, new int[]{px, py, w, h});
                }

                var keys = boxes.keySet().stream().toList();
                for (int i = 0; i < keys.size(); i++) {
                    for (int j = i + 1; j < keys.size(); j++) {
                        String aId = keys.get(i);
                        String bId = keys.get(j);
                        int[] a = boxes.get(aId);
                        int[] b = boxes.get(bId);
                        boolean overlapX = a[0] < b[0] + b[2] && a[0] + a[2] > b[0];
                        boolean overlapY = a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
                        assertFalse(overlapX && overlapY,
                            String.format("Preset %s overlap at %dx%d between %s (%d,%d,%dx%d) and %s (%d,%d,%dx%d)",
                                preset, sw, sh, aId, a[0], a[1], a[2], a[3], bId, b[0], b[1], b[2], b[3]));
                    }
                }
            }
        }
    }

    @Test
    void ensureDefaultsRepairsCorruptedNullFields() {
        HypeConfig cfg = new HypeConfig();
        cfg.connection.providerType = null;
        cfg.connection.giftComboMode = null;
        cfg.connection.username = null;
        cfg.connection.websocketUrl = "";
        cfg.system.language = null;
        cfg.system.activeGameMode = null;
        cfg.system.activeProfileId = null;
        cfg.system.ttsTemplate = null;
        cfg.system.licenseServerUrl = "  ";
        cfg.hud.widgets = null;

        cfg.ensureDefaults();

        assertEquals(HypeConfig.ProviderType.DIRECT_TIKTOK, cfg.connection.providerType);
        assertEquals(HypeConfig.GiftComboMode.ON_FINISH, cfg.connection.giftComboMode);
        assertEquals("", cfg.connection.username);
        assertEquals("ws://localhost:21213/", cfg.connection.websocketUrl);
        assertEquals("tr", cfg.system.language);
        assertEquals(GameModeType.PIT_TNT, cfg.system.activeGameMode);
        assertEquals("tnt_cukur_klasik", cfg.system.activeProfileId);
        assertFalse(cfg.system.ttsTemplate.isBlank());
        assertEquals("https://hype.iloveteto.com", cfg.system.licenseServerUrl);
        assertEquals(11, cfg.hud.widgets.size());
    }
}
