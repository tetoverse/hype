package com.hype;

import com.hype.client.ui.HypeWorldListBadgeHelper;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.live.GiftCatalog;
import com.hype.live.LiveSessionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class VisualOverhaulTest {

    @Test
    void studioThemePresetsApplyCoherentMattePalettesAndSkyMoodDefaults() {
        HypeConfig cfg = new HypeConfig();
        cfg.ensureDefaults();

        assertEquals(HypeConfig.StudioSkyMood.STUDIO_DAY, cfg.system.studioSkyMood);
        assertEquals(6000L, cfg.system.studioSkyMood.timeOfDay());
        assertEquals(12350L, HypeConfig.StudioSkyMood.GOLDEN_HOUR.timeOfDay());
        assertEquals(18000L, HypeConfig.StudioSkyMood.OBSIDIAN_NIGHT.timeOfDay());

        for (HypeConfig.StudioThemePreset preset : HypeConfig.StudioThemePreset.values()) {
            preset.applyTo(cfg.hud);
            assertEquals(preset, cfg.hud.themePreset);
            assertEquals(preset.bgColor, cfg.hud.bgColor);
            assertEquals(preset.panelColor, cfg.hud.panelColor);
            assertEquals(preset.accentLive, cfg.hud.accentLive);
        }
    }

    @Test
    void giftCatalogFiltersByTierAndQuery() {
        List<GiftCatalog.GiftInfo> all = GiftCatalog.filter(GiftCatalog.Tier.ALL, "");
        assertTrue(all.size() >= 30);

        List<GiftCatalog.GiftInfo> mini = GiftCatalog.filter(GiftCatalog.Tier.MINI, "");
        assertFalse(mini.isEmpty());
        assertTrue(mini.stream().allMatch(g -> g.coins() <= 10));

        List<GiftCatalog.GiftInfo> legend = GiftCatalog.filter(GiftCatalog.Tier.LEGENDARY, "");
        assertFalse(legend.isEmpty());
        assertTrue(legend.stream().allMatch(g -> g.coins() >= 3000));

        List<GiftCatalog.GiftInfo> lion = GiftCatalog.filter(GiftCatalog.Tier.ALL, "lion");
        assertEquals(1, lion.size());
        assertEquals("Lion", lion.get(0).name());
    }

    @Test
    void liveSessionStateCoalescesConsecutiveCombosFromSameSenderAndGift() {
        LiveSessionState state = new LiveSessionState();
        state.resetSessionStats();

        state.pushGiftAlert("Emre", "Rose x2", "2x TNT", 2, "sim://Emre", false, 4.0f, 3, 6000);
        state.pushGiftAlert("Emre", "Rose", "1x TNT", 1, "sim://Emre", false, 4.0f, 3, 6000);
        state.pushGiftAlert("Ayşe", "Rose", "1x TNT", 1, "sim://Ayşe", false, 4.0f, 3, 6000);

        List<LiveSessionState.BigAlert> alerts = state.getActiveAlerts(3);
        assertEquals(2, alerts.size());
        assertEquals("Ayşe", alerts.get(0).viewerName());
        assertEquals(1, alerts.get(0).comboCount());
        assertEquals("Emre", alerts.get(1).viewerName());
        assertEquals(2, alerts.get(1).comboCount());
        assertEquals(3, alerts.get(1).coins());

        state.addLikes(25);
        state.addDiamonds(50);
        assertTrue(state.getLastLikeBumpMs() > 0L);
        assertTrue(state.getLastDiamondBumpMs() > 0L);
        assertEquals(25, state.getLastLikeDelta());
        assertEquals(50, state.getLastDiamondDelta());
        assertTrue(state.getRecentActivityCount() >= 2);
        assertTrue(state.getEventsPerSecond() > 0.0);
        int[] spark = state.getActivitySparkline(10);
        assertEquals(10, spark.length);
        assertTrue(spark[9] >= 2);
    }

    @Test
    void worldBadgeHelperReadsValidAndInvalidMetadataSafely(@TempDir Path dir) throws IOException {
        Path emptyDir = dir.resolve("vanilla_world");
        Files.createDirectories(emptyDir);
        assertTrue(HypeWorldListBadgeHelper.readWorldMetaSync(emptyDir).isEmpty());

        Path pitDir = dir.resolve("pit_world");
        Files.createDirectories(pitDir);
        Files.writeString(pitDir.resolve("hype_world.json"), "{\"mode\":\"PIT_TNT\",\"initialized\":true}", StandardCharsets.UTF_8);
        var pitMeta = HypeWorldListBadgeHelper.readWorldMetaSync(pitDir);
        assertTrue(pitMeta.isPresent());
        assertEquals(GameModeType.PIT_TNT, pitMeta.get().mode);

        Path corruptDir = dir.resolve("corrupt_world");
        Files.createDirectories(corruptDir);
        Files.writeString(corruptDir.resolve("hype_world.json"), "{broken json", StandardCharsets.UTF_8);
        assertTrue(HypeWorldListBadgeHelper.readWorldMetaSync(corruptDir).isEmpty());
    }

    @Test
    void architecturalGuardsEnforceCleanMixinsNoFillGradientAndUntouchedVideoOptions() throws IOException {
        Path mixinClassesDir = Path.of("build/classes/java/main/com/hype/mixin");
        if (Files.isDirectory(mixinClassesDir)) {
            try (Stream<Path> s = Files.walk(mixinClassesDir)) {
                List<String> innerClasses = s
                    .filter(p -> p.getFileName().toString().contains("$"))
                    .map(p -> p.getFileName().toString())
                    .toList();
                assertTrue(innerClasses.isEmpty(), "Mixins must never declare inner classes or lambdas: " + innerClasses);
            }
        }

        Path mainSrc = Path.of("src/main/java");
        try (Stream<Path> s = Files.walk(mainSrc)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                assertFalse(src.contains("fillGradient"), "Found forbidden fillGradient in " + p);
                assertFalse(src.contains("VideoOptionsScreen"), "Found forbidden VideoOptionsScreen reference in " + p);
            }
        }
    }
}
