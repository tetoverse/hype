package com.hype;

import com.hype.client.ui.ActivationScreen;
import com.hype.client.ui.HypeTitleScreen;
import com.hype.client.ui.HypeWorldListBadgeHelper;
import com.hype.client.ui.TitleScreenStudioHelper;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.*;

class TitleScreenRemakeTest {

    @Test
    void scanStudioSummaryHandlesMissingEmptyMixedAndPinnedSaves(@TempDir Path tempDir) throws Exception {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir.resolve("cfg"));

        assertEquals(HypeWorldListBadgeHelper.StudioSavesOverview.EMPTY,
            HypeWorldListBadgeHelper.scanStudioSummary(null));
        assertEquals(HypeWorldListBadgeHelper.StudioSavesOverview.EMPTY,
            HypeWorldListBadgeHelper.scanStudioSummary(tempDir.resolve("does_not_exist")));

        Path saves = tempDir.resolve("saves");
        Files.createDirectories(saves);
        assertEquals(0, HypeWorldListBadgeHelper.scanStudioSummary(saves).totalWorlds());

        // Non-world directory (e.g. backups) must be ignored
        Files.createDirectories(saves.resolve("backups"));

        // Vanilla world without hype_world.json
        Path vanilla = saves.resolve("vanilla_survival");
        Files.createDirectories(vanilla);
        Files.writeString(vanilla.resolve("level.dat"), "stub", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(vanilla.resolve("level.dat"), FileTime.fromMillis(10_000L));

        // Corrupt studio json world counts as total world, not studio world
        Path corrupt = saves.resolve("corrupt_world");
        Files.createDirectories(corrupt);
        Files.writeString(corrupt.resolve("level.dat"), "stub", StandardCharsets.UTF_8);
        Files.writeString(corrupt.resolve("hype_world.json"), "{broken", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(corrupt.resolve("level.dat"), FileTime.fromMillis(15_000L));

        // Older TNT Pit studio world (pinned via hype_world.json)
        Path pit = saves.resolve("pit_arena");
        Files.createDirectories(pit);
        Files.writeString(pit.resolve("level.dat"), "stub", StandardCharsets.UTF_8);
        Files.writeString(pit.resolve("hype_world.json"),
            "{\"mode\":\"PIT_TNT\",\"initialized\":true,\"pinned\":true}", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(pit.resolve("level.dat"), FileTime.fromMillis(20_000L));

        // Newer Sky Parkour studio world
        Path sky = saves.resolve("sky_course");
        Files.createDirectories(sky);
        Files.writeString(sky.resolve("level.dat"), "stub", StandardCharsets.UTF_8);
        Files.writeString(sky.resolve("hype_world.json"),
            "{\"mode\":\"PARKOUR\",\"initialized\":true,\"parkourMapType\":\"SKY\"}", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(sky.resolve("level.dat"), FileTime.fromMillis(30_000L));

        var overview = HypeWorldListBadgeHelper.scanStudioSummary(saves);
        assertEquals(4, overview.totalWorlds());
        assertEquals(2, overview.studioWorlds());
        assertEquals(1, overview.pinnedWorlds());
        assertTrue(overview.latestStudioWorld().isPresent());
        assertEquals("sky_course", overview.latestStudioWorld().get().folderName());
        assertEquals(GameModeType.PARKOUR, overview.latestStudioWorld().get().meta().orElseThrow().mode);
        assertTrue(overview.latestAnyWorld().isPresent());
        assertEquals("sky_course", overview.latestAnyWorld().get().folderName());
    }

    @Test
    void presetCyclersWrapCleanlyAndHandleNulls() {
        assertEquals(HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON, TitleScreenStudioHelper.nextThemePreset(null));
        HypeConfig.StudioThemePreset theme = HypeConfig.StudioThemePreset.values()[0];
        for (int i = 0; i < HypeConfig.StudioThemePreset.values().length; i++) {
            theme = TitleScreenStudioHelper.nextThemePreset(theme);
        }
        assertEquals(HypeConfig.StudioThemePreset.values()[0], theme);

        assertEquals(HypeConfig.StudioSkyMood.STUDIO_DAY, TitleScreenStudioHelper.nextSkyMood(null));
        HypeConfig.StudioSkyMood mood = HypeConfig.StudioSkyMood.values()[0];
        for (int i = 0; i < HypeConfig.StudioSkyMood.values().length; i++) {
            mood = TitleScreenStudioHelper.nextSkyMood(mood);
        }
        assertEquals(HypeConfig.StudioSkyMood.values()[0], mood);

        assertEquals(HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS, TitleScreenStudioHelper.nextStadiumTheme(null));
        HypeConfig.PitStadiumTheme stadium = HypeConfig.PitStadiumTheme.values()[0];
        for (int i = 0; i < HypeConfig.PitStadiumTheme.values().length; i++) {
            stadium = TitleScreenStudioHelper.nextStadiumTheme(stadium);
        }
        assertEquals(HypeConfig.PitStadiumTheme.values()[0], stadium);

        assertEquals(HypeConfig.SkyDifficulty.EASY, TitleScreenStudioHelper.nextSkyDifficulty(null));
        HypeConfig.SkyDifficulty diff = HypeConfig.SkyDifficulty.values()[0];
        for (int i = 0; i < HypeConfig.SkyDifficulty.values().length; i++) {
            diff = TitleScreenStudioHelper.nextSkyDifficulty(diff);
        }
        assertEquals(HypeConfig.SkyDifficulty.values()[0], diff);
    }

    @Test
    void splashPercentFormattingClampsBoundariesAndNonFiniteValues() {
        assertEquals("0%", TitleScreenStudioHelper.formatSplashPercent(0.0f));
        assertEquals("50%", TitleScreenStudioHelper.formatSplashPercent(0.5f));
        assertEquals("100%", TitleScreenStudioHelper.formatSplashPercent(1.0f));
        assertEquals("0%", TitleScreenStudioHelper.formatSplashPercent(-0.4f));
        assertEquals("100%", TitleScreenStudioHelper.formatSplashPercent(1.8f));
        assertEquals("0%", TitleScreenStudioHelper.formatSplashPercent(Float.NaN));
        assertEquals("0%", TitleScreenStudioHelper.formatSplashPercent(Float.POSITIVE_INFINITY));
        assertEquals("0%", TitleScreenStudioHelper.formatSplashPercent(Float.NEGATIVE_INFINITY));
    }

    @Test
    void titleScreenRemakeAndMixinEnforceStudioAndHygieneInvariants() throws Exception {
        String titleSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleScreen.java"), StandardCharsets.UTF_8);
        assertFalse(titleSrc.contains("fillGradient"), "HypeTitleScreen must never use fillGradient");
        assertFalse(titleSrc.contains("new TextFieldWidget("), "HypeTitleScreen must use StudioTextField");
        assertTrue(titleSrc.contains("new StudioTextField("));
        assertTrue(titleSrc.contains("HypeUiTheme.drawStudioCard("));
        assertTrue(titleSrc.contains("HypeUiTheme.drawHexPill("));
        assertTrue(titleSrc.contains("HypeUiTheme.drawRibbonBanner("));
        assertTrue(titleSrc.contains("HypeUiTheme.drawTooltipBox("));
        assertTrue(titleSrc.contains("HypePixelParticles.tickAndRender("));
        assertTrue(titleSrc.contains("new HypeSettingsButton("));
        assertTrue(titleSrc.contains("openVanillaTitleScreen"));
        assertTrue(titleSrc.contains("tryRedirectFromVanilla"));
        // Focused channel input must return before letter hotkeys execute
        assertTrue(titleSrc.contains("return super.keyPressed(keyCode, scanCode, modifiers);"));

        String mixinSrc = Files.readString(Path.of("src/main/java/com/hype/mixin/TitleScreenUiMixin.java"), StandardCharsets.UTF_8);
        assertTrue(mixinSrc.contains("HypeTitleScreen.tryRedirectFromVanilla"));
        assertFalse(mixinSrc.contains("->"), "TitleScreenUiMixin must stay lambda-free");
        assertFalse(mixinSrc.contains("::"), "TitleScreenUiMixin must stay method-reference-free");

        String helperSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/TitleScreenStudioHelper.java"), StandardCharsets.UTF_8);
        assertTrue(helperSrc.contains("drawPixelHexBadge("));
        assertTrue(helperSrc.contains("drawPixelSpinner("));
        assertTrue(helperSrc.contains("formatSplashPercent("));
    }

    @Test
    void autoConnectOnJoinRespectsActiveSessionAndProvider() {
        assertFalse(LiveService.shouldAutoConnectOnJoin(null, null));

        HypeConfig.ConnectionConfig conn = new HypeConfig.ConnectionConfig();
        conn.autoConnectOnJoin = false;
        conn.providerType = HypeConfig.ProviderType.DIRECT_TIKTOK;
        conn.username = "streamer";
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, null));

        conn.autoConnectOnJoin = true;
        conn.username = "  ";
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, null));

