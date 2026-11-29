package com.hype.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hype.HypeMod;
import com.hype.i18n.HypeText;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
                        if (prof.rules == null) prof.rules = new ArrayList<>();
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
            Files.writeString(getBaseDir().resolve("config.json"), GSON.toJson(config), StandardCharsets.UTF_8);
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed writing config.json", e);
        }
    }

    public synchronized void saveProfile(RuleProfile profile) {
        if (profile == null || profile.id == null || profile.id.isBlank()) return;
        profiles.put(profile.id, profile);
        try {
            Files.createDirectories(getProfilesDir());
            Files.writeString(getProfilesDir().resolve(profile.id + ".json"), GSON.toJson(profile), StandardCharsets.UTF_8);
        } catch (IOException e) {
            HypeMod.LOGGER.error("Failed writing profile {}", profile.id, e);
        }
    }

    public synchronized void deleteProfile(String id) {
        if (profiles.size() <= 1) return;
        profiles.remove(id);
        try {
            Files.deleteIfExists(getProfilesDir().resolve(id + ".json"));
        } catch (IOException e) {
            HypeMod.LOGGER.warn("Failed deleting profile {}", id, e);
        }
        if (id.equals(config.system.activeProfileId)) {
            config.system.activeProfileId = profiles.keySet().iterator().next();
            saveConfig();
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
}
