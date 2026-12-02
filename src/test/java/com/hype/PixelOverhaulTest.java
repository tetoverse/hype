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
        assertDoesNotThrow(() -> HypeUiTheme.drawRibbonBanner(null, 0, 0, 4, 4, 3, 0xFF000000, 0xFFFFFFFF, 0));

        String hudSrc = Files.readString(Path.of("src/main/java/com/hype/client/hud/HypeHudRenderer.java"), StandardCharsets.UTF_8);
        assertTrue(hudSrc.contains("drawRibbonBanner("), "HypeHudRenderer should use drawRibbonBanner");
        assertTrue(hudSrc.contains("HypePixelParticles."), "HypeHudRenderer should wire HypePixelParticles");

        String btnSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/FlatButton.java"), StandardCharsets.UTF_8);
        assertTrue(btnSrc.contains("drawChamferedRect("), "FlatButton should use pixel-chamfered frames");
        assertTrue(btnSrc.contains("HypePixelParticles.spawnBurst"), "FlatButton should emit particle burst on click");

        // Every screen hosting FlatButton must tick & render CHANNEL_UI so click bursts never orphan
        for (String screenPath : new String[]{
            "src/main/java/com/hype/client/ui/HypeSettingsScreen.java",
            "src/main/java/com/hype/client/ui/ActivationScreen.java",
            "src/main/java/com/hype/client/ui/RuleEditorScreen.java",
            "src/main/java/com/hype/client/ui/GiftPickerScreen.java",
            "src/main/java/com/hype/client/hud/HudEditorScreen.java"
        }) {
            String src = Files.readString(Path.of(screenPath), StandardCharsets.UTF_8);
            assertTrue(src.contains("HypePixelParticles.tickAndRender("), screenPath + " must tick & render UI particles");
        }

        String settingsSrc = Files.readString(Path.of("src/main/java/com/hype/client/ui/HypeSettingsScreen.java"), StandardCharsets.UTF_8);
        assertTrue(settingsSrc.contains("lastRailNs"), "HypeSettingsScreen tab rail glide must be frame-rate independent via nanoTime");
        assertTrue(hudSrc.contains("maxCardW - notch * 2"), "renderStudioBanner must reserve space for swallowtail notches");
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