        conn.username = "streamer";
        LiveSessionState state = new LiveSessionState();
        state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, "idle");
        assertTrue(LiveService.shouldAutoConnectOnJoin(conn, state));

        state.setStatus(LiveSessionState.ConnectionStatus.CONNECTING, "connecting");
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, state));

        state.setStatus(LiveSessionState.ConnectionStatus.CONNECTED, "live");
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, state));

        conn.providerType = HypeConfig.ProviderType.WEBSOCKET;
        conn.websocketUrl = " ";
        state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, "idle");
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, state));

        conn.websocketUrl = "ws://localhost:21213/";
        assertTrue(LiveService.shouldAutoConnectOnJoin(conn, state));

        state.setStatus(LiveSessionState.ConnectionStatus.CONNECTED, "live");
        assertFalse(LiveService.shouldAutoConnectOnJoin(conn, state));
    }

    @Test
    void activationCardBoundsFitCompactAndStandardViewports() {
        int[][] viewports = new int[][]{{320, 240}, {427, 240}, {854, 480}};
        for (int[] vp : viewports) {
            int w = vp[0];
            int h = vp[1];
            int[] b = ActivationScreen.computeCardBounds(w, h);
            assertEquals(4, b.length);
            assertTrue(b[0] >= 4, "cx >= 4 for " + w + "x" + h);
            assertTrue(b[1] >= 28, "cy >= 28 for " + w + "x" + h);
            assertTrue(b[2] >= 220, "cardW >= 220 for " + w + "x" + h);
            assertTrue(b[0] + b[2] <= w, "card right fits inside width " + w);
            assertTrue(b[1] + b[3] <= h - 18, "card bottom clears footer for height " + h);
        }
    }

    @Test
    void stageLayoutKeepsSpineAvatarAndFloatingPodsClearAcrossViewports() {
        int[][] viewports = new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}, {1280, 720}};
        for (int[] vp : viewports) {
            int w = vp[0];
            int h = vp[1];
            HypeTitleScreen.StageLayout l = HypeTitleScreen.computeStageLayout(w, h);
            assertTrue(l.spineX() >= 8, "spineX >= 8 for " + w + "x" + h);
            assertTrue(l.spineRightX() < l.livePodX(), "left spine clears bottom-right LIVE pod for " + w + "x" + h);
            assertTrue(l.livePodX() + l.livePodW() <= w - 4, "LIVE pod fits width for " + w + "x" + h);
            assertTrue(l.livePodY() + l.livePodH() <= l.tickerY(), "LIVE pod clears bottom ticker for " + w + "x" + h);
            assertTrue(l.modeBarY() + l.modeBarH() <= l.tickerY(), "mode bar clears ticker for " + w + "x" + h);
            int navBottom = l.navY() + 5 * l.navItemH() + 4 * l.navGap();
            assertTrue(navBottom <= l.modeBarY(), "nav spine stays above mode bar for " + w + "x" + h);
            assertTrue(l.drawerY() >= l.topPillY() + l.topPillH(), "drawer clears top utility cluster for " + w + "x" + h);
            assertTrue(l.drawerY() + l.drawerH() <= l.livePodY(), "drawer clears LIVE pod for " + w + "x" + h);
            if (l.avatarScale() > 0) {
                int pedHalf = Math.max(22, 9 * l.avatarScale() + 5);
                assertTrue(l.avatarCenterX() - pedHalf > l.spineRightX(), "avatar clears left spine for " + w + "x" + h);
                assertTrue(l.avatarCenterX() + pedHalf < l.livePodX(), "avatar clears LIVE pod for " + w + "x" + h);
                int figTop = l.avatarPedestalY() - (4 * l.avatarScale() + 4) - 32 * l.avatarScale();
                assertTrue(figTop > l.topPillY() + l.topPillH(), "avatar head clears top pills for " + w + "x" + h);
                assertTrue(l.avatarPedestalY() + 20 <= l.tickerY(), "avatar nameplate clears ticker for " + w + "x" + h);
            }
        }
    }

    @Test
    void titleBackdropAndAvatarStageEnforcePixelHygieneInvariants() throws Exception {
        String backdropSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleBackdropRenderer.java"), StandardCharsets.UTF_8);
        assertFalse(backdropSrc.contains("fillGradient"), "HypeTitleBackdropRenderer must never use fillGradient");
        assertTrue(backdropSrc.contains("HypeUiTheme.drawPixelSkyBands("));
        assertTrue(backdropSrc.contains("HypePixelParticles."));

        String avatarSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleAvatarStage.java"), StandardCharsets.UTF_8);
        assertFalse(avatarSrc.contains("fillGradient"), "HypeTitleAvatarStage must never use fillGradient");
        assertTrue(avatarSrc.contains("HypeUiTheme.withAlphaBlend("));
        assertTrue(avatarSrc.contains("HypeUiTheme.drawTextureRegionUnblended("));
        assertTrue(avatarSrc.contains("HypePixelParticles.spawnRadialRing("));
        assertTrue(avatarSrc.contains("SkinTextures"));
    }

    @Test
    void studioSpineNavButtonAndEnhancedStageEnforceHygiene() throws Exception {
        String spineBtnSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/StudioSpineNavButton.java"), StandardCharsets.UTF_8);
        assertFalse(spineBtnSrc.contains("fillGradient"), "StudioSpineNavButton must never use fillGradient");
        assertTrue(spineBtnSrc.contains("HypePixelParticles.spawnBurst("));
        assertTrue(spineBtnSrc.contains("HypeUiTheme.drawHeaderSweepGlint("));

        String titleSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleScreen.java"), StandardCharsets.UTF_8);
        assertTrue(titleSrc.contains("new StudioSpineNavButton("));
        assertTrue(titleSrc.contains("renderStageTelemetryBadge("));

        String backdropSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleBackdropRenderer.java"), StandardCharsets.UTF_8);
        assertTrue(backdropSrc.contains("renderTwoTierHorizon("));
        assertTrue(backdropSrc.contains("renderSkyRocket("));
        assertTrue(backdropSrc.contains("shakeUntilMs"));

        String avatarSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTitleAvatarStage.java"), StandardCharsets.UTF_8);
        assertTrue(avatarSrc.contains("renderHeldModeProp("));
        assertTrue(avatarSrc.contains("clickCombo"));
    }

    @Test
    void liveDockHitboxPreventsBackdropClickThrough() {
        HypeTitleScreen.StageLayout l = HypeTitleScreen.computeStageLayout(854, 480);
        int podCx = l.livePodX() + l.livePodW() / 2;
        int podCy = l.livePodY() + l.livePodH() / 2;
        int drawerCy = l.drawerY() + l.drawerH() / 2;

        assertTrue(HypeTitleScreen.isInsideLiveDock(l, false, podCx, podCy));
        assertFalse(HypeTitleScreen.isInsideLiveDock(l, false, podCx, drawerCy));
        assertTrue(HypeTitleScreen.isInsideLiveDock(l, true, podCx, drawerCy));
        assertFalse(HypeTitleScreen.isInsideLiveDock(l, true, l.spineRightX() + 40, l.topPillY() + 60));
    }

    @Test
    void allUiIconDrawsUseAlphaBlendedHelpers() throws Exception {
        String[] iconSafeFiles = new String[]{
            "src/main/java/com/hype/client/ui/HypeWorldsScreen.java",
            "src/main/java/com/hype/client/ui/HypeSettingsScreen.java",
            "src/main/java/com/hype/client/ui/SettingsForm.java",
            "src/main/java/com/hype/client/ui/HypeTitleScreen.java",
            "src/main/java/com/hype/client/ui/HypeTitleAvatarStage.java",
            "src/main/java/com/hype/client/ui/StudioSpineNavButton.java",
            "src/main/java/com/hype/client/ui/HypeWorldCreatorUi.java"
        };
        for (String rel : iconSafeFiles) {
            String src = Files.readString(Path.of(rel), StandardCharsets.UTF_8);
            assertFalse(src.contains("ctx.drawTexture("),
                rel + " should use HypeUiTheme.drawIcon / drawIcon16 / drawTextureRegion instead of raw ctx.drawTexture(");
        }
    }

    @Test
    void activationAndPauseChromeEnforceLivingPixelStyle() throws Exception {
        String actSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/ActivationScreen.java"), StandardCharsets.UTF_8);
        assertFalse(actSrc.contains("fillGradient"), "ActivationScreen must never use fillGradient");
        assertTrue(actSrc.contains("HypeUiTheme.drawPixelSkyBands("));
        assertTrue(actSrc.contains("HypeUiTheme.drawAnimatedMarqueeBorder("));

        String helperSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/TitleScreenStudioHelper.java"), StandardCharsets.UTF_8);
        assertFalse(helperSrc.contains("fillGradient"), "TitleScreenStudioHelper must never use fillGradient");
        assertTrue(helperSrc.contains("drawHeaderSweepGlint("));
        assertTrue(helperSrc.contains("drawPixelEqBars("));
    }

    @Test
    void titleBackdropAutoCyclesAndHonorsManualHold() {
        long cycle = HypeTitleScreen.AUTO_STAGE_CYCLE_MS;
        assertEquals(0, HypeTitleScreen.resolveShowcaseModeIndex(0, 0L, false));
        assertEquals(1, HypeTitleScreen.resolveShowcaseModeIndex(0, cycle, false));
        assertEquals(2, HypeTitleScreen.resolveShowcaseModeIndex(0, cycle * 2, false));
        assertEquals(0, HypeTitleScreen.resolveShowcaseModeIndex(0, cycle * 3, false));
        assertEquals(2, HypeTitleScreen.resolveShowcaseModeIndex(1, cycle, false));
        // Manual hold locks showcase on configured mode until timeout
        assertEquals(1, HypeTitleScreen.resolveShowcaseModeIndex(1, cycle * 2, true));
    }
}
