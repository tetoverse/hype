package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.RuleProfile;
import com.hype.game.world.HypeWorldState;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelSummary;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Custom pixel-studio Broadcast Command Center replacing vanilla TitleScreen when
 * custom studio menus and license activation are active.
 * Features an animated live mode diorama, one-click studio resume, inline TikTok LIVE
 * pre-flight connection deck, instant mode/theme/HUD switches, and a resize-safe
 * vanilla TitleScreen escape hatch.
 */
public class HypeTitleScreen extends Screen {
    private static final Identifier ICON_FLAG = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/flag.png");
    private static final Identifier ICON_BOLT = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/bolt.png");
    private static final Identifier ICON_VIEWERS = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/viewers.png");
    private static final Identifier ICON_CLOCK = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/clock.png");
    private static final Identifier ICON_CROWN = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/crown.png");

    private static volatile WeakReference<TitleScreen> bypassedVanillaScreen = new WeakReference<>(null);

    public record DeckLayout(
        int headerH,
        int footerH,
        int panelX, int panelW,
        int deckY, int deckH,
        int leftX, int leftW,
        int rightX, int rightW,
        int heroY, int heroH,
        int ctaY, int ctaH,
        int navRow1Y, int navRow1H,
        int navRow2Y, int navRow2H,
        int liveCardY, int liveCardH,
        int modeCardY, int modeCardH,
        int operatorY, boolean showOperatorStrip,
        int settingsY, int settingsH
    ) {}

    public static DeckLayout computeDeckLayout(int width, int height) {
        int headerH = 30;
        int footerH = 20;
        int contentTop = headerH + 6;
        int contentBot = Math.max(contentTop + 120, height - footerH - 6);
        int availContentH = Math.max(120, contentBot - contentTop);

        int panelW = Math.min(720, Math.max(300, width - 16));
        int panelX = Math.max(4, (width - panelW) / 2);
        int deckH = Math.min(316, availContentH);
        int deckY = contentTop + Math.max(0, (availContentH - deckH) / 2);

        int colGap = 8;
        int leftW = Math.max(150, Math.round((panelW - colGap) * 0.55f));
        int leftX = panelX;
        int rightX = leftX + leftW + colGap;
        int rightW = Math.max(130, panelW - leftW - colGap);

        boolean ultraCompact = deckH < 165;
        int vGap = ultraCompact ? 4 : 6;
        int navRow2H = ultraCompact ? 18 : 20;
        int navRow1H = ultraCompact ? 20 : 22;
        int navRow2Y = deckY + deckH - navRow2H;
        int navRow1Y = navRow2Y - navRow1H - 4;
        int ctaH = deckH >= 205 ? 30 : (ultraCompact ? 22 : 26);
        int ctaY = navRow1Y - ctaH - vGap;
        int heroY = deckY;
        int heroH = Math.max(46, ctaY - vGap - heroY);

        int settingsH = ultraCompact ? 20 : 22;
        int settingsY = deckY + deckH - settingsH;
        boolean showOperatorStrip = deckH >= 208;
        int operatorY = settingsY - 26;

        int liveCardY = deckY;
        int liveCardH = deckH >= 225 ? 78 : (ultraCompact ? 58 : 64);
        int modeCardY = liveCardY + liveCardH + vGap;
        int modeCardBot = (showOperatorStrip ? operatorY : settingsY) - vGap;
        int modeCardH = Math.max(46, modeCardBot - modeCardY);

        return new DeckLayout(
            headerH, footerH,
            panelX, panelW,
            deckY, deckH,
            leftX, leftW,
            rightX, rightW,
            heroY, heroH,
            ctaY, ctaH,
            navRow1Y, navRow1H,
            navRow2Y, navRow2H,
            liveCardY, liveCardH,
            modeCardY, modeCardH,
            operatorY, showOperatorStrip,
            settingsY, settingsH
        );
    }

    private record RecentWorldInfo(
        String folderName,
        String displayName,
        long lastPlayedMs,
        Optional<HypeWorldState> meta,
        Path iconPath
    ) {}

    private record ConfigTileRect(int x, int y, int w, int h, String label, String value, int accent, String tip, Runnable onClick) {}

    private final List<FlatButton> trackedButtons = new ArrayList<>();
    private final List<ConfigTileRect> configTiles = new ArrayList<>();
    private FlatButton[] modeTabButtons = new FlatButton[3];

    private StudioTextField channelField;
    private FlatButton connectButton;
    private FlatButton worldsButton;

    private final AtomicInteger scanGeneration = new AtomicInteger(0);
    private boolean worldsScanPending = true;
    private volatile HypeWorldListBadgeHelper.StudioSavesOverview savesOverview = HypeWorldListBadgeHelper.StudioSavesOverview.EMPTY;
    private volatile RecentWorldInfo recentWorld = null;
    private volatile boolean scanningWorlds = true;
    private WorldIcon recentWorldIcon = null;
    private String loadedIconFolder = "";

    private int headerH = 30;
    private int panelX, panelW, deckY, deckH;
    private int leftX, leftW, rightX, rightW;
    private int heroY, heroH;
    private int ctaY, ctaH;
    private int liveCardY, liveCardH;
    private int modeCardY, modeCardH;
    private int modeTabY;
    private int operatorY;
    private boolean showOperatorStrip;

    private float modeRailX = -1f;
    private float modeRailW = 0f;
    private long lastFrameNs = 0L;
    private long lastAmbientMs = 0L;

    private String toastMsg = "";
    private int toastColor = 0;
    private long toastUntilMs = 0L;
    private boolean channelDirty = false;

    public HypeTitleScreen() {
        super(Text.literal("hype studio"));
    }

    public static boolean tryRedirectFromVanilla(TitleScreen vanilla) {
        if (vanilla == null) return false;
        if (bypassedVanillaScreen.get() == vanilla) {
            return false;
        }
        if (!TitleScreenStudioHelper.isCustomThemeEnabled() || !LicenseManager.isActivated()) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return false;
        mc.setScreen(new HypeTitleScreen());
        return true;
    }

