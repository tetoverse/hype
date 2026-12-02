package com.hype;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hype.client.ui.HypeWorldListBadgeHelper;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import com.hype.live.GiftCatalog;
import com.hype.live.LiveSessionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

        Path mixinSrcDir = Path.of("src/main/java/com/hype/mixin");
        assertTrue(Files.isDirectory(mixinSrcDir), "Expected mixin source directory: " + mixinSrcDir);
        Pattern nonUniqueDollar = Pattern.compile("(?<!hype)\\$");
        Pattern classDecl = Pattern.compile("\\bclass\\s+");
        Pattern nestedTypeDecl = Pattern.compile("\\b(interface|enum|record)\\s+");
        Pattern anonClassPattern = Pattern.compile("\\bnew\\s+[A-Z][\\w.]*(?:<[^;{}]*>)?\\s*\\([^;{}]*\\)\\s*\\{");
        List<Path> mixinSources;
        try (Stream<Path> s = Files.walk(mixinSrcDir)) {
            mixinSources = s.filter(p -> p.toString().endsWith(".java")).toList();
        }
        assertFalse(mixinSources.isEmpty(), "Expected at least one mixin source file");
        for (Path p : mixinSources) {
            String src = Files.readString(p, StandardCharsets.UTF_8);
            assertFalse(src.contains("->"), "Mixins must not use lambdas (->): " + p);
            assertFalse(src.contains("::"), "Mixins must not use method references (::): " + p);
            assertFalse(nonUniqueDollar.matcher(src).find(), "Mixins must not contain non-hype$ '$' tokens: " + p);
            assertFalse(nestedTypeDecl.matcher(src).find(), "Mixins must not declare nested types: " + p);
            assertFalse(anonClassPattern.matcher(src).find(), "Mixins must not declare anonymous classes: " + p);

            Matcher classMatcher = classDecl.matcher(src);
            int classCount = 0;
            while (classMatcher.find()) {
                classCount++;
            }
            assertEquals(1, classCount, "Mixin must contain exactly one top-level class declaration: " + p);
        }

        Path mainSrc = Path.of("src/main/java");
        Path gameSrc = Path.of("src/main/java/com/hype/game");
        try (Stream<Path> s = Files.walk(mainSrc)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                assertFalse(src.contains("fillGradient"), "Found forbidden fillGradient in " + p);
                assertFalse(src.contains("VideoOptionsScreen"), "Found forbidden VideoOptionsScreen reference in " + p);
                if (p.startsWith(gameSrc)) {
                    assertFalse(src.contains("TitleS2CPacket"), "Found forbidden TitleS2CPacket in game manager: " + p);
                    assertFalse(src.contains("SubtitleS2CPacket"), "Found forbidden SubtitleS2CPacket in game manager: " + p);
                    assertFalse(src.contains("TitleFadeS2CPacket"), "Found forbidden TitleFadeS2CPacket in game manager: " + p);
                }
            }
        }
    }

    @Test
    void hypeTextKeysReferencedInMainSourcesResolveInTurkishAndEnglish() throws IOException {
        Pattern keyCall = Pattern.compile("HypeText\\.get\\(\\s*\"([^\"]+)\"\\s*\\)");
        Set<String> keys = new LinkedHashSet<>();

        Path mainSrc = Path.of("src/main/java");
        try (Stream<Path> s = Files.walk(mainSrc)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                Matcher m = keyCall.matcher(src);
                while (m.find()) {
                    keys.add(m.group(1));
                }
            }
        }

        assertFalse(keys.isEmpty(), "Expected HypeText.get(...) keys in src/main/java");

        try {
            for (String lang : List.of("tr", "en")) {
                HypeText.setLanguage(lang);
                for (String key : keys) {
                    String resolved = HypeText.get(key);
                    assertNotNull(resolved, "Null translation for key '" + key + "' in lang=" + lang);
                    assertFalse(resolved.isBlank(), "Blank translation for key '" + key + "' in lang=" + lang);
                    assertNotEquals(key, resolved, "Missing translation fallback for key '" + key + "' in lang=" + lang);
                }
            }
        } finally {
            HypeText.setLanguage("tr");
        }
    }

    @Test
    void lowercaseHypeBrandIsEnforcedAcrossResourcesAndUiLiterals() throws IOException {
        Pattern capitalizedHypeWord = Pattern.compile("\\bHype\\b");

        Path fabricModJsonPath = Path.of("src/main/resources/fabric.mod.json");
        String fabricModRaw = Files.readString(fabricModJsonPath, StandardCharsets.UTF_8);
        assertFalse(capitalizedHypeWord.matcher(fabricModRaw).find(), "Found capitalized 'Hype' in fabric.mod.json");
        JsonObject fabricMod = JsonParser.parseString(fabricModRaw).getAsJsonObject();
        assertEquals("hype", fabricMod.get("id").getAsString());
        assertEquals("hype", fabricMod.get("name").getAsString());
        List<String> authors = fabricMod.getAsJsonArray("authors").asList().stream()
            .map(JsonElement::getAsString)
            .toList();
        assertTrue(authors.contains("hype"), "Expected lowercase 'hype' in fabric.mod.json authors: " + authors);

        for (Path langPath : List.of(
            Path.of("src/main/resources/assets/hype/lang/en_us.json"),
            Path.of("src/main/resources/assets/hype/lang/tr_tr.json")
        )) {
            String raw = Files.readString(langPath, StandardCharsets.UTF_8);
            assertFalse(capitalizedHypeWord.matcher(raw).find(), "Found capitalized 'Hype' in " + langPath);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            assertFalse(obj.entrySet().isEmpty(), "Lang file must not be empty: " + langPath);
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String value = entry.getValue().getAsString();
                assertFalse(capitalizedHypeWord.matcher(value).find(),
                    "Capitalized 'Hype' in " + langPath + " key " + entry.getKey() + ": " + value);
            }
        }

        Path packMcmetaPath = Path.of("src/main/resources/resourcepacks/hype_studio_pack/pack.mcmeta");
        String packRaw = Files.readString(packMcmetaPath, StandardCharsets.UTF_8);
        assertFalse(capitalizedHypeWord.matcher(packRaw).find(), "Found capitalized 'Hype' in pack.mcmeta");
        JsonObject packJson = JsonParser.parseString(packRaw).getAsJsonObject();
        String packDesc = packJson.getAsJsonObject("pack").get("description").getAsString();
        assertTrue(packDesc.contains("hype"), "Expected lowercase 'hype' in pack.mcmeta description: " + packDesc);

        Pattern stringLiteral = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"");
        Path mainSrc = Path.of("src/main/java");
        try (Stream<Path> s = Files.walk(mainSrc)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(p, StandardCharsets.UTF_8);
                Matcher m = stringLiteral.matcher(src);
                while (m.find()) {
                    String lit = m.group();
                    assertFalse(capitalizedHypeWord.matcher(lit).find(),
                        "Found capitalized 'Hype' brand literal in " + p + ": " + lit);
                }
            }
        }
    }

    @Test
    void uiScreensUseStudioTextFieldAndThemeColorHelpersHandleEdgeCases() throws IOException {
        assertEquals(0xFF141417, com.hype.client.ui.HypeUiTheme.parseHex(null, 0x141417));
        assertEquals(0xFF141417, com.hype.client.ui.HypeUiTheme.parseHex("invalid", 0x141417));
        assertEquals(0xFFC94040, com.hype.client.ui.HypeUiTheme.parseHex("#C94040", 0x141417));
        assertEquals(0x80C94040, com.hype.client.ui.HypeUiTheme.parseHex("80C94040", 0x141417));
        assertEquals(0x00141417, com.hype.client.ui.HypeUiTheme.withAlpha(0xFF141417, -0.5f));
        assertEquals(0xFF141417, com.hype.client.ui.HypeUiTheme.withAlpha(0xFF141417, 2.0f));

        Path uiDir = Path.of("src/main/java/com/hype/client/ui");
        try (Stream<Path> s = Files.walk(uiDir)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (p.getFileName().toString().equals("StudioTextField.java")) continue;
                String src = Files.readString(p, StandardCharsets.UTF_8);
                assertFalse(src.contains("new TextFieldWidget("),
                    "UI screens should use StudioTextField instead of raw TextFieldWidget: " + p);
            }
        }

        Path clientDir = Path.of("src/main/java/com/hype/client");
        boolean tooltipBoxUsed = false;
        try (Stream<Path> s = Files.walk(clientDir)) {
            for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (p.getFileName().toString().equals("HypeUiTheme.java")) continue;
                if (Files.readString(p, StandardCharsets.UTF_8).contains("drawTooltipBox(")) {
                    tooltipBoxUsed = true;
                    break;
                }
            }
        }
        assertTrue(tooltipBoxUsed, "HypeUiTheme.drawTooltipBox must be wired into at least one client UI screen");

        String giftPickerSrc = Files.readString(uiDir.resolve("GiftPickerScreen.java"), StandardCharsets.UTF_8);
        assertTrue(giftPickerSrc.contains("mouseDragged(") && giftPickerSrc.contains("mouseReleased("),
            "GiftPickerScreen must support scrollbar dragging");
    }
}
