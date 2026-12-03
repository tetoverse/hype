package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.world.HypeWorldState;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelSummary;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Custom pixel-studio Worlds Hub replacing vanilla SelectWorldScreen when studio menus
 * and license activation are active. Provides quick-launch studio mode presets, category filters,
 * search, clickable pinning, 2x2 per-world telemetry, inline rename, ZIP backup, and safe delete.
 */
public class HypeWorldsScreen extends Screen {
    private static final Identifier ICON_TNT = Identifier.of("hype", "textures/gui/icons/tnt.png");
    private static final Identifier ICON_FLAG = Identifier.of("hype", "textures/gui/icons/flag.png");
    private static final Identifier ICON_BOLT = Identifier.of("hype", "textures/gui/icons/bolt.png");
    private static final Identifier ICON_CLOCK = Identifier.of("hype", "textures/gui/icons/clock.png");

    private static volatile WeakReference<SelectWorldScreen> bypassedVanillaScreen = new WeakReference<>(null);

    private record WorldEntryData(
        LevelSummary summary,
        Optional<HypeWorldState> meta,
        boolean pinned
    ) {
        String folderName() {
            return summary.getName();
        }

        String displayName() {
            String d = summary.getDisplayName();
            return (d == null || d.isBlank()) ? summary.getName() : d;
        }
    }

    private record CardRect(int index, int x, int y, int w, int h, int pinX, int pinY) {}
    private record QuickLaunchRect(int x, int y, int w, int h, GameModeType mode, HypeConfig.ParkourMapType parkourType, String title, String sub, int accent, Identifier icon, String tip) {}

    private final Screen parent;
    public enum WorldSort {
        RECENT("Son", "Recent"),
        NAME("A-Z", "A-Z"),
        MODE("Mod", "Mode");

        private final String tr;
        private final String en;

        WorldSort(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean turkish) {
            return turkish ? tr : en;
        }

        public WorldSort next() {
            WorldSort[] all = values();
            return all[(this.ordinal() + 1) % all.length];
        }
    }

    private final List<FlatButton> trackedButtons = new ArrayList<>();
    private final Map<HypeWorldListBadgeHelper.WorldFilter, FlatButton> filterButtons = new java.util.EnumMap<>(HypeWorldListBadgeHelper.WorldFilter.class);
    private final List<CardRect> cardRects = new ArrayList<>();
    private final List<QuickLaunchRect> quickRects = new ArrayList<>();
    private final Map<String, WorldIcon> worldIcons = new HashMap<>();

    private volatile boolean loadingWorlds = true;
    private volatile List<WorldEntryData> allWorlds = List.of();
    private List<WorldEntryData> filteredWorlds = List.of();
    private String selectedFolder = "";

    private HypeWorldListBadgeHelper.WorldFilter activeFilter = HypeWorldListBadgeHelper.WorldFilter.ALL;
    private WorldSort activeSort = WorldSort.RECENT;
    private String searchQuery = "";
    private StudioTextField searchBox;
    private StudioTextField renameBox;
    private boolean renameMode = false;

    private int scrollY = 0;
    private float smoothScrollY = 0f;
    private int lastMaxScroll = 0;
    private int lastViewH = 120;
    private int lastTotalH = 120;
    private int listX, listY, listW, listH;
    private boolean draggingScrollbar = false;

    private String lastClickedFolder = "";
    private long lastClickMs = 0L;
    private String deleteConfirmFolder = "";
    private long deleteConfirmUntilMs = 0L;

    private String toastMsg = "";
    private int toastColor = 0;
    private long toastUntilMs = 0L;

    private float filterRailX = -1f;
    private float filterRailW = 0f;
    private long lastFrameNs = 0L;
    private long lastAmbientMs = 0L;

    private int headerH;
    private int quickY, quickH;
    private boolean showQuickStrip;
    private int filterY;
    private int panelX, panelW;
    private int wsY, wsH;
    private int insX, insW;

    public HypeWorldsScreen(Screen parent) {
        super(Text.literal("hype studio worlds"));
        this.parent = parent;
    }

