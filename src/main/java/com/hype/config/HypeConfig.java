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
        public Pos3 arenaOrigin = new Pos3(0, 64, 0);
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
        public boolean avatarTriggerShare = false;
        public boolean avatarTriggerComment = false;
        public int avatarResolution = 128;

        public boolean fuseWaitsForLanding = true;
        public int impactFuseTicks = 18;
        public boolean dynamicSpawnHeight = true;
        public boolean stadiumThemeEnabled = true;
        public boolean mvpPodiumEnabled = true;
        public boolean mvpLiveUpdate = false;

        public TntProfile tntNormal = new TntProfile(50, 3.0f, 1, 8.0, 3.5, true, "{user}");
        public TntProfile tntFast = new TntProfile(20, 2.8f, 1, 7.0, 3.5, true, "{user}");
        public TntProfile tntMega = new TntProfile(60, 6.0f, 1, 9.0, 2.0, true, "{user} MEGA");
        public TntProfile tntRain = new TntProfile(35, 3.2f, 10, 10.0, 4.5, true, "{user}");

        public void ensureDefaults() {
            if (arenaOrigin == null) arenaOrigin = new Pos3(0, 64, 0);
            if (tntNormal == null) tntNormal = new TntProfile(50, 3.0f, 1, 8.0, 3.5, true, "{user}");
            if (tntFast == null) tntFast = new TntProfile(20, 2.8f, 1, 7.0, 3.5, true, "{user}");
            if (tntMega == null) tntMega = new TntProfile(60, 6.0f, 1, 9.0, 2.0, true, "{user} MEGA");
            if (tntRain == null) tntRain = new TntProfile(35, 3.2f, 10, 10.0, 4.5, true, "{user}");
            if (avatarBlockMode == null) avatarBlockMode = AvatarBlockMode.PER_BLOCK;
            if (avatarResolution < 16) avatarResolution = 128;
            if (impactFuseTicks < 4) impactFuseTicks = 18;
        }
    }

    public static class ParkourConfig {
        public Pos3 mapOrigin = new Pos3(0, 0, 0);
        public boolean useEmbeddedSpiralDefaults = true;
        public Pos3 startPos = new Pos3(0, -11, 0);
        public Pos3 finishPos = new Pos3(-21, 149, 3);
        public List<Pos3> checkpoints = new ArrayList<>();
        public int fallY = -28;
        public int fallDropThreshold = 6;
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

        public void ensureDefaults() {
            if (mapOrigin == null) mapOrigin = new Pos3(0, 0, 0);
            if (startPos == null) startPos = new Pos3(0, -11, 0);
            if (finishPos == null) finishPos = new Pos3(-21, 149, 3);
            if (fallDropThreshold < 0) fallDropThreshold = 6;
            if (checkpoints == null || (useEmbeddedSpiralDefaults && checkpoints.isEmpty())) {
                checkpoints = defaultSpiralCheckpoints();
            }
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
            if (goalType == null) goalType = GoalType.LIKES;
            if (giftAlertMaxCards < 1) giftAlertMaxCards = 3;
            if (giftToastMinCoins < 1) giftToastMinCoins = 1;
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
                map.put("live_bar", new WidgetLayout(true, 0.35, 0.015, 0.72f, 0.92f));
                map.put("game_bar", new WidgetLayout(true, 0.35, 0.085, 0.72f, 0.92f));
                map.put("queue_pill", new WidgetLayout(true, 0.40, 0.21, 0.72f, 0.92f));
                map.put("gift_guide", new WidgetLayout(true, 0.35, 0.26, 0.68f, 0.88f));
                map.put("goal_bar", new WidgetLayout(true, 0.35, 0.47, 0.68f, 0.90f));
                map.put("event_feed", new WidgetLayout(true, 0.35, 0.55, 0.68f, 0.88f));
                map.put("leaderboard", new WidgetLayout(true, 0.35, 0.75, 0.68f, 0.88f));
                map.put("brand_mark", new WidgetLayout(true, 0.56, 0.92, 0.78f, 0.92f));
            } else {
                // Default 16:9 Horizontal layout (verified zero overlap at 640x360 and 960x540)
                map.put("live_bar", new WidgetLayout(true, 0.015, 0.02, 0.85f, 0.92f));
                map.put("game_bar", new WidgetLayout(true, 0.35, 0.02, 0.88f, 0.92f));
                map.put("queue_pill", new WidgetLayout(true, 0.40, 0.17, 0.88f, 0.92f));
                map.put("gift_guide", new WidgetLayout(true, 0.015, 0.11, 0.85f, 0.90f));
                map.put("goal_bar", new WidgetLayout(true, 0.015, 0.38, 0.85f, 0.90f));
                map.put("event_feed", new WidgetLayout(true, 0.75, 0.02, 0.85f, 0.90f));
                map.put("leaderboard", new WidgetLayout(true, 0.75, 0.27, 0.85f, 0.90f));
                map.put("brand_mark", new WidgetLayout(true, 0.87, 0.91, 0.88f, 0.92f));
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
        public String activeProfileId = "tnt_cukur_klasik";
        public String licenseServerUrl = "https://hype.iloveteto.com";

        public void ensureDefaults() {
            if (language == null || language.isBlank()) language = "tr";
            if (activeGameMode == null) activeGameMode = GameModeType.PIT_TNT;
            if (activeProfileId == null || activeProfileId.isBlank()) activeProfileId = "tnt_cukur_klasik";
            if (ttsTemplate == null || ttsTemplate.isBlank()) ttsTemplate = "{user} {count} {gift} gönderdi";
            if (licenseServerUrl == null || licenseServerUrl.isBlank()) licenseServerUrl = "https://hype.iloveteto.com";
        }
    }
}