    public static void openVanillaTitleScreen() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        TitleScreen vanilla = new TitleScreen(false);
        bypassedVanillaScreen = new WeakReference<>(vanilla);
        mc.setScreen(vanilla);
    }

    public static void clearBypass() {
        bypassedVanillaScreen = new WeakReference<>(null);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    protected void init() {
        if (!TitleScreenStudioHelper.isCustomThemeEnabled()) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                clearBypass();
                mc.setScreen(new TitleScreen(false));
            }
            return;
        }
        trackedButtons.clear();
        configTiles.clear();
        modeTabButtons = new FlatButton[3];

        boolean tr = HypeText.isTurkish();
        HypeConfig cfg = ConfigManager.get().config();

        DeckLayout layout = computeDeckLayout(this.width, this.height);
        this.headerH = layout.headerH();
        this.panelW = layout.panelW();
        this.panelX = layout.panelX();
        this.deckH = layout.deckH();
        this.deckY = layout.deckY();
        this.leftW = layout.leftW();
        this.leftX = layout.leftX();
        this.rightX = layout.rightX();
        this.rightW = layout.rightW();
        this.heroY = layout.heroY();
        this.heroH = layout.heroH();
        this.ctaY = layout.ctaY();
        this.ctaH = layout.ctaH();
        this.liveCardY = layout.liveCardY();
        this.liveCardH = layout.liveCardH();
        this.modeCardY = layout.modeCardY();
        this.modeCardH = layout.modeCardH();
        this.operatorY = layout.operatorY();
        this.showOperatorStrip = layout.showOperatorStrip();

        // --- TOP BROADCAST HEADER TOOLBAR ---
        int btnY = 5;
        int rx = this.width - 8;

        int quitW = 42;
        rx -= quitW;
        addTrackedButton(new FlatButton(rx, btnY, quitW, 20, Text.literal(HypeText.tr("Çıkış", "Quit")), () -> {
            if (channelDirty) {
                ConfigManager.get().saveConfig();
                channelDirty = false;
            }
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) mc.scheduleStop();
        }).accent(HypeUiTheme.accentLive())
          .tooltip(HypeText.tr("Minecraft'tan çık", "Quit Minecraft")));

        int classicW = this.width >= 480 ? 54 : 46;
        rx -= (classicW + 4);
        addTrackedButton(new FlatButton(rx, btnY, classicW, 20, Text.literal(HypeText.tr("Klasik", "Vanilla")), HypeTitleScreen::openVanillaTitleScreen)
            .tooltip(HypeText.tr("Klasik Minecraft ana menüsünü aç", "Open classic vanilla Title Screen")));

        int langW = 28;
        rx -= (langW + 4);
        addTrackedButton(new FlatButton(rx, btnY, langW, 20, Text.literal(tr ? "TR" : "EN"), () -> {
            cfg.system.language = HypeText.isTurkish() ? "en" : "tr";
            HypeText.setLanguage(cfg.system.language);
            ConfigManager.get().saveConfig();
            showToast(HypeText.tr("Dil: Türkçe", "Language: English"), HypeUiTheme.accentWarn());
            clearAndInit();
        }).tooltip(HypeText.tr("Arayüz dilini değiştir (TR / EN)", "Switch studio language (TR / EN)")));

        int themeW = this.width >= 540 ? 78 : 48;
        rx -= (themeW + 4);
        String themeLbl = this.width >= 540
            ? trim(this.textRenderer, (cfg.hud.themePreset != null ? cfg.hud.themePreset : HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON).label(tr), themeW - 10)
            : HypeText.tr("Tema", "Theme");
        addTrackedButton(new FlatButton(rx, btnY, themeW, 20, Text.literal(themeLbl), () -> {
            HypeConfig.StudioThemePreset next = TitleScreenStudioHelper.nextThemePreset(cfg.hud.themePreset);
            next.applyTo(cfg.hud);
            ConfigManager.get().saveConfig();
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI, this.width * 0.5, this.height * 0.35,
                42, HypeUiTheme.accentLive(), 14,
                new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn()}, 0.65
            );
            showToast(HypeText.tr("Tema: ", "Theme: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
            clearAndInit();
        }).accent(HypeUiTheme.accentWarn())
          .tooltip(HypeText.tr("5 stüdyo renk paletini değiştir", "Cycle through 5 matte studio themes")));

        // --- LEFT COLUMN: LAUNCH DECK + HERO DIORAMA ---
        int navRow2H = layout.navRow2H();
        int navRow1H = layout.navRow1H();
        int navRow2Y = layout.navRow2Y();
        int navRow1Y = layout.navRow1Y();

        int halfLeftW = (leftW - 4) / 2;
        int rightHalfW = leftW - halfLeftW - 4;

        String worldBadge = savesOverview.totalWorlds() > 0 ? Integer.toString(savesOverview.totalWorlds()) : null;
        String worldsLabel = halfLeftW >= 126
            ? HypeText.tr("Stüdyo Dünyaları", "Studio Worlds")
            : HypeText.tr("Dünyalar", "Worlds");
        worldsButton = new FlatButton(leftX, navRow1Y, halfLeftW, navRow1H,
            Text.literal(worldsLabel), this::openWorldsHub)
            .icon(ICON_FLAG)
            .accent(HypeUiTheme.accentLive())
            .tooltip(HypeText.tr("Kayıtlı dünyalar, filtreler ve yedekleme (W)", "Browse studio worlds, filters & backups (W)"));
        if (worldBadge != null) {
            worldsButton.badge(worldBadge, 0xFF28181D, 0xFFF4B6B6);
        }
        addTrackedButton(worldsButton);

        addTrackedButton(new FlatButton(leftX + halfLeftW + 4, navRow1Y, rightHalfW, navRow1H,
            Text.literal(halfLeftW >= 126 ? HypeText.tr("+ Yeni Stüdyo", "+ New Studio") : HypeText.tr("+ Yeni", "+ New")), this::openNewStudioCreator)
            .icon(ICON_BOLT)
            .accent(HypeUiTheme.accentPositive())
            .tooltip(HypeText.tr("Aktif modda yeni Void stüdyo dünyası kur (N)", "Create a new Void studio world in active mode (N)")));

        addTrackedButton(new FlatButton(leftX, navRow2Y, halfLeftW, navRow2H,
            Text.literal(HypeText.tr("Çok Oyunculu", "Multiplayer")), this::openMultiplayer)
            .icon(ICON_VIEWERS)
            .tooltip(HypeText.tr("Sunucu listesini aç (M)", "Open Minecraft Multiplayer server list (M)")));

        addTrackedButton(new FlatButton(leftX + halfLeftW + 4, navRow2Y, rightHalfW, navRow2H,
            Text.literal(HypeText.tr("MC Seçenekler", "MC Options")), this::openVanillaOptions)
            .tooltip(HypeText.tr("Grafik, ses ve kontrol ayarları", "Minecraft video, audio & control options")));

        // --- RIGHT COLUMN: TIKTOK LIVE PRE-FLIGHT + MODE/CONFIG + OPERATOR/SETTINGS ---
        int settingsH = layout.settingsH();
        int settingsY = layout.settingsY();

        // Inline TikTok LIVE username / WebSocket URL input + Connect toggle
        int innerX = rightX + 8;
        int innerW = rightW - 16;
        boolean compactLive = liveCardH <= 58;
        int inputY = liveCardY + (compactLive ? 18 : 21);
        int connBtnW = Math.min(72, Math.max(52, innerW / 3));
        int fieldW = Math.max(60, innerW - connBtnW - 4);
        boolean isWs = cfg.connection.providerType == HypeConfig.ProviderType.WEBSOCKET;

        String storedEndpoint = isWs
            ? (cfg.connection.websocketUrl != null ? cfg.connection.websocketUrl : "ws://localhost:21213/")
            : (cfg.connection.username != null ? cfg.connection.username : "");
        String prevChannel = (channelDirty && channelField != null)
            ? channelField.getText()
            : storedEndpoint;
        channelField = new StudioTextField(this.textRenderer, innerX, inputY, fieldW, 18, Text.empty())
            .focusAccent(HypeUiTheme.accentLive());
        channelField.setMaxLength(isWs ? 96 : 36);
        channelField.setText(prevChannel);
        channelField.setPlaceholder(Text.literal(isWs
            ? "ws://localhost:21213/"
            : HypeText.tr("@tiktok_kullanici", "@tiktok_username")));
        channelField.setChangedListener(txt -> {
            String cleaned = txt == null ? "" : txt.trim();
            if (isWs) {
                cfg.connection.websocketUrl = cleaned;
            } else {
                if (cleaned.startsWith("@")) cleaned = cleaned.substring(1);
                cfg.connection.username = cleaned;
            }
            channelDirty = true;
        });
        addDrawableChild(channelField);

        connectButton = new FlatButton(innerX + fieldW + 4, inputY, connBtnW, 18,
            Text.literal(connectButtonLabel()), this::toggleLiveConnection)
            .accent(connectButtonAccent())
            .tooltip(HypeText.tr("TikTok LIVE yayınına bağlan / bağlantıyı kes", "Connect or disconnect TikTok LIVE stream"));
        addTrackedButton(connectButton);

        // Provider + Auto-connect compact toggles
        int togY = inputY + (compactLive ? 20 : 22);
        int halfRightW = (innerW - 4) / 2;
        String providerLbl = halfRightW < 84
            ? (isWs ? "WebSocket" : "TikTok")
            : (isWs ? "WS / TikFinity" : HypeText.tr("Direkt TikTok", "Direct TikTok"));
        addTrackedButton(new FlatButton(innerX, togY, halfRightW, 16,
            Text.literal(providerLbl), () -> {
                cfg.connection.providerType = isWs ? HypeConfig.ProviderType.DIRECT_TIKTOK : HypeConfig.ProviderType.WEBSOCKET;
                channelDirty = false;
                ConfigManager.get().saveConfig();
                showToast(cfg.connection.providerType.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
                clearAndInit();
            }).tooltip(HypeText.tr("Bağlantı sağlayıcısını değiştir", "Toggle TikTok connection provider")));

        boolean autoJoin = cfg.connection.autoConnectOnJoin;
        addTrackedButton(new FlatButton(innerX + halfRightW + 4, togY, innerW - halfRightW - 4, 16,
            Text.literal(autoJoin ? HypeText.tr("Oto: Açık", "Auto: On") : HypeText.tr("Oto: Kapalı", "Auto: Off")), () -> {
                cfg.connection.autoConnectOnJoin = !cfg.connection.autoConnectOnJoin;
                ConfigManager.get().saveConfig();
                showToast(cfg.connection.autoConnectOnJoin
                    ? HypeText.tr("Dünyaya girince otomatik bağlan açık", "Auto-connect on world join enabled")
                    : HypeText.tr("Otomatik bağlanma kapalı", "Auto-connect disabled"),
                    cfg.connection.autoConnectOnJoin ? HypeUiTheme.accentPositive() : HypeUiTheme.accentWarn());
                clearAndInit();
            }, () -> cfg.connection.autoConnectOnJoin)
            .accent(autoJoin ? HypeUiTheme.accentPositive() : 0)
            .tooltip(HypeText.tr("Dünyaya girince yayına otomatik bağlan", "Automatically connect when entering a world")));

        // Mode switcher tabs (TNT Pit | Sky Parkour | Spiral)
        int tabY = modeCardY + (modeCardH < 64 ? 15 : 18);
        this.modeTabY = tabY;
        int tabGap = 3;
        int tabW = (innerW - tabGap * 2) / 3;
        int tabLastW = innerW - (tabW + tabGap) * 2;
        boolean compactTabs = tabW < 62;
        modeTabButtons[0] = new FlatButton(innerX, tabY, tabW, 18,
            Text.literal(compactTabs ? "TNT" : HypeText.tr("TNT Çukur", "TNT Pit")),
            () -> selectStudioMode(GameModeType.PIT_TNT, null),
            () -> activeModeIndex() == 0)
            .accent(HypeUiTheme.accentLive())
            .tooltip(HypeText.tr("TNT Çukuru Stadyum modu + kuralları", "Switch to TNT Pit Stadium mode & profile"));
        modeTabButtons[1] = new FlatButton(innerX + tabW + tabGap, tabY, tabW, 18,
            Text.literal(compactTabs ? "Sky" : HypeText.tr("Sky Parkur", "Sky Parkour")),
            () -> selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SKY),
            () -> activeModeIndex() == 1)
            .accent(0xFF56AED4)
            .tooltip(HypeText.tr("60 adalı 4 biyomlu Sky Parkur modu", "Switch to 4-biome Sky Parkour mode"));
        modeTabButtons[2] = new FlatButton(innerX + (tabW + tabGap) * 2, tabY, tabLastW, 18,
            Text.literal("Spiral"),
            () -> selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SPIRAL),
            () -> activeModeIndex() == 2)
            .accent(HypeUiTheme.accentPositive())
            .tooltip(HypeText.tr("8 checkpointli Spiral Kule parkur modu", "Switch to 8-checkpoint Spiral Tower mode"));
        for (FlatButton mb : modeTabButtons) {
            addTrackedButton(mb);
        }

        // Interactive Quick-Config Metric Tiles inside Mode Card
        buildQuickConfigTiles(innerX, tabY + 23, innerW, (modeCardY + modeCardH - 6) - (tabY + 23), tr, cfg);

        // Signature hype settings button at bottom of right column
        addDrawableChild(new HypeSettingsButton(rightX, settingsY, rightW, settingsH, () -> openStudioSettings(HypeSettingsScreen.Tab.CONNECTION)));

        if (worldsScanPending) {
            worldsScanPending = false;
            scanWorldsAsync();
        }
    }

    private void buildQuickConfigTiles(int x, int y, int w, int availH, boolean tr, HypeConfig cfg) {
        configTiles.clear();
        if (availH < 18) return;
        int halfW = (w - 4) / 2;
        int rightTileW = w - halfW - 4;
        boolean twoRows = availH >= 52;
        int tileH = twoRows ? Math.min(28, (availH - 4) / 2) : Math.min(28, availH);

        // Dynamic 4th tile depending on active mode
        int modeIdx = activeModeIndex();
        String modeSpecLabel;
        String modeSpecVal;
        int modeSpecAccent;
        String modeSpecTip;
        Runnable modeSpecAction;
        if (modeIdx == 0) {
            HypeConfig.PitStadiumTheme theme = cfg.pit.stadiumTheme != null ? cfg.pit.stadiumTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
            modeSpecLabel = HypeText.tr("Stadyum", "Stadium");
            modeSpecVal = theme.label(tr);
            modeSpecAccent = HypeUiTheme.accentLive();
            modeSpecTip = HypeText.tr("Tıkla: 4 TNT stadyum temasını değiştir", "Click: cycle through 4 TNT stadium themes");
            modeSpecAction = () -> {
                HypeConfig.PitStadiumTheme next = TitleScreenStudioHelper.nextStadiumTheme(cfg.pit.stadiumTheme);
                cfg.pit.stadiumTheme = next;
                ConfigManager.get().saveConfig();
                showToast(HypeText.tr("Stadyum: ", "Stadium: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentLive());
                clearAndInit();
            };
        } else if (modeIdx == 1) {
            HypeConfig.SkyDifficulty diff = cfg.parkour.skyDifficulty != null ? cfg.parkour.skyDifficulty : HypeConfig.SkyDifficulty.NORMAL;
            modeSpecLabel = HypeText.tr("Sky Zorluk", "Sky Difficulty");
            modeSpecVal = diff.label(tr) + " • " + cfg.parkour.skySteps;
            modeSpecAccent = 0xFF56AED4;
            modeSpecTip = HypeText.tr("Tıkla: Sky Parkur zorluğunu değiştir", "Click: cycle Sky Parkour difficulty");
            modeSpecAction = () -> {
                HypeConfig.SkyDifficulty next = TitleScreenStudioHelper.nextSkyDifficulty(cfg.parkour.skyDifficulty);
                cfg.parkour.skyDifficulty = next;
                ConfigManager.get().saveConfig();
                showToast(HypeText.tr("Zorluk: ", "Difficulty: ") + next.label(HypeText.isTurkish()), 0xFF56AED4);
                clearAndInit();
            };
        } else {
            modeSpecLabel = HypeText.tr("Parkur Haritası", "Course Map");
            modeSpecVal = "Spiral (8 CP)";
            modeSpecAccent = HypeUiTheme.accentPositive();
            modeSpecTip = HypeText.tr("Tıkla: Parkur ayarlarını aç", "Click: open Parkour settings");
            modeSpecAction = () -> openStudioSettings(HypeSettingsScreen.Tab.PARKOUR);
        }

        HypeConfig.HudPreset hudPreset = cfg.hud.preset != null ? cfg.hud.preset : HypeConfig.HudPreset.HORIZONTAL_16_9;
        Runnable toggleHud = () -> {
            cfg.hud.preset = (hudPreset == HypeConfig.HudPreset.HORIZONTAL_16_9)
                ? HypeConfig.HudPreset.VERTICAL_9_16
                : HypeConfig.HudPreset.HORIZONTAL_16_9;
            ConfigManager.get().saveConfig();
            showToast("HUD: " + cfg.hud.preset.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
            clearAndInit();
        };

        if (twoRows) {
            RuleProfile prof = ConfigManager.get().getActiveProfile();
            String profName = prof != null && prof.name != null && !prof.name.isBlank() ? prof.name : "-";
            int ruleCount = prof != null && prof.rules != null ? prof.rules.size() : 0;
            configTiles.add(new ConfigTileRect(
                x, y, halfW, tileH,
                HypeText.tr("Kural Profili", "Rule Profile"),
                profName + " (" + ruleCount + ")",
                HypeUiTheme.accentWarn(),
                HypeText.tr("Tıkla: Kuralları düzenle", "Click: open Rules editor"),
                () -> openStudioSettings(HypeSettingsScreen.Tab.RULES)
            ));
            configTiles.add(new ConfigTileRect(
                x + halfW + 4, y, rightTileW, tileH,
                HypeText.tr("HUD Düzeni", "HUD Layout"),
                hudPreset.label(tr),
                0xFF56AED4,
                HypeText.tr("Tıkla: 16:9 Yatay / 9:16 Dikey değiştir", "Click: toggle 16:9 / 9:16 broadcast HUD"),
                toggleHud
            ));

            int y2 = y + tileH + 4;
            HypeConfig.StudioSkyMood mood = cfg.system.studioSkyMood != null ? cfg.system.studioSkyMood : HypeConfig.StudioSkyMood.STUDIO_DAY;
            configTiles.add(new ConfigTileRect(
                x, y2, halfW, tileH,
                HypeText.tr("Stüdyo Işığı", "Sky Mood"),
                mood.label(tr),
                HypeUiTheme.accentPositive(),
                HypeText.tr("Tıkla: Gündüz / Altın Saat / Gece değiştir", "Click: cycle Day / Golden Hour / Night"),
                () -> {
                    HypeConfig.StudioSkyMood next = TitleScreenStudioHelper.nextSkyMood(cfg.system.studioSkyMood);
                    cfg.system.studioSkyMood = next;
                    ConfigManager.get().saveConfig();
                    showToast(HypeText.tr("Işık: ", "Sky: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentPositive());
                    clearAndInit();
                }
            ));
            configTiles.add(new ConfigTileRect(
                x + halfW + 4, y2, rightTileW, tileH,
                modeSpecLabel, modeSpecVal, modeSpecAccent, modeSpecTip, modeSpecAction
            ));
        } else {
            configTiles.add(new ConfigTileRect(
                x, y, halfW, tileH,
                HypeText.tr("HUD", "HUD"),
                hudPreset.label(tr),
                0xFF56AED4,
                HypeText.tr("Tıkla: 16:9 / 9:16 değiştir", "Click: toggle 16:9 / 9:16"),
                toggleHud
            ));
            configTiles.add(new ConfigTileRect(
                x + halfW + 4, y, rightTileW, tileH,
                modeSpecLabel, modeSpecVal, modeSpecAccent, modeSpecTip, modeSpecAction
            ));
        }
    }

    private void addTrackedButton(FlatButton btn) {
        addDrawableChild(btn);
        trackedButtons.add(btn);
    }

    private void scanWorldsAsync() {
        int gen = scanGeneration.incrementAndGet();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) {
            scanningWorlds = false;
            return;
        }
        scanningWorlds = true;
        LevelStorage storage = mc.getLevelStorage();
        Path savesDir = storage.getSavesDirectory();
        CompletableFuture.runAsync(() -> {
            if (scanGeneration.get() != gen) return;
            HypeWorldListBadgeHelper.StudioSavesOverview overview = HypeWorldListBadgeHelper.scanStudioSummary(savesDir);
            if (scanGeneration.get() != gen) return;
            this.savesOverview = overview;
            try {
                LevelStorage.LevelList list = storage.getLevelList();
                storage.loadSummaries(list).whenComplete((summaries, err) -> mc.execute(() -> {
                    if (scanGeneration.get() != gen) return;
                    this.scanningWorlds = false;
                    RecentWorldInfo bestStudio = null;
                    RecentWorldInfo bestAny = null;
                    if (summaries != null) {
                        for (LevelSummary sum : summaries) {
                            if (sum == null) continue;
                            String folder = sum.getName();
                            String disp = (sum.getDisplayName() == null || sum.getDisplayName().isBlank()) ? folder : sum.getDisplayName();
                            Optional<HypeWorldState> meta = HypeWorldListBadgeHelper.readWorldMetaSync(savesDir.resolve(folder));
                            RecentWorldInfo info = new RecentWorldInfo(folder, disp, sum.getLastPlayed(), meta, sum.getIconPath());
                            if (bestAny == null || info.lastPlayedMs() > bestAny.lastPlayedMs()) {
                                bestAny = info;
                            }
                            if (meta.isPresent() && (bestStudio == null || info.lastPlayedMs() > bestStudio.lastPlayedMs())) {
                                bestStudio = info;
                            }
                        }
                    }
                    this.recentWorld = bestStudio != null ? bestStudio : bestAny;
                    if (worldsButton != null) {
                        if (overview.totalWorlds() > 0) {
                            worldsButton.badge(Integer.toString(overview.totalWorlds()), 0xFF28181D, 0xFFF4B6B6);
                        } else {
                            worldsButton.badge(null, 0, 0);
                        }
                    }
                }));
            } catch (Exception ignored) {
                mc.execute(() -> {
                    if (scanGeneration.get() != gen) return;
                    this.scanningWorlds = false;
                    var fallback = overview.latestStudioWorld().or(() -> overview.latestAnyWorld()).orElse(null);
                    if (fallback != null) {
                        this.recentWorld = new RecentWorldInfo(fallback.folderName(), fallback.folderName(), fallback.lastModifiedMs(), fallback.meta(), null);
                    }
                });
            }
        });
    }

    private Identifier getOrLoadRecentIcon(RecentWorldInfo info) {
        if (info == null || info.iconPath() == null) {
            if (recentWorldIcon != null) closeRecentIcon();
            return null;
        }
        if (info.folderName().equals(loadedIconFolder)) {
            return recentWorldIcon != null ? recentWorldIcon.getTextureId() : null;
        }
        closeRecentIcon();
        loadedIconFolder = info.folderName();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || !Files.isRegularFile(info.iconPath())) return null;
        WorldIcon icon = null;
        try (InputStream is = Files.newInputStream(info.iconPath())) {
            NativeImage img = NativeImage.read(is);
            icon = WorldIcon.forWorld(mc.getTextureManager(), "hype_title_" + info.folderName());
            icon.load(img);
            recentWorldIcon = icon;
            return icon.getTextureId();
        } catch (Exception ignored) {
            if (icon != null) icon.close();
            return null;
        }
    }

    private void closeRecentIcon() {
        if (recentWorldIcon != null) {
            recentWorldIcon.close();
            recentWorldIcon = null;
        }
        loadedIconFolder = "";
    }

    @Override
    public void removed() {
        scanGeneration.incrementAndGet();
        worldsScanPending = true;
        if (channelDirty) {
            ConfigManager.get().saveConfig();
            channelDirty = false;
        }
        closeRecentIcon();
        super.removed();
    }

    private int activeModeIndex() {
        HypeConfig cfg = ConfigManager.get().config();
        if (cfg.system.activeGameMode == GameModeType.PARKOUR) {
            return cfg.parkour.mapType == HypeConfig.ParkourMapType.SPIRAL ? 2 : 1;
        }
        return 0;
    }

    private int activeModeAccent() {
        return switch (activeModeIndex()) {
            case 1 -> 0xFF56AED4;
            case 2 -> HypeUiTheme.accentPositive();
            default -> HypeUiTheme.accentLive();
        };
    }

    private void selectStudioMode(GameModeType mode, HypeConfig.ParkourMapType parkourType) {
        HypeConfig cfg = ConfigManager.get().config();
        if (parkourType != null) {
            cfg.parkour.mapType = parkourType;
        }
        ConfigManager.get().switchGameMode(mode);
        int col = activeModeAccent();
        HypePixelParticles.spawnRadialRing(
            HypePixelParticles.CHANNEL_UI,
            leftX + leftW * 0.5, heroY + heroH * 0.55,
            34, col, 10,
            new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.55
        );
        String label = mode == GameModeType.PIT_TNT
            ? HypeText.tr("Mod: TNT Çukuru", "Mode: TNT Pit")
            : (parkourType == HypeConfig.ParkourMapType.SPIRAL
                ? HypeText.tr("Mod: Spiral Parkur", "Mode: Spiral Parkour")
                : HypeText.tr("Mod: Sky Parkur", "Mode: Sky Parkour"));
        showToast(label, col);
        clearAndInit();
    }

    private void cycleStudioModeFromDiorama() {
        int next = (activeModeIndex() + 1) % 3;
        if (next == 0) {
            selectStudioMode(GameModeType.PIT_TNT, null);
        } else if (next == 1) {
            selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SKY);
        } else {
            selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SPIRAL);
        }
    }

    private String connectButtonLabel() {
        LiveSessionState.ConnectionStatus st = LiveService.get().getState().getStatus();
        return switch (st) {
            case CONNECTED -> HypeText.tr("Kes", "Stop");
            case CONNECTING -> HypeText.tr("...", "...");
            default -> HypeText.tr("Bağlan", "Connect");
        };
    }

    private int connectButtonAccent() {
        LiveSessionState.ConnectionStatus st = LiveService.get().getState().getStatus();
        return switch (st) {
            case CONNECTED -> HypeUiTheme.accentLive();
            case CONNECTING -> HypeUiTheme.accentWarn();
            default -> HypeUiTheme.accentPositive();
        };
    }

    private void toggleLiveConnection() {
        LiveService live = LiveService.get();
        var st = live.getState().getStatus();
        if (st == LiveSessionState.ConnectionStatus.CONNECTED || st == LiveSessionState.ConnectionStatus.CONNECTING) {
            live.disconnect();
            showToast(HypeText.tr("TikTok LIVE bağlantısı kesildi", "TikTok LIVE disconnected"), HypeUiTheme.accentWarn());
        } else {
            HypeConfig cfg = ConfigManager.get().config();
            boolean isWs = cfg.connection.providerType == HypeConfig.ProviderType.WEBSOCKET;
            if (channelField != null) {
                String raw = channelField.getText() == null ? "" : channelField.getText().trim();
                if (isWs) {
                    cfg.connection.websocketUrl = raw;
                } else {
                    if (raw.startsWith("@")) raw = raw.substring(1);
                    cfg.connection.username = raw;
                }
            }
            if (!isWs && (cfg.connection.username == null || cfg.connection.username.isBlank())) {
                showToast(HypeText.tr("Önce @kullanıcı adı girin!", "Enter @username first!"), HypeUiTheme.accentLive());
                if (channelField != null) setFocused(channelField);
                return;
            }
            if (isWs && (cfg.connection.websocketUrl == null || cfg.connection.websocketUrl.isBlank())) {
                showToast(HypeText.tr("Önce WebSocket URL girin!", "Enter WebSocket URL first!"), HypeUiTheme.accentLive());
                if (channelField != null) setFocused(channelField);
                return;
            }
            ConfigManager.get().saveConfig();
            channelDirty = false;
            live.connect();
            showToast(HypeText.tr("TikTok LIVE'a bağlanılıyor...", "Connecting to TikTok LIVE..."), HypeUiTheme.accentPositive());
        }
        clearAndInit();
    }

    private void launchHeroAction() {
        RecentWorldInfo rw = this.recentWorld;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        if (rw != null && rw.folderName() != null && !rw.folderName().isBlank()) {
            mc.createIntegratedServerLoader().start(rw.folderName(), () -> mc.setScreen(this));
        } else if (scanningWorlds) {
            showToast(HypeText.tr("Dünyalar taranıyor, lütfen bekle...", "Scanning worlds, please wait..."), HypeUiTheme.accentWarn());
        } else {
            openNewStudioCreator();
        }
    }

    private void openWorldsHub() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new HypeWorldsScreen(this));
    }

    private void openNewStudioCreator() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        HypeConfig cfg = ConfigManager.get().config();
        GameModeType mode = cfg.system.activeGameMode == GameModeType.PARKOUR ? GameModeType.PARKOUR : GameModeType.PIT_TNT;
        HypeWorldCreatorUi.openWithPreset(mc, this, mode, cfg.parkour.mapType);
    }

    private void openMultiplayer() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new MultiplayerScreen(this));
    }

    private void openVanillaOptions() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new OptionsScreen(this, mc.options));
    }

    private void openStudioSettings(HypeSettingsScreen.Tab tab) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && LicenseManager.isActivated()) {
            mc.setScreen(new HypeSettingsScreen(this, false, tab));
        }
    }

    private void showToast(String msg, int color) {
        this.toastMsg = msg == null ? "" : msg;
        this.toastColor = color;
        this.toastUntilMs = System.currentTimeMillis() + 2500L;
    }

    @Override
    public void tick() {
        super.tick();
        if (!LicenseManager.isActivated()) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) mc.setScreen(new ActivationScreen());
            return;
        }
        if (connectButton != null) {
            connectButton.setMessage(Text.literal(connectButtonLabel()));
            connectButton.accent(connectButtonAccent());
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (channelField != null && channelField.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                toggleLiveConnection();
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        boolean hasModifier = (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) != 0;
        if (!hasModifier) {
            if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && !(getFocused() instanceof PressableWidget)) {
                launchHeroAction();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_W) {
                openWorldsHub();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_N) {
                openNewStudioCreator();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_H) {
                openStudioSettings(HypeSettingsScreen.Tab.CONNECTION);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_M) {
                openMultiplayer();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // Hero Quick-Resume / First-Studio CTA banner click
            if (mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= ctaY && mouseY <= ctaY + ctaH) {
                if (getFocused() == channelField) setFocused(null);
                int col = recentWorld != null ? HypeWorldListBadgeHelper.modeAccentColor(recentWorld.meta()) : HypeUiTheme.accentPositive();
                HypePixelParticles.spawnRadialRing(
                    HypePixelParticles.CHANNEL_UI, mouseX, mouseY, 24, col, 10,
                    new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.5
                );
                launchHeroAction();
                return true;
            }
            // Interactive animated diorama stage click -> cycles active studio mode
            if (mouseX >= leftX + 6 && mouseX <= leftX + leftW - 6 && mouseY >= heroY + 28 && mouseY <= heroY + heroH - 6) {
                if (getFocused() == channelField) setFocused(null);
                cycleStudioModeFromDiorama();
                return true;
            }
            // Right-column clickable quick-config tiles
            for (ConfigTileRect tile : configTiles) {
                if (mouseX >= tile.x() && mouseX <= tile.x() + tile.w() && mouseY >= tile.y() && mouseY <= tile.y() + tile.h()) {
                    if (getFocused() == channelField) setFocused(null);
                    HypePixelParticles.spawnRadialRing(
                        HypePixelParticles.CHANNEL_UI, mouseX, mouseY, 16, tile.accent(), 6,
                        new int[]{tile.accent(), HypeUiTheme.textPrimary()}, 0.42
                    );
                    if (tile.onClick() != null) tile.onClick().run();
                    return true;
                }
            }
        }
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (channelField != null && !channelField.isMouseOver(mouseX, mouseY) && getFocused() == channelField) {
            setFocused(null);
        }
        if (!handled && button == 0) {
            // Subtle tactile studio ring burst when clicking empty canvas
            int col = activeModeAccent();
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI, mouseX, mouseY, 18, col, 6,
                new int[]{col, HypeUiTheme.accentWarn(), HypeUiTheme.textPrimary()}, 0.45
            );
        }
        return handled;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit crisp flat matte pixel studio backdrop (no vanilla panorama or blur).
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        double dt = lastFrameNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastFrameNs) / 1_000_000_000.0));
        lastFrameNs = nowNs;
        boolean tr = HypeText.isTurkish();
        int modeAccent = activeModeAccent();

        // 1. Deep matte studio canvas (reacts to active StudioThemePreset) + 32px architectural grid + 64px ticks + crop marks
        int canvasBg = darkenRgb(HypeUiTheme.bg(), 0.72f);
        int gridLine = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.42f);
        int tickCol = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.80f);
        ctx.fill(0, 0, this.width, this.height, canvasBg);
        for (int gx = 0; gx < this.width; gx += 32) {
            ctx.fill(gx, headerH, gx + 1, this.height - 20, gridLine);
        }
        for (int gy = headerH; gy < this.height - 20; gy += 32) {
            ctx.fill(0, gy, this.width, gy + 1, gridLine);
        }
        for (int gx = 32; gx < this.width - 16; gx += 64) {
            for (int gy = headerH + 32; gy < this.height - 32; gy += 64) {
                ctx.fill(gx - 1, gy, gx + 2, gy + 1, tickCol);
                ctx.fill(gx, gy - 1, gx + 1, gy + 2, tickCol);
            }
        }
        int markCol = HypeUiTheme.border();
        ctx.fill(10, headerH + 6, 24, headerH + 7, markCol);
        ctx.fill(10, headerH + 6, 11, headerH + 20, markCol);
        ctx.fill(this.width - 24, headerH + 6, this.width - 10, headerH + 7, markCol);
        ctx.fill(this.width - 11, headerH + 6, this.width - 10, headerH + 20, markCol);
        ctx.fill(10, this.height - 26, 24, this.height - 25, markCol);
        ctx.fill(10, this.height - 40, 11, this.height - 25, markCol);
        ctx.fill(this.width - 24, this.height - 26, this.width - 10, this.height - 25, markCol);
        ctx.fill(this.width - 11, this.height - 40, this.width - 10, this.height - 25, markCol);

        // Mode-reactive ambient pixel motes
        if (now - lastAmbientMs >= 240L) {
            lastAmbientMs = now;
            int[] motePalette = switch (activeModeIndex()) {
                case 1 -> new int[]{0xFFF49AC2, 0xFF56AED4, 0xFF3FA363, 0xFFA86BF0};
                case 2 -> new int[]{HypeUiTheme.accentPositive(), 0xFF56AED4, 0xFFD4A338};
                default -> new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentWarn(), 0xFF68687A};
            };
            HypePixelParticles.spawnAmbientMotes(HypePixelParticles.CHANNEL_UI, this.width, this.height, 18, motePalette);
        }

        // 2. Top broadcast header strip
        renderTopHeader(ctx, now, tr);

        // 3. Left column: Hero Showcase Card (wordmark + animated live diorama) + Hero Resume CTA Banner
        renderHeroShowcaseCard(ctx, mouseX, mouseY, now, tr, modeAccent);
        renderHeroCtaBanner(ctx, mouseX, mouseY, now, tr);

        // 4. Right column: TikTok LIVE Pre-Flight Card + Mode/Config Card + Operator Strip
        renderLivePreFlightCard(ctx, now, tr);
        renderModeConfigCard(ctx, mouseX, mouseY, now, dt, tr, modeAccent);
        if (showOperatorStrip) {
            renderOperatorLicenseStrip(ctx, tr);
        }

        // 5. Bottom studio footer bar
        renderBottomFooter(ctx, tr);

        // 6. Standard child widgets (FlatButtons, StudioTextField, HypeSettingsButton)
        super.render(ctx, mouseX, mouseY, delta);

        // 7. Swallowtail ribbon toast notification
        if (toastUntilMs > now && !toastMsg.isBlank()) {
            int tw = Math.min(this.width - 36, Math.max(150, this.textRenderer.getWidth(toastMsg) + 34));
            int tx = (this.width - tw) / 2;
            int ty = headerH + 8;
            int tc = toastColor != 0 ? toastColor : HypeUiTheme.accentWarn();
            HypeUiTheme.drawRibbonBanner(ctx, tx, ty, tw, 20, 6, 0xF2121218, tc, tc);
            int msgW = this.textRenderer.getWidth(toastMsg);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, toastMsg, tw - 24),
                tx + Math.max(12, (tw - msgW) / 2), ty + 6, HypeUiTheme.textPrimary(), false);
        }

        // 8. Pixel particle overlay + tooltips on top
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        renderHoveredTooltips(ctx, mouseX, mouseY);
    }

    private void renderTopHeader(DrawContext ctx, long now, boolean tr) {
        ctx.fill(0, 0, this.width, headerH, HypeUiTheme.panel());
        ctx.fill(0, headerH - 1, this.width, headerH, HypeUiTheme.border());
        LiveSessionState live = LiveService.get().getState();
        boolean connected = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        ctx.fill(0, 0, 3, headerH, connected ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive());
        HypeUiTheme.drawHeaderSweepGlint(ctx, 4, 2, this.width - 12, 12, now);

        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, 10, 9, false);

        int hx = 56;
        if (this.width >= 500) {
            hx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, 9,
                "STUDIO v" + HypeMod.MOD_VERSION, 0xFF1E1E28, HypeUiTheme.border(), HypeUiTheme.accentWarn()) + 6;
        }
        if (this.width >= 600) {
            String stTxt = connected
                ? HypeText.get("status.connected")
                : (connecting ? HypeText.get("status.connecting") : HypeText.tr("HAZIR", "READY"));
            int stBg = connected ? 0xFF162C1E : (connecting ? 0xFF282214 : 0xFF1A1A22);
            int stBd = connected ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.border());
            int stFg = connected ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary());
            hx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, 9, stTxt, stBg, stBd, stFg) + 5;
            if (connected) {
                HypeUiTheme.drawPixelEqBars(ctx, hx, 11, 8, now, 1, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
            }
        }
    }

    private void renderHeroShowcaseCard(DrawContext ctx, int mouseX, int mouseY, long now, boolean tr, int modeAccent) {
        boolean stageHov = mouseX >= leftX + 6 && mouseX <= leftX + leftW - 6 && mouseY >= heroY + 28 && mouseY <= heroY + heroH - 6;
        int cardBg = HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.96f);
        HypeUiTheme.drawStudioCard(ctx, leftX, heroY, leftW, heroH, cardBg, stageHov ? modeAccent : HypeUiTheme.border(), modeAccent, true);
        HypeUiTheme.drawHeaderSweepGlint(ctx, leftX + 4, heroY + 2, leftW - 8, 14, now);

        // Top hero brand header bar inside card
        int lx = leftX + 10;
        int ly = heroY + 7;
        HypeUiTheme.drawIcon(ctx, TitleScreenStudioHelper.WORDMARK_TEX, lx, ly, 44, 18, 1024, 416);
        HypeUiTheme.drawPixelSparkles(ctx, lx - 2, ly - 1, 48, 20, now, 3, modeAccent, HypeUiTheme.accentWarn());

        String modeLabel = switch (activeModeIndex()) {
            case 1 -> HypeText.tr("SKY PARKUR • 4 BİYOM", "SKY PARKOUR • 4 BIOMES");
            case 2 -> HypeText.tr("SPİRAL KULE • 8 CP", "SPIRAL TOWER • 8 CP");
            default -> HypeText.tr("TNT STADYUM • MVP", "TNT STADIUM • MVP");
        };
        int pillW = this.textRenderer.getWidth(modeLabel) + 12;
        if (leftW - 66 >= pillW) {
            HypeUiTheme.drawHexPill(ctx, this.textRenderer, leftX + leftW - pillW - 8, heroY + 9, modeLabel, 0xFF1B1B24, modeAccent, HypeUiTheme.textPrimary());
        }

        // Animated pixel-art diorama viewport (scissor-clipped strictly inside MetricWell)
        boolean showCaption = heroH >= 74;
        int stageX = leftX + 8;
        int stageY = heroY + 29;
        int stageW = leftW - 16;
        int stageH = Math.max(12, heroH - (showCaption ? 46 : 34));
        if (stageH >= 20) {
            HypeUiTheme.drawMetricWell(ctx, stageX, stageY, stageW, stageH);
            ctx.enableScissor(stageX + 1, stageY + 1, stageX + stageW - 1, stageY + stageH - 1);
            switch (activeModeIndex()) {
                case 1 -> renderSkyParkourDiorama(ctx, stageX + 2, stageY + 2, stageW - 4, stageH - 4, now);
                case 2 -> renderSpiralParkourDiorama(ctx, stageX + 2, stageY + 2, stageW - 4, stageH - 4, now);
                default -> renderPitTntDiorama(ctx, stageX + 2, stageY + 2, stageW - 4, stageH - 4, now);
            }
            ctx.disableScissor();
        }

        // Bottom caption strip inside Hero Card
        if (showCaption) {
            int capY = stageY + stageH + 4;
            String desc = switch (activeModeIndex()) {
                case 1 -> HypeText.tr("60 yüzen ada • Slime fırlatma • Oto yenileme", "60 floating islands • Slime pads • Auto regen");
                case 2 -> HypeText.tr("281K blok kule • 8 checkpoint • İzleyici trolü", "281K block tower • 8 checkpoints • Live chaos");
                default -> HypeText.tr("4 stadyum • 7 TNT tipi • Canlı MVP podyumu", "4 stadiums • 7 TNT types • Live MVP stage");
            };
            String hint = HypeText.tr("[Tıkla: Mod]", "[Click: Mode]");
            int hintW = this.textRenderer.getWidth(hint);
            int maxDescW = Math.max(60, leftW - hintW - 24);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, desc, maxDescW), leftX + 9, capY, HypeUiTheme.textSecondary(), false);
            ctx.drawText(this.textRenderer, hint, leftX + leftW - hintW - 9, capY, stageHov ? modeAccent : 0xFF5D5D70, false);
        }
    }

    private void renderPitTntDiorama(DrawContext ctx, int x, int y, int w, int h, long now) {
        HypeConfig.PitStadiumTheme theme = ConfigManager.get().config().pit.stadiumTheme;
        if (theme == null) theme = HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
        int wallCol = switch (theme) {
            case SAKURA_ARENA -> 0xFFE68BB8;
            case VOLCANIC_CRATER -> 0xFFD96432;
            case CELESTIAL_AMETHYST -> 0xFFA268E6;
            default -> 0xFF567890;
        };
        int blockA = switch (theme) {
            case SAKURA_ARENA -> 0xFF6B3954;
            case VOLCANIC_CRATER -> 0xFF4A261E;
            case CELESTIAL_AMETHYST -> 0xFF3E295A;
            default -> 0xFF354856;
        };
        int blockB = switch (theme) {
            case SAKURA_ARENA -> 0xFF8C4C6E;
            case VOLCANIC_CRATER -> 0xFF703624;
            case CELESTIAL_AMETHYST -> 0xFF563B7A;
            default -> 0xFF486274;
        };

        // Top stadium floodlights pulsing
        int lightPhase = (int) ((now / 450L) % 2L);
        for (int i = 0; i < 6; i++) {
            int lx = x + 10 + (i * Math.max(12, (w - 24) / 5));
            if (lx + 4 >= x + w) break;
            int col = ((i + lightPhase) % 2 == 0) ? wallCol : HypeUiTheme.accentWarn();
            ctx.fill(lx, y + 2, lx + 4, y + 4, col);
        }

        // Cutaway glass/obsidian pit tank (left half)
        int tankW = Math.min(92, Math.max(46, (int) (w * 0.44f)));
        int tankH = Math.max(24, h - 14);
        int tankX = x + 10;
        int tankY = y + h - tankH - 2;
        ctx.fill(tankX, tankY, tankX + tankW, tankY + tankH, 0xFF12121A);
        ctx.fill(tankX, tankY, tankX + 2, tankY + tankH, wallCol);
        ctx.fill(tankX + tankW - 2, tankY, tankX + tankW, tankY + tankH, wallCol);
        ctx.fill(tankX, tankY + tankH - 2, tankX + tankW, tankY + tankH, 0xFF282834);

        // Stacked pixel blocks inside tank
        int rows = Math.max(2, Math.min(4, (tankH - 12) / 5));
        int cellW = 7;
        for (int r = 0; r < rows; r++) {
            int by = tankY + tankH - 3 - (r + 1) * 4;
            for (int bx = tankX + 3; bx + cellW <= tankX + tankW - 3; bx += cellW + 1) {
                int col = ((bx + r) & 1) == 0 ? blockA : blockB;
                ctx.fill(bx, by, bx + cellW, by + 3, col);
            }
        }

        // Animated falling pixel TNT cycle (2.4s loop)
        long cycle = now % 2400L;
        int tntCx = tankX + tankW / 2;
        int landY = tankY + tankH - 3 - rows * 4 - 7;
        if (cycle < 1100L) {
            double t = cycle / 1100.0;
            int ty = (int) Math.round((y + 5) + (landY - (y + 5)) * (t * t));
            drawMiniTntSprite(ctx, tntCx - 4, ty, false);
        } else if (cycle < 1850L) {
            boolean flash = ((cycle / 110L) & 1L) == 0L;
            drawMiniTntSprite(ctx, tntCx - 4, landY, flash);
            // Sparking fuse pixel above TNT
            ctx.fill(tntCx, landY - 2, tntCx + 1, landY, 0xFF9E9EA8);
            ctx.fill(tntCx - 1, landY - 3, tntCx + 2, landY - 2, flash ? 0xFFF8F8FA : HypeUiTheme.accentWarn());
        } else {
            // Crisp pixel detonation blast ring & flying debris pixels
            double p = (cycle - 1850L) / 550.0;
            int r = (int) Math.round(4 + p * 14);
            int blastCol = p < 0.45 ? 0xFFF8F8FA : HypeUiTheme.accentLive();
            ctx.fill(tntCx - r, landY + 2, tntCx - r + 2, landY + 4, blastCol);
            ctx.fill(tntCx + r - 2, landY + 2, tntCx + r, landY + 4, blastCol);
            ctx.fill(tntCx - 1, landY + 2 - r / 2, tntCx + 1, landY + 4 - r / 2, HypeUiTheme.accentWarn());
            ctx.fill(tntCx - r / 2, landY - r / 3, tntCx - r / 2 + 2, landY - r / 3 + 2, HypeUiTheme.accentWarn());
            ctx.fill(tntCx + r / 2, landY - r / 3, tntCx + r / 2 + 2, landY - r / 3 + 2, HypeUiTheme.accentLive());
        }

        // Right half: 3-tier MVP podium with animated gold pixel crown
        int podAreaX = tankX + tankW + 12;
        int podAreaW = x + w - podAreaX - 8;
        if (podAreaW >= 42) {
            int colW = Math.min(20, (podAreaW - 8) / 3);
            int totalPodW = colW * 3 + 8;
            int px0 = podAreaX + (podAreaW - totalPodW) / 2;
            int baseY = y + h - 3;
            int h1 = Math.max(10, Math.min(34, h - 22));
            int h2 = Math.max(7, (int) (h1 * 0.68f));
            int h3 = Math.max(5, (int) (h1 * 0.48f));

            // #2 Silver
            ctx.fill(px0, baseY - h2, px0 + colW, baseY, 0xFF282C36);
            HypeUiTheme.drawBorder(ctx, px0, baseY - h2, colW, h2, 0xFFB8BEC8);
            ctx.fill(px0 + colW / 2 - 2, baseY - h2 - 6, px0 + colW / 2 + 2, baseY - h2 - 2, 0xFFB8BEC8);

            // #1 Gold + floating crown (clamped cleanly inside diorama top)
            int p1x = px0 + colW + 4;
            ctx.fill(p1x, baseY - h1, p1x + colW, baseY, 0xFF302614);
            HypeUiTheme.drawBorder(ctx, p1x, baseY - h1, colW, h1, 0xFFD4A338);
            ctx.fill(p1x + colW / 2 - 3, baseY - h1 - 7, p1x + colW / 2 + 3, baseY - h1 - 1, 0xFFD4A338);
            int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
            int crownY = Math.max(y + 5, baseY - h1 - 14 + crownBob);
            HypeUiTheme.drawPixelCrown(ctx, p1x + colW / 2 - 3, crownY, 0xFFD4A338, 0xFFF8F8FA);

            // #3 Bronze
            int p3x = p1x + colW + 4;
            ctx.fill(p3x, baseY - h3, p3x + colW, baseY, 0xFF2B201A);
            HypeUiTheme.drawBorder(ctx, p3x, baseY - h3, colW, h3, 0xFFC27D48);
            ctx.fill(p3x + colW / 2 - 2, baseY - h3 - 6, p3x + colW / 2 + 2, baseY - h3 - 2, 0xFFC27D48);
        }
    }

    private static void drawMiniTntSprite(DrawContext ctx, int x, int y, boolean flashWhite) {
        int red = flashWhite ? 0xFFF8F8FA : 0xFFC94040;
        int band = flashWhite ? 0xFFE6E6EC : 0xFFF0F0F4;
        ctx.fill(x, y, x + 8, y + 8, red);
        ctx.fill(x, y + 3, x + 8, y + 5, band);
        if (!flashWhite) {
            ctx.fill(x + 1, y + 3, x + 2, y + 5, 0xFF141418);
            ctx.fill(x + 4, y + 3, x + 5, y + 5, 0xFF141418);
            ctx.fill(x + 6, y + 3, x + 7, y + 5, 0xFF141418);
        }
    }

    private void renderSkyParkourDiorama(DrawContext ctx, int x, int y, int w, int h, long now) {
        // Twinkling sky stars
        HypeUiTheme.drawPixelSparkles(ctx, x + 4, y + 2, w - 8, Math.max(12, h / 2), now, 5, 0xFF56AED4, 0xFFF49AC2);

        // 4 floating biome islands (Sakura, Quartz, Emerald, Celestial)
        int[] tops = {0xFFF49AC2, 0xFF56AED4, 0xFF3FA363, 0xFFA86BF0};
        int[] hulls = {0xFF6B4258, 0xFF3C5C6C, 0xFF2B563E, 0xFF4F386E};
        int segW = Math.max(18, (w - 16) / 4);
        int baseY = y + (int) (h * 0.64f);

        int[] ixArr = new int[4];
        int[] iyArr = new int[4];
        for (int i = 0; i < 4; i++) {
            int ix = x + 8 + i * segW;
            int iw = Math.min(Math.max(10, segW - 8), Math.max(8, (x + w - 4) - ix));
            int bob = (int) Math.round(Math.sin(now / 520.0 + i * 1.4) * 1.5);
            int iy = baseY + ((i & 1) == 0 ? 2 : -4) + bob;
            ixArr[i] = ix + iw / 2;
            iyArr[i] = iy;

            ctx.fill(ix, iy, ix + iw, iy + 4, tops[i]);
            ctx.fill(ix + 2, iy + 4, ix + iw - 2, iy + 7, hulls[i]);
            ctx.fill(ix + 5, iy + 7, ix + iw - 5, iy + 9, 0xFF2C2C38);
            ctx.fill(ix + iw / 2 - 1, iy + 9, ix + iw / 2 + 1, iy + 11, 0xFFD4A338);
            // Tiny slime bounce pad on island 2
            if (i == 1 && iw >= 14) {
                ctx.fill(ix + iw - 6, iy - 1, ix + iw - 2, iy, 0xFF5EE86A);
            }
        }

        // Animated pixel runner hopping between islands 0 -> 1 -> 2 -> 3 (arc clamped inside viewport)
        double cycle = (now % 3200L) / 3200.0;
        double scaled = cycle * 3.0;
        int seg = Math.min(2, (int) scaled);
        double frac = scaled - seg;
        int rx = (int) Math.round(ixArr[seg] + (ixArr[seg + 1] - ixArr[seg]) * frac);
        double maxArc = Math.max(4.0, Math.min(seg == 1 ? 15.0 : 10.0, Math.min(iyArr[seg], iyArr[seg + 1]) - y - 7.0));
        double arc = Math.sin(frac * Math.PI) * maxArc;
        int ry = Math.max(y + 1, (int) Math.round(iyArr[seg] + (iyArr[seg + 1] - iyArr[seg]) * frac - arc) - 5);
        ctx.fill(rx - 1, ry, rx + 2, ry + 4, 0xFFF4F4F8);
        ctx.fill(rx - 1, ry, rx + 2, ry + 1, 0xFF56AED4);

        // Rotating gold checkpoint crystal above final island
        int cx = ixArr[3];
        int cy = Math.max(y + 4, iyArr[3] - 11 + (((now / 360L) & 1L) == 0L ? 0 : -1));
        ctx.fill(cx, cy - 2, cx + 1, cy + 3, 0xFFD4A338);
        ctx.fill(cx - 2, cy, cx + 3, cy + 1, 0xFFD4A338);
        ctx.fill(cx, cy, cx + 1, cy + 1, 0xFFF8F8FA);
    }

    private void renderSpiralParkourDiorama(DrawContext ctx, int x, int y, int w, int h, long now) {
        int midX = x + w / 2;
        // Central obsidian tower pillar
        ctx.fill(midX - 6, y + 6, midX + 6, y + h - 2, 0xFF1A1A24);
        HypeUiTheme.drawBorder(ctx, midX - 6, y + 6, 12, Math.max(10, h - 8), 0xFF2C2C3C);

        int steps = Math.max(4, Math.min(6, (h - 12) / 5));
        int stepSpanY = Math.max(3, (h - 16) / steps);
        int activeStep = (int) ((now / 420L) % steps);
        int maxHoriz = Math.max(10, Math.min(26, w / 2 - 14));
        for (int s = 0; s < steps; s++) {
            int sy = Math.max(y + 10, y + h - 6 - s * stepSpanY);
            int dir = (s % 2 == 0) ? -1 : 1;
            int offset = Math.min(maxHoriz, 10 + (s % 3) * 8);
            int sx = midX + dir * offset - 8;
            int col = (s == steps - 1) ? 0xFFD4A338 : ((s & 1) == 0 ? HypeUiTheme.accentPositive() : 0xFF56AED4);
            ctx.fill(sx, sy, sx + 16, sy + 3, col);
            if (s == activeStep) {
                ctx.fill(sx + 6, sy - 4, sx + 10, sy, 0xFFF4F4F8);
                ctx.fill(sx + 6, sy - 4, sx + 10, sy - 3, HypeUiTheme.accentWarn());
            }
        }
        // Summit trophy
        HypeUiTheme.drawPixelTrophy(ctx, midX - 3, y + 2, 0xFFD4A338, 0xFFF8F8FA);
        HypeUiTheme.drawPixelSparkles(ctx, midX - 18, y + 2, 36, 14, now, 3, HypeUiTheme.accentPositive(), 0xFFD4A338);
    }

    private void renderHeroCtaBanner(DrawContext ctx, int mouseX, int mouseY, long now, boolean tr) {
        RecentWorldInfo rw = this.recentWorld;
        boolean hov = mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= ctaY && mouseY <= ctaY + ctaH;
        int accent = rw != null ? HypeWorldListBadgeHelper.modeAccentColor(rw.meta()) : HypeUiTheme.accentPositive();
        int bg = hov ? HypeUiTheme.panelRaised() : HypeUiTheme.panel();
        int bd = hov ? accent : HypeUiTheme.withAlpha(accent, 0.72f);

        HypeUiTheme.drawStudioCard(ctx, leftX, ctaY, leftW, ctaH, bg, bd, accent, hov);
        if (hov || (now % 3800L) < 520L) {
            HypeUiTheme.drawHeaderSweepGlint(ctx, leftX + 4, ctaY + 1, leftW - 8, ctaH - 2, hov ? now * 2L : (now % 3800L));
        }

        // Left thumbnail or studio clock/bolt icon (explicitly alpha-blended)
        int iconSize = ctaH >= 28 ? 18 : 14;
        int ix = leftX + 8;
        int iy = ctaY + (ctaH - iconSize) / 2;
        Identifier thumb = getOrLoadRecentIcon(rw);
        if (thumb != null) {
            HypeUiTheme.drawChamferedRect(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, 0xFF0C0C11);
            HypeUiTheme.drawIcon(ctx, thumb, ix, iy, iconSize, iconSize, 64, 64);
            HypeUiTheme.drawChamferedBorder(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, accent);
        } else {
            Identifier icon = rw != null ? ICON_CLOCK : ICON_BOLT;
            HypeUiTheme.drawIcon16(ctx, icon, ix + (iconSize - 12) / 2, iy + (iconSize - 12) / 2, 12, 12);
        }

        int tx = ix + iconSize + 8;
        int rightReserve = 24;
        if (rw != null) {
            String badge = HypeWorldListBadgeHelper.modeBadgeLabel(rw.meta(), tr);
            int badgeW = this.textRenderer.getWidth(badge) + 12;
            if (leftW - (tx - leftX) - badgeW - 26 > 76) {
                HypeUiTheme.drawHexPill(ctx, this.textRenderer, leftX + leftW - badgeW - 22, ctaY + (ctaH - 13) / 2,
                    badge, 0xFF14161D, accent, HypeUiTheme.textPrimary());
                rightReserve = badgeW + 28;
            }
            int maxW = Math.max(50, leftW - (tx - leftX) - rightReserve);
            String title = HypeText.tr("SON STÜDYOYA DEVAM ET", "RESUME LATEST STUDIO");
            String rel = HypeWorldListBadgeHelper.formatRelativeTime(rw.lastPlayedMs(), now, tr);
            String sub = rw.displayName() + " • " + rel;
            ctx.drawText(this.textRenderer, trim(this.textRenderer, title, maxW), tx, ctaY + (ctaH >= 28 ? 5 : 4), HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, sub, maxW), tx, ctaY + (ctaH >= 28 ? 16 : 14), HypeUiTheme.textSecondary(), false);
        } else {
            int maxW = Math.max(50, leftW - (tx - leftX) - rightReserve);
            String title = scanningWorlds
                ? HypeText.tr("DÜNYALAR TARANIYOR...", "SCANNING WORLDS...")
                : HypeText.tr("İLK STÜDYONU KUR", "CREATE FIRST STUDIO");
            String sub = HypeText.tr("Tek tıkla Void TNT veya Sky Parkur başlat", "One-click Void TNT Pit or Sky Parkour setup");
            ctx.drawText(this.textRenderer, trim(this.textRenderer, title, maxW), tx, ctaY + (ctaH >= 28 ? 5 : 4), HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, sub, maxW), tx, ctaY + (ctaH >= 28 ? 16 : 14), HypeUiTheme.textSecondary(), false);
        }

        HypeUiTheme.drawPixelChevronPulse(ctx, leftX + leftW - 17, ctaY + (ctaH - 5) / 2, now, HypeUiTheme.border(), accent);
    }

    private void renderLivePreFlightCard(DrawContext ctx, long now, boolean tr) {
        LiveSessionState state = LiveService.get().getState();
        boolean connected = state.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = state.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        int rail = connected ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive());

        HypeUiTheme.drawStudioCard(ctx, rightX, liveCardY, rightW, liveCardH, HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.96f),
            connected ? HypeUiTheme.accentPositive() : HypeUiTheme.border(), rail, connected);

        int hx = rightX + 8;
        int hy = liveCardY + (liveCardH <= 58 ? 5 : 6);
        HypeUiTheme.drawStatusDot(ctx, hx, hy + 2, rail, connected || connecting);
        ctx.drawText(this.textRenderer, "TIKTOK LIVE", hx + 9, hy + 1, HypeUiTheme.textPrimary(), false);

        if (connecting) {
            HypeUiTheme.drawPixelSpinner(ctx, rightX + rightW - 16, hy + 1, now, HypeUiTheme.accentWarn());
        } else if (connected) {
            HypeUiTheme.drawPixelEqBars(ctx, rightX + rightW - 20, hy, 8, now, 1, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
            if (liveCardH < 76) {
                String vTxt = state.getViewers() + " " + HypeText.tr("izl", "live");
                int vw = this.textRenderer.getWidth(vTxt);
                if (rightW - 24 - vw > 82) {
                    ctx.drawText(this.textRenderer, vTxt, rightX + rightW - 25 - vw, hy + 1, HypeUiTheme.accentPositive(), false);
                }
            }
        } else {
            String tag = HypeText.tr("YAYIN ÖN KONTROL", "PRE-FLIGHT");
            int tw = this.textRenderer.getWidth(tag);
            if (rightW > tw + 86) {
                ctx.drawText(this.textRenderer, tag, rightX + rightW - tw - 8, hy + 1, 0xFF6E6E80, false);
            }
        }

        if (liveCardH >= 76) {
            int infoY = liveCardY + 63;
            String infoLine;
            int infoCol;
            if (connected) {
                infoLine = HypeText.tr("İzleyici: ", "Viewers: ") + state.getViewers()
                    + "  •  " + HypeText.tr("Beğeni: ", "Likes: ") + state.getTotalLikes();
                infoCol = HypeUiTheme.accentPositive();
            } else if (connecting) {
                infoLine = HypeText.tr("Odaya bağlanılıyor...", "Connecting to room...");
                infoCol = HypeUiTheme.accentWarn();
            } else {
                String statusDetail = state.getStatusDetail();
                infoLine = (statusDetail != null && !statusDetail.isBlank())
                    ? statusDetail
                    : HypeText.tr("Kanalını yazıp oyuna girmeden bağlanabilirsin", "Type @channel to connect before joining");
                infoCol = 0xFF7B7B8E;
            }
            ctx.drawText(this.textRenderer, trim(this.textRenderer, infoLine, rightW - 16), rightX + 8, infoY, infoCol, false);
        }
    }

    private void renderModeConfigCard(DrawContext ctx, int mouseX, int mouseY, long now, double dt, boolean tr, int modeAccent) {
        HypeUiTheme.drawStudioCard(ctx, rightX, modeCardY, rightW, modeCardH, HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.96f), HypeUiTheme.border(), modeAccent, false);

        ctx.drawText(this.textRenderer, HypeText.tr("STÜDYO MODU & HIZLI AYAR", "STUDIO MODE & PRESETS"),
            rightX + 8, modeCardY + (modeCardH < 64 ? 4 : 6), HypeUiTheme.textPrimary(), false);

        // Animated gliding underline rail tracking active mode button
        int activeIdx = activeModeIndex();
        FlatButton activeBtn = (activeIdx >= 0 && activeIdx < modeTabButtons.length) ? modeTabButtons[activeIdx] : null;
        if (activeBtn != null) {
            float tx = activeBtn.getX();
            float tw = activeBtn.getWidth();
            if (modeRailX < 0f) {
                modeRailX = tx;
                modeRailW = tw;
            } else {
                float a = (float) Math.min(1.0, dt * 16.0);
                modeRailX += (tx - modeRailX) * a;
                modeRailW += (tw - modeRailW) * a;
            }
            int railY = modeTabY + 19;
            ctx.fill(Math.round(modeRailX) + 2, railY, Math.round(modeRailX + modeRailW) - 2, railY + 2, modeAccent);
        }

        // Clickable Quick-Config Metric Tiles (auto-falls back to single-line layout when compact to prevent overlap)
        for (ConfigTileRect tile : configTiles) {
            boolean hov = mouseX >= tile.x() && mouseX <= tile.x() + tile.w() && mouseY >= tile.y() && mouseY <= tile.y() + tile.h();
            HypeUiTheme.drawChamferedRect(ctx, tile.x(), tile.y(), tile.w(), tile.h(), 2, hov ? HypeUiTheme.panelRaised() : 0xFF101016);
            HypeUiTheme.drawChamferedBorder(ctx, tile.x(), tile.y(), tile.w(), tile.h(), 2, hov ? tile.accent() : HypeUiTheme.border());
            ctx.fill(tile.x(), tile.y() + 2, tile.x() + 2, tile.y() + tile.h() - 2, tile.accent());
            if (tile.h() >= 22) {
                ctx.drawText(this.textRenderer, trim(this.textRenderer, tile.label(), tile.w - 10),
                    tile.x() + 6, tile.y() + 3, HypeUiTheme.textSecondary(), false);
                ctx.drawText(this.textRenderer, trim(this.textRenderer, tile.value(), tile.w - 10),
                    tile.x() + 6, tile.y() + Math.min(tile.h() - 10, 13), hov ? tile.accent() : HypeUiTheme.textPrimary(), false);
            } else {
                String compact = tile.value();
                ctx.drawText(this.textRenderer, trim(this.textRenderer, compact, tile.w - 10),
                    tile.x() + 6, tile.y() + (tile.h() - 8) / 2, hov ? tile.accent() : HypeUiTheme.textPrimary(), false);
            }
        }
    }

    private void renderOperatorLicenseStrip(DrawContext ctx, boolean tr) {
        HypeUiTheme.drawMetricWell(ctx, rightX, operatorY, rightW, 20);
        MinecraftClient mc = MinecraftClient.getInstance();
        String player = (mc != null && mc.getSession() != null && mc.getSession().getUsername() != null)
            ? mc.getSession().getUsername()
            : "Operator";
        boolean isAdmin = LicenseManager.isAdmin();
        int tx = rightX + 6;
        if (isAdmin) {
            HypeUiTheme.drawIcon16(ctx, ICON_CROWN, tx, operatorY + 6, 8, 8);
            tx += 11;
        }
        String plan = LicenseManager.formatPlanLabel(tr) + " (" + LicenseManager.formatRemainingTime(tr) + ")";
        String rightTxt = trim(this.textRenderer, plan, Math.max(50, rightW / 2));
        int rtw = this.textRenderer.getWidth(rightTxt);
        int maxPlayerW = Math.max(30, rightW - rtw - (tx - rightX) - 10);
        ctx.drawText(this.textRenderer, trim(this.textRenderer, player, maxPlayerW), tx, operatorY + 6, HypeUiTheme.textPrimary(), false);
        ctx.drawText(this.textRenderer, rightTxt, rightX + rightW - rtw - 6, operatorY + 6, HypeUiTheme.accentWarn(), false);
    }

    private void renderBottomFooter(DrawContext ctx, boolean tr) {
        int fy = this.height - 20;
        ctx.fill(0, fy, this.width, this.height, HypeUiTheme.bg());
        ctx.fill(0, fy, this.width, fy + 1, HypeUiTheme.border());

        String lic = LicenseManager.formatPlanLabel(tr) + " • " + LicenseManager.formatRemainingTime(tr);
        String leftFoot = "hype studio v" + HypeMod.MOD_VERSION + "  •  Fabric 1.21.1  •  " + lic;
        String rightFoot = HypeText.tr(
            "Enter: Başlat • W: Dünyalar • N: Yeni • H: Ayarlar",
            "Enter: Play • W: Worlds • N: New • H: Settings"
        );
        int rw = this.textRenderer.getWidth(rightFoot);
        if (this.width >= rw + 180) {
            ctx.drawText(this.textRenderer, trim(this.textRenderer, leftFoot, this.width - rw - 28), 10, fy + 6, 0xFF7D7D8E, false);
            ctx.drawText(this.textRenderer, rightFoot, this.width - rw - 10, fy + 6, 0xFF646476, false);
        } else {
            ctx.drawText(this.textRenderer, trim(this.textRenderer, leftFoot, this.width - 20), 10, fy + 6, 0xFF7D7D8E, false);
        }
    }

    private void renderHoveredTooltips(DrawContext ctx, int mouseX, int mouseY) {
        if (mouseX >= leftX && mouseX <= leftX + leftW && mouseY >= ctaY && mouseY <= ctaY + ctaH) {
            String tip = recentWorld != null
                ? HypeText.tr("Son stüdyo dünyasını tek tıkla başlat (Enter)", "Launch latest studio world in one click (Enter)")
                : HypeText.tr("Yeni Void stüdyo dünyası oluştur (Enter)", "Create a new Void studio world (Enter)");
            HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), HypeUiTheme.accentPositive());
            return;
        }
        if (mouseX >= leftX + 6 && mouseX <= leftX + leftW - 6 && mouseY >= heroY + 28 && mouseY <= heroY + heroH - 6) {
            HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height,
                List.of(HypeText.tr("Canlı mod önizlemesi — mod değiştirmek için tıkla", "Live mode preview — click to cycle active mode")),
                activeModeAccent());
            return;
        }
        for (ConfigTileRect tile : configTiles) {
            if (mouseX >= tile.x() && mouseX <= tile.x() + tile.w() && mouseY >= tile.y() && mouseY <= tile.y() + tile.h()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tile.tip()), tile.accent());
                return;
            }
        }
        for (FlatButton btn : trackedButtons) {
            String tip = btn.getTooltipText();
            if (btn.visible && btn.isMouseOver(mouseX, mouseY) && tip != null && !tip.isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), HypeUiTheme.accentWarn());
                return;
            }
        }
    }

    private static int darkenRgb(int argb, float factor) {
        int r = Math.max(0, Math.min(255, Math.round(((argb >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((argb >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((argb & 0xFF) * factor)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        return tr.trimToWidth(s, Math.max(8, maxW - 6)) + "..";
    }
}
