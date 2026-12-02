package com.hype.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hype.HypeMod;
import com.hype.i18n.HypeText;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final ConfigManager INSTANCE = new ConfigManager();

    private Path baseDir;
    private HypeConfig config = new HypeConfig();
    private final Map<String, RuleProfile> profiles = new LinkedHashMap<>();

    private ConfigManager() {}

    public static ConfigManager get() {
        return INSTANCE;
    }

    public synchronized void initDefaultDir() {
        if (baseDir == null) {
            baseDir = FabricLoader.getInstance().getConfigDir().resolve("hype");
        }
        loadAll();
    }

    public synchronized void initCustomDir(Path dir) {
        this.baseDir = dir;
        loadAll();
    }

    public synchronized Path getBaseDir() {
        if (baseDir == null) {
            baseDir = FabricLoader.getInstance().getConfigDir().resolve("hype");
        }
        return baseDir;
    }

    public synchronized HypeConfig config() {
        return config;
    }

    public synchronized void loadAll() {
        try {
            Files.createDirectories(getBaseDir());
            Files.createDirectories(getProfilesDir());
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed creating config directories", e);
        }

        Path cfgPath = getBaseDir().resolve("config.json");
        if (Files.exists(cfgPath)) {
            try {
                String json = Files.readString(cfgPath, StandardCharsets.UTF_8);
                HypeConfig loaded = GSON.fromJson(json, HypeConfig.class);
                if (loaded != null) {
                    config = loaded;
                }
            } catch (Exception e) {
                HypeMod.LOGGER.error("Failed reading config.json, using defaults", e);
                config = new HypeConfig();
            }
        } else {
            config = new HypeConfig();
        }
        config.ensureDefaults();
        HypeText.setLanguage(config.system.language);
        saveConfig();

        loadProfiles();
    }

    private Path getProfilesDir() {
        return getBaseDir().resolve("profiles");
    }

    private void loadProfiles() {
        profiles.clear();
        Path dir = getProfilesDir();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(p -> p.toString().endsWith(".json")).sorted().forEach(p -> {
                try {
                    RuleProfile prof = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), RuleProfile.class);
                    if (prof != null && prof.id != null && !prof.id.isBlank()) {
                        sanitizeProfile(prof);
                        profiles.put(prof.id, prof);
                    }
                } catch (Exception e) {
                    HypeMod.LOGGER.warn("Skipping invalid profile file {}", p, e);
                }
            });
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed listing profiles", e);
        }

        if (profiles.isEmpty()) {
            resetDefaultProfiles();
        }

        // Upgrade legacy unmodified default parkur_kaos profile to include Sky Parkour free/gift interactions
        RuleProfile existingParkour = profiles.get("parkur_kaos");
        if (existingParkour != null && existingParkour.rules != null) {
            boolean hasLegacy200Likes = existingParkour.rules.stream()
                .anyMatch(r -> r != null && "pk_likes_speed".equals(r.id) && r.likeThreshold == 200);
            boolean hasShareBridge = existingParkour.rules.stream()
                .anyMatch(r -> r != null && "pk_share_bridge".equals(r.id));
            if (hasLegacy200Likes && !hasShareBridge) {
                RuleProfile upgraded = DefaultProfiles.createParkourChaos();
                profiles.put(upgraded.id, upgraded);
                saveProfile(upgraded);
            }
        }

        // Upgrade legacy unmodified default tnt_cukur_klasik profile with new Share/Join & Cluster/Drill/Nuke tiers
        RuleProfile existingPit = profiles.get("tnt_cukur_klasik");
        if (existingPit != null && existingPit.rules != null) {
            boolean hasLegacyFollow5 = existingPit.rules.stream()
                .anyMatch(r -> r != null && "pit_follow".equals(r.id)
                    && r.actions != null && !r.actions.isEmpty() && r.actions.get(0).intValue == 5);
            boolean hasShareDefuse = existingPit.rules.stream()
                .anyMatch(r -> r != null && "pit_share_defuse".equals(r.id));
            if (hasLegacyFollow5 && !hasShareDefuse) {
                RuleProfile upgradedPit = DefaultProfiles.createPitClassic();
                profiles.put(upgradedPit.id, upgradedPit);
                saveProfile(upgradedPit);
            }
        }

        if (!profiles.containsKey(config.system.activeProfileId)) {
            config.system.activeProfileId = profiles.keySet().iterator().next();
            saveConfig();
        }
    }

    public synchronized void resetDefaultProfiles() {
        for (RuleProfile def : DefaultProfiles.createAll()) {
            profiles.put(def.id, def);
            saveProfile(def);
        }
    }

    public synchronized void resetAllToDefaults() {
        config = new HypeConfig();
        config.ensureDefaults();
        HypeText.setLanguage(config.system.language);
        saveConfig();
        resetDefaultProfiles();
    }

    public synchronized void saveConfig() {
        try {
            Files.createDirectories(getBaseDir());
            HypeText.setLanguage(config.system.language);
            writeAtomically(getBaseDir().resolve("config.json"), GSON.toJson(config));
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed writing config.json", e);
        }
    }

    public synchronized void saveProfile(RuleProfile profile) {
        if (profile == null || profile.id == null || profile.id.isBlank()) return;
        sanitizeProfile(profile);
        String safeFile = sanitizeFileId(profile.id);
        profiles.put(profile.id, profile);
        try {
            Files.createDirectories(getProfilesDir());
            writeAtomically(getProfilesDir().resolve(safeFile + ".json"), GSON.toJson(profile));
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed writing profile {}", profile.id, e);
        }
    }

    public synchronized void deleteProfile(String id) {
        if (profiles.size() <= 1 || id == null) return;
        profiles.remove(id);
        String safeFile = sanitizeFileId(id);
        try {
            Files.deleteIfExists(getProfilesDir().resolve(safeFile + ".json"));
        } catch (IOException e) {
            HypeMod.LOGGER.warn("Failed deleting profile {}", id, e);
        }
        if (id.equals(config.system.activeProfileId)) {
            config.system.activeProfileId = profiles.keySet().iterator().next();
            saveConfig();
        }
    }

    private static String sanitizeFileId(String id) {
        String clean = id.replaceAll("[^a-zA-Z0-9_-]", "_");
        return clean.isBlank() ? "profile" : clean;
    }

    private static void sanitizeProfile(RuleProfile prof) {
        if (prof.name == null || prof.name.isBlank()) prof.name = prof.id;
        if (prof.gameMode == null) prof.gameMode = GameModeType.ALL;
        if (prof.rules == null) {
            prof.rules = new ArrayList<>();
            return;
        }
        prof.rules.removeIf(r -> r == null);
        for (HypeRule r : prof.rules) {
            if (r.id == null || r.id.isBlank()) r.id = UUID.randomUUID().toString().substring(0, 8);
            if (r.name == null) r.name = "rule";
            if (r.triggerType == null) r.triggerType = TriggerType.GIFT_NAME;
            if (r.gameModeFilter == null) r.gameModeFilter = GameModeType.ALL;
            if (r.giftName == null) r.giftName = "*";
            if (r.commentKeyword == null) r.commentKeyword = "";
            if (r.guideLabel == null) r.guideLabel = "";
            if (r.minCoins < 0) r.minCoins = 0;
            if (r.maxCoins < 0) r.maxCoins = 0;
            if (r.maxCoins < r.minCoins) {
                int tmp = r.minCoins;
                r.minCoins = r.maxCoins;
                r.maxCoins = tmp;
            }
            if (r.likeThreshold < 1) r.likeThreshold = 1;
            if (r.viewerThreshold < 1) r.viewerThreshold = 1;
            if (!Double.isFinite(r.cooldownSec) || r.cooldownSec < 0.0) r.cooldownSec = 0.0;
            if (r.actions == null) {
                r.actions = new ArrayList<>();
            } else {
                r.actions.removeIf(a -> a == null || a.type == null);
                for (ActionSpec a : r.actions) {
                    if (a.stringValue == null) a.stringValue = "";
                    if (a.stringValue2 == null) a.stringValue2 = "";
                    if (!Double.isFinite(a.doubleValue)) a.doubleValue = 1.0;
                    if (a.durationSec < 0) a.durationSec = 0;
                }
            }
        }
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public synchronized List<RuleProfile> listProfiles() {
        return profiles.values().stream()
            .sorted(Comparator.comparing(p -> p.name == null ? p.id : p.name))
            .toList();
    }

    public synchronized RuleProfile getActiveProfile() {
        RuleProfile p = profiles.get(config.system.activeProfileId);
        if (p == null && !profiles.isEmpty()) {
            p = profiles.values().iterator().next();
            config.system.activeProfileId = p.id;
        }
        return p;
    }

    public synchronized void setActiveProfile(String id) {
        if (profiles.containsKey(id)) {
            config.system.activeProfileId = id;
            RuleProfile p = profiles.get(id);
            if (p.gameMode != null && p.gameMode != GameModeType.ALL) {
                config.system.activeGameMode = p.gameMode;
            }
            saveConfig();
        }
    }

    public synchronized void switchGameMode(GameModeType mode) {
        GameModeType target = mode == null ? GameModeType.PIT_TNT : mode;
        config.system.activeGameMode = target;
        if (target == GameModeType.PIT_TNT || target == GameModeType.PARKOUR) {
            RuleProfile current = getActiveProfile();
            if (current == null || current.gameMode != target) {
                String preferredId = target == GameModeType.PIT_TNT ? "tnt_cukur_klasik" : "parkur_kaos";
                if (profiles.containsKey(preferredId) && profiles.get(preferredId).gameMode == target) {
                    config.system.activeProfileId = preferredId;
                } else {
                    for (RuleProfile p : profiles.values()) {
                        if (p.gameMode == target) {
                            config.system.activeProfileId = p.id;
                            break;
                        }
                    }
                }
            }
        }
        saveConfig();
    }
}
