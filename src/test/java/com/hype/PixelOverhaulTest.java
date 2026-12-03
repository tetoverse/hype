package com.hype;

import com.hype.client.ui.HypePixelParticles;
import com.hype.client.ui.HypeUiTheme;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PixelOverhaulTest {

    @AfterEach
    void cleanupChannels() {
        HypePixelParticles.clear(HypePixelParticles.CHANNEL_HUD);
        HypePixelParticles.clear(HypePixelParticles.CHANNEL_UI);
        HypePixelParticles.clear("test_chan");
    }

    @Test
    void particleEngineSpawnsStepsExpiresAndCapsPerChannel() {
        HypePixelParticles.clear("test_chan");
        assertEquals(0, HypePixelParticles.count("test_chan"));

        int[] palette = new int[]{0xFFC94040, 0xFFD4A338, 0xFF3FA363};
        HypePixelParticles.spawnBurst("test_chan", 100.0, 100.0, 12, palette, 20.0, 60.0, 40.0, 0.5, HypePixelParticles.Shape.STAR);
        assertEquals(12, HypePixelParticles.count("test_chan"));
        assertEquals(0, HypePixelParticles.count(HypePixelParticles.CHANNEL_HUD));

        // Step 0.2s -> particles still alive
        HypePixelParticles.step("test_chan", 0.2);
        assertEquals(12, HypePixelParticles.count("test_chan"));

        // Step past maxLifeSec (0.5 * 1.25 = 0.625s max) -> all expired
        for (int i = 0; i < 12; i++) {
            HypePixelParticles.step("test_chan", 0.08);
        }
        assertEquals(0, HypePixelParticles.count("test_chan"));

        // Cap enforcement at 180 particles per channel
        HypePixelParticles.spawnBurst("test_chan", 50.0, 50.0, 250, palette, 10.0, 30.0, 0.0, 2.0, HypePixelParticles.Shape.SPARK);
        assertEquals(180, HypePixelParticles.count("test_chan"));
    }

    @Test
    void particleEngineHandlesEmptyInputsAndNullContextSafely() {
        HypePixelParticles.spawnBurst("test_chan", 0, 0, 5, new int[]{}, 10, 20, 0, 1.0, HypePixelParticles.Shape.CONFETTI);
        HypePixelParticles.spawnBurst("test_chan", 0, 0, 0, new int[]{0xFFFFFFFF}, 10, 20, 0, 1.0, HypePixelParticles.Shape.CONFETTI);
        HypePixelParticles.spawnEmberStream("test_chan", 0, 0, 10, 5, null);
        HypePixelParticles.spawnAmbientMotes("test_chan", 5, 5, 10, new int[]{0xFFFFFFFF});
        assertEquals(0, HypePixelParticles.count("test_chan"));

        assertDoesNotThrow(() -> HypePixelParticles.render(null, "test_chan"));
        assertDoesNotThrow(() -> HypePixelParticles.step("nonexistent", 0.016));
    }

    @Test
    void chamferedAndRibbonPrimitivesHandleTinyBoundsAndAreWiredIntoUi() throws IOException {
        // Early-return edge cases on zero/tiny dimensions must not touch null DrawContext
        assertDoesNotThrow(() -> HypeUiTheme.drawChamferedRect(null, 0, 0, 0, 10, 2, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawChamferedRect(null, 0, 0, 10, 0, 2, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawChamferedBorder(null, 0, 0, 1, 1, 2, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawChamferedRectZ(null, 0, 0, 0, 10, 2, 400, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawChamferedBorderZ(null, 0, 0, 1, 1, 2, 400, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawPixelBolt(null, 0, 0, 0xFFFFFFFF));
        assertDoesNotThrow(() -> HypeUiTheme.drawPixelTrophy(null, 0, 0, 0xFFD4A338, 0xFFF8F8FA));
        assertDoesNotThrow(() -> HypeUiTheme.drawPixelChevronPulse(null, 0, 0, 1000L, 0xFF333333, 0xFF3FA363));
        assertDoesNotThrow(() -> HypeUiTheme.drawRibbonBanner(null, 0, 0, 4, 4, 3, 0xFF000000, 0xFFFFFFFF, 0));

        String hudSrc = Files.readString(Path.of("src/main/java/com/hype/client/hud/HypeHudRenderer.java"), StandardCharsets.UTF_8);
        assertTrue(hudSrc.contains("drawRibbonBanner("), "HypeHudRenderer should use drawRibbonBanner");
        assertTrue(hudSrc.contains("HypePixelParticles."), "HypeHudRenderer should wire HypePixelParticles");

        String btnSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/FlatButton.java"), StandardCharsets.UTF_8);
        assertTrue(btnSrc.contains("drawChamferedRect("), "FlatButton should use pixel-chamfered frames");
        assertTrue(btnSrc.contains("HypePixelParticles.spawnRadialRing"), "FlatButton should emit radial ring burst on click");

        // Every screen hosting FlatButton must tick & render CHANNEL_UI so click bursts never orphan
        for (String screenPath : new String[]{
            "src/main/java/com/hype/client/ui/HypeSettingsScreen.java",
            "src/main/java/com/hype/client/ui/ActivationScreen.java",
            "src/main/java/com/hype/client/ui/RuleEditorScreen.java",
            "src/main/java/com/hype/client/ui/GiftPickerScreen.java",
            "src/main/java/com/hype/client/ui/HypeWorldsScreen.java",
            "src/main/java/com/hype/client/ui/HypeTitleScreen.java",
            "src/main/java/com/hype/client/ui/HypeWorldCreatorUi.java",
            "src/main/java/com/hype/client/hud/HudEditorScreen.java"
        }) {
            String src = Files.readString(Path.of(screenPath), StandardCharsets.UTF_8);
            assertTrue(src.contains("HypePixelParticles.tickAndRender("), screenPath + " must tick & render UI particles");
        }

        String settingsSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeSettingsScreen.java"), StandardCharsets.UTF_8);
        assertTrue(settingsSrc.contains("lastRailNs"), "HypeSettingsScreen tab rail glide must be frame-rate independent via nanoTime");
        assertTrue(hudSrc.contains("maxCardW - notch * 2"), "renderStudioBanner must reserve space for swallowtail notches");

        String tooltipSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeTooltipStyleHelper.java"), StandardCharsets.UTF_8);
        assertTrue(tooltipSrc.contains("drawChamferedRectZ("), "HypeTooltipStyleHelper should use chamfered Z-layered frame");

        String formSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/SettingsForm.java"), StandardCharsets.UTF_8);
        assertTrue(formSrc.contains("thumbAnim"), "SettingsForm toggle switches should animate thumb glide");
        assertTrue(formSrc.contains("drawChamferedRect("), "SettingsForm color swatches should be chamfered");

        String settingsBtnSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeSettingsButton.java"), StandardCharsets.UTF_8);
        assertTrue(settingsBtnSrc.contains("HypePixelParticles.spawnBurst"), "HypeSettingsButton should emit particle burst on click");
        assertTrue(settingsBtnSrc.contains("drawPixelEqBars("), "HypeSettingsButton should render live EQ bars");

        assertTrue(hudSrc.contains("drawPixelTrophy("), "HypeHudRenderer should use drawPixelTrophy");
        assertTrue(hudSrc.contains("drawPixelChevronPulse("), "HypeHudRenderer should use drawPixelChevronPulse");
        assertTrue(hudSrc.contains("lastGoalType"), "HypeHudRenderer should track lastGoalType for milestone bursts");

        assertTrue(settingsBtnSrc.contains("contentTotalW"), "HypeSettingsButton should guard EQ bars against text/crown overlap");

        String parkourVisSrc = Files.readString(Path.of("src/main/java/com/hype/client/render/ParkourVisualRenderer.java"), StandardCharsets.UTF_8);
        assertTrue(parkourVisSrc.contains("crystalCube("), "ParkourVisualRenderer should render centered 6-face crystalCube");

        String textFieldSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/StudioTextField.java"), StandardCharsets.UTF_8);
        assertTrue(textFieldSrc.contains("drawChamferedBorder("), "StudioTextField should use chamfered pixel borders");

        String vanillaChromeSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeVanillaHudChromeHelper.java"), StandardCharsets.UTF_8);
        assertTrue(vanillaChromeSrc.contains("drawChamferedBorder("), "HypeVanillaHudChromeHelper should use chamfered chat frame");

        String titleHelperSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/TitleScreenStudioHelper.java"), StandardCharsets.UTF_8);
        assertTrue(titleHelperSrc.contains("drawChamferedRect("), "TitleScreenStudioHelper should use chamfered studio badges");

        assertDoesNotThrow(() -> HypeUiTheme.drawPixelHexBadge(null, 0, 0, 12, 10, 0xFF111116, 0xFFD4A338));
        assertDoesNotThrow(() -> HypeUiTheme.drawPixelHexBadge(null, 0, 0, 12, 8, 0xFF111116, 0xFFD4A338));
        assertEquals(0, HypeUiTheme.drawHexPill(null, null, 0, 0, "LIVE", 0xFF111116, 0xFFD4A338, 0xFFF8F8FA));
        assertDoesNotThrow(() -> HypeUiTheme.drawPixelScrollbar(null, 0, 0, 4, 40, 0, 10, 40, 80, false, 0xFFD4A338));
        assertTrue(formSrc.contains("drawPixelScrollbar("), "SettingsForm should use drawPixelScrollbar");
        assertTrue(settingsSrc.contains("drawRibbonBanner("), "HypeSettingsScreen should use drawRibbonBanner for toasts");
        assertTrue(settingsSrc.contains("drawHexPill("), "HypeSettingsScreen should use drawHexPill for header badges");
        assertTrue(hudSrc.contains("spawnRadialRing("), "HypeHudRenderer should emit radial shockwave rings");
        assertTrue(titleHelperSrc.contains("drawHexPill("), "TitleScreenStudioHelper should use drawHexPill for header badges");

        String giftSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/GiftPickerScreen.java"), StandardCharsets.UTF_8);
        assertTrue(giftSrc.contains("drawPixelHexBadge("), "GiftPickerScreen should use drawPixelHexBadge for coin pills");
        assertTrue(giftSrc.contains("drawHexPill("), "GiftPickerScreen should use drawHexPill for count badge");
        assertTrue(giftSrc.contains("drawPixelScrollbar("), "GiftPickerScreen should use drawPixelScrollbar");

        String hudEditorSrc = Files.readString(Path.of("src/main/java/com/hype/client/hud/HudEditorScreen.java"), StandardCharsets.UTF_8);
        assertTrue(hudEditorSrc.contains("drawRibbonBanner("), "HudEditorScreen should use drawRibbonBanner for help banner");
        assertTrue(hudEditorSrc.contains("drawHexPill("), "HudEditorScreen should use drawHexPill for safe-frame tag");
        assertTrue(hudEditorSrc.contains("spawnRadialRing("), "HudEditorScreen should emit radial ring on toggle");

        String pitVisSrc = Files.readString(Path.of("src/main/java/com/hype/client/render/PitVisualRenderer.java"), StandardCharsets.UTF_8);
        assertTrue(pitVisSrc.contains("crestY"), "PitVisualRenderer should render pixel-diamond crest above popups");
        assertTrue(pitVisSrc.contains("crestY - 2.0f"), "PitVisualRenderer crest should use stepped non-overlapping diamond border");
    }

    @Test
    void radialRingSpawnsAndExpiresCleanly() {
        HypePixelParticles.clear("test_chan");
        HypePixelParticles.spawnRadialRing("test_chan", 64.0, 64.0, 20, 0xFFD4A338, 6, new int[]{0xFFD4A338, 0xFFF8F8FA}, 0.5);
        assertEquals(7, HypePixelParticles.count("test_chan"));
        for (int i = 0; i < 10; i++) {
            HypePixelParticles.step("test_chan", 0.08);
        }
        assertEquals(0, HypePixelParticles.count("test_chan"));
    }

    @Test
    void emberStreamRisesAndClearResetsChannel() {
        HypePixelParticles.clear("test_chan");
        int[] palette = new int[]{0xFFC94040, 0xFFD4A338};
        HypePixelParticles.spawnEmberStream("test_chan", 20.0, 80.0, 40.0, 5, palette);
        assertEquals(5, HypePixelParticles.count("test_chan"));
        HypePixelParticles.step("test_chan", 0.05);
        assertEquals(5, HypePixelParticles.count("test_chan"));
        HypePixelParticles.clear("test_chan");
        assertEquals(0, HypePixelParticles.count("test_chan"));
    }
}
