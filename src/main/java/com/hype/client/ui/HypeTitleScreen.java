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
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.sound.SoundEvents;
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
 * Full-viewport AAA pixel-studio Living Stage Title Screen replacing vanilla TitleScreen.
 * Breaks completely out of Minecraft's classic layout into an asymmetric left navigation spine,
 * 3-layer mouse-parallax animated world stage (TNT Pit, Sky Parkour, Spiral Tower),
 * real-skin 2.5D holographic avatar showcase pedestal, floating top-right utility pills,
 * and an expandable bottom-right TikTok LIVE pre-flight dock (zero gradients).
 */
public class HypeTitleScreen extends Screen {
    private static final Identifier ICON_FLAG = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/flag.png");
    private static final Identifier ICON_BOLT = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/bolt.png");
    private static final Identifier ICON_VIEWERS = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/viewers.png");
    public static final long AUTO_STAGE_CYCLE_MS = 12_000L;

    private static volatile WeakReference<TitleScreen> bypassedVanillaScreen = new WeakReference<>(null);

    public record StageLayout(
        int spineX, int spineW, int spineRightX,
        int logoY, int logoW, int logoH,
        int statusY,
        int ctaY, int ctaH,
        int navY, int navItemH, int navGap,
        int modeBarY, int modeBarH,
        int topPillY, int topPillH, int topClusterMinW,
        int livePodX, int livePodY, int livePodW, int livePodH,
        int drawerY, int drawerH,
        int avatarCenterX, int avatarPedestalY, int avatarScale,
        int tickerY, int tickerH
    ) {}

    public static StageLayout computeStageLayout(int width, int height) {
        int tickerH = 16;
        int tickerY = Math.max(20, height - tickerH);
        int spineX = width >= 640 ? 16 : 12;
        int spineW = width < 400
            ? Math.max(138, Math.min(148, width / 2 - 14))
            : Math.min(230, Math.max(156, Math.round(width * 0.27f)));
        int spineRightX = spineX + spineW;

        boolean compactV = height < 290;
        int topPillY = compactV ? 6 : 10;
        int topPillH = 18;
        int topClusterMinW = width < 460 ? 137 : 214;

        int logoY = compactV ? 8 : 14;
        int logoW = compactV ? 74 : (spineW >= 200 ? 114 : 92);
        int logoH = Math.max(26, Math.round(logoW * (416f / 1024f)));
        int statusY = logoY + logoH + (compactV ? 3 : 5);

        int modeBarH = compactV ? 18 : 20;
        int modeBarY = tickerY - (compactV ? 6 : 10) - modeBarH;

        int ctaY = statusY + (compactV ? 15 : 18);
        int ctaH = compactV ? 28 : 40;
        int navY = ctaY + ctaH + (compactV ? 6 : 10);
        int navAvail = Math.max(92, modeBarY - 6 - navY);
        int navGap = compactV ? 2 : 5;
        int navItemH = Math.max(16, Math.min(24, (navAvail - navGap * 4) / 5));

        int padR = width >= 640 ? 16 : 10;
        int maxPodW = Math.max(136, width - spineRightX - padR - 8);
        int livePodW = Math.min(width < 460 ? 156 : 234, maxPodW);
        int livePodH = compactV ? 38 : 44;
        int livePodX = width - padR - livePodW;
        int livePodY = tickerY - (compactV ? 6 : 10) - livePodH;

        int drawerMaxH = Math.max(76, livePodY - (topPillY + topPillH + 8) - 4);
        int drawerH = Math.min(compactV ? 104 : 114, drawerMaxH);
        int drawerY = livePodY - 4 - drawerH;

        // Open stage space between angled spine wing edge and LIVE pod
        int stageLeft = spineRightX + 20;
        int stageRight = livePodX - 10;
        int openSpan = stageRight - stageLeft;
        int avatarScale = 0;
        if (width >= 460 && height >= 250 && openSpan >= 120) {
            avatarScale = (width >= 760 && height >= 420 && openSpan >= 170) ? 3 : 2;
        }
        int avatarCenterX = stageLeft + openSpan / 2;
        int avatarPedestalY = Math.round(height * (height >= 420 ? 0.67f : 0.70f));

        return new StageLayout(
            spineX, spineW, spineRightX,
            logoY, logoW, logoH,
            statusY,
            ctaY, ctaH,
            navY, navItemH, navGap,
            modeBarY, modeBarH,
            topPillY, topPillH, topClusterMinW,
            livePodX, livePodY, livePodW, livePodH,
            drawerY, drawerH,
            avatarCenterX, avatarPedestalY, avatarScale,
            tickerY, tickerH
        );
    }

    private record RecentWorldInfo(
        String folderName,
        String displayName,
        long lastPlayedMs,
        Optional<HypeWorldState> meta,
        Path iconPath
    ) {}

    private record ConfigChipRect(int x, int y, int w, int h, String label, String value, int accent, String tip, Runnable onClick) {}

    private final HypeTitleBackdropRenderer backdropRenderer = new HypeTitleBackdropRenderer();
    private final HypeTitleAvatarStage avatarStage = new HypeTitleAvatarStage();

    private final List<FlatButton> trackedButtons = new ArrayList<>();
    private final List<StudioSpineNavButton> spineNavButtons = new ArrayList<>();
    private final List<FlatButton> drawerButtons = new ArrayList<>();
    private final List<ConfigChipRect> drawerChips = new ArrayList<>();
    private FlatButton[] modeTabButtons = new FlatButton[3];

    private StudioTextField channelField;
    private StudioSpineNavButton worldsButton;
    private FlatButton connectButton;
    private FlatButton drawerToggleButton;
    private int topClusterLeftX = 0;
    private int telemetryPillX = 0;
    private int telemetryPillY = 0;
    private int telemetryPillW = 0;
    private int telemetryPillH = 0;

    private final AtomicInteger scanGeneration = new AtomicInteger(0);
    private boolean worldsScanPending = true;
    private volatile HypeWorldListBadgeHelper.StudioSavesOverview savesOverview = HypeWorldListBadgeHelper.StudioSavesOverview.EMPTY;
    private volatile RecentWorldInfo recentWorld = null;
    private volatile boolean scanningWorlds = true;
    private WorldIcon recentWorldIcon = null;
    private String loadedIconFolder = "";

    private StageLayout layout;
    private boolean liveDrawerOpen = false;
    private float drawerAnim = 0f;
    private float modeRailX = -1f;
    private float modeRailW = 0f;
    private long openTimeMs = 0L;
    private long lastFrameNs = 0L;
    private long lastAmbientMs = 0L;
    private int lastShownStageIdx = -1;
    private long manualStageHoldUntilMs = 0L;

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
        if (openTimeMs == 0L) {
            openTimeMs = System.currentTimeMillis();
        }
        trackedButtons.clear();
        spineNavButtons.clear();
        drawerButtons.clear();
        drawerChips.clear();
        modeTabButtons = new FlatButton[3];

        boolean tr = HypeText.isTurkish();
        HypeConfig cfg = ConfigManager.get().config();
        StageLayout l = computeStageLayout(this.width, this.height);
        this.layout = l;

        // --- TOP-RIGHT FLOATING UTILITY PILLS ---
        initTopUtilityPills(l, tr, cfg);

        // --- LEFT ASYMMETRIC NAVIGATION SPINE ---
        initLeftNavigationSpine(l, tr);

        // --- BOTTOM-LEFT MODE SWITCHER PILL BAR ---
        initBottomModeSwitcher(l);

