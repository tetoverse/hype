package com.hype;

import com.google.gson.Gson;
import com.hype.client.ui.HypeWorldListBadgeHelper;
import com.hype.client.ui.HypeWorldsScreen;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.world.HypeWorldState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class WorldsHubTest {

    @Test
    void worldStatePersistsTelemetryAndSupportsLegacyJson() {
        Gson gson = new Gson();
        String legacyJson = "{\"mode\":\"PIT_TNT\",\"initialized\":true,\"createdAtMs\":5555}";
        HypeWorldState legacy = gson.fromJson(legacyJson, HypeWorldState.class);
        assertEquals(GameModeType.PIT_TNT, legacy.mode);
        assertFalse(legacy.pinned);
        assertEquals(0, legacy.pitWins);
        assertEquals(0, legacy.parkourBestTimeSec);

        HypeWorldState modern = new HypeWorldState(
            GameModeType.PIT_TNT, true, 9999L, null, 0L, 0, null
        );
        modern.pinned = true;
        modern.pitWins = 7;
        modern.pitLosses = 2;
        modern.pitBestStreak = 4;
        modern.pitTheme = HypeConfig.PitStadiumTheme.SAKURA_ARENA;
        modern.parkourBestTimeSec = 68;
        modern.parkourCompletions = 3;

        HypeWorldState restored = gson.fromJson(gson.toJson(modern), HypeWorldState.class);
        assertTrue(restored.pinned);
        assertEquals(7, restored.pitWins);
        assertEquals(2, restored.pitLosses);
        assertEquals(4, restored.pitBestStreak);
        assertEquals(HypeConfig.PitStadiumTheme.SAKURA_ARENA, restored.pitTheme);
        assertEquals(68, restored.parkourBestTimeSec);
        assertEquals(3, restored.parkourCompletions);
    }

    @Test
    void relativeTimeFormatsCleanlyInTurkishAndEnglish() {
        long now = 1_700_000_000_000L;
        assertEquals("Hiç oynanmadı", HypeWorldListBadgeHelper.formatRelativeTime(0L, now, true));
        assertEquals("Never played", HypeWorldListBadgeHelper.formatRelativeTime(0L, now, false));

        assertEquals("Az önce", HypeWorldListBadgeHelper.formatRelativeTime(now - 20_000L, now, true));
        assertEquals("Just now", HypeWorldListBadgeHelper.formatRelativeTime(now - 20_000L, now, false));

        assertEquals("12 dk önce", HypeWorldListBadgeHelper.formatRelativeTime(now - 12 * 60_000L, now, true));
        assertEquals("12m ago", HypeWorldListBadgeHelper.formatRelativeTime(now - 12 * 60_000L, now, false));

        assertEquals("3 sa önce", HypeWorldListBadgeHelper.formatRelativeTime(now - 3 * 3600_000L, now, true));
        assertEquals("3h ago", HypeWorldListBadgeHelper.formatRelativeTime(now - 3 * 3600_000L, now, false));

        assertEquals("5 gün önce", HypeWorldListBadgeHelper.formatRelativeTime(now - 5 * 86_400_000L, now, true));
        assertEquals("5d ago", HypeWorldListBadgeHelper.formatRelativeTime(now - 5 * 86_400_000L, now, false));
    }

    @Test
    void worldCategoryFiltersAndPinTogglingWork(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);

        Optional<HypeWorldState> pit = Optional.of(new HypeWorldState(GameModeType.PIT_TNT, true, 1L));
        Optional<HypeWorldState> sky = Optional.of(new HypeWorldState(
            GameModeType.PARKOUR, true, 1L, HypeConfig.ParkourMapType.SKY, 123L, 60, HypeConfig.SkyDifficulty.NORMAL
        ));
        Optional<HypeWorldState> spiral = Optional.of(new HypeWorldState(
            GameModeType.PARKOUR, true, 1L, HypeConfig.ParkourMapType.SPIRAL, 0L, 0, null
        ));
        Optional<HypeWorldState> classic = Optional.empty();

        assertTrue(HypeWorldListBadgeHelper.matchesCategory(pit, HypeWorldListBadgeHelper.WorldFilter.ALL, false));
        assertTrue(HypeWorldListBadgeHelper.matchesCategory(pit, HypeWorldListBadgeHelper.WorldFilter.PIT_TNT, false));
        assertFalse(HypeWorldListBadgeHelper.matchesCategory(sky, HypeWorldListBadgeHelper.WorldFilter.PIT_TNT, false));
        assertTrue(HypeWorldListBadgeHelper.matchesCategory(sky, HypeWorldListBadgeHelper.WorldFilter.SKY_PARKOUR, false));
        assertFalse(HypeWorldListBadgeHelper.matchesCategory(spiral, HypeWorldListBadgeHelper.WorldFilter.SKY_PARKOUR, false));
        assertTrue(HypeWorldListBadgeHelper.matchesCategory(spiral, HypeWorldListBadgeHelper.WorldFilter.SPIRAL_PARKOUR, false));
        assertTrue(HypeWorldListBadgeHelper.matchesCategory(classic, HypeWorldListBadgeHelper.WorldFilter.CLASSIC, false));
        assertTrue(HypeWorldListBadgeHelper.matchesCategory(pit, HypeWorldListBadgeHelper.WorldFilter.PINNED, true));
        assertFalse(HypeWorldListBadgeHelper.matchesCategory(pit, HypeWorldListBadgeHelper.WorldFilter.PINNED, false));

        assertFalse(HypeWorldListBadgeHelper.isWorldPinned("world_a", pit));
        assertTrue(HypeWorldListBadgeHelper.toggleWorldPin("world_a"));
        assertTrue(HypeWorldListBadgeHelper.isWorldPinned("world_a", pit));
        assertFalse(HypeWorldListBadgeHelper.toggleWorldPin("world_a"));
        assertFalse(HypeWorldListBadgeHelper.isWorldPinned("world_a", pit));
    }

    @Test
    void worldsScreenAndMixinMaintainStudioAndHygieneInvariants() throws Exception {
        String screenSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeWorldsScreen.java"), StandardCharsets.UTF_8);
        assertFalse(screenSrc.contains("fillGradient"), "HypeWorldsScreen must never use fillGradient");
        assertTrue(screenSrc.contains("HypeUiTheme.drawStudioCard("));
        assertTrue(screenSrc.contains("HypeUiTheme.drawHexPill("));
        assertTrue(screenSrc.contains("HypeUiTheme.drawPixelScrollbar("));
        assertTrue(screenSrc.contains("HypeUiTheme.drawRibbonBanner("));
        assertTrue(screenSrc.contains("HypeUiTheme.drawTooltipBox("));
        assertTrue(screenSrc.contains("HypePixelParticles.tickAndRender("));

        String mixinSrc = Files.readString(Path.of("src/main/java/com/hype/mixin/SelectWorldScreenMixin.java"), StandardCharsets.UTF_8);
        assertTrue(mixinSrc.contains("HypeWorldsScreen.tryRedirectFromVanilla"));
        assertFalse(mixinSrc.contains("->"), "SelectWorldScreenMixin must stay lambda-free");
    }

    @Test
    void workspaceBoundsFitCompactAndDesktopWithoutOverflow() throws Exception {
        int[][] viewports = new int[][]{{320, 240}, {427, 240}, {854, 480}};
        for (int[] vp : viewports) {
            int w = vp[0];
            int h = vp[1];
            int[] wb = HypeWorldsScreen.computeWorkspaceBounds(w, h);
            assertEquals(6, wb.length);
            int panelX = wb[0], panelW = wb[1], listX = wb[2], listW = wb[3], insX = wb[4], insW = wb[5];
            assertTrue(panelX >= 4, "panelX >= 4 for " + w);
            assertTrue(panelX + panelW <= w, "panel fits width for " + w);
            assertTrue(listX + listW < insX, "list and inspector do not touch for " + w);
            assertTrue(insX + insW <= panelX + panelW, "inspector stays inside panel for " + w);
            assertTrue(insW >= 100, "inspector retains minimum width for " + w);
        }
        String screenSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeWorldsScreen.java"), StandardCharsets.UTF_8);
        assertTrue(screenSrc.contains("WeakReference<SelectWorldScreen>"),
            "HypeWorldsScreen must use resize-safe WeakReference<SelectWorldScreen> for vanilla escape");
    }

    @Test
    void worldSortOrdersCycleAndKeepLivingBackdropInvariants() throws Exception {
        HypeWorldsScreen.WorldSort s = HypeWorldsScreen.WorldSort.RECENT;
        assertEquals("Son", s.label(true));
        assertEquals("Recent", s.label(false));
        s = s.next();
        assertEquals(HypeWorldsScreen.WorldSort.NAME, s);
        s = s.next();
        assertEquals(HypeWorldsScreen.WorldSort.MODE, s);
        s = s.next();
        assertEquals(HypeWorldsScreen.WorldSort.RECENT, s);

        String screenSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeWorldsScreen.java"), StandardCharsets.UTF_8);
        assertFalse(screenSrc.contains("fillGradient"), "HypeWorldsScreen must never use fillGradient");
        assertTrue(screenSrc.contains("drawPixelSkyBands("));
        assertTrue(screenSrc.contains("smoothScrollY"));
        assertTrue(screenSrc.contains("renderInspectorMiniStage("));
    }
}