    public static boolean tryRedirectFromVanilla(SelectWorldScreen vanilla, Screen parent) {
        if (vanilla != null && bypassedVanillaScreen.get() == vanilla) {
            return false;
        }
        if (!TitleScreenStudioHelper.isCustomThemeEnabled() || !LicenseManager.isActivated()) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) {
            return false;
        }
        mc.setScreen(new HypeWorldsScreen(parent));
        return true;
    }

    public static int[] computeWorkspaceBounds(int width, int height) {
        int panelW = Math.min(720, Math.max(260, width - 16));
        int panelX = Math.max(4, (width - panelW) / 2);
        int gap = 8;
        int listW = Math.max(120, Math.min(panelW - gap - 110, Math.round((panelW - gap) * 0.55f)));
        int listX = panelX;
        int insX = listX + listW + gap;
        int insW = Math.max(100, panelX + panelW - insX);
        return new int[]{panelX, panelW, listX, listW, insX, insW};
    }

    @Override
    protected void init() {
        trackedButtons.clear();
        quickRects.clear();
        String prevSearch = searchBox != null ? searchBox.getText() : searchQuery;
        String prevRename = renameBox != null ? renameBox.getText() : "";
        boolean tr = HypeText.isTurkish();

        int[] wb = computeWorkspaceBounds(this.width, this.height);
        this.panelX = wb[0];
        this.panelW = wb[1];
        this.listX = wb[2];
        this.listW = wb[3];
        this.insX = wb[4];
        this.insW = wb[5];

        this.headerH = 30;
        this.showQuickStrip = this.height >= 225;
        this.quickY = 35;
        this.quickH = 28;
        this.filterY = showQuickStrip ? (quickY + quickH + 6) : 35;
        this.wsY = filterY + 24;
        int footerH = 22;
        this.wsH = Math.max(96, this.height - footerH - wsY - 4);
        this.listY = wsY;
        this.listH = wsH;

        // Header toolbar buttons
        int backW = 46;
        int vanillaW = 70;
        int settingsW = 58;
        int btnY = 5;
        int rx = this.width - 8;

        rx -= backW;
        addTrackedButton(new FlatButton(rx, btnY, backW, 20, Text.literal(HypeText.tr("Geri", "Back")), this::close)
            .tooltip(HypeText.tr("Ana menüye dön (ESC)", "Return to Title Screen (ESC)")));

        rx -= (vanillaW + 4);
        addTrackedButton(new FlatButton(rx, btnY, vanillaW, 20, Text.literal(HypeText.tr("Klasik Liste", "Vanilla List")), () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) {
                SelectWorldScreen vanilla = new SelectWorldScreen(parent);
                bypassedVanillaScreen = new WeakReference<>(vanilla);
                mc.setScreen(vanilla);
            }
        }).tooltip(HypeText.tr("Klasik Minecraft dünya ekranını aç", "Open classic vanilla world selector")));

        rx -= (settingsW + 4);
        addTrackedButton(new FlatButton(rx, btnY, settingsW, 20, Text.literal(HypeText.tr("Ayarlar", "Settings")), () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && LicenseManager.isActivated()) {
                mc.setScreen(new HypeSettingsScreen(this, false));
            }
        }).accent(HypeUiTheme.accentWarn())
          .tooltip(HypeText.tr("hype Stüdyo Ayarları", "Open hype Studio Settings")));

        // Quick-launch preset cards
        if (showQuickStrip) {
            int gap = 6;
            int qw = (panelW - gap * 2) / 3;
            quickRects.add(new QuickLaunchRect(
                panelX, quickY, qw, quickH,
                GameModeType.PIT_TNT, null,
                HypeText.tr("+ TNT Çukuru", "+ TNT Pit"),
                HypeText.tr("4 Stadyum • MVP • Kalkan", "4 Stadiums • MVP • Shield"),
                HypeUiTheme.accentLive(), ICON_TNT,
                HypeText.tr("Yeni Void TNT Çukuru stüdyosu kur", "Create a new Void TNT Pit studio world")
            ));
            quickRects.add(new QuickLaunchRect(
                panelX + qw + gap, quickY, qw, quickH,
                GameModeType.PARKOUR, HypeConfig.ParkourMapType.SKY,
                HypeText.tr("+ Sky Parkur", "+ Sky Parkour"),
                HypeText.tr("60 Ada • 4 Biyom • Slime", "60 Islands • 4 Biomes • Slime"),
                0xFF56AED4, ICON_FLAG,
                HypeText.tr("Yeni 4 biyomlu Sky Parkur dünyası kur", "Create a new 4-biome Sky Parkour world")
            ));
            quickRects.add(new QuickLaunchRect(
                panelX + (qw + gap) * 2, quickY, panelW - (qw + gap) * 2, quickH,
                GameModeType.NONE, null,
                HypeText.tr("+ Boş / Özel", "+ Free / Custom"),
                HypeText.tr("Void • Spiral • Özel", "Void • Spiral • Custom"),
                HypeUiTheme.accentWarn(), ICON_BOLT,
                HypeText.tr("Spiral veya boş stüdyo dünyası kur", "Create Spiral Parkour or Free Studio world")
            ));
        }

        // Filter row + search + sort + refresh
        int refW = 42;
        int sortW = 36;
        int searchW = Math.max(76, Math.min(148, panelW / 5));
        int filterMaxX = panelX + panelW - searchW - sortW - refW - 12;
        int fx = panelX;
        HypeWorldListBadgeHelper.WorldFilter[] filters = HypeWorldListBadgeHelper.WorldFilter.values();
        int availFilterW = Math.max(120, filterMaxX - panelX);
        int perFilterW = Math.max(38, (availFilterW - (filters.length - 1) * 3) / filters.length);
        filterButtons.clear();
        for (HypeWorldListBadgeHelper.WorldFilter wf : filters) {
            String lbl = trim(this.textRenderer, wf.label(tr), perFilterW - 6);
            int bw = Math.min(perFilterW, Math.max(36, this.textRenderer.getWidth(lbl) + 10));
            if (fx + bw > filterMaxX) break;
            final HypeWorldListBadgeHelper.WorldFilter chosen = wf;
            FlatButton fb = new FlatButton(fx, filterY, bw, 18, Text.literal(lbl), () -> {
                this.activeFilter = chosen;
                this.scrollY = 0;
                applyFilterAndSelection();
            }, () -> activeFilter == chosen)
                .accent(filterAccent(wf))
                .tooltip(HypeText.tr("Filtre: ", "Filter: ") + wf.label(tr));
            addTrackedButton(fb);
            filterButtons.put(wf, fb);
            fx += bw + 3;
        }

        int sx = panelX + panelW - searchW - sortW - refW - 8;
        searchBox = new StudioTextField(this.textRenderer, sx, filterY, searchW, 18, Text.empty())
            .focusAccent(HypeUiTheme.accentWarn());
        searchBox.setMaxLength(40);
        searchBox.setText(prevSearch);
        searchBox.setPlaceholder(Text.literal(HypeText.tr("Dünya ara...", "Search worlds...")));
        searchBox.setChangedListener(txt -> {
            this.searchQuery = txt == null ? "" : txt;
            this.scrollY = 0;
            this.smoothScrollY = 0f;
            applyFilterAndSelection();
        });
        addDrawableChild(searchBox);

        addTrackedButton(new FlatButton(panelX + panelW - sortW - refW - 4, filterY, sortW, 18,
            Text.literal(activeSort.label(tr)), () -> {
                this.activeSort = this.activeSort.next();
                this.scrollY = 0;
                this.smoothScrollY = 0f;
                sortWorldEntries(allWorlds, this.activeSort);
                applyFilterAndSelection();
                showToast(HypeText.tr("Sıralama: ", "Sort: ") + this.activeSort.label(HypeText.isTurkish()), HypeUiTheme.accentWarn());
                clearAndInit();
            }).accent(HypeUiTheme.accentWarn())
              .tooltip(HypeText.tr("Dünyaları sırala (Son / A-Z / Mod)", "Cycle world sort order (Recent / A-Z / Mode)")));

        addTrackedButton(new FlatButton(panelX + panelW - refW, filterY, refW, 18,
            Text.literal(HypeText.tr("Yenile", "Refresh")), () -> reloadWorldsAsync(true))
            .tooltip(HypeText.tr("Kayıtlı dünyaları yeniden tara", "Rescan saved worlds folder")));

        // Inspector right-pane action buttons
        int pad = 8;
        int ax = insX + pad;
        int aw = insW - pad * 2;
        int utilH = 18;
        int utilY2 = wsY + wsH - utilH - 6;
        int utilY1 = utilY2 - utilH - 4;
        int playY = utilY1 - 24;
        int halfW = (aw - 4) / 2;

        if (renameMode) {
            renameBox = new StudioTextField(this.textRenderer, ax, playY - 2, aw, 18, Text.empty())
                .focusAccent(HypeUiTheme.accentWarn());
            renameBox.setMaxLength(48);
            WorldEntryData sel = getSelectedWorld();
            renameBox.setText(!prevRename.isEmpty() ? prevRename : (sel != null ? sel.displayName() : ""));
            addDrawableChild(renameBox);
            setInitialFocus(renameBox);

            addTrackedButton(new FlatButton(ax, utilY1, halfW, utilH,
                Text.literal(HypeText.tr("Kaydet", "Save")), this::commitInlineRename)
                .accent(HypeUiTheme.accentPositive())
                .tooltip(HypeText.tr("Yeni dünya adını kaydet (Enter)", "Save new world name (Enter)")));
            addTrackedButton(new FlatButton(ax + halfW + 4, utilY1, aw - halfW - 4, utilH,
                Text.literal(HypeText.get("common.cancel")), () -> {
                    renameMode = false;
                    clearAndInit();
                }).tooltip(HypeText.tr("Yeniden adlandırmayı iptal et (ESC)", "Cancel rename (ESC)")));
        } else {
            addTrackedButton(new FlatButton(ax, playY, aw, 20,
                Text.literal(HypeText.tr(">> DÜNYAYA GİR", ">> PLAY WORLD")), this::launchSelectedWorld)
                .accent(HypeUiTheme.accentPositive())
                .tooltip(HypeText.tr("Seçili dünyayı başlat (Enter / Çift Tık)", "Launch selected world (Enter / Double-Click)")));

            addTrackedButton(new FlatButton(ax, utilY1, halfW, utilH,
                Text.literal(HypeText.tr("Adlandır", "Rename")), () -> {
                    if (getSelectedWorld() == null) return;
                    renameMode = true;
                    clearAndInit();
                }).tooltip(HypeText.tr("Dünya adını satır içi düzenle", "Rename selected world inline")));

            addTrackedButton(new FlatButton(ax + halfW + 4, utilY1, aw - halfW - 4, utilH,
                Text.literal(HypeText.tr("Yedekle", "Backup")), this::backupSelectedWorld)
                .accent(0xFF56AED4)
                .tooltip(HypeText.tr("Dünyanın ZIP yedeğini oluştur", "Create ZIP backup in saves/backups")));

            addTrackedButton(new FlatButton(ax, utilY2, halfW, utilH,
                Text.literal(HypeText.tr("Klasör", "Folder")), this::openSelectedWorldFolder)
                .tooltip(HypeText.tr("Dünya kayıt klasörünü aç", "Open world save directory")));

            addTrackedButton(new FlatButton(ax + halfW + 4, utilY2, aw - halfW - 4, utilH,
                Text.literal(HypeText.tr("Sil", "Delete")), this::handleDeleteClick)
                .accent(HypeUiTheme.accentLive())
                .tooltip(HypeText.tr("Çift tık onayıyla dünyayı sil", "Double-click to permanently delete world")));
        }

        if (allWorlds.isEmpty()) {
            reloadWorldsAsync(false);
        } else {
            applyFilterAndSelection();
        }
    }

    private void addTrackedButton(FlatButton btn) {
        addDrawableChild(btn);
        trackedButtons.add(btn);
    }

    private void reloadWorldsAsync(boolean notify) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) return;
        this.loadingWorlds = true;
        HypeWorldListBadgeHelper.invalidateCache();
        LevelStorage storage = mc.getLevelStorage();
        Path savesDir = storage.getSavesDirectory();

        CompletableFuture.runAsync(() -> {
            try {
                LevelStorage.LevelList list = storage.getLevelList();
                storage.loadSummaries(list).whenComplete((summaries, err) -> mc.execute(() -> {
                    this.loadingWorlds = false;
                    if (err != null || summaries == null) {
                        showToast(HypeText.tr("Dünyalar okunamadı", "Failed loading worlds"), HypeUiTheme.accentLive());
                        return;
                    }
                    List<WorldEntryData> next = new ArrayList<>(summaries.size());
                    for (LevelSummary sum : summaries) {
                        if (sum == null) continue;
                        Optional<HypeWorldState> meta = HypeWorldListBadgeHelper.readWorldMetaSync(savesDir.resolve(sum.getName()));
                        boolean pinned = HypeWorldListBadgeHelper.isWorldPinned(sum.getName(), meta);
                        next.add(new WorldEntryData(sum, meta, pinned));
                    }
                    sortWorldEntries(next, activeSort);
                    this.allWorlds = next;
                    applyFilterAndSelection();
                    if (notify) {
                        showToast(HypeText.tr(next.size() + " dünya yüklendi", "Loaded " + next.size() + " worlds"), HypeUiTheme.accentPositive());
                    }
                }));
            } catch (Exception e) {
                mc.execute(() -> {
                    this.loadingWorlds = false;
                    showToast(HypeText.tr("Kayıt klasörü hatası", "World storage error"), HypeUiTheme.accentLive());
                });
            }
        });
    }

    private static void sortWorldEntries(List<WorldEntryData> list, WorldSort sort) {
        if (list == null || list.isEmpty()) return;
        list.sort(Comparator
            .comparing((WorldEntryData d) -> d.pinned() ? 0 : 1)
            .thenComparing((WorldEntryData a, WorldEntryData b) -> {
                if (sort == WorldSort.NAME) {
                    return a.displayName().compareToIgnoreCase(b.displayName());
                }
                if (sort == WorldSort.MODE) {
                    int mCmp = Integer.compare(modeSortRank(a.meta().orElse(null)), modeSortRank(b.meta().orElse(null)));
                    if (mCmp != 0) return mCmp;
                }
                return Long.compare(b.summary().getLastPlayed(), a.summary().getLastPlayed());
            })
            .thenComparing(d -> d.displayName().toLowerCase(Locale.ROOT)));
    }

    private static int modeSortRank(HypeWorldState st) {
        if (st == null || st.mode == null) return 3;
        if (st.mode == GameModeType.PIT_TNT) return 0;
        if (st.mode == GameModeType.PARKOUR) {
            return st.parkourMapType == HypeConfig.ParkourMapType.SPIRAL ? 2 : 1;
        }
        return 3;
    }

    private void applyFilterAndSelection() {
        sortWorldEntries(allWorlds, activeSort);
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        boolean tr = HypeText.isTurkish();
        List<WorldEntryData> out = new ArrayList<>();
        for (WorldEntryData w : allWorlds) {
            if (!HypeWorldListBadgeHelper.matchesCategory(w.meta(), activeFilter, w.pinned())) {
                continue;
            }
            if (!q.isEmpty()) {
                String badge = HypeWorldListBadgeHelper.modeBadgeLabel(w.meta(), tr).toLowerCase(Locale.ROOT);
                if (!w.displayName().toLowerCase(Locale.ROOT).contains(q)
                    && !w.folderName().toLowerCase(Locale.ROOT).contains(q)
                    && !badge.contains(q)) {
                    continue;
                }
            }
            out.add(w);
        }
        this.filteredWorlds = out;
        if (out.isEmpty()) {
            this.selectedFolder = "";
        } else if (getSelectedWorld() == null) {
            this.selectedFolder = out.get(0).folderName();
        }
    }

    private WorldEntryData getSelectedWorld() {
        if (selectedFolder == null || selectedFolder.isEmpty()) return null;
        for (WorldEntryData w : filteredWorlds) {
            if (w.folderName().equals(selectedFolder)) return w;
        }
        return null;
    }

    private void selectWorld(WorldEntryData target, boolean playBurst) {
        if (target == null) return;
        boolean changed = !target.folderName().equals(selectedFolder);
        this.selectedFolder = target.folderName();
        this.deleteConfirmFolder = "";
        if (renameMode) {
            renameMode = false;
            clearAndInit();
        }
        if (changed && playBurst) {
            int col = HypeWorldListBadgeHelper.modeAccentColor(target.meta());
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI,
                insX + insW * 0.5, wsY + 26, 20, col, 6,
                new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.45
            );
        }
    }

    private void launchSelectedWorld() {
        WorldEntryData sel = getSelectedWorld();
        if (sel == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        if (sel.summary().isUnavailable() || sel.summary().isLocked()) {
            showToast(HypeText.tr("Dünya kilitli veya kullanılamıyor", "World locked or unavailable"), HypeUiTheme.accentLive());
            return;
        }
        mc.createIntegratedServerLoader().start(sel.folderName(), () -> mc.setScreen(this));
    }

    private void commitInlineRename() {
        WorldEntryData sel = getSelectedWorld();
        if (sel == null || renameBox == null) return;
        String nextName = renameBox.getText() == null ? "" : renameBox.getText().trim();
        if (nextName.isBlank()) {
            showToast(HypeText.tr("Dünya adı boş olamaz", "World name cannot be empty"), HypeUiTheme.accentLive());
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) return;
        try (LevelStorage.Session session = mc.getLevelStorage().createSessionWithoutSymlinkCheck(sel.folderName())) {
            session.save(nextName);
            renameMode = false;
            showToast(HypeText.tr("Ad güncellendi: " + nextName, "Renamed: " + nextName), HypeUiTheme.accentPositive());
            reloadWorldsAsync(false);
            clearAndInit();
        } catch (Exception e) {
            HypeMod.LOGGER.warn("Failed renaming world {}", sel.folderName(), e);
            showToast(HypeText.tr("Adlandırma başarısız", "Rename failed"), HypeUiTheme.accentLive());
        }
    }

    private void backupSelectedWorld() {
        WorldEntryData sel = getSelectedWorld();
        if (sel == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) return;
        String folder = sel.folderName();
        CompletableFuture.runAsync(() -> {
            try (LevelStorage.Session session = mc.getLevelStorage().createSessionWithoutSymlinkCheck(folder)) {
                long bytes = session.createBackup();
                long mb = Math.max(1L, Math.round(bytes / (1024.0 * 1024.0)));
                mc.execute(() -> showToast(HypeText.tr("Yedek alındı (~" + mb + " MB)", "Backup saved (~" + mb + " MB)"), HypeUiTheme.accentPositive()));
            } catch (Exception e) {
                HypeMod.LOGGER.warn("Failed backing up world {}", folder, e);
                mc.execute(() -> showToast(HypeText.tr("Yedekleme başarısız", "Backup failed"), HypeUiTheme.accentLive()));
            }
        });
    }

    private void openSelectedWorldFolder() {
        WorldEntryData sel = getSelectedWorld();
        if (sel == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) return;
        Path dir = mc.getLevelStorage().getSavesDirectory().resolve(sel.folderName());
        if (Files.isDirectory(dir)) {
            Util.getOperatingSystem().open(dir);
            showToast(HypeText.tr("Klasör açıldı", "Opened world folder"), HypeUiTheme.accentWarn());
        }
    }

    private void handleDeleteClick() {
        WorldEntryData sel = getSelectedWorld();
        if (sel == null) return;
        long now = System.currentTimeMillis();
        if (sel.folderName().equals(deleteConfirmFolder) && now < deleteConfirmUntilMs) {
            deleteConfirmFolder = "";
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.getLevelStorage() == null) return;
            try (LevelStorage.Session session = mc.getLevelStorage().createSessionWithoutSymlinkCheck(sel.folderName())) {
                session.deleteSessionLock();
                WorldIcon oldIcon = worldIcons.remove(sel.folderName());
                if (oldIcon != null) {
                    oldIcon.close();
                }
                var pinned = ConfigManager.get().config().system.pinnedWorldFolders;
                if (pinned != null && pinned.remove(sel.folderName())) {
                    ConfigManager.get().saveConfig();
                }
                showToast(HypeText.tr("Dünya silindi", "World deleted"), HypeUiTheme.accentLive());
                selectedFolder = "";
                reloadWorldsAsync(false);
            } catch (Exception e) {
                HypeMod.LOGGER.warn("Failed deleting world {}", sel.folderName(), e);
                showToast(HypeText.tr("Silme başarısız", "Delete failed"), HypeUiTheme.accentLive());
            }
        } else {
            deleteConfirmFolder = sel.folderName();
            deleteConfirmUntilMs = now + 3500L;
            showToast(HypeText.tr("Silmek için tekrar Sil'e bas!", "Click Delete again to confirm!"), HypeUiTheme.accentLive());
        }
    }

    private void showToast(String msg, int color) {
        this.toastMsg = msg == null ? "" : msg;
        this.toastColor = color;
        this.toastUntilMs = System.currentTimeMillis() + 2600L;
    }

    private Identifier getOrLoadThumbnail(WorldEntryData entry) {
        if (entry == null) return null;
        String folder = entry.folderName();
        if (worldIcons.containsKey(folder)) {
            WorldIcon existing = worldIcons.get(folder);
            return existing != null ? existing.getTextureId() : null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        Path iconPath = entry.summary().getIconPath();
        if (mc == null || iconPath == null || !Files.isRegularFile(iconPath)) {
            worldIcons.put(folder, null);
            return null;
        }
        NativeImage img = null;
        WorldIcon icon = null;
        boolean loaded = false;
        try (InputStream is = Files.newInputStream(iconPath)) {
            img = NativeImage.read(is);
            icon = WorldIcon.forWorld(mc.getTextureManager(), folder);
            icon.load(img);
            loaded = true;
            worldIcons.put(folder, icon);
            return icon.getTextureId();
        } catch (Exception ignored) {
            if (icon != null) {
                icon.close();
            } else if (!loaded && img != null) {
                img.close();
            }
            worldIcons.put(folder, null);
            return null;
        }
    }

    @Override
    public void removed() {
        for (WorldIcon icon : worldIcons.values()) {
            if (icon != null) {
                icon.close();
            }
        }
        worldIcons.clear();
        super.removed();
    }

    @Override
    public void close() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.setScreen(parent);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (renameMode) {
                renameMode = false;
                clearAndInit();
                return true;
            }
            close();
            return true;
        }
        if (renameMode && renameBox != null && renameBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitInlineRename();
                return true;
            }
            if (renameBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
            moveSelection(keyCode == GLFW.GLFW_KEY_UP ? -1 : 1);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !filteredWorlds.isEmpty()) {
            launchSelectedWorld();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void moveSelection(int delta) {
        if (filteredWorlds.isEmpty()) return;
        int cur = 0;
        for (int i = 0; i < filteredWorlds.size(); i++) {
            if (filteredWorlds.get(i).folderName().equals(selectedFolder)) {
                cur = i;
                break;
            }
        }
        int next = Math.max(0, Math.min(filteredWorlds.size() - 1, cur + delta));
        selectWorld(filteredWorlds.get(next), true);
        int cardTop = next * 49;
        int cardBot = cardTop + 44;
        if (cardTop < scrollY) {
            scrollY = cardTop;
        } else if (cardBot > scrollY + lastViewH) {
            scrollY = Math.max(0, cardBot - lastViewH);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            int next = scrollY - (int) Math.round(verticalAmount * 24.0);
            scrollY = Math.max(0, Math.min(Math.max(0, lastMaxScroll), next));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (QuickLaunchRect qr : quickRects) {
                if (mouseX >= qr.x() && mouseX <= qr.x() + qr.w() && mouseY >= qr.y() && mouseY <= qr.y() + qr.h()) {
                    HypePixelParticles.spawnRadialRing(
                        HypePixelParticles.CHANNEL_UI,
                        mouseX, mouseY, 16, qr.accent(), 8,
                        new int[]{qr.accent(), HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.45
                    );
                    HypeWorldCreatorUi.openWithPreset(MinecraftClient.getInstance(), this, qr.mode(), qr.parkourType());
                    return true;
                }
            }
            if (lastMaxScroll > 0) {
                int barX = listX + listW - 8;
                if (mouseX >= barX - 2 && mouseX <= barX + 7 && mouseY >= listY + 4 && mouseY <= listY + listH - 4) {
                    draggingScrollbar = true;
                    updateScrollFromMouse(mouseY);
                    return true;
                }
            }
            if (mouseX >= listX + 4 && mouseX <= listX + listW - 10 && mouseY >= listY + 4 && mouseY <= listY + listH - 4) {
                for (CardRect cr : cardRects) {
                    if (mouseX >= cr.x() && mouseX <= cr.x() + cr.w() && mouseY >= cr.y() && mouseY <= cr.y() + cr.h()) {
                        WorldEntryData entry = filteredWorlds.get(cr.index());
                        if (mouseX >= cr.pinX() - 3 && mouseX <= cr.pinX() + 11 && mouseY >= cr.pinY() - 3 && mouseY <= cr.pinY() + 11) {
                            boolean nowPinned = HypeWorldListBadgeHelper.toggleWorldPin(entry.folderName());
                            HypePixelParticles.spawnBurst(
                                HypePixelParticles.CHANNEL_UI, cr.pinX() + 3, cr.pinY() + 3, 8,
                                new int[]{0xFFD4A338, HypeUiTheme.textPrimary()}, 16.0, 44.0, 20.0, 0.55,
                                HypePixelParticles.Shape.STAR
                            );
                            List<WorldEntryData> updated = new ArrayList<>(allWorlds.size());
                            for (WorldEntryData w : allWorlds) {
                                boolean p = w.folderName().equals(entry.folderName()) ? nowPinned : w.pinned();
                                updated.add(new WorldEntryData(w.summary(), w.meta(), p));
                            }
                            sortWorldEntries(updated, activeSort);
                            allWorlds = updated;
                            applyFilterAndSelection();
                            showToast(nowPinned ? HypeText.tr("Üste sabitlendi", "Pinned to top") : HypeText.tr("Sabit kaldırıldı", "Unpinned"), HypeUiTheme.accentWarn());
                            return true;
                        }
                        long now = System.currentTimeMillis();
                        boolean doubleClick = entry.folderName().equals(lastClickedFolder) && (now - lastClickMs) < 350L;
                        lastClickedFolder = entry.folderName();
                        lastClickMs = now;
                        selectWorld(entry, true);
                        if (doubleClick) {
                            launchSelectedWorld();
                        }
                        return true;
                    }
                }
            }
        }
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        boolean clickedSearch = searchBox != null && searchBox.isMouseOver(mouseX, mouseY);
        boolean clickedRename = renameBox != null && renameBox.isMouseOver(mouseX, mouseY);
        if (!clickedSearch && !clickedRename && getFocused() instanceof StudioTextField) {
            setFocused(null);
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingScrollbar && button == 0) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double my) {
        int trackTop = listY + 6;
        int trackH = Math.max(12, listH - 12);
        if (lastMaxScroll <= 0 || lastViewH <= 0) return;
        int thumbH = Math.max(16, (int) ((double) lastViewH * trackH / Math.max(1, lastTotalH)));
        int span = Math.max(1, trackH - thumbH);
        double norm = Math.max(0.0, Math.min(1.0, (my - trackTop - thumbH * 0.5) / span));
        scrollY = Math.max(0, Math.min(lastMaxScroll, (int) Math.round(norm * lastMaxScroll)));
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Rendered explicitly with crisp matte pixel studio backdrop (no vanilla blur).
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        long nowNs = System.nanoTime();
        double dt = lastFrameNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastFrameNs) / 1_000_000_000.0));
        lastFrameNs = nowNs;
        boolean tr = HypeText.isTurkish();

        // Living mode-and-theme-reactive stepped pixel sky + starfield + corner brackets
        WorldEntryData sel = getSelectedWorld();
        int selAccent = sel != null ? HypeWorldListBadgeHelper.modeAccentColor(sel.meta()) : HypeUiTheme.accentWarn();
        int themeBg = HypeUiTheme.bg();
        int tint = (selAccent & 0x00FFFFFF);
        int topSky = mixWorldsRgb(themeBg, 0xFF0A0B11, 0.50f);
        int midSky = mixWorldsRgb(themeBg, 0xFF000000 | tint, 0.14f);
        int lowSky = mixWorldsRgb(HypeUiTheme.panel(), 0xFF000000 | tint, 0.10f);
        HypeUiTheme.drawPixelSkyBands(ctx, 0, headerH, this.width, Math.max(40, this.height - headerH - 20), new int[]{topSky, midSky, lowSky});
        for (int i = 0; i < 28; i++) {
            int sx = ((i * 211 + 47) * this.width) >> 10;
            int sy = headerH + 6 + (((i * 157 + 23) * Math.max(40, this.height - headerH - 36)) >> 10);
            if (sx >= 4 && sx < this.width - 4 && sy < this.height - 26) {
                double tw = 0.40 + 0.60 * Math.sin(now / (440.0 + (i % 4) * 150.0) + i * 1.7);
                int col = HypeUiTheme.withAlpha((i % 5 == 0) ? selAccent : 0xFFBBC4D8, (float) (0.22 + tw * 0.45));
                ctx.fill(sx, sy, sx + 1, sy + 1, col);
            }
        }
        int markCol = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.78f);
        ctx.fill(8, headerH + 5, 20, headerH + 6, markCol);
        ctx.fill(8, headerH + 5, 9, headerH + 17, markCol);
        ctx.fill(this.width - 20, headerH + 5, this.width - 8, headerH + 6, markCol);
        ctx.fill(this.width - 9, headerH + 5, this.width - 8, headerH + 17, markCol);

        // Mode-reactive ambient pixel motes
        if (now - lastAmbientMs >= 260L) {
            lastAmbientMs = now;
            HypePixelParticles.spawnAmbientMotes(
                HypePixelParticles.CHANNEL_UI,
                this.width, this.height, 14,
                new int[]{selAccent, HypeUiTheme.border(), 0xFF68687A}
            );
        }

        // Top studio header strip (theme-reactive)
        ctx.fill(0, 0, this.width, headerH, HypeUiTheme.panel());
        ctx.fill(0, headerH - 1, this.width, headerH, HypeUiTheme.border());
        ctx.fill(0, 0, 3, headerH, HypeUiTheme.accentLive());
        HypeUiTheme.drawHeaderSweepGlint(ctx, 4, 2, this.width - 12, 12, now);
        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, 10, 9, false);

        int hx = 56;
        if (this.width >= 420) {
            hx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, 9,
                HypeText.tr("STÜDYO DÜNYALARI", "STUDIO WORLDS"), 0xFF1E1E28, HypeUiTheme.accentLive(), HypeUiTheme.textPrimary()) + 6;
            if (this.width >= 540) {
                String countTxt = allWorlds.size() + " " + HypeText.tr("DÜNYA", "WORLDS");
                HypeUiTheme.drawHexPill(ctx, this.textRenderer, hx, 9, countTxt, 0xFF181820, HypeUiTheme.border(), HypeUiTheme.textSecondary());
            }
        }

        // Quick-launch studio mode preset strip
        if (showQuickStrip) {
            renderQuickLaunchCards(ctx, mouseX, mouseY, now);
        }

        // Filter glide underline tracking active filter button
        renderFilterGlideRail(ctx, tr, dt);

        // Left scrollable world list card (with smooth inertia) + right inspector card (with animated mini-stage)
        renderWorldListPane(ctx, mouseX, mouseY, now, dt, tr);
        renderInspectorPane(ctx, now, tr, sel, selAccent);

        // Bottom studio footer (theme-reactive)
        int fy = this.height - 20;
        ctx.fill(0, fy, this.width, this.height, HypeUiTheme.bg());
        ctx.fill(0, fy, this.width, fy + 1, HypeUiTheme.border());
        int pinnedCount = 0;
        for (WorldEntryData w : allWorlds) {
            if (w.pinned()) pinnedCount++;
        }
        String footLeft = HypeText.tr(
            "Sabitli: " + pinnedCount + "  •  ↑↓ Seç • Enter Oyna • Çift Tık Başlat",
            "Pinned: " + pinnedCount + "  •  Up/Down Select • Enter Play • Double-Click"
        );
        ctx.drawText(this.textRenderer, trim(this.textRenderer, footLeft, this.width - 120), 10, fy + 6, HypeUiTheme.textSecondary(), false);
        String ver = "hype v" + HypeMod.MOD_VERSION;
        ctx.drawText(this.textRenderer, ver, this.width - this.textRenderer.getWidth(ver) - 10, fy + 6, 0xFF6E6E7E, false);

        super.render(ctx, mouseX, mouseY, delta);

        // Studio ribbon toast notification
        if (toastUntilMs > now && !toastMsg.isBlank()) {
            int tw = Math.min(this.width - 40, Math.max(150, this.textRenderer.getWidth(toastMsg) + 34));
            int tx = (this.width - tw) / 2;
            int ty = wsY + 4;
            int tc = toastColor != 0 ? toastColor : HypeUiTheme.accentWarn();
            HypeUiTheme.drawRibbonBanner(ctx, tx, ty, tw, 20, 6, 0xF2121218, tc, tc);
            int msgW = this.textRenderer.getWidth(toastMsg);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, toastMsg, tw - 24),
                tx + Math.max(12, (tw - msgW) / 2), ty + 6, HypeUiTheme.textPrimary(), false);
        }

        // Particles and tooltips drawn last above all UI chrome
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        renderHoveredTooltips(ctx, mouseX, mouseY);
    }

    private void renderQuickLaunchCards(DrawContext ctx, int mouseX, int mouseY, long now) {
        for (QuickLaunchRect qr : quickRects) {
            boolean hov = mouseX >= qr.x() && mouseX <= qr.x() + qr.w() && mouseY >= qr.y() && mouseY <= qr.y() + qr.h();
            int bg = hov ? 0xFF1F1F28 : 0xFF16161D;
            int bd = hov ? qr.accent() : HypeUiTheme.border();
            HypeUiTheme.drawStudioCard(ctx, qr.x(), qr.y(), qr.w(), qr.h(), bg, bd, qr.accent(), hov);
            if (hov) {
                HypeUiTheme.drawHeaderSweepGlint(ctx, qr.x() + 4, qr.y() + 1, qr.w() - 8, 12, now * 2L);
            }
            HypeUiTheme.drawIcon16(ctx, qr.icon(), qr.x() + 8, qr.y() + 6, 12, 12);
            int tx = qr.x() + 24;
            int maxW = Math.max(40, qr.w() - 32);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, qr.title(), maxW), tx, qr.y() + 5, HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, qr.sub(), maxW), tx, qr.y() + 16, HypeUiTheme.textSecondary(), false);
        }
    }

    private void renderFilterGlideRail(DrawContext ctx, boolean tr, double dt) {
        FlatButton activeBtn = filterButtons.get(activeFilter);
        if (activeBtn == null) return;
        float targetX = activeBtn.getX();
        float targetW = activeBtn.getWidth();
        if (filterRailX < 0f) {
            filterRailX = targetX;
            filterRailW = targetW;
        } else {
            float a = (float) Math.min(1.0, dt * 16.0);
            filterRailX += (targetX - filterRailX) * a;
            filterRailW += (targetW - filterRailW) * a;
        }
        int rx = Math.round(filterRailX);
        int rw = Math.round(filterRailW);
        ctx.fill(rx + 2, filterY + 19, rx + rw - 2, filterY + 21, filterAccent(activeFilter));
    }

    private void renderWorldListPane(DrawContext ctx, int mouseX, int mouseY, long now, double dt, boolean tr) {
        HypeUiTheme.drawStudioCard(ctx, listX, listY, listW, listH, 0xEE141418, HypeUiTheme.border(), 0, false);
        cardRects.clear();

        if (loadingWorlds && filteredWorlds.isEmpty()) {
            HypeUiTheme.drawPixelSpinner(ctx, listX + listW / 2 - 4, listY + listH / 2 - 10, now, HypeUiTheme.accentWarn());
            String lbl = HypeText.tr("Dünyalar taranıyor...", "Scanning worlds...");
            ctx.drawText(this.textRenderer, lbl, listX + (listW - this.textRenderer.getWidth(lbl)) / 2, listY + listH / 2 + 4, HypeUiTheme.textSecondary(), false);
            return;
        }

        if (filteredWorlds.isEmpty()) {
            int boxW = Math.min(listW - 24, 210);
            int boxH = 44;
            int bx = listX + (listW - boxW) / 2;
            int by = listY + (listH - boxH) / 2;
            HypeUiTheme.drawMetricWell(ctx, bx, by, boxW, boxH);
            String emptyTitle = HypeText.tr("Eşleşen dünya bulunamadı", "No matching worlds found");
            String emptySub = HypeText.tr("Yukarıdaki + kartlarıyla hemen kur!", "Click a + studio card above to create one!");
            ctx.drawText(this.textRenderer, trim(this.textRenderer, emptyTitle, boxW - 12), bx + 8, by + 10, HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, emptySub, boxW - 12), bx + 8, by + 24, HypeUiTheme.textSecondary(), false);
            lastMaxScroll = 0;
            return;
        }

        int padX = 6;
        int padY = 6;
        int innerW = listW - padX * 2 - 10;
        int cardH = 44;
        int gap = 5;
        int viewTop = listY + padY;
        int viewBot = listY + listH - padY;
        this.lastViewH = Math.max(40, viewBot - viewTop);
        this.lastTotalH = filteredWorlds.size() * (cardH + gap) - gap;
        this.lastMaxScroll = Math.max(0, lastTotalH - lastViewH);
        scrollY = Math.max(0, Math.min(lastMaxScroll, scrollY));
        if (draggingScrollbar || Math.abs(scrollY - smoothScrollY) < 0.35f) {
            smoothScrollY = scrollY;
        } else {
            smoothScrollY += (scrollY - smoothScrollY) * (float) Math.min(1.0, dt * 16.0);
        }
        int drawScroll = Math.max(0, Math.min(lastMaxScroll, Math.round(smoothScrollY)));

        ctx.enableScissor(listX + 3, listY + 3, listX + listW - 10, listY + listH - 3);
        int cy = viewTop - drawScroll;
        for (int i = 0; i < filteredWorlds.size(); i++) {
            WorldEntryData entry = filteredWorlds.get(i);
            if (cy + cardH >= listY && cy <= listY + listH) {
                boolean selected = entry.folderName().equals(selectedFolder);
                boolean hov = mouseX >= listX + padX && mouseX <= listX + padX + innerW && mouseY >= Math.max(cy, viewTop) && mouseY <= Math.min(cy + cardH, viewBot);
                int accent = HypeWorldListBadgeHelper.modeAccentColor(entry.meta());
                int bg = selected ? 0xFF1D1E26 : (hov ? 0xFF1B1B22 : 0xFF15151B);
                int bd = selected ? accent : (entry.pinned() ? 0xFF6B5326 : (hov ? 0xFF4C4C5C : HypeUiTheme.border()));

                HypeUiTheme.drawStudioCard(ctx, listX + padX, cy, innerW, cardH, bg, bd, accent, selected);
                if (selected) {
                    HypeUiTheme.drawHeaderSweepGlint(ctx, listX + padX + 4, cy + 1, innerW - 8, 12, now);
                }

                // 32x32 Thumbnail or procedural mode mini-schematic
                int thumbX = listX + padX + 7;
                int thumbY = cy + 6;
                drawWorldThumbnail(ctx, entry, thumbX, thumbY, 32, accent);

                // Pin star at top-right of card
                int pinX = listX + padX + innerW - 14;
                int pinY = cy + 6;
                boolean pinHov = mouseX >= pinX - 3 && mouseX <= pinX + 10 && mouseY >= pinY - 3 && mouseY <= pinY + 10;
                drawPixelPinStar(ctx, pinX, pinY, entry.pinned() ? 0xFFD4A338 : (pinHov ? HypeUiTheme.textPrimary() : 0xFF424252), entry.pinned());

                // Mode hex pill right beside pin star
                String badgeLbl = HypeWorldListBadgeHelper.modeBadgeLabel(entry.meta(), tr);
                int badgeW = this.textRenderer.getWidth(badgeLbl) + 12;
                int badgeX = pinX - badgeW - 5;
                int tx = thumbX + 38;
                if (badgeX > tx + 40) {
                    HypeUiTheme.drawHexPill(ctx, this.textRenderer, badgeX, cy + 4, badgeLbl, 0xFF181822, accent, selected ? HypeUiTheme.textPrimary() : accent);
                } else {
                    badgeX = pinX - 4;
                }

                // World Display Name
                int nameMaxW = Math.max(36, badgeX - tx - 4);
                ctx.drawText(this.textRenderer, trim(this.textRenderer, entry.displayName(), nameMaxW), tx, cy + 7,
                    selected ? HypeUiTheme.textPrimary() : 0xFFDCDCE4, false);

                // Bottom subtitle row: relative last played + compact folder/stat
                String relTime = HypeWorldListBadgeHelper.formatRelativeTime(entry.summary().getLastPlayed(), now, tr);
                String metaMini = buildCardStatSnippet(entry, tr);
                String line2 = relTime + (metaMini.isEmpty() ? (" • " + entry.folderName()) : (" • " + metaMini));
                ctx.drawText(this.textRenderer, trim(this.textRenderer, line2, innerW - 56), tx, cy + 22, HypeUiTheme.textSecondary(), false);

                if (selected) {
                    HypeUiTheme.drawPixelChevronPulse(ctx, listX + padX + innerW - 16, cy + cardH - 11, now, HypeUiTheme.border(), accent);
                }

                cardRects.add(new CardRect(i, listX + padX, cy, innerW, cardH, pinX, pinY));
            }
            cy += cardH + gap;
        }
        ctx.disableScissor();

        if (lastMaxScroll > 0) {
            boolean sbHov = draggingScrollbar || (mouseX >= listX + listW - 10 && mouseX <= listX + listW - 2 && mouseY >= listY + 4 && mouseY <= listY + listH - 4);
            HypeUiTheme.drawPixelScrollbar(ctx, listX + listW - 8, listY + 6, 4, listH - 12, drawScroll, lastMaxScroll, lastViewH, lastTotalH, sbHov, HypeUiTheme.accentWarn());
        }
    }

    private void renderInspectorPane(DrawContext ctx, long now, boolean tr, WorldEntryData sel, int selAccent) {
        HypeUiTheme.drawStudioCard(ctx, insX, wsY, insW, wsH, 0xEE141418, sel != null ? HypeUiTheme.border() : 0xFF23232C, sel != null ? selAccent : 0, sel != null);
        if (sel == null) {
            String msg = HypeText.tr("Bir dünya seçin", "Select a world");
            ctx.drawText(this.textRenderer, msg, insX + (insW - this.textRenderer.getWidth(msg)) / 2, wsY + wsH / 2 - 4, HypeUiTheme.textSecondary(), false);
            return;
        }

        HypeUiTheme.drawHeaderSweepGlint(ctx, insX + 5, wsY + 2, insW - 10, 14, now);
        int pad = 8;
        int ax = insX + pad;
        int aw = insW - pad * 2;
        int hy = wsY + 8;

        // Hero thumbnail + display name + hex badge
        drawWorldThumbnail(ctx, sel, ax, hy, 38, selAccent);
        int tx = ax + 44;
        int titleMaxW = Math.max(40, ax + aw - tx);
        ctx.drawText(this.textRenderer, trim(this.textRenderer, sel.displayName(), titleMaxW), tx, hy + 2, HypeUiTheme.textPrimary(), false);
        ctx.drawText(this.textRenderer, trim(this.textRenderer, sel.folderName(), titleMaxW), tx, hy + 13, 0xFF7A7A8C, false);

        String badge = HypeWorldListBadgeHelper.modeBadgeLabel(sel.meta(), tr);
        int bx = tx;
        bx += HypeUiTheme.drawHexPill(ctx, this.textRenderer, bx, hy + 25, badge, 0xFF1A1A24, selAccent, HypeUiTheme.textPrimary()) + 4;
        if (sel.pinned() && bx + 44 <= ax + aw) {
            HypeUiTheme.drawHexPill(ctx, this.textRenderer, bx, hy + 25, HypeText.tr("SABİTLİ", "PINNED"), 0xFF282214, 0xFFD4A338, 0xFFD4A338);
        }

        HypeUiTheme.drawPixelDitherRule(ctx, ax, hy + 43, aw, HypeUiTheme.border(), 0xFF121217);

        // Animated mini-stage preview well when vertical inspector room allows
        boolean showMiniStage = wsH >= 235 && aw >= 90;
        int gridY = hy + 48;
        if (showMiniStage) {
            renderInspectorMiniStage(ctx, ax, hy + 47, aw, 24, sel, selAccent, now);
            gridY = hy + 75;
        }

        // 2x2 Per-World Telemetry Grid
        int cellW = (aw - 4) / 2;
        int cellH = 26;
        if (gridY + cellH * 2 + 34 <= wsY + wsH - 64) {
            String[] k = new String[4];
            String[] v = new String[4];
            populateTelemetryCells(sel, now, tr, k, v);
            for (int i = 0; i < 4; i++) {
                int cx = ax + (i % 2) * (cellW + 4);
                int cy = gridY + (i / 2) * (cellH + 4);
                HypeUiTheme.drawMetricWell(ctx, cx, cy, cellW, cellH);
                ctx.drawText(this.textRenderer, trim(this.textRenderer, k[i], cellW - 8), cx + 5, cy + 4, HypeUiTheme.textSecondary(), false);
                ctx.drawText(this.textRenderer, trim(this.textRenderer, v[i], cellW - 8), cx + 5, cy + 14, i == 0 ? selAccent : HypeUiTheme.textPrimary(), false);
            }
        }

        // Pre-Flight TikTok LIVE Strip
        int preY = gridY + cellH * 2 + 8;
        if (preY + 20 <= wsY + wsH - 70) {
            HypeUiTheme.drawMetricWell(ctx, ax, preY, aw, 18);
            var live = LiveService.get().getState();
            boolean connected = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
            String channel = ConfigManager.get().config().connection.username;
            String chanTxt = (channel == null || channel.isBlank()) ? HypeText.tr("@yayinci yok", "No @channel") : ("@" + channel.replace("@", ""));
            String profTxt = (sel.meta().isPresent() && sel.meta().get().mode == GameModeType.PARKOUR) ? "Parkur Kaos" : "TNT Çukur";
            HypeUiTheme.drawStatusDot(ctx, ax + 5, preY + 6, connected ? HypeUiTheme.accentPositive() : HypeUiTheme.accentWarn(), connected);
            ctx.drawText(this.textRenderer, trim(this.textRenderer, chanTxt + " • " + profTxt, aw - 18), ax + 14, preY + 5, HypeUiTheme.textSecondary(), false);
        }
    }

    private void renderInspectorMiniStage(DrawContext ctx, int x, int y, int w, int h, WorldEntryData sel, int accent, long now) {
        HypeUiTheme.drawMetricWell(ctx, x, y, w, h);
        ctx.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        HypeWorldState st = sel.meta().orElse(null);
        if (st != null && st.mode == GameModeType.PIT_TNT) {
            // Animated falling pixel TNT inside mini stadium cross-section
            int pitW = Math.min(72, Math.max(38, w / 2));
            int px = x + (w - pitW) / 2;
            ctx.fill(px, y + 4, px + 2, y + h - 2, 0xFF5682A2);
            ctx.fill(px + pitW - 2, y + 4, px + pitW, y + h - 2, 0xFF5682A2);
            ctx.fill(px + 2, y + h - 5, px + pitW - 2, y + h - 2, 0xFF3A4E5E);
            double cyc = (now % 1600L) / 1600.0;
            int cx = x + w / 2;
            if (cyc < 0.7) {
                int ty = y + 3 + (int) Math.round((cyc / 0.7) * (h - 11));
                ctx.fill(cx - 3, ty, cx + 3, ty + 5, 0xFFC94040);
                ctx.fill(cx - 3, ty + 2, cx + 3, ty + 3, 0xFFF2F2F6);
            } else {
                int rad = (int) Math.round(((cyc - 0.7) / 0.3) * 14);
                HypeUiTheme.drawChamferedBorder(ctx, cx - rad, y + h - 10, rad * 2, 7, 1, accent);
            }
            HypeUiTheme.drawPixelCrown(ctx, px + pitW + 6, y + 8, 0xFFD4A338, 0xFFF8F8FA);
        } else if (st != null && st.mode == GameModeType.PARKOUR && st.parkourMapType == HypeConfig.ParkourMapType.SKY) {
            int[] cols = {0xFFF49AC2, 0xFF56AED4, 0xFF3FA363, 0xFFA86BF0};
            int step = Math.max(18, (w - 16) / 4);
            for (int i = 0; i < 4; i++) {
                int ix = x + 8 + i * step;
                int bob = (int) Math.round(Math.sin(now / 420.0 + i * 1.4) * 1.5);
                int iy = y + 12 + ((i & 1) == 0 ? 2 : -3) + bob;
                ctx.fill(ix, iy, ix + Math.max(10, step - 6), iy + 3, cols[i]);
            }
            double t = (now % 2200L) / 2200.0;
            int rx = x + 10 + (int) Math.round(t * Math.max(20, w - 24));
            int ry = y + 10 - (int) Math.round(Math.abs(Math.sin(t * Math.PI * 3.0)) * 7.0);
            ctx.fill(rx, ry, rx + 3, ry + 4, 0xFFF8F8FA);
        } else if (st != null && st.mode == GameModeType.PARKOUR) {
            int midX = x + w / 2;
            ctx.fill(midX - 5, y + 4, midX + 5, y + h - 2, 0xFF1E202B);
            for (int s = 0; s < 4; s++) {
                int sy = y + h - 5 - s * 4;
                int sx = (s % 2 == 0) ? (midX - 18) : (midX + 6);
                ctx.fill(sx, sy, sx + 12, sy + 2, (s == 3) ? 0xFFD4A338 : accent);
            }
            int beamY = y + h - 4 - (int) ((now / 45L) % Math.max(8, h - 6));
            ctx.fill(midX - 7, beamY, midX + 7, beamY + 1, HypeUiTheme.accentPositive());
        } else {
            HypeUiTheme.drawPixelSparkles(ctx, x + 6, y + 3, w - 12, h - 8, now, 4, accent, HypeUiTheme.accentWarn());
            ctx.fill(x + 4, y + h - 6, x + w - 4, y + h - 2, 0xFF284830);
            ctx.fill(x + 4, y + h - 7, x + w - 4, y + h - 6, 0xFF3E7846);
        }
        ctx.disableScissor();
    }

    private static int mixWorldsRgb(int colA, int colB, float tB) {
        float tA = 1f - tB;
        int r = Math.min(255, Math.round(((colA >> 16) & 0xFF) * tA + ((colB >> 16) & 0xFF) * tB));
        int g = Math.min(255, Math.round(((colA >> 8) & 0xFF) * tA + ((colB >> 8) & 0xFF) * tB));
        int b = Math.min(255, Math.round((colA & 0xFF) * tA + (colB & 0xFF) * tB));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void populateTelemetryCells(WorldEntryData entry, long now, boolean tr, String[] k, String[] v) {
        HypeWorldState st = entry.meta().orElse(null);
        String relTime = HypeWorldListBadgeHelper.formatRelativeTime(entry.summary().getLastPlayed(), now, tr);
        if (st != null && st.mode == GameModeType.PIT_TNT) {
            k[0] = HypeText.tr("Skor (W / L)", "Score (W / L)");
            v[0] = st.pitWins + "W / " + st.pitLosses + "L";
            k[1] = HypeText.tr("En İyi Seri", "Best Streak");
            v[1] = "x" + st.pitBestStreak;
            k[2] = HypeText.tr("Stadyum Teması", "Stadium Theme");
            v[2] = (st.pitTheme != null ? st.pitTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS).label(tr);
            k[3] = HypeText.tr("Son Oynama", "Last Played");
            v[3] = relTime;
        } else if (st != null && st.mode == GameModeType.PARKOUR && st.parkourMapType == HypeConfig.ParkourMapType.SKY) {
            k[0] = HypeText.tr("Zorluk & Adım", "Diff & Steps");
            String diff = (st.skyDifficulty != null ? st.skyDifficulty : HypeConfig.SkyDifficulty.NORMAL).label(tr);
            v[0] = diff + " • " + (st.skySteps > 0 ? st.skySteps : 60);
            k[1] = "Seed";
            v[1] = st.skySeed != 0L ? Long.toString(Math.abs(st.skySeed % 1_000_000L)) : "-";
            k[2] = HypeText.tr("En İyi Süre", "Best Time");
            v[2] = st.parkourBestTimeSec > 0 ? formatClock(st.parkourBestTimeSec) : "-";
            k[3] = HypeText.tr("Bitirme", "Completions");
            v[3] = Integer.toString(st.parkourCompletions);
        } else if (st != null && st.mode == GameModeType.PARKOUR) {
            k[0] = HypeText.tr("Parkur Tipi", "Course Type");
            v[0] = "Spiral (8 CP)";
            k[1] = HypeText.tr("En İyi Süre", "Best Time");
            v[1] = st.parkourBestTimeSec > 0 ? formatClock(st.parkourBestTimeSec) : "-";
            k[2] = HypeText.tr("Bitirme", "Completions");
            v[2] = Integer.toString(st.parkourCompletions);
            k[3] = HypeText.tr("Son Oynama", "Last Played");
            v[3] = relTime;
        } else {
            k[0] = HypeText.tr("Oyun Modu", "Game Mode");
            v[0] = entry.summary().getGameMode() != null ? entry.summary().getGameMode().getName() : "-";
            k[1] = HypeText.tr("Sürüm", "Version");
            v[1] = entry.summary().getVersion().getString();
            k[2] = HypeText.tr("Komutlar", "Cheats");
            v[2] = entry.summary().hasCheats() ? HypeText.tr("Açık", "On") : HypeText.tr("Kapalı", "Off");
            k[3] = HypeText.tr("Son Oynama", "Last Played");
            v[3] = relTime;
        }
    }

    private void drawWorldThumbnail(DrawContext ctx, WorldEntryData entry, int x, int y, int size, int accent) {
        HypeUiTheme.drawChamferedRect(ctx, x, y, size, size, 2, 0xFF0E0E13);
        Identifier tex = getOrLoadThumbnail(entry);
        if (tex != null) {
            HypeUiTheme.drawIcon(ctx, tex, x + 2, y + 2, size - 4, size - 4, 64, 64);
        } else {
            // Crisp procedural pixel schematic preview when world icon.png is absent
            HypeWorldState st = entry.meta().orElse(null);
            if (st != null && st.mode == GameModeType.PIT_TNT) {
                ctx.fill(x + 6, y + 8, x + size - 6, y + size - 6, 0xFF28181C);
                HypeUiTheme.drawBorder(ctx, x + 6, y + 8, size - 12, size - 14, 0xFF567890);
                ctx.fill(x + size / 2 - 3, y + 5, x + size / 2 + 3, y + 11, HypeUiTheme.accentLive());
            } else if (st != null && st.mode == GameModeType.PARKOUR && st.parkourMapType == HypeConfig.ParkourMapType.SKY) {
                int[] cols = {0xFFF49AC2, 0xFF56AED4, 0xFF3FA363, 0xFFA86BF0};
                for (int s = 0; s < 4; s++) {
                    int ix = x + 4 + s * ((size - 10) / 4);
                    int iy = y + size / 2 + ((s & 1) == 0 ? 1 : -4);
                    ctx.fill(ix, iy, ix + 5, iy + 3, cols[s]);
                }
            } else if (st != null && st.mode == GameModeType.PARKOUR) {
                for (int s = 0; s < 4; s++) {
                    int sx = x + 5 + s * ((size - 12) / 4);
                    int sy = y + size - 8 - s * 4;
                    ctx.fill(sx, sy, sx + 6, sy + 3, s == 3 ? 0xFFD4A338 : HypeUiTheme.accentPositive());
                }
            } else {
                ctx.fill(x + 6, y + size - 14, x + size - 6, y + size - 10, 0xFF3FA363);
                ctx.fill(x + 6, y + size - 10, x + size - 6, y + size - 5, 0xFF5C4332);
            }
        }
        HypeUiTheme.drawChamferedBorder(ctx, x, y, size, size, 2, accent);
    }

    private void drawPixelPinStar(DrawContext ctx, int x, int y, int col, boolean filled) {
        ctx.fill(x + 3, y, x + 4, y + 7, col);
        ctx.fill(x, y + 3, x + 7, y + 4, col);
        if (filled) {
            ctx.fill(x + 2, y + 2, x + 5, y + 5, col);
            ctx.fill(x + 3, y + 3, x + 4, y + 4, 0xFFF8F8FA);
        }
    }

    private String buildCardStatSnippet(WorldEntryData entry, boolean tr) {
        HypeWorldState st = entry.meta().orElse(null);
        if (st == null || st.mode == null) return "";
        if (st.mode == GameModeType.PIT_TNT && (st.pitWins > 0 || st.pitLosses > 0)) {
            return st.pitWins + "W/" + st.pitLosses + "L";
        }
        if (st.mode == GameModeType.PARKOUR && st.parkourBestTimeSec > 0) {
            return HypeText.tr("Rekor ", "Best ") + formatClock(st.parkourBestTimeSec);
        }
        if (st.mode == GameModeType.PARKOUR && st.parkourMapType == HypeConfig.ParkourMapType.SKY && st.skySteps > 0) {
            return st.skySteps + (tr ? " Adım" : " Steps");
        }
        return "";
    }

    private void renderHoveredTooltips(DrawContext ctx, int mouseX, int mouseY) {
        for (QuickLaunchRect qr : quickRects) {
            if (mouseX >= qr.x() && mouseX <= qr.x() + qr.w() && mouseY >= qr.y() && mouseY <= qr.y() + qr.h()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(qr.tip()), qr.accent());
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

    private static int filterAccent(HypeWorldListBadgeHelper.WorldFilter f) {
        return switch (f) {
            case PINNED -> 0xFFD4A338;
            case PIT_TNT -> HypeUiTheme.accentLive();
            case SKY_PARKOUR -> 0xFF56AED4;
            case SPIRAL_PARKOUR -> HypeUiTheme.accentPositive();
            case CLASSIC -> HypeUiTheme.accentWarn();
            default -> HypeUiTheme.accentLive();
        };
    }

    private static String formatClock(int totalSec) {
        int s = Math.max(0, totalSec);
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        return tr.trimToWidth(s, Math.max(8, maxW - 6)) + "..";
    }
}