        // --- BOTTOM-RIGHT FLOATING TIKTOK LIVE POD + EXPANDABLE DRAWER ---
        initLivePodAndDrawer(l, tr, cfg);

        syncDrawerWidgetStates(liveDrawerOpen && drawerAnim > 0.72f);

        if (worldsScanPending) {
            worldsScanPending = false;
            scanWorldsAsync();
        }
    }

    private void initTopUtilityPills(StageLayout l, boolean tr, HypeConfig cfg) {
        int btnY = l.topPillY();
        int btnH = l.topPillH();
        int rx = this.width - (this.width >= 640 ? 16 : 10);
        boolean compact = this.width < 460;

        int quitW = compact ? 32 : 42;
        rx -= quitW;
        addTrackedButton(new FlatButton(rx, btnY, quitW, btnH,
            Text.literal(HypeText.tr("Çıkış", "Quit")), () -> {
                savePendingChannel();
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc != null) mc.scheduleStop();
            }).accent(HypeUiTheme.accentLive())
              .tooltip(HypeText.tr("Minecraft'tan çık", "Quit Minecraft")));

        int classicW = compact ? 38 : 54;
        rx -= (classicW + (compact ? 3 : 4));
        addTrackedButton(new FlatButton(rx, btnY, classicW, btnH,
            Text.literal(compact ? HypeText.tr("Eski", "Old") : HypeText.tr("Klasik", "Vanilla")),
            HypeTitleScreen::openVanillaTitleScreen)
            .tooltip(HypeText.tr("Klasik Minecraft ana menüsünü aç", "Open classic vanilla Title Screen")));

        int langW = compact ? 22 : 28;
        rx -= (langW + (compact ? 3 : 4));
        addTrackedButton(new FlatButton(rx, btnY, langW, btnH,
            Text.literal(tr ? "TR" : "EN"), () -> {
                cfg.system.language = HypeText.isTurkish() ? "en" : "tr";
                HypeText.setLanguage(cfg.system.language);
                ConfigManager.get().saveConfig();
                showToast(HypeText.tr("Dil: Türkçe", "Language: English"), HypeUiTheme.accentWarn());
                clearAndInit();
            }).tooltip(HypeText.tr("Arayüz dilini değiştir (TR / EN)", "Switch studio language (TR / EN)")));

        int themeW = compact ? 36 : 78;
        rx -= (themeW + (compact ? 3 : 4));
        String themeLbl = compact
            ? HypeText.tr("Tema", "Theme")
            : trim(this.textRenderer, (cfg.hud.themePreset != null ? cfg.hud.themePreset : HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON).label(tr), themeW - 10);
        addTrackedButton(new FlatButton(rx, btnY, themeW, btnH,
            Text.literal(themeLbl), () -> {
                HypeConfig.StudioThemePreset next = TitleScreenStudioHelper.nextThemePreset(cfg.hud.themePreset);
                next.applyTo(cfg.hud);
                ConfigManager.get().saveConfig();
                HypePixelParticles.spawnRadialRing(
                    HypePixelParticles.CHANNEL_UI, this.width * 0.55, this.height * 0.42,
                    44, HypeUiTheme.accentLive(), 14,
                    new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn()}, 0.65
                );
                showToast(HypeText.tr("Tema: ", "Theme: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
                clearAndInit();
            }).accent(HypeUiTheme.accentWarn())
              .tooltip(HypeText.tr("5 stüdyo renk paletini değiştir", "Cycle through 5 matte studio themes")));

        this.topClusterLeftX = rx;
    }

    private void initLeftNavigationSpine(StageLayout l, boolean tr) {
        int sx = l.spineX();
        int sw = l.spineW();
        int step = l.navItemH() + l.navGap();
        int y0 = l.navY();
        boolean wide = sw >= 175;

        String worldBadge = savesOverview.totalWorlds() > 0 ? Integer.toString(savesOverview.totalWorlds()) : null;
        String worldSub = savesOverview.studioWorlds() > 0
            ? (savesOverview.studioWorlds() + " " + HypeText.tr("stüdyo • yedek", "studio • backups"))
            : HypeText.tr("Filtre • yedek • pin", "Filter • backups • pin");
        worldsButton = new StudioSpineNavButton(sx, y0, sw, l.navItemH(),
            Text.literal(wide ? HypeText.tr("Stüdyo Dünyaları", "Studio Worlds") : HypeText.tr("Dünyalar", "Worlds")),
            this::openWorldsHub)
            .icon(ICON_FLAG)
            .hotkey("W")
            .subtitle(worldSub)
            .accent(HypeUiTheme.accentLive())
            .tooltip(HypeText.tr("Kayıtlı dünyalar, filtreler ve yedekleme (W)", "Browse studio worlds, filters & backups (W)"));
        if (worldBadge != null) {
            worldsButton.badge(worldBadge, 0xFF28181D, 0xFFF4B6B6);
        }
        addSpineNavButton(worldsButton);

        addSpineNavButton(new StudioSpineNavButton(sx, y0 + step, sw, l.navItemH(),
            Text.literal(wide ? HypeText.tr("+ Yeni Stüdyo Kur", "+ New Studio World") : HypeText.tr("+ Yeni Stüdyo", "+ New Studio")),
            this::openNewStudioCreator)
            .icon(ICON_BOLT)
            .hotkey("N")
            .subtitle(HypeText.tr("Hazır Void arena kur", "1-click Void arena setup"))
            .accent(HypeUiTheme.accentPositive())
            .tooltip(HypeText.tr("Aktif modda yeni Void stüdyo dünyası kur (N)", "Create a new Void studio world in active mode (N)")));

        addSpineNavButton(new StudioSpineNavButton(sx, y0 + step * 2, sw, l.navItemH(),
            Text.literal(HypeText.tr("Çok Oyunculu", "Multiplayer")),
            this::openMultiplayer)
            .icon(ICON_VIEWERS)
            .hotkey("M")
            .accent(0xFF56AED4)
            .tooltip(HypeText.tr("Sunucu listesini aç (M)", "Open Minecraft Multiplayer server list (M)")));

        addDrawableChild(new HypeSettingsButton(sx, y0 + step * 3, sw, l.navItemH(),
            () -> openStudioSettings(HypeSettingsScreen.Tab.CONNECTION)));

        addSpineNavButton(new StudioSpineNavButton(sx, y0 + step * 4, sw, l.navItemH(),
            Text.literal(HypeText.tr("MC Seçenekler", "MC Options")),
            this::openVanillaOptions)
            .hotkey("O")
            .accent(HypeUiTheme.accentWarn())
            .tooltip(HypeText.tr("Grafik, ses ve kontrol ayarları (O)", "Minecraft video, audio & control options (O)")));
    }

    private void initBottomModeSwitcher(StageLayout l) {
        int bx = l.spineX();
        int bw = l.spineW();
        int by = l.modeBarY();
        int bh = l.modeBarH();
        int gap = 3;
        int tabW = (bw - gap * 2) / 3;
        int lastW = bw - (tabW + gap) * 2;
        boolean compact = tabW < 60;

        modeTabButtons[0] = new FlatButton(bx, by, tabW, bh,
            Text.literal(compact ? "TNT" : HypeText.tr("TNT Çukur", "TNT Pit")),
            () -> selectStudioMode(GameModeType.PIT_TNT, null),
            () -> activeModeIndex() == 0)
            .accent(HypeUiTheme.accentLive())
            .tooltip(HypeText.tr("Canlı sahne: TNT Stadyum [1]", "Live stage: TNT Pit Stadium [1]"));
        modeTabButtons[1] = new FlatButton(bx + tabW + gap, by, tabW, bh,
            Text.literal(compact ? "Sky" : HypeText.tr("Sky Parkur", "Sky Parkour")),
            () -> selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SKY),
            () -> activeModeIndex() == 1)
            .accent(0xFF56AED4)
            .tooltip(HypeText.tr("Canlı sahne: 4 Biyom Sky Parkur [2]", "Live stage: 4-Biome Sky Parkour [2]"));
        modeTabButtons[2] = new FlatButton(bx + (tabW + gap) * 2, by, lastW, bh,
            Text.literal("Spiral"),
            () -> selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SPIRAL),
            () -> activeModeIndex() == 2)
            .accent(HypeUiTheme.accentPositive())
            .tooltip(HypeText.tr("Canlı sahne: Spiral Kule [3]", "Live stage: Spiral Tower [3]"));
        for (FlatButton b : modeTabButtons) {
            addTrackedButton(b);
        }
    }

    private void initLivePodAndDrawer(StageLayout l, boolean tr, HypeConfig cfg) {
        int px = l.livePodX();
        int py = l.livePodY();
        int pw = l.livePodW();
        int ph = l.livePodH();

        int expW = 18;
        int connW = Math.min(62, Math.max(46, pw / 3));
        int btnY = py + ph - 22;
        int expX = px + pw - expW - 6;
        int connX = expX - connW - 4;

        connectButton = new FlatButton(connX, btnY, connW, 17,
            Text.literal(connectButtonLabel()), this::toggleLiveConnection)
            .accent(connectButtonAccent())
            .tooltip(HypeText.tr("TikTok LIVE yayınına bağlan / bağlantıyı kes", "Connect or disconnect TikTok LIVE stream"));
        addTrackedButton(connectButton);

        drawerToggleButton = new FlatButton(expX, btnY, expW, 17,
            Text.literal(liveDrawerOpen ? "v" : "^"), this::toggleLiveDrawer)
            .accent(HypeUiTheme.accentWarn())
            .tooltip(HypeText.tr("Yayın ön-kontrol çekmecesini aç / kapat (L)", "Expand / collapse LIVE pre-flight drawer (L)"));
        addTrackedButton(drawerToggleButton);

        // Expandable Drawer widgets positioned directly above the LIVE pod
        int dx = px + 8;
        int dw = pw - 16;
        int dy = l.drawerY();
        boolean isWs = cfg.connection.providerType == HypeConfig.ProviderType.WEBSOCKET;

        String storedEndpoint = isWs
            ? (cfg.connection.websocketUrl != null ? cfg.connection.websocketUrl : "ws://localhost:21213/")
            : (cfg.connection.username != null ? cfg.connection.username : "");
        String prevChannel = (channelDirty && channelField != null) ? channelField.getText() : storedEndpoint;

        channelField = new StudioTextField(this.textRenderer, dx, dy + 17, dw, 18, Text.empty())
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

        int halfW = (dw - 4) / 2;
        String provLbl = halfW < 82
            ? (isWs ? "WebSocket" : "TikTok")
            : (isWs ? "WS / TikFinity" : HypeText.tr("Direkt TikTok", "Direct TikTok"));
        FlatButton provBtn = new FlatButton(dx, dy + 39, halfW, 16,
            Text.literal(provLbl), () -> {
                cfg.connection.providerType = isWs ? HypeConfig.ProviderType.DIRECT_TIKTOK : HypeConfig.ProviderType.WEBSOCKET;
                channelDirty = false;
                ConfigManager.get().saveConfig();
                showToast(cfg.connection.providerType.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
                clearAndInit();
            }).tooltip(HypeText.tr("Bağlantı sağlayıcısını değiştir", "Toggle LIVE provider"));
        addDrawerButton(provBtn);

        boolean autoJoin = cfg.connection.autoConnectOnJoin;
        FlatButton autoBtn = new FlatButton(dx + halfW + 4, dy + 39, dw - halfW - 4, 16,
            Text.literal(autoJoin ? HypeText.tr("Oto: Açık", "Auto: On") : HypeText.tr("Oto: Kapalı", "Auto: Off")),
            () -> {
                cfg.connection.autoConnectOnJoin = !cfg.connection.autoConnectOnJoin;
                ConfigManager.get().saveConfig();
                showToast(cfg.connection.autoConnectOnJoin
                    ? HypeText.tr("Dünyaya girince otomatik bağlan açık", "Auto-connect on join enabled")
                    : HypeText.tr("Otomatik bağlanma kapalı", "Auto-connect disabled"),
                    cfg.connection.autoConnectOnJoin ? HypeUiTheme.accentPositive() : HypeUiTheme.accentWarn());
                clearAndInit();
            }, () -> cfg.connection.autoConnectOnJoin)
            .accent(autoJoin ? HypeUiTheme.accentPositive() : 0)
            .tooltip(HypeText.tr("Dünyaya girince yayına otomatik bağlan", "Auto-connect when entering a world"));
        addDrawerButton(autoBtn);

        // Quick studio chips row inside bottom of drawer
        int chipY = dy + 59;
        int chipH = Math.max(20, l.drawerH() - 65);
        int chipGap = 3;
        int c1w = (dw - chipGap * 2) / 3;
        int c3w = dw - (c1w + chipGap) * 2;

        // Chip 1: Mode-specific theme/difficulty
        int modeIdx = activeModeIndex();
        if (modeIdx == 0) {
            HypeConfig.PitStadiumTheme theme = cfg.pit.stadiumTheme != null ? cfg.pit.stadiumTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
            drawerChips.add(new ConfigChipRect(dx, chipY, c1w, chipH, HypeText.tr("Arena", "Arena"), theme.label(tr),
                HypeUiTheme.accentLive(), HypeText.tr("Tıkla: Stadyum temasını değiştir", "Click: cycle stadium theme"), () -> {
                    HypeConfig.PitStadiumTheme next = TitleScreenStudioHelper.nextStadiumTheme(cfg.pit.stadiumTheme);
                    cfg.pit.stadiumTheme = next;
                    ConfigManager.get().saveConfig();
                    showToast(HypeText.tr("Stadyum: ", "Stadium: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentLive());
                    clearAndInit();
                }));
        } else if (modeIdx == 1) {
            HypeConfig.SkyDifficulty diff = cfg.parkour.skyDifficulty != null ? cfg.parkour.skyDifficulty : HypeConfig.SkyDifficulty.NORMAL;
            drawerChips.add(new ConfigChipRect(dx, chipY, c1w, chipH, HypeText.tr("Zorluk", "Diff"), diff.label(tr),
                0xFF56AED4, HypeText.tr("Tıkla: Sky Parkur zorluğunu değiştir", "Click: cycle Sky Parkour difficulty"), () -> {
                    HypeConfig.SkyDifficulty next = TitleScreenStudioHelper.nextSkyDifficulty(cfg.parkour.skyDifficulty);
                    cfg.parkour.skyDifficulty = next;
                    ConfigManager.get().saveConfig();
                    showToast(HypeText.tr("Zorluk: ", "Difficulty: ") + next.label(HypeText.isTurkish()), 0xFF56AED4);
                    clearAndInit();
                }));
        } else {
            drawerChips.add(new ConfigChipRect(dx, chipY, c1w, chipH, HypeText.tr("Harita", "Map"), "8 CP",
                HypeUiTheme.accentPositive(), HypeText.tr("Spiral ayarlarını aç", "Open Parkour settings"),
                () -> openStudioSettings(HypeSettingsScreen.Tab.PARKOUR)));
        }

        // Chip 2: HUD 16:9 / 9:16
        HypeConfig.HudPreset hudPreset = cfg.hud.preset != null ? cfg.hud.preset : HypeConfig.HudPreset.HORIZONTAL_16_9;
        drawerChips.add(new ConfigChipRect(dx + c1w + chipGap, chipY, c1w, chipH, "HUD",
            hudPreset == HypeConfig.HudPreset.VERTICAL_9_16 ? "9:16" : "16:9",
            0xFF56AED4, HypeText.tr("Tıkla: 16:9 / 9:16 yayın HUD'u değiştir", "Click: toggle 16:9 / 9:16 broadcast HUD"), () -> {
                cfg.hud.preset = (hudPreset == HypeConfig.HudPreset.HORIZONTAL_16_9)
                    ? HypeConfig.HudPreset.VERTICAL_9_16
                    : HypeConfig.HudPreset.HORIZONTAL_16_9;
                ConfigManager.get().saveConfig();
                showToast("HUD: " + cfg.hud.preset.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
                clearAndInit();
            }));

        // Chip 3: Rules shortcut
        RuleProfile prof = ConfigManager.get().getActiveProfile();
        int ruleCount = prof != null && prof.rules != null ? prof.rules.size() : 0;
        drawerChips.add(new ConfigChipRect(dx + (c1w + chipGap) * 2, chipY, c3w, chipH,
            HypeText.tr("Kural", "Rules"), Integer.toString(ruleCount),
            HypeUiTheme.accentWarn(), HypeText.tr("Tıkla: Hediye kurallarını düzenle", "Click: edit gift rules"),
            () -> openStudioSettings(HypeSettingsScreen.Tab.RULES)));
    }

    private void toggleLiveDrawer() {
        this.liveDrawerOpen = !this.liveDrawerOpen;
        syncDrawerWidgetStates(liveDrawerOpen && drawerAnim > 0.72f);
        if (this.liveDrawerOpen && channelField != null) {
            setFocused(channelField);
        } else if (getFocused() == channelField) {
            setFocused(null);
        }
        if (drawerToggleButton != null) {
            drawerToggleButton.setMessage(Text.literal(liveDrawerOpen ? "v" : "^"));
        }
    }

    private void syncDrawerWidgetStates(boolean showControls) {
        if (channelField != null) {
            channelField.visible = showControls;
            channelField.active = showControls;
            if (!showControls && getFocused() == channelField) {
                setFocused(null);
            }
        }
        for (FlatButton db : drawerButtons) {
            db.visible = showControls;
            db.active = showControls;
        }
    }

    public static boolean isInsideLiveDock(StageLayout l, boolean drawerOpen, double mouseX, double mouseY) {
        if (l == null) return false;
        boolean inPod = mouseX >= l.livePodX() && mouseX <= l.livePodX() + l.livePodW()
            && mouseY >= l.livePodY() && mouseY <= l.livePodY() + l.livePodH();
        if (inPod) return true;
        return drawerOpen
            && mouseX >= l.livePodX() && mouseX <= l.livePodX() + l.livePodW()
            && mouseY >= l.drawerY() && mouseY <= l.drawerY() + l.drawerH();
    }

    private static void playUiClick() {
        if (!ConfigManager.get().config().system.soundsEnabled) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private void addTrackedButton(FlatButton btn) {
        addDrawableChild(btn);
        trackedButtons.add(btn);
    }

    private void addSpineNavButton(StudioSpineNavButton btn) {
        addDrawableChild(btn);
        spineNavButtons.add(btn);
    }

    private void addDrawerButton(FlatButton btn) {
        addDrawableChild(btn);
        trackedButtons.add(btn);
        drawerButtons.add(btn);
    }

    private void savePendingChannel() {
        if (channelDirty) {
            ConfigManager.get().saveConfig();
            channelDirty = false;
        }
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
                        if (overview.studioWorlds() > 0) {
                            worldsButton.subtitle(overview.studioWorlds() + " " + HypeText.tr("stüdyo • ", "studio • ")
                                + overview.pinnedWorlds() + " " + HypeText.tr("sabitli", "pinned"));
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
        NativeImage img = null;
        WorldIcon icon = null;
        boolean loaded = false;
        try (InputStream is = Files.newInputStream(info.iconPath())) {
            img = NativeImage.read(is);
            icon = WorldIcon.forWorld(mc.getTextureManager(), "hype_title_" + info.folderName());
            icon.load(img);
            loaded = true;
            recentWorldIcon = icon;
            return icon.getTextureId();
        } catch (Exception ignored) {
            if (icon != null) {
                icon.close();
            } else if (!loaded && img != null) {
                img.close();
            }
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
        savePendingChannel();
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
        return modeAccentForIndex(activeModeIndex());
    }

    private static int modeAccentForIndex(int idx) {
        return switch (idx) {
            case 1 -> 0xFF56AED4;
            case 2 -> HypeUiTheme.accentPositive();
            default -> HypeUiTheme.accentLive();
        };
    }

    /**
     * Automatically cycles the background stage showcase every 12 seconds unless
     * the user just manually picked a mode (which holds for 18 seconds before resuming).
     */
    public static int resolveShowcaseModeIndex(int configuredModeIdx, long elapsedMs, boolean manualHoldActive) {
        int base = Math.floorMod(configuredModeIdx, 3);
        if (manualHoldActive) {
            return base;
        }
        long step = Math.max(0L, elapsedMs) / AUTO_STAGE_CYCLE_MS;
        return (int) ((base + (step % 3L)) % 3L);
    }

    private void selectStudioMode(GameModeType mode, HypeConfig.ParkourMapType parkourType) {
        HypeConfig cfg = ConfigManager.get().config();
        if (parkourType != null) {
            cfg.parkour.mapType = parkourType;
        }
        ConfigManager.get().switchGameMode(mode);
        int col = activeModeAccent();
        this.manualStageHoldUntilMs = System.currentTimeMillis() + 18_000L;
        this.lastShownStageIdx = activeModeIndex();
        backdropRenderer.onModeChanged(col);
        HypePixelParticles.spawnRadialRing(
            HypePixelParticles.CHANNEL_UI,
            this.width * 0.56, this.height * 0.50,
            40, col, 12,
            new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.58
        );
        String label = mode == GameModeType.PIT_TNT
            ? HypeText.tr("Canlı Sahne: TNT Çukuru", "Live Stage: TNT Pit")
            : (parkourType == HypeConfig.ParkourMapType.SPIRAL
                ? HypeText.tr("Canlı Sahne: Spiral Kule", "Live Stage: Spiral Tower")
                : HypeText.tr("Canlı Sahne: Sky Parkur", "Live Stage: Sky Parkour"));
        showToast(label, col);
        clearAndInit();
    }

    private String connectButtonLabel() {
        LiveSessionState.ConnectionStatus st = LiveService.get().getState().getStatus();
        return switch (st) {
            case CONNECTED -> HypeText.tr("Kes", "Stop");
            case CONNECTING -> "...";
            default -> HypeText.tr("Bağlan", "Join");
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
                if (!liveDrawerOpen) {
                    drawerAnim = 1f;
                    toggleLiveDrawer();
                } else if (channelField != null) {
                    setFocused(channelField);
                }
                showToast(HypeText.tr("Önce @kullanıcı adı girin!", "Enter @username first!"), HypeUiTheme.accentLive());
                return;
            }
            if (isWs && (cfg.connection.websocketUrl == null || cfg.connection.websocketUrl.isBlank())) {
                if (!liveDrawerOpen) {
                    drawerAnim = 1f;
                    toggleLiveDrawer();
                } else if (channelField != null) {
                    setFocused(channelField);
                }
                showToast(HypeText.tr("Önce WebSocket URL girin!", "Enter WebSocket URL first!"), HypeUiTheme.accentLive());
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
            savePendingChannel();
            mc.createIntegratedServerLoader().start(rw.folderName(), () -> mc.setScreen(this));
        } else if (scanningWorlds) {
            showToast(HypeText.tr("Dünyalar taranıyor, lütfen bekle...", "Scanning worlds, please wait..."), HypeUiTheme.accentWarn());
        } else {
            openNewStudioCreator();
        }
    }

    private void openWorldsHub() {
        savePendingChannel();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new HypeWorldsScreen(this));
    }

    private void openNewStudioCreator() {
        savePendingChannel();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        HypeConfig cfg = ConfigManager.get().config();
        GameModeType mode = cfg.system.activeGameMode == GameModeType.PARKOUR ? GameModeType.PARKOUR : GameModeType.PIT_TNT;
        HypeWorldCreatorUi.openWithPreset(mc, this, mode, cfg.parkour.mapType);
    }

    private void openMultiplayer() {
        savePendingChannel();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new MultiplayerScreen(this));
    }

    private void openVanillaOptions() {
        savePendingChannel();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.setScreen(new OptionsScreen(this, mc.options));
    }

    private void openStudioSettings(HypeSettingsScreen.Tab tab) {
        savePendingChannel();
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
            if (keyCode == GLFW.GLFW_KEY_M) {
                openMultiplayer();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_O) {
                openVanillaOptions();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_H) {
                openStudioSettings(HypeSettingsScreen.Tab.CONNECTION);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_L) {
                toggleLiveDrawer();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_1) {
                selectStudioMode(GameModeType.PIT_TNT, null);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_2) {
                selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SKY);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_3) {
                selectStudioMode(GameModeType.PARKOUR, HypeConfig.ParkourMapType.SPIRAL);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        StageLayout l = this.layout;
        long now = System.currentTimeMillis();
        if (button == 0 && l != null) {
            // 1. Hero Mega-CTA button inside Left Spine
            if (mouseX >= l.spineX() && mouseX <= l.spineX() + l.spineW()
                && mouseY >= l.ctaY() && mouseY <= l.ctaY() + l.ctaH()) {
                if (getFocused() == channelField) setFocused(null);
                int col = recentWorld != null ? HypeWorldListBadgeHelper.modeAccentColor(recentWorld.meta()) : HypeUiTheme.accentPositive();
                HypePixelParticles.spawnRadialRing(
                    HypePixelParticles.CHANNEL_UI, mouseX, mouseY, 24, col, 10,
                    new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.5
                );
                playUiClick();
                launchHeroAction();
                return true;
            }

            // 1b. Clickable Upper Stage Telemetry Pill -> cycle stadium theme / sky difficulty / open parkour
            if (telemetryPillW > 0 && telemetryPillH > 0
                && mouseX >= telemetryPillX && mouseX <= telemetryPillX + telemetryPillW
                && mouseY >= telemetryPillY && mouseY <= telemetryPillY + telemetryPillH) {
                playUiClick();
                cycleStageTelemetrySpec(mouseX, mouseY);
                return true;
            }

            // 2. Expanded Drawer Config Chips
            if (liveDrawerOpen) {
                for (ConfigChipRect chip : drawerChips) {
                    if (mouseX >= chip.x() && mouseX <= chip.x() + chip.w()
                        && mouseY >= chip.y() && mouseY <= chip.y() + chip.h()) {
                        if (getFocused() == channelField) setFocused(null);
                        HypePixelParticles.spawnRadialRing(
                            HypePixelParticles.CHANNEL_UI, mouseX, mouseY, 16, chip.accent(), 6,
                            new int[]{chip.accent(), HypeUiTheme.textPrimary()}, 0.42
                        );
                        if (chip.onClick() != null) chip.onClick().run();
                        return true;
                    }
                }
            }
        }

        // 3. Dispatch standard widgets (nav spine, top pills, pod connect/toggle, drawer controls)
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (channelField != null && !channelField.isMouseOver(mouseX, mouseY) && getFocused() == channelField) {
            setFocused(null);
        }

        if (!handled && button == 0 && l != null) {
            // 4. Consume clicks inside LIVE pod or open drawer so they never trigger stage fireworks
            if (isInsideLiveDock(l, liveDrawerOpen, mouseX, mouseY)) {
                boolean inPod = mouseX >= l.livePodX() && mouseX <= l.livePodX() + l.livePodW()
                    && mouseY >= l.livePodY() && mouseY <= l.livePodY() + l.livePodH();
                if (inPod) {
                    playUiClick();
                    toggleLiveDrawer();
                }
                return true;
            }
            // 5. Interactive Real-Skin Player Pedestal click (bounce + emote + ring)
            if (avatarStage.handleClick(mouseX, mouseY, now, activeModeAccent())) {
                playUiClick();
                return true;
            }
            // 6. Open Stage backdrop click -> sky firework / TNT drop / sakura burst / tower pulse
            if (mouseX > l.spineRightX() + 14 && mouseY > l.topPillY() + l.topPillH() && mouseY < l.tickerY()) {
                int shownIdx = resolveShowcaseModeIndex(activeModeIndex(), now - openTimeMs, now < manualStageHoldUntilMs);
                backdropRenderer.triggerStageClick(mouseX, mouseY, this.height, shownIdx, modeAccentForIndex(shownIdx));
                return true;
            }
        }
        return handled;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit full-viewport multi-layer pixel backdrop replaces vanilla panorama/blur.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        double dt = lastFrameNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastFrameNs) / 1_000_000_000.0));
        lastFrameNs = nowNs;
        boolean tr = HypeText.isTurkish();
        StageLayout l = this.layout != null ? this.layout : computeStageLayout(this.width, this.height);
        int modeIdx = activeModeIndex();
        int modeAccent = modeAccentForIndex(modeIdx);
        int showcaseIdx = resolveShowcaseModeIndex(modeIdx, now - openTimeMs, now < manualStageHoldUntilMs);
        int showcaseAccent = modeAccentForIndex(showcaseIdx);
        if (lastShownStageIdx >= 0 && lastShownStageIdx != showcaseIdx) {
            backdropRenderer.onModeChanged(showcaseAccent);
        }
        lastShownStageIdx = showcaseIdx;

        // Smooth entrance scan-pulse along angled wing border (no horizontal widget/wing desync)
        float openP = Math.min(1f, Math.max(0f, (now - openTimeMs) / 340f));

        // Animate drawer height smoothly & sync drawer widget visibility atomically
        float targetDrawer = liveDrawerOpen ? 1f : 0f;
        drawerAnim += (targetDrawer - drawerAnim) * (float) Math.min(1.0, dt * 15.0);
        syncDrawerWidgetStates(liveDrawerOpen && drawerAnim > 0.72f);

        // 1. Full-viewport 3-layer mouse-parallax pixel world (auto-cycling showcase + smooth sky)
        backdropRenderer.render(ctx, this.textRenderer, this.width, this.height, l.spineRightX(), showcaseIdx, showcaseAccent, mouseX, mouseY, now, dt);
        if (openP < 1f) {
            int pulseY = Math.round(openP * this.height);
            ctx.fill(0, Math.max(0, pulseY - 6), l.spineRightX() + 16, Math.min(this.height, pulseY + 2),
                HypeUiTheme.withAlpha(showcaseAccent, (1f - openP) * 0.30f));
        }

        // Mode-reactive ambient pixel motes (lightweight 450ms throttle / 10 motes for high FPS)
        if (now - lastAmbientMs >= 450L) {
            lastAmbientMs = now;
            int[] motePalette = switch (showcaseIdx) {
                case 1 -> new int[]{0xFFF49AC2, 0xFF7AD2F2, 0xFF44BD72, 0xFFA86BF0};
                case 2 -> new int[]{HypeUiTheme.accentPositive(), 0xFF56AED4, 0xFFD4A338};
                default -> new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentWarn(), 0xFF7A7D92};
            };
            HypePixelParticles.spawnAmbientMotes(HypePixelParticles.CHANNEL_UI, this.width, this.height, 10, motePalette);
        }

        // 2. Real-skin 2.5D Player Avatar standing on Holographic Pixel Pedestal
        if (l.avatarScale() > 0) {
            int maxAvatarSpan = Math.max(80, l.livePodX() - (l.spineRightX() + 20) - 10);
            avatarStage.render(ctx, this.textRenderer, l.avatarCenterX(), l.avatarPedestalY(), l.avatarScale(), maxAvatarSpan, showcaseIdx, showcaseAccent, mouseX, mouseY, now);
        }

        // 2b. Floating Stage Mode Telemetry Pill in open top sky (clickable)
        renderStageTelemetryBadge(ctx, l, mouseX, mouseY, tr, showcaseIdx, showcaseAccent);

        // 3. Left Asymmetric Spine header + Hero Launch Mega-CTA
        renderLeftSpineHeaderAndCta(ctx, l, 0, mouseX, mouseY, now, tr, modeAccent);

        // 4. Left Nav hover laser accent rails & bottom mode rail glide
        renderNavSpineAccents(ctx, l, mouseX, mouseY, dt, modeAccent);

        // 5. Bottom-Right Floating TikTok LIVE Pre-Flight Pod & Expandable Drawer
        renderFloatingLiveDock(ctx, l, mouseX, mouseY, now, tr);

        // 6. Slim Bottom Broadcast Telemetry Hairline Ticker
        renderBottomTicker(ctx, l, tr, modeAccent);

        // 7. Interactive child widgets (FlatButtons, HypeSettingsButton, StudioTextField)
        super.render(ctx, mouseX, mouseY, delta);

        // 8. Swallowtail ribbon toast notification
        if (toastUntilMs > now && !toastMsg.isBlank()) {
            int tw = Math.min(this.width - 36, Math.max(150, this.textRenderer.getWidth(toastMsg) + 34));
            int tx = Math.max(l.spineRightX() + 10, (this.width - tw) / 2);
            if (tx + tw > this.width - 12) tx = Math.max(12, (this.width - tw) / 2);
            int ty = l.topPillY() + l.topPillH() + 8;
            int tc = toastColor != 0 ? toastColor : HypeUiTheme.accentWarn();
            HypeUiTheme.drawRibbonBanner(ctx, tx, ty, tw, 20, 6, 0xF2121218, tc, tc);
            int msgW = this.textRenderer.getWidth(toastMsg);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, toastMsg, tw - 24),
                tx + Math.max(12, (tw - msgW) / 2), ty + 6, HypeUiTheme.textPrimary(), false);
        }

        // 9. Crisp pixel particle overlay + floating tooltips
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        renderHoveredTooltips(ctx, l, mouseX, mouseY);
    }

    private void renderLeftSpineHeaderAndCta(
        DrawContext ctx,
        StageLayout l,
        int animShift,
        int mouseX,
        int mouseY,
        long now,
        boolean tr,
        int modeAccent
    ) {
        int sx = l.spineX() + animShift;
        HypeUiTheme.drawIcon(ctx, TitleScreenStudioHelper.WORDMARK_TEX, sx, l.logoY(), l.logoW(), l.logoH(), 1024, 416);
        HypeUiTheme.drawPixelSparkles(ctx, sx - 2, l.logoY() - 2, l.logoW() + 4, l.logoH() + 4, now, 3, modeAccent, HypeUiTheme.accentWarn());

        // Compact status + version hex pills right below wordmark
        LiveSessionState live = LiveService.get().getState();
        boolean connected = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        int hx = sx;
        hx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, l.statusY(),
            "v" + HypeMod.MOD_VERSION, 0xFF1A1B24, HypeUiTheme.border(), HypeUiTheme.accentWarn()) + 4;
        String modeShort = switch (activeModeIndex()) {
            case 1 -> "SKY";
            case 2 -> "SPIRAL";
            default -> "TNT";
        };
        hx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, l.statusY(),
            modeShort, 0xFF141720, modeAccent, HypeUiTheme.textPrimary()) + 4;
        if (connected && l.spineW() >= 170) {
            HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, l.statusY(),
                "LIVE", 0xFF142A1C, HypeUiTheme.accentPositive(), HypeUiTheme.accentPositive());
        } else if (connecting && l.spineW() >= 170) {
            HypeUiTheme.drawPixelSpinner(ctx, hx + 2, l.statusY() + 3, now, HypeUiTheme.accentWarn());
        }

        // Hero Quick-Resume / First-Studio Mega-CTA Card
        RecentWorldInfo rw = this.recentWorld;
        boolean hov = mouseX >= l.spineX() && mouseX <= l.spineX() + l.spineW()
            && mouseY >= l.ctaY() && mouseY <= l.ctaY() + l.ctaH();
        int accent = rw != null ? HypeWorldListBadgeHelper.modeAccentColor(rw.meta()) : HypeUiTheme.accentPositive();
        int bg = hov ? HypeUiTheme.panelRaised() : HypeUiTheme.panel();
        int bd = hov ? accent : HypeUiTheme.withAlpha(accent, 0.78f);

        HypeUiTheme.drawStudioCard(ctx, sx, l.ctaY(), l.spineW(), l.ctaH(), bg, bd, accent, hov);
        if (hov || (now % 3400L) < 520L) {
            HypeUiTheme.drawHeaderSweepGlint(ctx, sx + 4, l.ctaY() + 1, l.spineW() - 8, l.ctaH() - 2, hov ? now * 2L : (now % 3400L));
        }

        int iconSize = l.ctaH() >= 36 ? 24 : 16;
        int ix = sx + 7;
        int iy = l.ctaY() + (l.ctaH() - iconSize) / 2;
        Identifier thumb = getOrLoadRecentIcon(rw);
        if (thumb != null) {
            HypeUiTheme.drawChamferedRect(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, 0xFF0B0C11);
            HypeUiTheme.drawIcon(ctx, thumb, ix, iy, iconSize, iconSize, 64, 64);
            HypeUiTheme.drawChamferedBorder(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, accent);
        } else {
            HypeUiTheme.drawChamferedRect(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, 0xFF141822);
            HypeUiTheme.drawChamferedBorder(ctx, ix - 1, iy - 1, iconSize + 2, iconSize + 2, 1, accent);
            HypeUiTheme.drawIcon16(ctx, ICON_BOLT, ix + (iconSize - 10) / 2, iy + (iconSize - 10) / 2, 10, 10);
        }

        int tx = ix + iconSize + 7;
        int maxW = Math.max(40, l.spineW() - (tx - sx) - 20);
        if (rw != null) {
            String title = HypeText.tr("DEVAM ET", "RESUME");
            String sub = rw.displayName() + " • " + HypeWorldListBadgeHelper.formatRelativeTime(rw.lastPlayedMs(), now, tr);
            int ty1 = l.ctaH() >= 36 ? l.ctaY() + 8 : l.ctaY() + 4;
            int ty2 = l.ctaH() >= 36 ? l.ctaY() + 21 : l.ctaY() + 15;
            ctx.drawText(this.textRenderer, trim(this.textRenderer, title, maxW), tx, ty1, HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, sub, maxW), tx, ty2, HypeUiTheme.textSecondary(), false);
        } else {
            String title = scanningWorlds ? HypeText.tr("TARANIYOR...", "SCANNING...") : HypeText.tr("İLK STÜDYONU KUR", "NEW STUDIO");
            String sub = HypeText.tr("Tek tıkla Void arena", "1-click Void setup");
            int ty1 = l.ctaH() >= 36 ? l.ctaY() + 8 : l.ctaY() + 4;
            int ty2 = l.ctaH() >= 36 ? l.ctaY() + 21 : l.ctaY() + 15;
            ctx.drawText(this.textRenderer, trim(this.textRenderer, title, maxW), tx, ty1, HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, sub, maxW), tx, ty2, HypeUiTheme.textSecondary(), false);
        }
        HypeUiTheme.drawPixelChevronPulse(ctx, sx + l.spineW() - 16, l.ctaY() + (l.ctaH() - 5) / 2, now, HypeUiTheme.border(), accent);
    }

    private void renderNavSpineAccents(DrawContext ctx, StageLayout l, int mouseX, int mouseY, double dt, int modeAccent) {
        // Vertical glowing marker only for HypeSettingsButton (slot 3); StudioSpineNavButtons draw their own laser rail
        int step = l.navItemH() + l.navGap();
        int ny = l.navY() + step * 3;
        if (mouseX >= l.spineX() && mouseX <= l.spineX() + l.spineW()
            && mouseY >= ny && mouseY <= ny + l.navItemH()) {
            ctx.fill(l.spineX() - 5, ny + 2, l.spineX() - 2, ny + l.navItemH() - 2, HypeUiTheme.accentLive());
        }

        // Gliding underline rail beneath bottom-left mode switcher tabs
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
            int railY = l.modeBarY() + l.modeBarH() + 1;
            ctx.fill(Math.round(modeRailX) + 2, railY, Math.round(modeRailX + modeRailW) - 2, railY + 2, modeAccent);
        }
    }

    private void renderFloatingLiveDock(DrawContext ctx, StageLayout l, int mouseX, int mouseY, long now, boolean tr) {
        LiveSessionState state = LiveService.get().getState();
        boolean connected = state.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = state.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        int rail = connected ? HypeUiTheme.accentPositive() : (connecting ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive());

        // Expandable Pre-Flight Drawer rendered smoothly above the LIVE Pod
        if (drawerAnim > 0.04f) {
            int visH = Math.max(18, Math.round(l.drawerH() * drawerAnim));
            int visY = l.livePodY() - 4 - visH;
            HypeUiTheme.drawStudioCard(ctx, l.livePodX(), visY, l.livePodW(), visH,
                0xEB0E0F16, HypeUiTheme.border(), HypeUiTheme.accentWarn(), false);

            if (liveDrawerOpen && drawerAnim > 0.72f) {
                ctx.drawText(this.textRenderer, HypeText.tr("KANAL & HIZLI AYAR", "CHANNEL & QUICK SETUP"),
                    l.livePodX() + 8, l.drawerY() + 5, HypeUiTheme.textPrimary(), false);

                for (ConfigChipRect chip : drawerChips) {
                    boolean hov = mouseX >= chip.x() && mouseX <= chip.x() + chip.w()
                        && mouseY >= chip.y() && mouseY <= chip.y() + chip.h();
                    HypeUiTheme.drawChamferedRect(ctx, chip.x(), chip.y(), chip.w(), chip.h(), 1,
                        hov ? HypeUiTheme.panelRaised() : 0xFF12131B);
                    HypeUiTheme.drawChamferedBorder(ctx, chip.x(), chip.y(), chip.w(), chip.h(), 1,
                        hov ? chip.accent() : HypeUiTheme.border());
                    ctx.fill(chip.x(), chip.y() + 2, chip.x() + 2, chip.y() + chip.h() - 2, chip.accent());
                    if (chip.h() >= 22) {
                        ctx.drawText(this.textRenderer, trim(this.textRenderer, chip.label(), chip.w - 8),
                            chip.x() + 5, chip.y() + 2, HypeUiTheme.textSecondary(), false);
                        ctx.drawText(this.textRenderer, trim(this.textRenderer, chip.value(), chip.w - 8),
                            chip.x() + 5, chip.y() + Math.min(chip.h() - 9, 11), hov ? chip.accent() : HypeUiTheme.textPrimary(), false);
                    } else {
                        ctx.drawText(this.textRenderer, trim(this.textRenderer, chip.value(), chip.w - 8),
                            chip.x() + 5, chip.y() + (chip.h() - 8) / 2, hov ? chip.accent() : HypeUiTheme.textPrimary(), false);
                    }
                }
            }
        }

        // Compact bottom-right Floating TikTok LIVE Pod
        HypeUiTheme.drawStudioCard(ctx, l.livePodX(), l.livePodY(), l.livePodW(), l.livePodH(),
            0xEB101118, connected ? HypeUiTheme.accentPositive() : HypeUiTheme.border(), rail, connected);

        int hx = l.livePodX() + 8;
        int hy = l.livePodY() + 5;
        HypeUiTheme.drawStatusDot(ctx, hx, hy + 2, rail, connected || connecting);
        ctx.drawText(this.textRenderer, "TIKTOK LIVE", hx + 9, hy + 1, HypeUiTheme.textPrimary(), false);

        if (connecting) {
            HypeUiTheme.drawPixelSpinner(ctx, l.livePodX() + l.livePodW() - 15, hy + 1, now, HypeUiTheme.accentWarn());
        } else if (connected) {
            HypeUiTheme.drawPixelEqBars(ctx, l.livePodX() + l.livePodW() - 20, hy, 8, now, 1,
                HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
        } else {
            String tag = HypeText.tr("ÖN KONTROL", "DOCK");
            int tw = this.textRenderer.getWidth(tag);
            if (l.livePodW() > tw + 90) {
                ctx.drawText(this.textRenderer, tag, l.livePodX() + l.livePodW() - tw - 8, hy + 1, 0xFF6B6D80, false);
            }
        }

        // Left summary line beside Connect button inside pod
        int sumMaxW = Math.max(24, (connectButton != null ? connectButton.getX() : l.livePodX() + l.livePodW() - 72) - hx - 4);
        String podSub;
        int podSubCol;
        if (connected) {
            podSub = state.getViewers() + " " + HypeText.tr("izl", "live");
            podSubCol = HypeUiTheme.accentPositive();
        } else if (connecting) {
            podSub = HypeText.tr("Bağlanıyor...", "Connecting...");
            podSubCol = HypeUiTheme.accentWarn();
        } else {
            HypeConfig.ConnectionConfig cc = ConfigManager.get().config().connection;
            String target = cc.providerType == HypeConfig.ProviderType.WEBSOCKET
                ? "WS"
                : (cc.username != null && !cc.username.isBlank() ? "@" + cc.username : HypeText.tr("@kanal_yok", "No channel"));
            podSub = target;
            podSubCol = HypeUiTheme.textSecondary();
        }
        ctx.drawText(this.textRenderer, trim(this.textRenderer, podSub, sumMaxW),
            hx, l.livePodY() + l.livePodH() - 17, podSubCol, false);
    }

    private void renderBottomTicker(DrawContext ctx, StageLayout l, boolean tr, int modeAccent) {
        int fy = l.tickerY();
        ctx.fill(0, fy, this.width, this.height, 0xCC0A0B10);
        ctx.fill(0, fy, this.width, fy + 1, HypeUiTheme.withAlpha(modeAccent, 0.45f));

        String lic = LicenseManager.formatPlanLabel(tr) + " • " + LicenseManager.formatRemainingTime(tr);
        String worldsInfo = savesOverview.totalWorlds() > 0
            ? ("  •  " + savesOverview.totalWorlds() + " " + HypeText.tr("Dünya", "Worlds"))
            : "";
        String leftFoot = "hype studio v" + HypeMod.MOD_VERSION + "  •  " + lic + worldsInfo;
        String rightFoot = HypeText.tr(
            "Enter: Oyna • W: Dünyalar • L: Yayın • 1-3: Sahne",
            "Enter: Play • W: Worlds • L: Live • 1-3: Stage"
        );
        int rw = this.textRenderer.getWidth(rightFoot);
        if (this.width >= rw + 185) {
            ctx.drawText(this.textRenderer, trim(this.textRenderer, leftFoot, this.width - rw - 24), 10, fy + 4, 0xFF838699, false);
            ctx.drawText(this.textRenderer, rightFoot, this.width - rw - 10, fy + 4, 0xFF626578, false);
        } else {
            ctx.drawText(this.textRenderer, trim(this.textRenderer, leftFoot, this.width - 20), 10, fy + 4, 0xFF838699, false);
        }
    }

    private void renderStageTelemetryBadge(DrawContext ctx, StageLayout l, int mouseX, int mouseY, boolean tr, int modeIdx, int modeAccent) {
        this.telemetryPillW = 0;
        this.telemetryPillH = 0;
        int leftBound = l.spineRightX() + 26;
        int rightBound = topClusterLeftX - 10;
        if (rightBound - leftBound < 120) return;

        HypeConfig cfg = ConfigManager.get().config();
        String spec = switch (modeIdx) {
            case 1 -> {
                HypeConfig.SkyDifficulty d = cfg.parkour.skyDifficulty != null ? cfg.parkour.skyDifficulty : HypeConfig.SkyDifficulty.NORMAL;
                yield "SKY PARKUR • " + d.label(tr) + " • " + cfg.parkour.skySteps;
            }
            case 2 -> HypeText.tr("SPİRAL KULE • 8 CP", "SPIRAL TOWER • 8 CP");
            default -> {
                HypeConfig.PitStadiumTheme st = cfg.pit.stadiumTheme != null ? cfg.pit.stadiumTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
                yield "TNT STADYUM • " + st.label(tr);
            }
        };
        int pillW = this.textRenderer.getWidth(spec) + 22;
        if (pillW > rightBound - leftBound) return;
        int px = leftBound + (rightBound - leftBound - pillW) / 2;
        int py = l.topPillY() + 1;
        this.telemetryPillX = px;
        this.telemetryPillY = py;
        this.telemetryPillW = pillW;
        this.telemetryPillH = 15;
        boolean hov = mouseX >= px && mouseX <= px + pillW && mouseY >= py && mouseY <= py + 15;
        HypeUiTheme.drawChamferedRect(ctx, px, py, pillW, 15, 2, hov ? 0xE6181A24 : 0xCC0E1017);
        HypeUiTheme.drawChamferedBorder(ctx, px, py, pillW, 15, 2, hov ? modeAccent : HypeUiTheme.withAlpha(modeAccent, 0.72f));
        HypeUiTheme.drawStatusDot(ctx, px + 6, py + 5, modeAccent, true);
        ctx.drawText(this.textRenderer, spec, px + 14, py + 4, hov ? 0xFFF8F8FA : HypeUiTheme.textPrimary(), false);
    }

    private void cycleStageTelemetrySpec(double mx, double my) {
        HypeConfig cfg = ConfigManager.get().config();
        int modeIdx = activeModeIndex();
        if (modeIdx == 0) {
            HypeConfig.PitStadiumTheme next = TitleScreenStudioHelper.nextStadiumTheme(cfg.pit.stadiumTheme);
            cfg.pit.stadiumTheme = next;
            ConfigManager.get().saveConfig();
            HypePixelParticles.spawnRadialRing(HypePixelParticles.CHANNEL_UI, mx, my, 18, HypeUiTheme.accentLive(), 8,
                new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentWarn()}, 0.45);
            showToast(HypeText.tr("Stadyum: ", "Stadium: ") + next.label(HypeText.isTurkish()), HypeUiTheme.accentLive());
        } else if (modeIdx == 1) {
            HypeConfig.SkyDifficulty next = TitleScreenStudioHelper.nextSkyDifficulty(cfg.parkour.skyDifficulty);
            cfg.parkour.skyDifficulty = next;
            ConfigManager.get().saveConfig();
            HypePixelParticles.spawnRadialRing(HypePixelParticles.CHANNEL_UI, mx, my, 18, 0xFF56AED4, 8,
                new int[]{0xFF56AED4, HypeUiTheme.accentPositive()}, 0.45);
            showToast(HypeText.tr("Zorluk: ", "Difficulty: ") + next.label(HypeText.isTurkish()), 0xFF56AED4);
        } else {
            openStudioSettings(HypeSettingsScreen.Tab.PARKOUR);
        }
    }

    private void renderHoveredTooltips(DrawContext ctx, StageLayout l, int mouseX, int mouseY) {
        if (mouseX >= l.spineX() && mouseX <= l.spineX() + l.spineW()
            && mouseY >= l.ctaY() && mouseY <= l.ctaY() + l.ctaH()) {
            String tip = recentWorld != null
                ? HypeText.tr("Son stüdyo dünyasını tek tıkla başlat (Enter)", "Launch latest studio world in one click (Enter)")
                : HypeText.tr("Yeni Void stüdyo dünyası oluştur (Enter)", "Create a new Void studio world (Enter)");
            HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), HypeUiTheme.accentPositive());
            return;
        }
        if (telemetryPillW > 0 && telemetryPillH > 0
            && mouseX >= telemetryPillX && mouseX <= telemetryPillX + telemetryPillW
            && mouseY >= telemetryPillY && mouseY <= telemetryPillY + telemetryPillH) {
            String tip = switch (activeModeIndex()) {
                case 1 -> HypeText.tr("Tıkla: Sky Parkur zorluğunu değiştir", "Click: cycle Sky Parkour difficulty");
                case 2 -> HypeText.tr("Tıkla: Parkur ayarlarını aç", "Click: open Parkour settings");
                default -> HypeText.tr("Tıkla: Stadyum temasını değiştir", "Click: cycle TNT stadium theme");
            };
            HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), activeModeAccent());
            return;
        }
        if (liveDrawerOpen) {
            for (ConfigChipRect chip : drawerChips) {
                if (mouseX >= chip.x() && mouseX <= chip.x() + chip.w()
                    && mouseY >= chip.y() && mouseY <= chip.y() + chip.h()) {
                    HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(chip.tip()), chip.accent());
                    return;
                }
            }
        }
        for (StudioSpineNavButton sBtn : spineNavButtons) {
            String tip = sBtn.getTooltipText();
            if (sBtn.visible && sBtn.isMouseOver(mouseX, mouseY) && tip != null && !tip.isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), HypeUiTheme.accentWarn());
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
        if (l.avatarScale() > 0 && avatarStage.isHovered(mouseX, mouseY)) {
            HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height,
                List.of(HypeText.tr("Canlı operatör — zıplatmak için tıkla!", "Live operator — click to emote!")), activeModeAccent());
        }
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        return tr.trimToWidth(s, Math.max(8, maxW - 6)) + "..";
    }
}
