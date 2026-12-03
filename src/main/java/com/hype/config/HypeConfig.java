package com.hype.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Root configuration persisted to config/hype/config.json.
 * Every gameplay, connection, HUD, TTS, TNT, pit, and parkour parameter lives here.
 */
public class HypeConfig {
    public ConnectionConfig connection = new ConnectionConfig();
    public PitConfig pit = new PitConfig();
    public ParkourConfig parkour = new ParkourConfig();
    public HudConfig hud = new HudConfig();
    public SystemConfig system = new SystemConfig();

    public void ensureDefaults() {
        if (connection == null) connection = new ConnectionConfig();
        connection.ensureDefaults();
        if (pit == null) pit = new PitConfig();
        pit.ensureDefaults();
        if (parkour == null) parkour = new ParkourConfig();
        parkour.ensureDefaults();
        if (hud == null) hud = new HudConfig();
        hud.ensureDefaults();
        if (system == null) system = new SystemConfig();
        system.ensureDefaults();
    }

    public enum ProviderType {
        DIRECT_TIKTOK("Direkt TikTok", "Direct TikTok"),
        WEBSOCKET("WebSocket / TikFinity", "WebSocket / TikFinity");

        private final String tr;
        private final String en;

        ProviderType(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum GiftComboMode {
        ON_FINISH("Combo Bitince", "On Finish"),
        ON_STEP("Her Tekrarda", "On Every Step");

        private final String tr;
        private final String en;

        GiftComboMode(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum AvatarBlockMode {
        PER_BLOCK("Blok Başına Foto", "Per-Block Photo"),
        GLOBAL("Tüm Bloklar Son Kişi", "All Blocks Latest User");

        private final String tr;
        private final String en;

        AvatarBlockMode(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum HudPreset {
        HORIZONTAL_16_9("16:9 Yatay", "16:9 Horizontal"),
        VERTICAL_9_16("9:16 Dikey", "9:16 Vertical");

        private final String tr;
        private final String en;

        HudPreset(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum HudDensity {
        COMPACT("Kompakt", "Compact"),
        STUDIO("Stüdyo", "Studio"),
        EXTENDED("Detaylı", "Extended");

        private final String tr;
        private final String en;

        HudDensity(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum StudioSkyMood {
        STUDIO_DAY("Stüdyo Gündüz", "Studio Day", 6000L),
        GOLDEN_HOUR("Altın Saat", "Golden Hour", 12350L),
        OBSIDIAN_NIGHT("Obsidian Gece", "Obsidian Night", 18000L);

        private final String tr;
        private final String en;
        private final long timeOfDay;

        StudioSkyMood(String tr, String en, long timeOfDay) {
            this.tr = tr;
            this.en = en;
            this.timeOfDay = timeOfDay;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }

        public long timeOfDay() {
            return timeOfDay;
        }
    }

    public enum StudioThemePreset {
        OBSIDIAN_CRIMSON("Obsidian Kırmızı", "Obsidian Crimson", "#141417", "#1B1B1F", "#2E2E36", "#F0F0F2", "#9E9EA8", "#C94040", "#3FA363", "#C9923A"),
        ESPORTS_EMERALD("Esports Zümrüt", "Esports Emerald", "#101514", "#161E1B", "#273831", "#EEF4F1", "#93A89E", "#C94040", "#3FA363", "#56AED4"),
        CHAMPIONSHIP_GOLD("Şampiyonluk Altın", "Championship Gold", "#151412", "#1D1B17", "#353026", "#F4F1EA", "#A8A092", "#D4A338", "#3FA363", "#C94040"),
        MONOCHROME_SLATE("Karbon Monokrom", "Monochrome Slate", "#121316", "#181A1F", "#2B2E36", "#F2F2F5", "#969AA6", "#D4D4DC", "#7EB38F", "#D4A338"),
        ARCTIC_CARBON("Arktik Buz", "Arctic Carbon", "#11151B", "#171D26", "#2A3442", "#EDF2F8", "#91A0B4", "#56AED4", "#3FA363", "#D4A338");

        public final String tr;
        public final String en;
        public final String bgColor;
        public final String panelColor;
        public final String borderColor;
        public final String textPrimary;
        public final String textSecondary;
        public final String accentLive;
        public final String accentPositive;
        public final String accentWarn;

        StudioThemePreset(
            String tr, String en, String bgColor, String panelColor, String borderColor,
            String textPrimary, String textSecondary, String accentLive, String accentPositive, String accentWarn
        ) {
            this.tr = tr;
            this.en = en;
            this.bgColor = bgColor;
            this.panelColor = panelColor;
            this.borderColor = borderColor;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.accentLive = accentLive;
            this.accentPositive = accentPositive;
            this.accentWarn = accentWarn;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }

        public void applyTo(HudConfig h) {
            if (h == null) return;
            h.themePreset = this;
            h.bgColor = this.bgColor;
            h.panelColor = this.panelColor;
            h.borderColor = this.borderColor;
            h.textPrimary = this.textPrimary;
            h.textSecondary = this.textSecondary;
            h.accentLive = this.accentLive;
            h.accentPositive = this.accentPositive;
            h.accentWarn = this.accentWarn;
        }
    }

    public enum GoalType {
        LIKES("Beğeni", "Likes"),
        DIAMONDS("Elmas", "Diamonds");

        private final String tr;
        private final String en;

        GoalType(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum ParkourMapType {
        SKY("Sky Parkur", "Sky Parkour"),
        SPIRAL("Spiral Parkur", "Spiral Parkour");

        private final String tr;
        private final String en;

        ParkourMapType(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum SkyDifficulty {
        EASY("Rahat", "Easy"),
        NORMAL("Standart", "Standard"),
        HARD("Zorlu", "Hard");

        private final String tr;
        private final String en;

        SkyDifficulty(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    public enum PitStadiumTheme {
        OBSIDIAN_ESPORTS("Obsidyen E-Spor", "Obsidian Esports"),
        SAKURA_ARENA("Japon Sakura Arenası", "Sakura Arena"),
        VOLCANIC_CRATER("Volkanik Lav Krateri", "Volcanic Crater"),
        CELESTIAL_AMETHYST("Göksel Ametist", "Celestial Amethyst");

        private final String tr;
        private final String en;

        PitStadiumTheme(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }

        public PitStadiumTheme next() {
            PitStadiumTheme[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public static class Pos3 {
        public int x;
        public int y;
        public int z;

        public Pos3() {}

        public Pos3(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public Pos3 offset(Pos3 delta) {
            return new Pos3(x + delta.x, y + delta.y, z + delta.z);
        }
    }

    public static class ConnectionConfig {
        public ProviderType providerType = ProviderType.DIRECT_TIKTOK;
        public String username = "";
        public String eulerApiKey = "";
        public String sessionId = "";
        public boolean useEulerWebsocket = false;
        public String websocketUrl = "ws://localhost:21213/";
        public boolean autoReconnect = true;
        public int reconnectDelaySec = 5;
        public GiftComboMode giftComboMode = GiftComboMode.ON_FINISH;
        public boolean autoConnectOnJoin = false;

        public void ensureDefaults() {
            if (providerType == null) providerType = ProviderType.DIRECT_TIKTOK;
            if (giftComboMode == null) giftComboMode = GiftComboMode.ON_FINISH;
            if (username == null) username = "";
            if (eulerApiKey == null) eulerApiKey = "";
            if (sessionId == null) sessionId = "";
            if (websocketUrl == null || websocketUrl.isBlank()) websocketUrl = "ws://localhost:21213/";
        }
    }

    public static class TntProfile {
        public int fuseTicks = 50;
        public float power = 3.2f;
        public int count = 1;
        public double spawnHeight = 14.0;
        public double spreadRadius = 3.5;
        public boolean showSenderName = true;
        public String senderNameFormat = "{user}";

        public TntProfile() {}

        public TntProfile(int fuseTicks, float power, int count, double spawnHeight, double spreadRadius, boolean showSenderName, String senderNameFormat) {
            this.fuseTicks = fuseTicks;
            this.power = power;
            this.count = count;
            this.spawnHeight = spawnHeight;
            this.spreadRadius = spreadRadius;
            this.showSenderName = showSenderName;
            this.senderNameFormat = senderNameFormat;
        }
    }

    public static class PitConfig {
        public Pos3 arenaOrigin = new Pos3(-6, -12, -6);
        public int width = 11;
        public int depth = 11;
        public int height = 16;
        public String wallBlockId = "minecraft:glass";
        public String floorBlockId = "minecraft:bedrock";
        public int platformOffsetY = 4;
        public boolean protectArena = true;
        public boolean arenaBuilt = false;
        public int savedWins = 0;
        public int savedLosses = 0;
        public boolean tntPlayerDamage = false;
        public int roundDurationSec = 180;
        public boolean autoResetOnEnd = true;
        public int resetDelaySec = 5;
        public int winTargetPercent = 100;
        public boolean loseOnZeroPercent = true;
        public boolean loseOnTimeout = true;
        public boolean autoFillEnabled = false;
        public double autoFillBlocksPerSec = 1.0;

        public boolean autoConvertPlacedBlocks = true;
        public boolean avatarFullBright = true;
        public AvatarBlockMode avatarBlockMode = AvatarBlockMode.PER_BLOCK;
        public boolean avatarTriggerGift = true;
        public boolean avatarTriggerLike = true;
        public boolean avatarTriggerFollow = true;
        public boolean avatarTriggerShare = true;
        public boolean avatarTriggerComment = true;
        public int avatarResolution = 128;

        public boolean fuseWaitsForLanding = true;
        public int impactFuseTicks = 18;
        public boolean dynamicSpawnHeight = true;
        public boolean stadiumThemeEnabled = true;
        public boolean mvpPodiumEnabled = true;
        public boolean mvpLiveUpdate = true;
        public boolean avatarTileBevel = true;
        public boolean tntHologramHudEnabled = true;
        public boolean pitSpawnParticlesEnabled = true;
        public PitStadiumTheme stadiumTheme = PitStadiumTheme.OBSIDIAN_ESPORTS;
        public boolean autoRotateThemeOnReset = true;
        public boolean floatingDamagePopupsEnabled = true;
        public int shieldDurationSec = 8;

        public TntProfile tntNormal = new TntProfile(50, 3.0f, 1, 8.0, 3.5, true, "{user}");
        public TntProfile tntFast = new TntProfile(20, 2.8f, 1, 7.0, 3.5, true, "{user}");
        public TntProfile tntMega = new TntProfile(60, 6.0f, 1, 9.0, 2.0, true, "{user} MEGA");
        public TntProfile tntRain = new TntProfile(35, 3.2f, 10, 10.0, 4.5, true, "{user}");
        public TntProfile tntCluster = new TntProfile(45, 2.8f, 1, 8.0, 3.0, true, "{user} KÜME");
        public TntProfile tntDrill = new TntProfile(40, 2.8f, 1, 8.0, 2.5, true, "{user} MATKAP");
        public TntProfile tntNuke = new TntProfile(65, 6.5f, 1, 13.0, 1.0, true, "{user} NÜKLEER");

        public void ensureDefaults() {
            if (arenaOrigin == null) arenaOrigin = new Pos3(-6, -12, -6);
            if (stadiumTheme == null) stadiumTheme = PitStadiumTheme.OBSIDIAN_ESPORTS;
            if (tntNormal == null) tntNormal = new TntProfile(50, 3.0f, 1, 8.0, 3.5, true, "{user}");
            if (tntFast == null) tntFast = new TntProfile(20, 2.8f, 1, 7.0, 3.5, true, "{user}");
            if (tntMega == null) tntMega = new TntProfile(60, 6.0f, 1, 9.0, 2.0, true, "{user} MEGA");
            if (tntRain == null) tntRain = new TntProfile(35, 3.2f, 10, 10.0, 4.5, true, "{user}");
            if (tntCluster == null) tntCluster = new TntProfile(45, 2.8f, 1, 8.0, 3.0, true, "{user} KÜME");
            if (tntDrill == null) tntDrill = new TntProfile(40, 2.8f, 1, 8.0, 2.5, true, "{user} MATKAP");
            if (tntNuke == null) tntNuke = new TntProfile(65, 6.5f, 1, 13.0, 1.0, true, "{user} NÜKLEER");
            if (avatarBlockMode == null) avatarBlockMode = AvatarBlockMode.PER_BLOCK;
            if (avatarResolution < 16) avatarResolution = 128;
            if (impactFuseTicks < 4) impactFuseTicks = 18;
            if (shieldDurationSec < 3) shieldDurationSec = 8;
            if (shieldDurationSec > 30) shieldDurationSec = 30;
        }
    }

    public static class ParkourConfig {
        public Pos3 mapOrigin = new Pos3(0, 0, 0);
        public boolean useEmbeddedSpiralDefaults = true;
        public Pos3 startPos = new Pos3(0, -11, 0);
        public Pos3 finishPos = new Pos3(-21, 149, 3);
        public List<Pos3> checkpoints = new ArrayList<>();
        public int fallY = -28;
        public int fallDropThreshold = 7;
        public boolean fallOnGroundEnabled = true;
        public boolean autoRespawnOnFall = true;
        public boolean clearAreaBeforeBuild = true;
        public int blocksPerTickBuild = 4096;
        public int tempBlockRestoreSec = 5;
        public int bestTimeSec = 0;

        public double knockbackStrength = 1.1;
        public double knockbackUpward = 0.45;
        public int blindnessSec = 4;
        public int nauseaSec = 5;
        public int slownessSec = 5;
        public int slownessAmp = 1;
        public int speedSec = 6;
        public int speedAmp = 1;
        public int jumpBoostSec = 6;
        public int jumpBoostAmp = 1;
        public int slowFallingSec = 6;
        public int iceRadius = 2;
        public int iceDurationSec = 5;
        public int glassWallDistance = 2;
        public int glassWallDurationSec = 4;
        public int vanishBlockDurationSec = 3;
        public float tntPower = 2.5f;
        public int tntFuseTicks = 35;
        public boolean safeTntPlayerDamage = false;
        public boolean worldBeaconsEnabled = true;

        // Sky Parkour (Procedural World-Designer) configuration
        public ParkourMapType mapType = ParkourMapType.SKY;
        public long skySeed = 0L;
        public int skySteps = 60;
        public SkyDifficulty skyDifficulty = SkyDifficulty.NORMAL;
        public Pos3 skyOrigin = new Pos3(0, 96, 0);
        public boolean skyAutoRegenOnFinish = true;
        public boolean skyBeaconsEnabled = false;
        public boolean skyDynamicTimeEnabled = true;

        public void ensureDefaults() {
            if (mapOrigin == null) mapOrigin = new Pos3(0, 0, 0);
            if (startPos == null) startPos = new Pos3(0, -11, 0);
            if (finishPos == null) finishPos = new Pos3(-21, 149, 3);
            if (fallDropThreshold < 0) fallDropThreshold = 7;
            if (checkpoints == null || (useEmbeddedSpiralDefaults && checkpoints.isEmpty())) {
                checkpoints = defaultSpiralCheckpoints();
            }
            if (mapType == null) mapType = ParkourMapType.SKY;
            if (skyDifficulty == null) skyDifficulty = SkyDifficulty.NORMAL;
            if (skyOrigin == null) skyOrigin = new Pos3(0, 96, 0);
            if (skySteps < 24) skySteps = 60;
            if (skySteps > 160) skySteps = 160;
        }

        public static List<Pos3> defaultSpiralCheckpoints() {
            return new ArrayList<>(List.of(
                new Pos3(-35, -3, 16),
                new Pos3(-36, 15, 17),
                new Pos3(-6, 21, -13),
                new Pos3(-38, 33, 17),
                new Pos3(-34, 50, 14),
                new Pos3(-38, 69, 17),
                new Pos3(-40, 88, 11),
                new Pos3(-40, 107, 14)
            ));
        }
    }

    public static class WidgetLayout {
        public boolean enabled = true;
        public double x = 0.02; // normalized [0..1] screen width
        public double y = 0.03; // normalized [0..1] screen height
        public float scale = 1.0f;
        public float opacity = 0.92f;

        public WidgetLayout() {}

        public WidgetLayout(boolean enabled, double x, double y, float scale, float opacity) {
            this.enabled = enabled;
            this.x = x;
            this.y = y;
            this.scale = scale;
            this.opacity = opacity;
        }
    }

    public static class HudConfig {
        public boolean enabled = true;
        public HudPreset preset = HudPreset.HORIZONTAL_16_9;
        public StudioThemePreset themePreset = StudioThemePreset.OBSIDIAN_CRIMSON;
        public HudDensity density = HudDensity.STUDIO;
        public float scaleGlobal = 1.0f;

        // Strictly flat matte palette (zero gradients, zero neon)
        public String bgColor = "#141417";
        public String panelColor = "#1B1B1F";
        public String borderColor = "#2E2E36";
        public String textPrimary = "#F0F0F2";
        public String textSecondary = "#9E9EA8";
        public String accentLive = "#C94040";
        public String accentPositive = "#3FA363";
        public String accentWarn = "#C9923A";

        public int bigAlertMinCoins = 50;
        public float bigAlertDurationSec = 3.5f;
        public boolean giftToastEnabled = true;
        public int giftToastMinCoins = 1;
        public int giftAlertMaxCards = 3;
        public int giftComboWindowMs = 6000;
        public boolean leaderboardShowMvpDestroyers = true;
        public boolean showLikeTntProgress = true;
        public int giftGuideMaxRows = 6;
        public int eventFeedMaxRows = 5;
        public int leaderboardMaxRows = 5;

        public GoalType goalType = GoalType.LIKES;
        public int goalTarget = 5000;
        public String goalLabel = "Hedef";
        public boolean goalAutoRepeat = true;

        public Map<String, WidgetLayout> widgets = new LinkedHashMap<>();

        public void ensureDefaults() {
            if (preset == null) preset = HudPreset.HORIZONTAL_16_9;
            if (themePreset == null) themePreset = StudioThemePreset.OBSIDIAN_CRIMSON;
            if (density == null) density = HudDensity.STUDIO;
            if (goalType == null) goalType = GoalType.LIKES;
            if (giftAlertMaxCards < 1) giftAlertMaxCards = 3;
            if (giftToastMinCoins < 1) giftToastMinCoins = 1;
            if (giftComboWindowMs < 0) giftComboWindowMs = 6000;
            if (widgets == null || widgets.isEmpty()) {
                widgets = new LinkedHashMap<>();
                applyPreset(preset);
            } else {
                Map<String, WidgetLayout> defaults = buildPreset(preset);
                for (var entry : defaults.entrySet()) {
                    widgets.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }
        }

        public void applyPreset(HudPreset target) {
            this.preset = target;
            this.widgets = buildPreset(target);
        }

        public static Map<String, WidgetLayout> buildPreset(HudPreset preset) {
            Map<String, WidgetLayout> map = new LinkedHashMap<>();
            if (preset == HudPreset.VERTICAL_9_16) {
                map.put("live_bar", new WidgetLayout(true, 0.35, 0.012, 0.68f, 0.92f));
                map.put("game_bar", new WidgetLayout(true, 0.35, 0.095, 0.68f, 0.92f));
                map.put("hype_meter", new WidgetLayout(true, 0.35, 0.22, 0.68f, 0.90f));
                map.put("queue_pill", new WidgetLayout(true, 0.35, 0.285, 0.68f, 0.90f));
                map.put("gift_guide", new WidgetLayout(true, 0.35, 0.34, 0.64f, 0.88f));
                map.put("goal_bar", new WidgetLayout(true, 0.35, 0.54, 0.64f, 0.90f));
                map.put("event_feed", new WidgetLayout(true, 0.35, 0.625, 0.62f, 0.88f));
                map.put("leaderboard", new WidgetLayout(true, 0.35, 0.80, 0.60f, 0.88f));
                map.put("parkour_altimeter", new WidgetLayout(true, 0.56, 0.42, 0.76f, 0.90f));
                map.put("studio_banner", new WidgetLayout(true, 0.56, 0.22, 0.64f, 0.94f));
                map.put("brand_mark", new WidgetLayout(true, 0.56, 0.92, 0.76f, 0.92f));
            } else {
                // Default 16:9 Horizontal layout (verified zero overlap at 640x360 and 960x540)
                map.put("live_bar", new WidgetLayout(true, 0.015, 0.02, 0.82f, 0.92f));
                map.put("game_bar", new WidgetLayout(true, 0.35, 0.02, 0.84f, 0.92f));
                map.put("hype_meter", new WidgetLayout(true, 0.38, 0.19, 0.84f, 0.92f));
                map.put("queue_pill", new WidgetLayout(true, 0.38, 0.27, 0.84f, 0.92f));
                map.put("gift_guide", new WidgetLayout(true, 0.015, 0.13, 0.82f, 0.90f));
                map.put("goal_bar", new WidgetLayout(true, 0.015, 0.40, 0.82f, 0.90f));
                map.put("event_feed", new WidgetLayout(true, 0.74, 0.02, 0.82f, 0.90f));
                map.put("leaderboard", new WidgetLayout(true, 0.74, 0.27, 0.82f, 0.90f));
                map.put("parkour_altimeter", new WidgetLayout(true, 0.91, 0.52, 0.84f, 0.92f));
                map.put("studio_banner", new WidgetLayout(true, 0.35, 0.35, 0.84f, 0.94f));
                map.put("brand_mark", new WidgetLayout(true, 0.86, 0.91, 0.85f, 0.92f));
            }
            return map;
        }
    }

    public static class SystemConfig {
        public String language = "tr";
        public boolean customMenuThemeEnabled = true;
        public boolean soundsEnabled = true;
        public float soundVolume = 0.8f;

        public boolean ttsEnabled = false;
        public int ttsMinCoins = 10;
        public int ttsRate = 1;
        public int ttsVolume = 85;
        public String ttsTemplate = "{user} {count} {gift} gönderdi";
        public int ttsMaxQueue = 5;

        public int maxActionsPerSecond = 12;
        public int maxTntPerSecond = 8;
        public int maxQueueSize = 500;

        public GameModeType activeGameMode = GameModeType.PIT_TNT;
        public StudioSkyMood studioSkyMood = StudioSkyMood.STUDIO_DAY;
        public String activeProfileId = "tnt_cukur_klasik";
        public String licenseServerUrl = "https://hype.iloveteto.com";
        public boolean studioReachEnabled = true;
        public double studioReachDistance = 24.0;
        public boolean fastPlaceEnabled = true;
        public List<String> pinnedWorldFolders = new ArrayList<>();

        public void ensureDefaults() {
            if (language == null || language.isBlank()) language = "tr";
            if (activeGameMode == null) activeGameMode = GameModeType.PIT_TNT;
            if (studioSkyMood == null) studioSkyMood = StudioSkyMood.STUDIO_DAY;
            if (activeProfileId == null || activeProfileId.isBlank()) activeProfileId = "tnt_cukur_klasik";
            if (ttsTemplate == null || ttsTemplate.isBlank()) ttsTemplate = "{user} {count} {gift} gönderdi";
            if (licenseServerUrl == null || licenseServerUrl.isBlank()) licenseServerUrl = "https://hype.iloveteto.com";
            if (pinnedWorldFolders == null) pinnedWorldFolders = new ArrayList<>();
        }
    }
}
