package com.hype.client.ui;

import com.google.gson.JsonObject;
import com.hype.block.ModBlocks;
import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.hud.HudEditorScreen;
import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SkyParkourBuilder;
import com.hype.game.parkour.SkyParkourCourse;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.pit.PitArenaManager;
import com.hype.i18n.HypeText;
import com.hype.license.HwidProvider;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import com.hype.media.TtsService;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Organized 6-tab control center exposing every configurable parameter of hype.
 * Anti-AI-slop flat matte styling, zero gradients, zero neon, with live-updating stats and sub-tabs.
 */
public class HypeSettingsScreen extends Screen {
    public enum Tab {
        CONNECTION("tab.connection", "live"),
        RULES("tab.rules", "bolt"),
        PIT("tab.pit", "tnt"),
        PARKOUR("tab.parkour", "flag"),
        HUD("tab.hud", "viewers"),
        SYSTEM("tab.system", "crown"),
        ADMIN("tab.admin", "crown");

        final String key;
        final Identifier icon;

        Tab(String key, String iconName) {
            this.key = key;
            this.icon = Identifier.of("hype", "textures/gui/icons/" + iconName + ".png");
        }
    }

    private final Screen parent;
    private final boolean pauseGame;
    private Tab activeTab = Tab.CONNECTION;
    private int pitSubTab = 0; // 0: Arena, 1: Avatar Block, 2: TNT Profiles
    private int hudSubTab = 0; // 0: Layout & Goal, 1: Palette, 2: Widgets
    private SettingsForm form;

    // Transient simulator inputs
    private String simUser = "TestIzleyici";
    private String simGift = "Rose";
    private int simCount = 1;

    // Transient toast feedback & reset guard
    private String toastMsg = "";
    private int toastColor = 0;
    private long toastUntilMs = 0;
    private long resetConfirmUntilMs = 0;
    private long deleteProfileConfirmUntilMs = 0;

    // Transient Admin Panel state (backed strictly by VPS API calls)
    private boolean adminLoadedOnce = false;
    private boolean adminBusy = false;
    private String adminError = "";
    private LicenseManager.AdminStats adminStats = null;
    private List<LicenseManager.AdminLicenseRow> adminRows = List.of();
    private String adminStatusFilter = "ALL";
    private int adminKind = 0; // 0: Timed, 1: Trial, 2: Lifetime
    private int adminDays = 30;
    private int adminHours = 0;
    private int adminMinutes = 0;
    private int adminDevices = 1;
    private int adminCount = 1;
    private boolean adminFixedExpiry = false;
    private String adminNote = "";
    private String adminLastCreatedCode = "";
    private String adminDeleteConfirmCode = "";
    private long adminDeleteConfirmUntilMs = 0;

    private List<Tab> visibleTabs() {
        List<Tab> list = new ArrayList<>();
        for (Tab t : Tab.values()) {
            if (t == Tab.ADMIN && !LicenseManager.isAdmin()) {
                continue;
            }
            list.add(t);
        }
        return list;
    }

    private final List<FlatButton> chromeButtons = new ArrayList<>();
    private float tabRailY = -1f;
    private int activeTabBtnY = -1;
    private int activeTabBtnH = 18;
    private long lastRailNs = 0L;

    public HypeSettingsScreen(Screen parent, boolean pauseGame) {
        this(parent, pauseGame, Tab.CONNECTION);
    }

    public HypeSettingsScreen(Screen parent, boolean pauseGame, Tab initialTab) {
        super(Text.literal("hype settings"));
        this.parent = parent;
        this.pauseGame = pauseGame;
        if (initialTab != null && (initialTab != Tab.ADMIN || LicenseManager.isAdmin())) {
            this.activeTab = initialTab;
        }
    }

    @Override
    public boolean shouldPause() {
        return pauseGame;
    }

    @Override
    public void close() {
        ConfigManager.get().saveConfig();
        MinecraftClient.getInstance().setScreen(parent);
    }

    private void showToast(String msg, int color) {
        this.toastMsg = msg;
        this.toastColor = color;
        this.toastUntilMs = System.currentTimeMillis() + 2600L;
        int panelW = Math.min(620, this.width - 20);
        int panelH = Math.min(370, this.height - 20);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;
        int col = color != 0 ? color : HypeUiTheme.accentPositive();
        HypePixelParticles.spawnRadialRing(
            HypePixelParticles.CHANNEL_UI,
            px + panelW - 44, py + 14,
            16, col, 6,
            new int[]{col, 0xFFF8F8FA},
            0.45
        );
    }

    @Override
    protected void init() {
        chromeButtons.clear();
        int panelW = Math.min(620, this.width - 20);
        int panelH = Math.min(370, this.height - 20);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;
        int sideW = panelW < 460 ? 104 : 126;

        List<Tab> tabs = visibleTabs();
        if (!tabs.contains(activeTab)) {
            activeTab = Tab.CONNECTION;
        }

        // Sidebar tab buttons (adaptive step/height for compact MC windows like 427x240)
        int tabTop = py + 38;
        int footerReserve = panelH >= 240 ? 64 : 34;
        int avail = Math.max(96, panelH - 38 - footerReserve);
        int tabStep = Math.min(25, Math.max(16, avail / Math.max(1, tabs.size())));
        int tabH = Math.max(14, tabStep - 4);
        int ty = tabTop;
        var st = LiveService.get().getState();
        int pendingQ = LiveService.get().getActionQueue().getPendingCount();
        int ruleCount = ConfigManager.get().getActiveProfile().rules.size();
        for (Tab tab : tabs) {
            FlatButton tb = new FlatButton(
                px + 8, ty, sideW - 16, tabH,
                Text.literal(HypeText.get(tab.key)),
                () -> {
                    activeTab = tab;
                    if (form != null) form.setScrollY(0);
                    clearAndInit();
                },
                () -> activeTab == tab
            ).icon(tab.icon).tooltip(HypeText.get(tab.key));
            if (tab == Tab.CONNECTION) {
                if (pendingQ > 0) {
                    tb.badge(String.valueOf(pendingQ), 0xFF2B2416, HypeUiTheme.accentWarn());
                } else if (st.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED) {
                    tb.badge("LIVE", 0xFF3A181D, HypeUiTheme.accentLive());
                }
            } else if (tab == Tab.RULES) {
                tb.badge(String.valueOf(ruleCount), 0xFF1F1F28, HypeUiTheme.textSecondary());
            }
            addDrawableChild(tb);
            chromeButtons.add(tb);
            if (tab == activeTab) {
                activeTabBtnY = ty;
                activeTabBtnH = tabH;
            }
            ty += tabStep;
        }

        // Bottom Save & Close button in sidebar
        FlatButton closeBtn = new FlatButton(
            px + 8, py + panelH - 28, sideW - 16, 20,
            Text.literal(HypeText.get("common.close")),
            () -> {
                ConfigManager.get().saveConfig();
                MinecraftClient.getInstance().setScreen(parent);
            }
        ).accent(HypeUiTheme.accentPositive())
         .tooltip(HypeText.tr("Ayarları kaydet ve kapat", "Save settings and close"));
        addDrawableChild(closeBtn);
        chromeButtons.add(closeBtn);

        int prevScroll = form != null ? form.getScrollY() : 0;
        int contentX = px + sideW + 12;
        int contentW = panelW - sideW - 22;
        form = new SettingsForm(this.textRenderer, contentX, py + 30, contentW, py + panelH - 10, this::addDrawableChild);

        switch (activeTab) {
            case CONNECTION -> buildConnectionTab(form);
            case RULES -> buildRulesTab(form);
            case PIT -> buildPitTab(form);
            case PARKOUR -> buildParkourTab(form);
            case HUD -> buildHudTab(form);
            case SYSTEM -> buildSystemTab(form);
            case ADMIN -> buildAdminTab(form);
        }

        form.setScrollY(prevScroll);
    }

    private void buildConnectionTab(SettingsForm f) {
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.ConnectionConfig c = cfg.connection;
        LiveSessionState st = LiveService.get().getState();
        boolean tr = HypeText.isTurkish();

        f.sectionHeader(HypeText.tr("Yayın Bağlantısı", "Live Connection"));
        f.infoRow(
            () -> switch (st.getStatus()) {
                case CONNECTED -> HypeText.get("status.connected") + " " + st.getStatusDetail();
                case CONNECTING -> HypeText.get("status.connecting") + "...";
                case DISCONNECTED -> HypeText.get("status.disconnected")
                    + (st.getStatusDetail().isBlank() ? "" : " (" + st.getStatusDetail() + ")");
            },
            () -> st.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED
                ? HypeUiTheme.accentPositive()
                : (st.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary())
        );
        f.kpiStripRow(List.of(
            new SettingsForm.KpiItem(
                HypeText.tr("İzleyici", "Viewers"),
                () -> String.valueOf(st.getViewers()),
                HypeUiTheme::textPrimary,
                Identifier.of("hype", "textures/gui/icons/viewers.png")
            ),
            new SettingsForm.KpiItem(
                HypeText.tr("Beğeni", "Likes"),
                () -> String.valueOf(st.getTotalLikes()),
                HypeUiTheme::accentPositive,
                Identifier.of("hype", "textures/gui/icons/like.png")
            ),
            new SettingsForm.KpiItem(
                HypeText.tr("Elmas", "Diamonds"),
                () -> String.valueOf(st.getTotalDiamonds()),
                HypeUiTheme::accentWarn,
                Identifier.of("hype", "textures/gui/icons/diamond.png")
            ),
            new SettingsForm.KpiItem(
                HypeText.tr("Kuyruk", "Queue"),
                () -> String.valueOf(LiveService.get().getActionQueue().getPendingCount()),
                () -> LiveService.get().getActionQueue().getPendingCount() > 0 ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary(),
                Identifier.of("hype", "textures/gui/icons/queue.png")
            )
        ));

        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Bağlan", "Connect"), HypeUiTheme.accentPositive(), () -> {
                ConfigManager.get().saveConfig();
                LiveService.get().connect();
                showToast(HypeText.tr("Bağlanılıyor...", "Connecting..."), HypeUiTheme.accentWarn());
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Bağlantıyı Kes", "Disconnect"), HypeUiTheme.accentLive(), () -> {
                LiveService.get().disconnect();
                showToast(HypeText.tr("Bağlantı kesildi", "Disconnected"), HypeUiTheme.textSecondary());
            })
        ));

        f.cycleRow(HypeText.tr("Sağlayıcı", "Provider"), () -> c.providerType.label(tr), () -> {
            c.providerType = c.providerType == HypeConfig.ProviderType.DIRECT_TIKTOK
                ? HypeConfig.ProviderType.WEBSOCKET
                : HypeConfig.ProviderType.DIRECT_TIKTOK;
            ConfigManager.get().saveConfig();
        });
        f.stringRow(HypeText.tr("TikTok Kullanıcı Adı", "TikTok Username"), c.username, 64, v -> {
            c.username = v;
            ConfigManager.get().saveConfig();
        });
        f.stringRow("EulerStream API Key", c.eulerApiKey, 128, v -> {
            c.eulerApiKey = v;
            ConfigManager.get().saveConfig();
        });
        f.stringRow("Session ID", c.sessionId, 128, v -> {
            c.sessionId = v;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow("Euler WebSocket", () -> c.useEulerWebsocket, v -> {
            c.useEulerWebsocket = v;
            ConfigManager.get().saveConfig();
        });
        f.stringRow("WebSocket URL", c.websocketUrl, 128, v -> {
            c.websocketUrl = v;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Otomatik Yeniden Bağlan", "Auto Reconnect"), () -> c.autoReconnect, v -> {
            c.autoReconnect = v;
            ConfigManager.get().saveConfig();
        });
        f.intRow(HypeText.tr("Yeniden Bağlanma (sn)", "Reconnect Delay (s)"), () -> c.reconnectDelaySec, 1, 1, 120, v -> {
            c.reconnectDelaySec = v;
            ConfigManager.get().saveConfig();
        });
        f.cycleRow(HypeText.tr("Hediye Combo Modu", "Gift Combo Mode"), () -> c.giftComboMode.label(tr), () -> {
            c.giftComboMode = c.giftComboMode == HypeConfig.GiftComboMode.ON_FINISH
                ? HypeConfig.GiftComboMode.ON_STEP
                : HypeConfig.GiftComboMode.ON_FINISH;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Dünyaya Girince Bağlan", "Auto Connect on Join"), () -> c.autoConnectOnJoin, v -> {
            c.autoConnectOnJoin = v;
            ConfigManager.get().saveConfig();
        });

        f.sectionHeader(HypeText.tr("Test Simülatörü (Yayınsız Dene)", "Live Event Simulator"));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef("Rose x1", 0, () -> { LiveService.get().simulateGift(simUser, "Rose", 1); showToast("Sim: Rose x1", HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef("Heart x5", 0, () -> { LiveService.get().simulateGift(simUser, "Finger Heart", 5); showToast("Sim: Heart x5", HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef("Doughnut", 0, () -> { LiveService.get().simulateGift(simUser, "Doughnut", 1); showToast("Sim: Doughnut", HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef("Lion", HypeUiTheme.accentWarn(), () -> { LiveService.get().simulateGift(simUser, "Lion", 1); showToast("Sim: Lion", HypeUiTheme.accentWarn()); })
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("+300 Beğeni", "+300 Like"), HypeUiTheme.accentPositive(), () -> { LiveService.get().simulateLike(simUser, 300); showToast(HypeText.tr("Sim: +300 Beğeni", "Sim: +300 Like"), HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef(HypeText.tr("Takip", "Follow"), 0, () -> { LiveService.get().simulateFollow(simUser); showToast(HypeText.tr("Sim: Takip", "Sim: Follow"), HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef(HypeText.tr("Paylaş", "Share"), 0, () -> { LiveService.get().simulateShare(simUser); showToast(HypeText.tr("Sim: Paylaş", "Sim: Share"), HypeUiTheme.accentPositive()); }),
            new SettingsForm.ButtonDef(HypeText.tr("!tnt Yorum", "!tnt Chat"), 0, () -> { LiveService.get().simulateComment(simUser, "!tnt"); showToast("Sim: !tnt", HypeUiTheme.accentPositive()); })
        ));
        f.stringRow(HypeText.tr("Test Kullanıcı Adı", "Sim Username"), simUser, 32, v -> simUser = v);
        f.stringRow(HypeText.tr("Özel Hediye Adı", "Sim Gift Name"), simGift, 32, v -> simGift = v);
        f.intRow(HypeText.tr("Adet", "Count"), () -> simCount, 1, 1, 1000, v -> simCount = v);
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Özel Hediye Gönder", "Send Custom Gift"), HypeUiTheme.accentPositive(), () -> {
                LiveService.get().simulateGift(simUser, simGift, simCount);
                showToast("Sim: " + simGift + " x" + simCount, HypeUiTheme.accentPositive());
            })
        ));

        f.sectionHeader(HypeText.tr("Son Olaylar (Canlı)", "Recent Events (Live)"));
        for (int i = 0; i < 5; i++) {
            final int rowIdx = i;
            f.infoRow(
                () -> {
                    var feed = st.getFeedSnapshot(5);
                    if (feed.isEmpty()) {
                        return rowIdx == 0 ? HypeText.tr("Henüz olay yok.", "No events yet.") : "";
                    }
                    return rowIdx < feed.size() ? "• " + feed.get(rowIdx).text() : "";
                },
                () -> st.getFeedSnapshot(5).isEmpty() ? HypeUiTheme.textSecondary() : HypeUiTheme.textPrimary()
            );
        }
    }

    private void buildRulesTab(SettingsForm f) {
        boolean tr = HypeText.isTurkish();
        List<RuleProfile> profiles = ConfigManager.get().listProfiles();
        RuleProfile active = ConfigManager.get().getActiveProfile();

        f.sectionHeader(HypeText.tr("Profil Yönetimi", "Profile Management"));
        f.cycleRow(HypeText.tr("Aktif Profil", "Active Profile"), () -> active.name + " (" + active.rules.size() + ")", () -> {
            if (profiles.size() > 1) {
                int idx = 0;
                for (int i = 0; i < profiles.size(); i++) {
                    if (profiles.get(i).id.equals(active.id)) {
                        idx = i;
                        break;
                    }
                }
                ConfigManager.get().setActiveProfile(profiles.get((idx + 1) % profiles.size()).id);
                clearAndInit();
            }
        });
        f.stringRow(HypeText.tr("Profil Adı", "Profile Name"), active.name, 48, v -> {
            active.name = v;
            ConfigManager.get().saveProfile(active);
        });
        f.cycleRow(HypeText.tr("Profil Oyun Modu", "Profile Mode"), () -> active.gameMode.label(tr), () -> {
            GameModeType[] modes = {GameModeType.PIT_TNT, GameModeType.PARKOUR, GameModeType.ALL};
            int idx = 0;
            for (int i = 0; i < modes.length; i++) if (modes[i] == active.gameMode) idx = i;
            active.gameMode = modes[(idx + 1) % modes.length];
            ConfigManager.get().saveProfile(active);
        });
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Yeni Profil", "New"), HypeUiTheme.accentPositive(), () -> {
                String id = "profile_" + UUID.randomUUID().toString().substring(0, 6);
                RuleProfile p = new RuleProfile();
                p.id = id;
                p.name = HypeText.tr("Yeni Profil", "New Profile");
                p.gameMode = ConfigManager.get().config().system.activeGameMode;
                ConfigManager.get().saveProfile(p);
                ConfigManager.get().setActiveProfile(id);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Kopyala", "Clone"), 0, () -> {
                String id = "profile_" + UUID.randomUUID().toString().substring(0, 6);
                RuleProfile copy = active.copyWith(id, active.name + " (2)");
                ConfigManager.get().saveProfile(copy);
                ConfigManager.get().setActiveProfile(id);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Sil", "Delete"), HypeUiTheme.accentLive(), () -> {
                if (profiles.size() <= 1) {
                    showToast(HypeText.tr("En az 1 profil gerekli", "At least 1 profile required"), HypeUiTheme.accentWarn());
                    return;
                }
                long now = System.currentTimeMillis();
                if (now > deleteProfileConfirmUntilMs) {
                    deleteProfileConfirmUntilMs = now + 4000L;
                    showToast(HypeText.tr("Tekrar tıkla: Profili Sil", "Click again to Delete Profile"), HypeUiTheme.accentLive());
                    return;
                }
                deleteProfileConfirmUntilMs = 0;
                ConfigManager.get().deleteProfile(active.id);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Varsayılanlar", "Defaults"), 0, () -> {
                ConfigManager.get().resetDefaultProfiles();
                clearAndInit();
            })
        ));

        f.sectionHeader(HypeText.tr("Kurallar", "Rules") + " (" + active.rules.size() + ")");
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef("+ " + HypeText.tr("Yeni Kural Ekle", "Add New Rule"), HypeUiTheme.accentPositive(), () -> {
                HypeRule nr = new HypeRule();
                nr.name = HypeText.tr("Yeni Kural", "New Rule");
                nr.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1));
                MinecraftClient.getInstance().setScreen(new RuleEditorScreen(this, active, nr, true));
            })
        ));

        for (int i = 0; i < active.rules.size(); i++) {
            final int idx = i;
            HypeRule rule = active.rules.get(i);
            String summary = (rule.enabled ? "[ON] " : "[OFF] ") + rule.name + "  (" + rule.triggerSummary(tr) + " -> " + rule.actions.size() + ")";
            f.infoRow(summary, rule.enabled ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary());
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(rule.enabled ? HypeText.tr("Kapat", "Off") : HypeText.tr("Aç", "On"), 0, () -> {
                    rule.enabled = !rule.enabled;
                    ConfigManager.get().saveProfile(active);
                    clearAndInit();
                }),
                new SettingsForm.ButtonDef("Test", HypeUiTheme.accentPositive(), () -> {
                    LiveService.get().testRule(rule);
                    showToast(HypeText.tr("Test edildi: ", "Tested: ") + rule.name, HypeUiTheme.accentPositive());
                }),
                new SettingsForm.ButtonDef(HypeText.get("common.edit"), HypeUiTheme.accentWarn(), () ->
                    MinecraftClient.getInstance().setScreen(new RuleEditorScreen(this, active, rule, false))
                ),
                new SettingsForm.ButtonDef("^", 0, () -> {
                    if (idx > 0) {
                        Collections.swap(active.rules, idx, idx - 1);
                        ConfigManager.get().saveProfile(active);
                        clearAndInit();
                    }
                }),
                new SettingsForm.ButtonDef("v", 0, () -> {
                    if (idx + 1 < active.rules.size()) {
                        Collections.swap(active.rules, idx, idx + 1);
                        ConfigManager.get().saveProfile(active);
                        clearAndInit();
                    }
                }),
                new SettingsForm.ButtonDef(HypeText.get("common.delete"), HypeUiTheme.accentLive(), () -> {
                    active.rules.remove(rule);
                    ConfigManager.get().saveProfile(active);
                    clearAndInit();
                })
            ));
        }
    }

    private void buildPitTab(SettingsForm f) {
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.PitConfig p = cfg.pit;
        boolean tr = HypeText.isTurkish();

        // Sub-tab selector
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Genel & Arena", "Arena & Rules"), pitSubTab == 0 ? HypeUiTheme.accentPositive() : 0, () -> {
                pitSubTab = 0;
                f.setScrollY(0);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Profil Foto", "Avatar Block"), pitSubTab == 1 ? HypeUiTheme.accentPositive() : 0, () -> {
                pitSubTab = 1;
                f.setScrollY(0);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("TNT Profilleri", "TNT Profiles"), pitSubTab == 2 ? HypeUiTheme.accentPositive() : 0, () -> {
                pitSubTab = 2;
                f.setScrollY(0);
                clearAndInit();
            })
        ));

        if (pitSubTab == 0) {
            f.sectionHeader(HypeText.tr("Arena İşlemleri", "Arena Controls"));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Arena Kur", "Build Arena"), HypeUiTheme.accentPositive(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().buildArena(world, player != null ? player.getBlockPos() : null),
                        HypeText.tr("Arena kuruldu", "Arena built"))
                ),
                new SettingsForm.ButtonDef(HypeText.tr("Turu Sıfırla", "Reset Round"), HypeUiTheme.accentWarn(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().resetRound(world),
                        HypeText.tr("Tur sıfırlandı", "Round reset"))
                ),
                new SettingsForm.ButtonDef(HypeText.tr("Temizle", "Clear Pit"), 0, () ->
                    runOnServer((world, player) -> PitArenaManager.get().clearPit(world),
                        HypeText.tr("Çukur temizlendi", "Pit cleared"))
                )
            ));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("+25 Blok Doldur", "Fill +25 Blocks"), 0, () ->
                    runOnServer((world, player) -> {
                        var live = LiveService.get().getState();
                        PitArenaManager.get().fillBlocks(world, 25, live.getLatestAvatarUrl(), live.getLatestAvatarUser());
                    }, HypeText.tr("+25 blok eklendi", "Added +25 blocks"))
                ),
                new SettingsForm.ButtonDef(HypeText.tr("Profil Bloğu Al", "Give Avatar Block"), 0, () ->
                    runOnServer((world, player) -> {
                        if (player != null) player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
                    }, HypeText.tr("64 Profil Bloğu verildi", "Gave 64 Avatar Blocks"))
                ),
                new SettingsForm.ButtonDef(HypeText.tr("Çukur Köşesi = Burası", "Mark Origin Here"), 0, () ->
                    runOnServer((world, player) -> {
                        if (player != null) PitArenaManager.get().markArenaOriginHere(world, player.getBlockPos());
                    }, HypeText.tr("Arena başlangıcı işaretlendi", "Arena origin marked"))
                )
            ));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Skoru Sıfırla (W/L)", "Reset Score (W/L)"), HypeUiTheme.accentWarn(), () -> {
                    PitArenaManager.get().resetScore();
                    showToast(HypeText.tr("W/L sıfırlandı", "Score reset"), HypeUiTheme.accentWarn());
                }),
                new SettingsForm.ButtonDef(HypeText.tr("Podyumu Güncelle", "Refresh MVP Podium"), HypeUiTheme.accentPositive(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().refreshMvpPodiumFromRound(world),
                        HypeText.tr("MVP podyumu güncellendi", "MVP podium refreshed"))
                )
            ));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Kalkan Aç (" + p.shieldDurationSec + "s)", "Activate Shield (" + p.shieldDurationSec + "s)"), HypeUiTheme.accentPositive(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().activateShield(world, p.shieldDurationSec, "Streamer"),
                        HypeText.tr("Enerji Kalkanı açıldı", "Energy Shield activated"))
                ),
                new SettingsForm.ButtonDef(HypeText.tr("TNT İmha Et", "Defuse All TNT"), HypeUiTheme.accentLive(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().defuseActiveTnt(world, "Streamer"),
                        HypeText.tr("Tüm TNT'ler imha edildi", "All TNTs defused"))
                )
            ));

            f.sectionHeader(HypeText.tr("Arena Ölçü & Kuralları", "Arena Dimensions & Rules"));
            f.toggleRow(HypeText.tr("Stadyum Teması", "Stadium Theme"), () -> p.stadiumThemeEnabled, v -> { p.stadiumThemeEnabled = v; ConfigManager.get().saveConfig(); });
            f.cycleRow(HypeText.tr("Stadyum Mimarisi", "Stadium Style"),
                () -> (p.stadiumTheme == null ? HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS : p.stadiumTheme).label(tr),
                () -> {
                    p.stadiumTheme = (p.stadiumTheme == null ? HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS : p.stadiumTheme).next();
                    ConfigManager.get().saveConfig();
                });
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Temayı Arenaya Uygula", "Apply Theme to Arena"), HypeUiTheme.accentPositive(), () ->
                    runOnServer((world, player) -> PitArenaManager.get().applyStadiumTheme(world, p.stadiumTheme),
                        HypeText.tr("Stadyum teması uygulandı", "Stadium theme applied"))
                )
            ));
            f.toggleRow(HypeText.tr("Turda Oto Tema Değiş", "Auto-Rotate Theme on Reset"), () -> p.autoRotateThemeOnReset, v -> { p.autoRotateThemeOnReset = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("3D Hasar Yazıları (-X Blok)", "3D Damage Popups (-X Blk)"), () -> p.floatingDamagePopupsEnabled, v -> { p.floatingDamagePopupsEnabled = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Enerji Kalkanı Süresi (sn)", "Energy Shield Duration (s)"), () -> p.shieldDurationSec, 1, 3, 30, v -> { p.shieldDurationSec = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Dev MVP Podyumu", "Giant MVP Podium"), () -> p.mvpPodiumEnabled, v -> { p.mvpPodiumEnabled = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("MVP Canlı Güncelle", "Live MVP Updates"), () -> p.mvpLiveUpdate, v -> { p.mvpLiveUpdate = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("3D TNT Fitil Hologramı", "3D TNT Fuse Hologram"), () -> p.tntHologramHudEnabled, v -> { p.tntHologramHudEnabled = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Çukur Efekt Parçacıkları", "Pit Impact & Fill FX"), () -> p.pitSpawnParticlesEnabled, v -> { p.pitSpawnParticlesEnabled = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("İnince Patla (Hava Koruması)", "Fuse Waits For Landing"), () -> p.fuseWaitsForLanding, v -> { p.fuseWaitsForLanding = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("İniş Fitili (tick)", "Impact Fuse (ticks)"), () -> p.impactFuseTicks, 2, 4, 60, v -> { p.impactFuseTicks = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Dinamik Düşüş Yüksekliği", "Dynamic Spawn Height"), () -> p.dynamicSpawnHeight, v -> { p.dynamicSpawnHeight = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Genişlik (X)", "Width (X)"), () -> p.width, 1, 3, 31, v -> { p.width = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Derinlik (Z)", "Depth (Z)"), () -> p.depth, 1, 3, 31, v -> { p.depth = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Yükseklik (Y)", "Height (Y)"), () -> p.height, 1, 3, 48, v -> { p.height = v; ConfigManager.get().saveConfig(); });
            f.stringRow(HypeText.tr("Duvar Bloğu", "Wall Block"), p.wallBlockId, 64, v -> { p.wallBlockId = v; ConfigManager.get().saveConfig(); });
            f.stringRow(HypeText.tr("Taban Bloğu", "Floor Block"), p.floorBlockId, 64, v -> { p.floorBlockId = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Platform Yükseltisi", "Platform Offset Y"), () -> p.platformOffsetY, 1, 1, 20, v -> { p.platformOffsetY = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Arena Duvarlarını Koru", "Protect Arena Walls"), () -> p.protectArena, v -> { p.protectArena = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("TNT Oyuncuya Hasar Versin", "TNT Damages Player"), () -> p.tntPlayerDamage, v -> { p.tntPlayerDamage = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Tur Süresi (sn)", "Round Duration (s)"), () -> p.roundDurationSec, 10, 10, 3600, v -> { p.roundDurationSec = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Kazanma Hedef %", "Win Target %"), () -> p.winTargetPercent, 5, 10, 100, v -> { p.winTargetPercent = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("%0 Olunca Kaybet", "Lose on 0%"), () -> p.loseOnZeroPercent, v -> { p.loseOnZeroPercent = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Süre Bitince Kaybet", "Lose on Timeout"), () -> p.loseOnTimeout, v -> { p.loseOnTimeout = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Otomatik Yeni Tur", "Auto Reset Round"), () -> p.autoResetOnEnd, v -> { p.autoResetOnEnd = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Yeni Tur Bekleme (sn)", "Reset Delay (s)"), () -> p.resetDelaySec, 1, 1, 60, v -> { p.resetDelaySec = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Otomatik Dolum", "Auto Fill Pit"), () -> p.autoFillEnabled, v -> { p.autoFillEnabled = v; ConfigManager.get().saveConfig(); });
            f.doubleRow(HypeText.tr("Oto Dolum (blok/sn)", "Auto Fill (blk/s)"), () -> p.autoFillBlocksPerSec, 0.5, 0.1, 50.0, v -> { p.autoFillBlocksPerSec = v; ConfigManager.get().saveConfig(); });
        } else if (pitSubTab == 1) {
            f.sectionHeader(HypeText.tr("Profil Fotoğrafı Bloğu", "Profile Photo Block"));
            f.cycleRow(HypeText.tr("Doku Modu", "Texture Mode"), () -> p.avatarBlockMode.label(tr), () -> {
                p.avatarBlockMode = p.avatarBlockMode == HypeConfig.AvatarBlockMode.PER_BLOCK
                    ? HypeConfig.AvatarBlockMode.GLOBAL
                    : HypeConfig.AvatarBlockMode.PER_BLOCK;
                ConfigManager.get().saveConfig();
            });
            f.toggleRow(HypeText.tr("Tam Parlaklık (Okunaklı)", "Full-Bright Photos"), () -> p.avatarFullBright, v -> { p.avatarFullBright = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Video-Duvar Mikro Çerçeve", "Tile Bevel Frame"), () -> p.avatarTileBevel, v -> { p.avatarTileBevel = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Koyduğum Bloğu Dönüştür", "Auto-Convert Placed"), () -> p.autoConvertPlacedBlocks, v -> { p.autoConvertPlacedBlocks = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Foto Çözünürlük (px)", "Avatar Resolution"), () -> p.avatarResolution, 16, 16, 256, v -> {
                p.avatarResolution = v;
                ConfigManager.get().saveConfig();
                AvatarTextureCache.clearCache();
            });
            f.toggleRow(HypeText.tr("Güncelle: Hediye", "Update on Gift"), () -> p.avatarTriggerGift, v -> { p.avatarTriggerGift = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Güncelle: Beğeni", "Update on Like"), () -> p.avatarTriggerLike, v -> { p.avatarTriggerLike = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Güncelle: Takip", "Update on Follow"), () -> p.avatarTriggerFollow, v -> { p.avatarTriggerFollow = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Güncelle: Paylaşım", "Update on Share"), () -> p.avatarTriggerShare, v -> { p.avatarTriggerShare = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Güncelle: Yorum", "Update on Comment"), () -> p.avatarTriggerComment, v -> { p.avatarTriggerComment = v; ConfigManager.get().saveConfig(); });
        } else {
            addTntProfileSection(f, HypeText.tr("TNT Profili: Normal", "TNT Profile: Normal"), p.tntNormal);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Hızlı", "TNT Profile: Fast"), p.tntFast);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Mega", "TNT Profile: Mega"), p.tntMega);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Yağmur", "TNT Profile: Rain"), p.tntRain);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Küme", "TNT Profile: Cluster"), p.tntCluster);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Matkap", "TNT Profile: Drill"), p.tntDrill);
            addTntProfileSection(f, HypeText.tr("TNT Profili: Nükleer", "TNT Profile: Nuke"), p.tntNuke);
        }
    }

    private void addTntProfileSection(SettingsForm f, String title, HypeConfig.TntProfile prof) {
        f.sectionHeader(title);
        f.intRow(HypeText.tr("Fitil Süresi (tick)", "Fuse (ticks)"), () -> prof.fuseTicks, 5, 5, 200, v -> { prof.fuseTicks = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Patlama Gücü", "Power"), () -> (double) prof.power, 0.5, 0.5, 20.0, v -> { prof.power = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Varsayılan Adet", "Count"), () -> prof.count, 1, 1, 50, v -> { prof.count = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Düşme Yüksekliği", "Spawn Height"), () -> prof.spawnHeight, 1.0, 2.0, 40.0, v -> { prof.spawnHeight = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Dağılım Yarıçapı", "Spread Radius"), () -> prof.spreadRadius, 0.5, 0.0, 15.0, v -> { prof.spreadRadius = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Gönderen Adını Yaz", "Show Sender Name"), () -> prof.showSenderName, v -> { prof.showSenderName = v; ConfigManager.get().saveConfig(); });
        f.stringRow(HypeText.tr("Etiket Şablonu", "Name Format"), prof.senderNameFormat, 32, v -> { prof.senderNameFormat = v; ConfigManager.get().saveConfig(); });
    }

    private void buildParkourTab(SettingsForm f) {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        boolean tr = HypeText.isTurkish();

        f.sectionHeader(HypeText.tr("Sky Parkur (Prosedürel Dünya)", "Sky Parkour (Procedural World)"));
        f.infoRow(
            () -> {
                if (SkyParkourBuilder.get().isBuilding()) {
                    return SkyParkourBuilder.get().getBuildPhaseLabel() + ": " + Math.round(SkyParkourBuilder.get().getProgress() * 100) + "%";
                }
                ParkourManager pm = ParkourManager.get();
                SkyParkourCourse.ZoneTheme zone = pm.getCurrentZone();
                return String.format("%s | %s %d/%d | x%d | %s: %d",
                    zone.label(tr),
                    HypeText.tr("Adım", "Step"), pm.getActiveStepIndex(), pm.getTotalSkySteps(),
                    pm.getStepCombo(),
                    HypeText.tr("Düşme", "Falls"), pm.getFalls());
            },
            () -> SkyParkourBuilder.get().isBuilding() ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary()
        );
        f.cycleRow(HypeText.tr("Aktif Harita Tipi", "Active Map Type"), () -> pk.mapType.label(tr), () -> {
            pk.mapType = pk.mapType == HypeConfig.ParkourMapType.SKY
                    ? HypeConfig.ParkourMapType.SPIRAL
                    : HypeConfig.ParkourMapType.SKY;
            ConfigManager.get().saveConfig();
        });
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Yeni Sky Parkur Oluştur", "Generate New Sky Parkour"), HypeUiTheme.accentPositive(), () ->
                runOnServer((world, player) -> {
                    long seed = java.util.concurrent.ThreadLocalRandom.current().nextLong();
                    SkyParkourBuilder.get().startBuild(world, seed, pk.skySteps, pk.skyDifficulty, pk.skyOrigin);
                }, HypeText.tr("Yeni Sky Parkur inşa ediliyor...", "Generating new Sky Parkour..."))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Checkpoint'e Dön", "Back to Checkpoint"), 0, () ->
                runOnServer((world, player) -> ParkourManager.get().teleportToCurrentRespawn(world),
                    HypeText.tr("Checkpoint'e ışınlanıldı", "Teleported to checkpoint"))
            )
        ));
        f.intRow(HypeText.tr("Sky Uzunluk (Adım)", "Sky Length (Steps)"), () -> pk.skySteps, 6, 24, 160, v -> {
            pk.skySteps = v;
            ConfigManager.get().saveConfig();
        });
        f.cycleRow(HypeText.tr("Sky Zorluk", "Sky Difficulty"), () -> pk.skyDifficulty.label(tr), () -> {
            HypeConfig.SkyDifficulty[] vals = HypeConfig.SkyDifficulty.values();
            pk.skyDifficulty = vals[(pk.skyDifficulty.ordinal() + 1) % vals.length];
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Bitince Yeni Sky Parkur", "Auto New Map on Finish"), () -> pk.skyAutoRegenOnFinish, v -> {
            pk.skyAutoRegenOnFinish = v;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Dinamik Gökyüzü Saati", "Dynamic Sky Progression"), () -> pk.skyDynamicTimeEnabled, v -> {
            pk.skyDynamicTimeEnabled = v;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Sky 3D İşaretçiler", "Sky 3D Beacons"), () -> pk.skyBeaconsEnabled, v -> {
            pk.skyBeaconsEnabled = v;
            ConfigManager.get().saveConfig();
        });

        f.sectionHeader(HypeText.tr("Spiral Parkur & Tur Kontrolü", "Spiral Parkour & Run"));
        f.infoRow(
            () -> SpiralMapBuilder.get().isBuilding()
                ? SpiralMapBuilder.get().getBuildPhaseLabel() + ": " + Math.round(SpiralMapBuilder.get().getProgress() * 100) + "%"
                : String.format("%s | %s: %ds | %s: %d",
                    ParkourManager.get().isRunning() ? HypeText.tr("Tur Aktif", "Run Active") : HypeText.tr("Hazır", "Ready"),
                    HypeText.tr("En İyi", "Best"), pk.bestTimeSec,
                    HypeText.tr("Düşme", "Falls"), ParkourManager.get().getFalls()),
            () -> SpiralMapBuilder.get().isBuilding() ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary()
        );
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Spiral Parkuru Kur", "Build Spiral Map"), HypeUiTheme.accentPositive(), () ->
                runOnServer((world, player) -> SpiralMapBuilder.get().startBuild(world, pk.mapOrigin),
                    HypeText.tr("Spiral Parkur kuruluyor...", "Building Spiral Parkour..."))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Mevcut Haritaya Bağla", "Attach Spiral Coords"), 0, () ->
                runOnServer((world, player) -> {
                    SpiralMapBuilder.get().attachEmbeddedCoordinatesOnly(pk.mapOrigin);
                    ParkourManager.get().startRun(world);
                }, HypeText.tr("Spiral koordinatları bağlandı", "Spiral coords attached"))
            )
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Turu Başlat", "Start Run"), 0, () ->
                runOnServer((world, player) -> ParkourManager.get().startRun(world),
                    HypeText.tr("Parkur turu başladı", "Parkour run started"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Turu Sıfırla", "Reset Run"), HypeUiTheme.accentWarn(), () ->
                runOnServer((world, player) -> ParkourManager.get().resetRun(world),
                    HypeText.tr("Parkur turu sıfırlandı", "Parkour run reset"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Rekoru Sıfırla", "Reset Best"), 0, () -> {
                ParkourManager.get().resetBestTime();
                showToast(HypeText.tr("Rekor sıfırlandı", "Best time reset"), HypeUiTheme.accentWarn());
            })
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Kurulum Konumu = Burası", "Set Build Origin"), 0, () ->
                runOnServer((world, player) -> {
                    if (player != null) {
                        var bp = player.getBlockPos();
                        pk.mapOrigin = new HypeConfig.Pos3(bp.getX(), bp.getY(), bp.getZ());
                        ConfigManager.get().saveConfig();
                    }
                }, HypeText.tr("Kurulum konumu ayarlandı", "Build origin updated"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Konum (0,0,0)", "Origin (0,0,0)"), 0, () -> {
                pk.mapOrigin = new HypeConfig.Pos3(0, 0, 0);
                ConfigManager.get().saveConfig();
                showToast("Origin (0,0,0)", HypeUiTheme.accentPositive());
            })
        ));

        f.sectionHeader(HypeText.tr("Özel Harita İşaretleri", "Map Markers"));
        f.infoRow(
            () -> String.format("Start(%d,%d,%d)  Finish(%d,%d,%d)  CP:%d  FallY:%d",
                pk.startPos.x, pk.startPos.y, pk.startPos.z,
                pk.finishPos.x, pk.finishPos.y, pk.finishPos.z,
                pk.checkpoints.size(), pk.fallY),
            HypeUiTheme::textPrimary
        );
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Başlangıç = Burası", "Set Start"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().markStartHere(p),
                    HypeText.tr("Başlangıç işaretlendi", "Start marked"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("+ Checkpoint Ekle", "Add CP"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().addCheckpointHere(p),
                    HypeText.tr("Checkpoint eklendi", "Checkpoint added"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Bitiş = Burası", "Set Finish"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().markFinishHere(p),
                    HypeText.tr("Bitiş işaretlendi", "Finish marked"))
            )
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Düşme Y = Burası", "Set Fall Y"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().setFallYHere(p),
                    HypeText.tr("Düşme sınırı kaydedildi", "Fall Y saved"))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("CP Temizle", "Clear CPs"), HypeUiTheme.accentLive(), () ->
                runOnServer((w, p) -> ParkourManager.get().clearCheckpoints(),
                    HypeText.tr("Checkpoint'ler silindi", "Checkpoints cleared"))
            )
        ));

        f.sectionHeader(HypeText.tr("Genel & Trol Parametreleri", "Parkour & Troll Tuning"));
        f.toggleRow(HypeText.tr("Kurmadan Önce Alanı Temizle", "Clear Area Before Build"), () -> pk.clearAreaBeforeBuild, v -> { pk.clearAreaBeforeBuild = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Yere Düşünce Say", "Count Floor Touch Fall"), () -> pk.fallOnGroundEnabled, v -> { pk.fallOnGroundEnabled = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Düşme Eşiği (blok)", "Fall Drop Threshold"), () -> pk.fallDropThreshold, 1, 0, 40, v -> { pk.fallDropThreshold = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Düşme Sınırı (Y)", "Fall Y"), () -> pk.fallY, 1, -256, 320, v -> { pk.fallY = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Düşünce Otomatik Dön", "Auto Respawn on Fall"), () -> pk.autoRespawnOnFall, v -> { pk.autoRespawnOnFall = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Kurulum Hızı (blok/tick)", "Build Speed (blk/tick)"), () -> pk.blocksPerTickBuild, 512, 256, 16384, v -> { pk.blocksPerTickBuild = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("İtme Gücü", "Knockback Strength"), () -> pk.knockbackStrength, 0.1, 0.1, 5.0, v -> { pk.knockbackStrength = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("İtme Yukarı", "Knockback Upward"), () -> pk.knockbackUpward, 0.05, 0.0, 2.0, v -> { pk.knockbackUpward = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Körlük Süresi (sn)", "Blindness (s)"), () -> pk.blindnessSec, 1, 1, 60, v -> { pk.blindnessSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Bulantı Süresi (sn)", "Nausea (s)"), () -> pk.nauseaSec, 1, 1, 60, v -> { pk.nauseaSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yavaşlık Süresi (sn)", "Slowness (s)"), () -> pk.slownessSec, 1, 1, 60, v -> { pk.slownessSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yavaşlık Seviyesi", "Slowness Amp"), () -> pk.slownessAmp, 1, 0, 5, v -> { pk.slownessAmp = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Hız Süresi (sn)", "Speed (s)"), () -> pk.speedSec, 1, 1, 60, v -> { pk.speedSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Hız Seviyesi", "Speed Amp"), () -> pk.speedAmp, 1, 0, 5, v -> { pk.speedAmp = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Zıplama Süresi (sn)", "Jump Boost (s)"), () -> pk.jumpBoostSec, 1, 1, 60, v -> { pk.jumpBoostSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Zıplama Seviyesi", "Jump Boost Amp"), () -> pk.jumpBoostAmp, 1, 0, 5, v -> { pk.jumpBoostAmp = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yavaş Düşüş (sn)", "Slow Falling (s)"), () -> pk.slowFallingSec, 1, 1, 60, v -> { pk.slowFallingSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Buz Zemin Yarıçap", "Ice Radius"), () -> pk.iceRadius, 1, 1, 5, v -> { pk.iceRadius = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Buz Zemin Süre (sn)", "Ice Duration (s)"), () -> pk.iceDurationSec, 1, 1, 30, v -> { pk.iceDurationSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Cam Duvar Mesafe", "Glass Wall Dist"), () -> pk.glassWallDistance, 1, 1, 6, v -> { pk.glassWallDistance = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Cam Duvar Süre (sn)", "Glass Wall Dur (s)"), () -> pk.glassWallDurationSec, 1, 1, 30, v -> { pk.glassWallDurationSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Blok Yok Etme Süre (sn)", "Vanish Block (s)"), () -> pk.vanishBlockDurationSec, 1, 1, 30, v -> { pk.vanishBlockDurationSec = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Güvenli TNT Gücü", "Safe TNT Power"), () -> (double) pk.tntPower, 0.5, 0.5, 10.0, v -> { pk.tntPower = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Güvenli TNT Fitil", "Safe TNT Fuse"), () -> pk.tntFuseTicks, 5, 10, 100, v -> { pk.tntFuseTicks = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güvenli TNT Hasar Versin", "Safe TNT Player Damage"), () -> pk.safeTntPlayerDamage, v -> { pk.safeTntPlayerDamage = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("3D Checkpoint Işın İşareti", "3D Checkpoint Beacons"), () -> pk.worldBeaconsEnabled, v -> { pk.worldBeaconsEnabled = v; ConfigManager.get().saveConfig(); });
    }

    private void buildHudTab(SettingsForm f) {
        HypeConfig.HudConfig h = ConfigManager.get().config().hud;
        boolean tr = HypeText.isTurkish();

        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Yerleşim & Hedef", "Layout & Goal"), hudSubTab == 0 ? HypeUiTheme.accentPositive() : 0, () -> {
                hudSubTab = 0;
                f.setScrollY(0);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Renk Paleti", "Color Palette"), hudSubTab == 1 ? HypeUiTheme.accentPositive() : 0, () -> {
                hudSubTab = 1;
                f.setScrollY(0);
                clearAndInit();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Widget'lar", "Widgets"), hudSubTab == 2 ? HypeUiTheme.accentPositive() : 0, () -> {
                hudSubTab = 2;
                f.setScrollY(0);
                clearAndInit();
            })
        ));

        if (hudSubTab == 0) {
            f.sectionHeader(HypeText.tr("HUD Düzenleyici & Yerleşim", "HUD Layout & Editor"));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("HUD Yerleşimini Düzenle", "Open HUD Editor"), HypeUiTheme.accentPositive(), () ->
                    MinecraftClient.getInstance().setScreen(new HudEditorScreen(this))
                ),
                new SettingsForm.ButtonDef("16:9", 0, () -> {
                    h.applyPreset(HypeConfig.HudPreset.HORIZONTAL_16_9);
                    ConfigManager.get().saveConfig();
                    showToast("16:9", HypeUiTheme.accentPositive());
                }),
                new SettingsForm.ButtonDef("9:16", 0, () -> {
                    h.applyPreset(HypeConfig.HudPreset.VERTICAL_9_16);
                    ConfigManager.get().saveConfig();
                    showToast("9:16", HypeUiTheme.accentPositive());
                })
            ));
            f.toggleRow(HypeText.tr("HUD Göster", "Show HUD"), () -> h.enabled, v -> { h.enabled = v; ConfigManager.get().saveConfig(); });
            f.cycleRow(HypeText.tr("HUD Yoğunluğu", "HUD Density"), () -> h.density.label(tr), () -> {
                HypeConfig.HudDensity[] vals = HypeConfig.HudDensity.values();
                h.density = vals[(h.density.ordinal() + 1) % vals.length];
                ConfigManager.get().saveConfig();
            });
            f.doubleRow(HypeText.tr("Genel Ölçek", "Global Scale"), () -> (double) h.scaleGlobal, 0.05, 0.5, 2.0, v -> { h.scaleGlobal = v.floatValue(); ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Büyük Hediye Min Coin", "Big Alert Min Coins"), () -> h.bigAlertMinCoins, 10, 1, 100000, v -> { h.bigAlertMinCoins = v; ConfigManager.get().saveConfig(); });
            f.doubleRow(HypeText.tr("Büyük Hediye Süresi (sn)", "Big Alert Dur (s)"), () -> (double) h.bigAlertDurationSec, 0.5, 1.0, 15.0, v -> { h.bigAlertDurationSec = v.floatValue(); ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Hediye Kartı Göster", "Show Gift Cards"), () -> h.giftToastEnabled, v -> { h.giftToastEnabled = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Hediye Kartı Min Coin", "Gift Card Min Coins"), () -> h.giftToastMinCoins, 1, 1, 100000, v -> { h.giftToastMinCoins = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Max Eşzamanlı Kart", "Max Stacked Cards"), () -> h.giftAlertMaxCards, 1, 1, 5, v -> { h.giftAlertMaxCards = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Combo Penceresi (ms)", "Combo Window (ms)"), () -> h.giftComboWindowMs, 1000, 0, 20000, v -> { h.giftComboWindowMs = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Liderlikte Tur MVP Göster", "Leaderboard Round MVP"), () -> h.leaderboardShowMvpDestroyers, v -> { h.leaderboardShowMvpDestroyers = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Beğeni-TNT Çubuğu", "Like-to-TNT Bar"), () -> h.showLikeTntProgress, v -> { h.showLikeTntProgress = v; ConfigManager.get().saveConfig(); });
            f.cycleRow(HypeText.tr("Hedef Türü", "Goal Type"), () -> h.goalType.label(tr), () -> {
                h.goalType = h.goalType == HypeConfig.GoalType.LIKES ? HypeConfig.GoalType.DIAMONDS : HypeConfig.GoalType.LIKES;
                LiveService.get().resetGoalCycle();
                ConfigManager.get().saveConfig();
            });
            f.intRow(HypeText.tr("Hedef Değeri", "Goal Target"), () -> h.goalTarget, 500, 10, 10_000_000, v -> {
                h.goalTarget = v;
                LiveService.get().resetGoalCycle();
                ConfigManager.get().saveConfig();
            });
            f.stringRow(HypeText.tr("Hedef Başlığı", "Goal Label"), h.goalLabel, 32, v -> { h.goalLabel = v; ConfigManager.get().saveConfig(); });
            f.toggleRow(HypeText.tr("Hedef Dolunca Otomatik Artır", "Auto-Repeat Goal"), () -> h.goalAutoRepeat, v -> { h.goalAutoRepeat = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Rehber Satır Limiti", "Gift Guide Max Rows"), () -> h.giftGuideMaxRows, 1, 1, 12, v -> { h.giftGuideMaxRows = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Canlı Akış Satır Limiti", "Feed Max Rows"), () -> h.eventFeedMaxRows, 1, 1, 12, v -> { h.eventFeedMaxRows = v; ConfigManager.get().saveConfig(); });
            f.intRow(HypeText.tr("Liderlik Satır Limiti", "Leaderboard Max Rows"), () -> h.leaderboardMaxRows, 1, 1, 10, v -> { h.leaderboardMaxRows = v; ConfigManager.get().saveConfig(); });
        } else if (hudSubTab == 1) {
            f.sectionHeader(HypeText.tr("Hazır Stüdyo Temaları", "Studio Theme Presets"));
            f.palettePreviewRow(
                HypeText.tr("Canlı Palet Önizleme", "Live Palette Swatches"),
                List.of(() -> h.bgColor, () -> h.panelColor, () -> h.borderColor, () -> h.textPrimary, () -> h.accentLive, () -> h.accentPositive, () -> h.accentWarn)
            );
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef("Obsidian", h.themePreset == HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON ? HypeUiTheme.accentLive() : 0, () -> {
                    HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON.applyTo(h);
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeConfig.StudioThemePreset.OBSIDIAN_CRIMSON.label(tr), HypeUiTheme.accentLive());
                }),
                new SettingsForm.ButtonDef(HypeText.tr("Zümrüt", "Emerald"), h.themePreset == HypeConfig.StudioThemePreset.ESPORTS_EMERALD ? HypeUiTheme.accentPositive() : 0, () -> {
                    HypeConfig.StudioThemePreset.ESPORTS_EMERALD.applyTo(h);
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeConfig.StudioThemePreset.ESPORTS_EMERALD.label(tr), HypeUiTheme.accentPositive());
                }),
                new SettingsForm.ButtonDef(HypeText.tr("Altın", "Gold"), h.themePreset == HypeConfig.StudioThemePreset.CHAMPIONSHIP_GOLD ? HypeUiTheme.accentWarn() : 0, () -> {
                    HypeConfig.StudioThemePreset.CHAMPIONSHIP_GOLD.applyTo(h);
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeConfig.StudioThemePreset.CHAMPIONSHIP_GOLD.label(tr), HypeUiTheme.accentWarn());
                })
            ));
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Karbon", "Slate"), h.themePreset == HypeConfig.StudioThemePreset.MONOCHROME_SLATE ? HypeUiTheme.accentPositive() : 0, () -> {
                    HypeConfig.StudioThemePreset.MONOCHROME_SLATE.applyTo(h);
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeConfig.StudioThemePreset.MONOCHROME_SLATE.label(tr), HypeUiTheme.textPrimary());
                }),
                new SettingsForm.ButtonDef(HypeText.tr("Arktik", "Arctic"), h.themePreset == HypeConfig.StudioThemePreset.ARCTIC_CARBON ? 0xFF56AED4 : 0, () -> {
                    HypeConfig.StudioThemePreset.ARCTIC_CARBON.applyTo(h);
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeConfig.StudioThemePreset.ARCTIC_CARBON.label(tr), 0xFF56AED4);
                })
            ));

            f.sectionHeader(HypeText.tr("Düz Mat Renk Paleti (Hex)", "Flat Matte Colors (Hex)"));
            f.colorRow(HypeText.tr("Arka Plan", "Background"), () -> h.bgColor, v -> { h.bgColor = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Panel Rengi", "Panel Color"), () -> h.panelColor, v -> { h.panelColor = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Kenarlık", "Border"), () -> h.borderColor, v -> { h.borderColor = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Ana Yazı", "Text Primary"), () -> h.textPrimary, v -> { h.textPrimary = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("İkincil Yazı", "Text Secondary"), () -> h.textSecondary, v -> { h.textSecondary = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Canlı Vurgu", "Accent Live"), () -> h.accentLive, v -> { h.accentLive = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Pozitif Vurgu", "Accent Positive"), () -> h.accentPositive, v -> { h.accentPositive = v; ConfigManager.get().saveConfig(); });
            f.colorRow(HypeText.tr("Uyarı Vurgu", "Accent Warn"), () -> h.accentWarn, v -> { h.accentWarn = v; ConfigManager.get().saveConfig(); });
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Paleti Sıfırla", "Reset Palette"), HypeUiTheme.accentWarn(), () -> {
                    h.bgColor = "#141417";
                    h.panelColor = "#1B1B1F";
                    h.borderColor = "#2E2E36";
                    h.textPrimary = "#F0F0F2";
                    h.textSecondary = "#9E9EA8";
                    h.accentLive = "#C94040";
                    h.accentPositive = "#3FA363";
                    h.accentWarn = "#C9923A";
                    ConfigManager.get().saveConfig();
                    clearAndInit();
                    showToast(HypeText.tr("Palet sıfırlandı", "Palette reset"), HypeUiTheme.accentWarn());
                })
            ));
        } else {
            f.sectionHeader(HypeText.tr("Widget Görünürlük, Ölçek & Opaklık", "Widgets Visibility, Scale & Opacity"));
            for (var entry : h.widgets.entrySet()) {
                String wid = entry.getKey();
                String wLabel = widgetDisplayName(wid, tr);
                HypeConfig.WidgetLayout wl = entry.getValue();
                f.toggleRow(wLabel, () -> wl.enabled, v -> { wl.enabled = v; ConfigManager.get().saveConfig(); });
                f.doubleRow("  " + wLabel + " " + HypeText.tr("Ölçek", "Scale"), () -> (double) wl.scale, 0.05, 0.6, 1.8, v -> { wl.scale = v.floatValue(); ConfigManager.get().saveConfig(); });
                f.doubleRow("  " + wLabel + " " + HypeText.tr("Opaklık", "Opacity"), () -> (double) wl.opacity, 0.05, 0.1, 1.0, v -> { wl.opacity = v.floatValue(); ConfigManager.get().saveConfig(); });
            }
        }
    }

    private static String widgetDisplayName(String wid, boolean tr) {
        return switch (wid) {
            case "live_bar" -> tr ? "Canlı Yayın Çubuğu" : "Live Stream Bar";
            case "game_bar" -> tr ? "Oyun Durum Paneli" : "Game Status Panel";
            case "hype_meter" -> tr ? "hype Ölçer" : "hype Meter";
            case "queue_pill" -> tr ? "Kuyruk Göstergesi" : "Queue Indicator";
            case "parkour_altimeter" -> tr ? "Parkur Yükseklik" : "Parkour Altimeter";
            case "studio_banner" -> tr ? "Biyom / Checkpoint Banner" : "Biome / Checkpoint Banner";
            case "gift_guide" -> tr ? "Hediye Rehberi" : "Gift Guide";
            case "goal_bar" -> tr ? "Hedef Çubuğu" : "Goal Bar";
            case "event_feed" -> tr ? "Canlı Akış" : "Live Feed";
            case "leaderboard" -> tr ? "Liderlik / MVP" : "Leaderboard / MVP";
            case "brand_mark" -> tr ? "Stüdyo Rozeti" : "Studio Badge";
            default -> wid;
        };
    }

    private void buildSystemTab(SettingsForm f) {
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.SystemConfig s = cfg.system;
        boolean tr = HypeText.isTurkish();

        f.sectionHeader(HypeText.tr("Genel & Dil", "General & Language"));
        f.cycleRow(HypeText.tr("Dil / Language", "Language"), () -> "en".equalsIgnoreCase(s.language) ? "English" : "Türkçe", () -> {
            s.language = "en".equalsIgnoreCase(s.language) ? "tr" : "en";
            ConfigManager.get().saveConfig();
            clearAndInit();
        });
        f.cycleRow(HypeText.tr("Aktif Oyun Modu", "Active Game Mode"), () -> s.activeGameMode.label(tr), () -> {
            GameModeType[] modes = {GameModeType.PIT_TNT, GameModeType.PARKOUR, GameModeType.NONE};
            int idx = 0;
            for (int i = 0; i < modes.length; i++) if (modes[i] == s.activeGameMode) idx = i;
            ConfigManager.get().switchGameMode(modes[(idx + 1) % modes.length]);
            clearAndInit();
        });
        f.toggleRow(HypeText.tr("Özel Menü Teması", "Custom Studio Menus"), () -> s.customMenuThemeEnabled, v -> {
            s.customMenuThemeEnabled = v;
            ConfigManager.get().saveConfig();
        });
        f.cycleRow(HypeText.tr("Gökyüzü Işık Modu", "Studio Sky Mood"), () -> s.studioSkyMood.label(tr), () -> {
            HypeConfig.StudioSkyMood[] moods = HypeConfig.StudioSkyMood.values();
            s.studioSkyMood = moods[(s.studioSkyMood.ordinal() + 1) % moods.length];
            ConfigManager.get().saveConfig();
            runOnServer((w, p) -> w.setTimeOfDay(s.studioSkyMood.timeOfDay()), s.studioSkyMood.label(tr));
        });

        f.sectionHeader(HypeText.tr("Ses & TTS Sesli Okuma", "Sound & Windows TTS"));
        f.toggleRow(HypeText.tr("Oyun İçi Sesler", "Mod Sounds"), () -> s.soundsEnabled, v -> { s.soundsEnabled = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Ses Seviyesi", "Sound Volume"), () -> (double) s.soundVolume, 0.1, 0.0, 2.0, v -> { s.soundVolume = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("TTS Sesli Okuma", "TTS Voice Readout"), () -> s.ttsEnabled, v -> { s.ttsEnabled = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("TTS Min Coin", "TTS Min Coins"), () -> s.ttsMinCoins, 5, 0, 100000, v -> { s.ttsMinCoins = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("TTS Hız (-10..10)", "TTS Rate"), () -> s.ttsRate, 1, -10, 10, v -> { s.ttsRate = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("TTS Ses (0..100)", "TTS Volume"), () -> s.ttsVolume, 5, 0, 100, v -> { s.ttsVolume = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("TTS Kuyruk Limiti", "TTS Max Queue"), () -> s.ttsMaxQueue, 1, 1, 16, v -> { s.ttsMaxQueue = v; ConfigManager.get().saveConfig(); });
        f.stringRow(HypeText.tr("TTS Şablonu", "TTS Template"), s.ttsTemplate, 96, v -> { s.ttsTemplate = v; ConfigManager.get().saveConfig(); });
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef("TTS Test", 0, () -> {
                TtsService.get().speakRaw(HypeText.tr("hype ses testi başarılı", "hype voice test ready"));
                showToast("TTS Test", HypeUiTheme.accentPositive());
            })
        ));

        f.sectionHeader(HypeText.tr("Kuyruk & Lag Koruması", "Queue & Lag Protection"));
        f.intRow(HypeText.tr("Max Aksiyon / sn", "Max Actions / s"), () -> s.maxActionsPerSecond, 2, 1, 100, v -> { s.maxActionsPerSecond = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Max TNT / sn", "Max TNT / s"), () -> s.maxTntPerSecond, 1, 1, 60, v -> { s.maxTntPerSecond = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Max Kuyruk Boyutu", "Max Queue Size"), () -> s.maxQueueSize, 50, 10, 5000, v -> { s.maxQueueSize = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Stüdyo Kontrolü (Reach & Hızlı Koyma)", "Studio Reach & Fast Place"));
        f.toggleRow(HypeText.tr("Uzak Erişim (Reach)", "Extended Reach"), () -> s.studioReachEnabled, v -> { s.studioReachEnabled = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Erişim Mesafesi", "Reach Distance"), () -> s.studioReachDistance, 2.5, 4.5, 64.0, v -> { s.studioReachDistance = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Hızlı Blok Koyma (Sağ Tık)", "Fast Place (Hold RMB)"), () -> s.fastPlaceEnabled, v -> { s.fastPlaceEnabled = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Lisans & Sıfırlama", "License & Reset"));
        var payload = LicenseManager.getCurrentPayload();
        String validUntil = payload == null ? "-" : DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochSecond(payload.verifiedUntil));
        String planText = LicenseManager.formatPlanLabel(tr) + " • " + LicenseManager.formatRemainingTime(tr);
        String devInfo = payload != null && payload.maxDevices > 1
            ? (" | " + HypeText.tr("Cihaz: ", "Devices: ") + payload.usedDevices + "/" + payload.maxDevices)
            : "";
        f.infoRow(HypeText.tr("Lisans Kodu: ", "Key: ") + LicenseManager.getMaskedCode() + " (" + planText + devInfo + ")", HypeUiTheme.textPrimary());
        String shortId = HwidProvider.getShortHwid();
        if (shortId.length() > 12) shortId = shortId.substring(0, 12);
        f.infoRow("HWID: " + shortId + " | " + HypeText.tr("Çevrimdışı: ", "Offline: ") + validUntil, HypeUiTheme.textSecondary());
        f.stringRow(HypeText.tr("Lisans Sunucusu", "License URL"), s.licenseServerUrl, 128, v -> { s.licenseServerUrl = v; ConfigManager.get().saveConfig(); });
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Lisansı Değiştir", "Change License"), HypeUiTheme.accentWarn(), () -> {
                LicenseManager.clearLocalLicense();
                MinecraftClient.getInstance().setScreen(new ActivationScreen());
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Tüm Ayarları Sıfırla", "Reset All Defaults"), HypeUiTheme.accentLive(), () -> {
                long now = System.currentTimeMillis();
                if (now > resetConfirmUntilMs) {
                    resetConfirmUntilMs = now + 4000L;
                    showToast(HypeText.tr("Tekrar tıkla: Sıfırla", "Click again to Reset"), HypeUiTheme.accentLive());
                    return;
                }
                resetConfirmUntilMs = 0;
                ConfigManager.get().resetAllToDefaults();
                clearAndInit();
                showToast(HypeText.tr("Varsayılanlara sıfırlandı", "Reset to defaults"), HypeUiTheme.accentWarn());
            })
        ));
    }

    private void buildAdminTab(SettingsForm f) {
        if (!LicenseManager.isAdmin()) {
            f.infoRow(HypeText.tr("Yönetici lisansı doğrulanmadı.", "Admin license not verified."), HypeUiTheme.accentLive());
            return;
        }
        boolean tr = HypeText.isTurkish();
        if (!adminLoadedOnce && !adminBusy) {
            refreshAdminData(false);
        }

        f.sectionHeader(HypeText.tr("Sunucu Durumu (Canlı)", "Server Overview (Live)"));
        if (adminBusy && adminStats == null) {
            f.infoRow(HypeText.tr("Sunucudan lisans bilgileri çekiliyor...", "Fetching license data from server..."), HypeUiTheme.accentWarn());
        } else if (adminStats != null) {
            String summary = HypeText.tr("Toplam: ", "Total: ") + adminStats.total()
                + " | " + HypeText.tr("Aktif: ", "Active: ") + adminStats.active()
                + " | " + HypeText.tr("Boşta: ", "Unbound: ") + adminStats.unbound()
                + " | " + HypeText.tr("Deneme: ", "Trial: ") + adminStats.trials()
                + " | " + HypeText.tr("Süre Doldu: ", "Expired: ") + adminStats.expired()
                + " | " + HypeText.tr("İptal: ", "Revoked: ") + adminStats.revoked();
            f.infoRow(summary, HypeUiTheme.textPrimary());
        }
        if (!adminError.isBlank()) {
            f.infoRow(HypeText.tr("Hata: ", "Error: ") + LicenseManager.translateErrorCode(adminError), HypeUiTheme.accentLive());
        }
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(
                adminBusy ? HypeText.tr("Yükleniyor...", "Loading...") : HypeText.tr("Sunucudan Yenile", "Refresh from Server"),
                0,
                () -> { if (!adminBusy) refreshAdminData(true); }
            )
        ));

        f.sectionHeader(HypeText.tr("Hızlı Tek Tıkla Kod Oluştur", "Quick One-Click Key Presets"));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("2s Deneme", "2h Trial"), HypeUiTheme.accentWarn(), () -> createPresetOnServer("trial2h")),
            new SettingsForm.ButtonDef(HypeText.tr("24s Deneme", "24h Trial"), HypeUiTheme.accentWarn(), () -> createPresetOnServer("trial24h")),
            new SettingsForm.ButtonDef(HypeText.tr("3 Gün Deneme", "3d Trial"), HypeUiTheme.accentWarn(), () -> createPresetOnServer("3d")),
            new SettingsForm.ButtonDef(HypeText.tr("7 Gün", "7 Days"), HypeUiTheme.accentPositive(), () -> createPresetOnServer("7d"))
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("30 Gün", "30 Days"), HypeUiTheme.accentPositive(), () -> createPresetOnServer("30d")),
            new SettingsForm.ButtonDef(HypeText.tr("90 Gün", "90 Days"), HypeUiTheme.accentPositive(), () -> createPresetOnServer("90d")),
            new SettingsForm.ButtonDef(HypeText.tr("1 Yıl", "1 Year"), HypeUiTheme.accentPositive(), () -> createPresetOnServer("365d")),
            new SettingsForm.ButtonDef(HypeText.tr("Süresiz", "Lifetime"), 0xFF3E6899, () -> createPresetOnServer("lifetime"))
        ));

        f.sectionHeader(HypeText.tr("Özel Süreli / Deneme Kod Oluştur", "Custom Timed / Trial Generator"));
        f.cycleRow(HypeText.tr("Lisans Tipi", "License Type"), () -> switch (adminKind) {
            case 1 -> HypeText.tr("Deneme (Cihaz Başı 1 Hak)", "Trial (1 per HWID)");
            case 2 -> HypeText.tr("Süresiz (Lifetime)", "Lifetime");
            default -> HypeText.tr("Süreli Standart", "Timed Standard");
        }, () -> {
            adminKind = (adminKind + 1) % 3;
            if (adminKind == 1 && adminDays == 30 && adminHours == 0) {
                adminDays = 0;
                adminHours = 24;
            } else if (adminKind == 0 && adminDays == 0 && adminHours == 0) {
                adminDays = 30;
            }
            clearAndInit();
        });
        if (adminKind != 2) {
            f.intRow(HypeText.tr("Süre (Gün)", "Duration (Days)"), () -> adminDays, 1, 0, 3650, v -> adminDays = v);
            f.intRow(HypeText.tr("Ek Saat", "Extra Hours"), () -> adminHours, 1, 0, 72, v -> adminHours = v);
            f.intRow(HypeText.tr("Ek Dakika", "Extra Minutes"), () -> adminMinutes, 5, 0, 59, v -> adminMinutes = v);
            f.cycleRow(HypeText.tr("Geri Sayım Modu", "Countdown Mode"), () -> adminFixedExpiry
                ? HypeText.tr("Oluşturulduğu Anda Başlar", "Starts Immediately")
                : HypeText.tr("İlk Kullanımda Başlar", "Starts on First Activation"),
                () -> { adminFixedExpiry = !adminFixedExpiry; clearAndInit(); }
            );
        }
        f.intRow(HypeText.tr("Cihaz Hakkı", "Max Devices"), () -> adminDevices, 1, 1, 20, v -> adminDevices = v);
        f.intRow(HypeText.tr("Kod Adedi", "Key Count"), () -> adminCount, 1, 1, 25, v -> adminCount = v);
        f.stringRow(HypeText.tr("Not / Müşteri Adı", "Note / Customer"), adminNote, 48, v -> adminNote = v);
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(
                HypeText.tr("Sunucuda Kod Oluştur", "Generate on Server"),
                HypeUiTheme.accentPositive(),
                this::createCustomOnServer
            )
        ));

        if (!adminLastCreatedCode.isBlank()) {
            f.infoRow(HypeText.tr("Son Oluşturulan: ", "Last Created: ") + adminLastCreatedCode, HypeUiTheme.accentPositive());
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(HypeText.tr("Kodu Tekrar Kopyala", "Copy Code Again"), 0, () -> {
                    MinecraftClient.getInstance().keyboard.setClipboard(adminLastCreatedCode);
                    showToast(HypeText.tr("Panoya kopyalandı", "Copied to clipboard"), HypeUiTheme.accentPositive());
                })
            ));
        }

        f.sectionHeader(HypeText.tr("Sunucudaki Lisanslar", "Server Licenses"));
        String[] filters = {"ALL", "ACTIVE", "UNBOUND", "EXPIRED", "REVOKED"};
        f.cycleRow(HypeText.tr("Durum Filtresi", "Status Filter"), () -> switch (adminStatusFilter) {
            case "ACTIVE" -> HypeText.tr("Aktif", "Active");
            case "UNBOUND" -> HypeText.tr("Boşta (Kullanılmadı)", "Unbound");
            case "EXPIRED" -> HypeText.tr("Süresi Doldu", "Expired");
            case "REVOKED" -> HypeText.tr("İptal Edildi", "Revoked");
            default -> HypeText.tr("Tümü", "All");
        }, () -> {
            int idx = 0;
            for (int i = 0; i < filters.length; i++) if (filters[i].equals(adminStatusFilter)) idx = i;
            adminStatusFilter = filters[(idx + 1) % filters.length];
            refreshAdminData(false);
        });

        if (adminRows.isEmpty()) {
            f.infoRow(
                adminBusy ? HypeText.tr("Liste yükleniyor...", "Loading list...") : HypeText.tr("Bu filtrede lisans yok.", "No licenses match this filter."),
                HypeUiTheme.textSecondary()
            );
        } else {
            for (LicenseManager.AdminLicenseRow row : adminRows) {
                String stText = switch (row.status()) {
                    case "ACTIVE" -> HypeText.tr("AKTİF", "ACTIVE");
                    case "UNBOUND" -> HypeText.tr("BOŞTA", "UNBOUND");
                    case "EXPIRED" -> HypeText.tr("BİTTİ", "EXPIRED");
                    case "CLAIM_EXPIRED" -> HypeText.tr("TESLİM BİTTİ", "CLAIM EXPIRED");
                    case "REVOKED" -> HypeText.tr("İPTAL", "REVOKED");
                    default -> row.status();
                };
                int rowColor = switch (row.status()) {
                    case "ACTIVE" -> HypeUiTheme.accentPositive();
                    case "REVOKED", "EXPIRED", "CLAIM_EXPIRED" -> HypeUiTheme.accentLive();
                    default -> HypeUiTheme.textPrimary();
                };
                String durLabel = LicenseManager.formatDurationCompact(row.remainingSec(), tr);
                String notePart = row.note() != null && !row.note().isBlank() ? (" | " + row.note()) : "";
                String adminTag = row.isAdmin() ? (tr ? " [YÖNETİCİ]" : " [ADMIN]") : "";
                String trialTag = row.isTrial() ? (tr ? " [DENEME]" : " [TRIAL]") : "";
                String headerLine = row.code() + " [" + stText + "]" + adminTag + trialTag
                    + " • " + durLabel
                    + " • " + row.usedDevices() + "/" + row.maxDevices()
                    + notePart;
                f.infoRow(headerLine, rowColor);

                List<SettingsForm.ButtonDef> acts = new ArrayList<>();
                acts.add(new SettingsForm.ButtonDef(HypeText.get("common.copy"), 0, () -> {
                    MinecraftClient.getInstance().keyboard.setClipboard(row.code());
                    showToast(HypeText.tr("Kopyalandı: ", "Copied: ") + row.code(), HypeUiTheme.accentPositive());
                }));
                if (row.durationSec() != null || row.expiresAt() != null) {
                    acts.add(new SettingsForm.ButtonDef("+7" + (tr ? "g" : "d"), HypeUiTheme.accentPositive(), () ->
                        manageOnServer("extend", row.code(), 7, 0)));
                }
                if (row.usedDevices() > 0 && !row.isAdmin()) {
                    acts.add(new SettingsForm.ButtonDef(HypeText.tr("HWID Sıfırla", "Reset HWID"), HypeUiTheme.accentWarn(), () ->
                        manageOnServer("reset_hwid", row.code(), 0, 0)));
                }
                if (!row.isAdmin()) {
                    if ("REVOKED".equals(row.status())) {
                        acts.add(new SettingsForm.ButtonDef(HypeText.tr("Aktif Et", "Unrevoke"), HypeUiTheme.accentPositive(), () ->
                            manageOnServer("unrevoke", row.code(), 0, 0)));
                    } else {
                        acts.add(new SettingsForm.ButtonDef(HypeText.tr("İptal", "Revoke"), HypeUiTheme.accentWarn(), () ->
                            manageOnServer("revoke", row.code(), 0, 0)));
                    }
                    acts.add(new SettingsForm.ButtonDef(HypeText.get("common.delete"), HypeUiTheme.accentLive(), () -> {
                        long now = System.currentTimeMillis();
                        if (!row.code().equals(adminDeleteConfirmCode) || now > adminDeleteConfirmUntilMs) {
                            adminDeleteConfirmCode = row.code();
                            adminDeleteConfirmUntilMs = now + 4000L;
                            showToast(HypeText.tr("Tekrar tıkla: Sil", "Click again to Delete"), HypeUiTheme.accentLive());
                            return;
                        }
                        adminDeleteConfirmCode = "";
                        manageOnServer("delete", row.code(), 0, 0);
                    }));
                }
                f.buttonRow(acts);
            }
        }
    }

    private void refreshAdminData(boolean userTriggered) {
        if (adminBusy) return;
        adminBusy = true;
        adminLoadedOnce = true;
        adminError = "";
        var statsFuture = LicenseManager.adminStatsAsync();
        var listFuture = LicenseManager.adminListAsync(adminStatusFilter, 40);
        statsFuture.thenCombine(listFuture, (st, ls) -> new Object[]{st, ls})
            .whenComplete((pair, throwable) -> {
                MinecraftClient mc = MinecraftClient.getInstance();
                Runnable apply = () -> {
                    adminBusy = false;
                    if (throwable != null || pair == null) {
                        adminError = "NETWORK";
                        if (userTriggered) {
                            showToast(LicenseManager.translateErrorCode(adminError), HypeUiTheme.accentLive());
                        }
                    } else {
                        @SuppressWarnings("unchecked")
                        var st = (LicenseManager.AdminApiResult<LicenseManager.AdminStats>) pair[0];
                        @SuppressWarnings("unchecked")
                        var ls = (LicenseManager.AdminApiResult<List<LicenseManager.AdminLicenseRow>>) pair[1];
                        if (st.ok()) adminStats = st.data();
                        else adminError = st.errorCode();
                        if (ls.ok()) adminRows = ls.data();
                        else if (adminError.isBlank()) adminError = ls.errorCode();
                        if (userTriggered && adminError.isBlank()) {
                            showToast(HypeText.tr("Sunucu verisi güncellendi", "Server data refreshed"), HypeUiTheme.accentPositive());
                        }
                    }
                    if (mc != null && mc.currentScreen == this && activeTab == Tab.ADMIN) {
                        clearAndInit();
                    }
                };
                if (mc != null) {
                    mc.execute(apply);
                } else {
                    adminBusy = false;
                }
            });
    }

    private void createPresetOnServer(String presetKey) {
        if (adminBusy) return;
        adminBusy = true;
        JsonObject body = new JsonObject();
        body.addProperty("preset", presetKey);
        if (adminNote != null && !adminNote.isBlank()) {
            body.addProperty("note", adminNote.trim());
        }
        sendAdminCreate(body);
    }

    private void createCustomOnServer() {
        if (adminBusy) return;
        JsonObject body = new JsonObject();
        if (adminKind == 2) {
            body.addProperty("plan", "lifetime");
            body.addProperty("trial", false);
        } else {
            int totalMins = adminDays * 1440 + adminHours * 60 + adminMinutes;
            if (totalMins <= 0) {
                showToast(HypeText.tr("Süre 0 olamaz", "Duration must be > 0"), HypeUiTheme.accentLive());
                return;
            }
            body.addProperty("days", adminDays);
            body.addProperty("hours", adminHours);
            body.addProperty("minutes", adminMinutes);
            body.addProperty("trial", adminKind == 1);
            body.addProperty("plan", adminKind == 1 ? "trial" : "timed");
            body.addProperty("fixedExpiry", adminFixedExpiry);
        }
        body.addProperty("devices", adminDevices);
        body.addProperty("count", adminCount);
        if (adminNote != null && !adminNote.isBlank()) {
            body.addProperty("note", adminNote.trim());
        }
        adminBusy = true;
        sendAdminCreate(body);
    }

    private void sendAdminCreate(JsonObject body) {
        LicenseManager.adminCreateAsync(body).whenComplete((res, throwable) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            Runnable apply = () -> {
                adminBusy = false;
                if (throwable != null || res == null) {
                    adminError = "NETWORK";
                    showToast(LicenseManager.translateErrorCode(adminError), HypeUiTheme.accentLive());
                    if (mc != null && mc.currentScreen == this && activeTab == Tab.ADMIN) {
                        clearAndInit();
                    }
                    return;
                }
                if (res.ok() && res.data() != null && !res.data().isEmpty()) {
                    String joined = String.join(", ", res.data());
                    adminLastCreatedCode = res.data().size() == 1 ? res.data().get(0) : joined;
                    if (mc != null) {
                        mc.keyboard.setClipboard(adminLastCreatedCode);
                    }
                    adminError = "";
                    showToast(HypeText.tr("Kopyalandı: ", "Copied: ") + res.data().get(0), HypeUiTheme.accentPositive());
                    refreshAdminData(false);
                } else {
                    adminError = res.errorCode();
                    showToast(LicenseManager.translateErrorCode(res.errorCode()), HypeUiTheme.accentLive());
                    if (mc != null && mc.currentScreen == this && activeTab == Tab.ADMIN) {
                        clearAndInit();
                    }
                }
            };
            if (mc != null) {
                mc.execute(apply);
            } else {
                adminBusy = false;
            }
        });
    }

    private void manageOnServer(String op, String targetCode, int addDays, int addHours) {
        if (adminBusy) return;
        adminBusy = true;
        LicenseManager.adminManageAsync(op, targetCode, addDays, addHours).whenComplete((res, throwable) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            Runnable apply = () -> {
                adminBusy = false;
                if (throwable != null || res == null) {
                    adminError = "NETWORK";
                    showToast(LicenseManager.translateErrorCode(adminError), HypeUiTheme.accentLive());
                    if (mc != null && mc.currentScreen == this && activeTab == Tab.ADMIN) {
                        clearAndInit();
                    }
                    return;
                }
                if (res.ok()) {
                    adminError = "";
                    showToast(HypeText.tr("İşlem tamamlandı", "Action applied"), HypeUiTheme.accentPositive());
                    refreshAdminData(false);
                } else {
                    adminError = res.errorCode();
                    showToast(LicenseManager.translateErrorCode(res.errorCode()), HypeUiTheme.accentLive());
                    if (mc != null && mc.currentScreen == this && activeTab == Tab.ADMIN) {
                        clearAndInit();
                    }
                }
            };
            if (mc != null) {
                mc.execute(apply);
            } else {
                adminBusy = false;
            }
        });
    }

    @FunctionalInterface
    private interface ServerWorldAction {
        void run(ServerWorld world, ServerPlayerEntity player);
    }

    private void runOnServer(ServerWorldAction action, String toast) {
        MinecraftClient mc = MinecraftClient.getInstance();
        MinecraftServer server = mc.getServer();
        if (server == null) {
            showToast(HypeText.tr("Tek oyunculu dünyada olmalısın", "Requires singleplayer world"), HypeUiTheme.accentLive());
            return;
        }
        server.execute(() -> {
            var players = server.getPlayerManager().getPlayerList();
            ServerPlayerEntity player = players.isEmpty() ? null : players.get(0);
            ServerWorld world = player != null ? player.getServerWorld() : server.getOverworld();
            if (world == null) return;
            action.run(world, player);
        });
        if (toast != null && !toast.isBlank()) {
            showToast(toast, HypeUiTheme.accentPositive());
        }
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit matte backdrop drawn inside render() so MC 1.21.1 blur/darkening doesn't corrupt scissor regions.
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (FlatButton b : chromeButtons) {
            if (b.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        if (form != null && !form.isInsideViewport(mouseX, mouseY)) {
            setFocused(null);
            return false;
        }
        if (form != null && form.handleMouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (form != null && form.handleMouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (form != null && form.handleMouseReleased(button)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (form != null) {
            form.scrollBy(verticalAmount);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, this.width, this.height, 0x990B0B0E);

        int panelW = Math.min(620, this.width - 20);
        int panelH = Math.min(370, this.height - 20);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;
        int sideW = panelW < 460 ? 104 : 126;

        // Outer studio shell + sidebar
        HypeUiTheme.drawStudioCard(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentLive(), true);
        ctx.fill(px + 3, py + 2, px + sideW, py + panelH - 2, HypeUiTheme.panel());
        ctx.fill(px + sideW, py + 1, px + sideW + 1, py + panelH - 1, HypeUiTheme.border());

        // Sidebar header with authentic hype logo
        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, px + 10, py + 11, false);
        LiveSessionState liveSt = LiveService.get().getState();
        boolean live = liveSt.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean connecting = liveSt.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING;
        int dotCol = live ? HypeUiTheme.accentLive() : (connecting ? HypeUiTheme.accentWarn() : 0xFF4E4E5A);
        HypeUiTheme.drawStatusDot(ctx, px + sideW - 14, py + 14, dotCol, live);
        HypeUiTheme.drawPixelDitherRule(ctx, px + 8, py + 30, sideW - 16, HypeUiTheme.border(), 0xFF121217);

        // Sidebar live status mini-card above Close button when height allows
        if (panelH >= 240) {
            int cardY = py + panelH - 58;
            int cardW = sideW - 16;
            HypeUiTheme.drawMetricWell(ctx, px + 8, cardY, cardW, 24);
            HypeUiTheme.drawStatusDot(ctx, px + 13, cardY + 6, dotCol, live);
            String stLabel = live ? "LIVE" : (connecting ? "SYNC" : "OFF");
            ctx.drawText(this.textRenderer, stLabel, px + 21, cardY + 4, live ? HypeUiTheme.accentLive() : HypeUiTheme.textSecondary(), false);
            String rawUser = liveSt.getActiveUsername();
            String userTxt = (rawUser == null || rawUser.isBlank()) ? "@streamer" : ("@" + rawUser.replace("@", ""));
            if (this.textRenderer.getWidth(userTxt) > cardW - 10) {
                userTxt = this.textRenderer.trimToWidth(userTxt, Math.max(16, cardW - 16)) + "..";
            }
            ctx.drawText(this.textRenderer, userTxt, px + 13, cardY + 13, HypeUiTheme.textPrimary(), false);
        }

        // Right header + tab icon + active mode pill + live status pill + toast banner
        ctx.fill(px + sideW + 1, py + 2, px + panelW - 2, py + 26, HypeUiTheme.panel());
        HypeUiTheme.drawHeaderSweepGlint(ctx, px + sideW + 1, py + 2, panelW - sideW - 3, 24, System.currentTimeMillis());
        ctx.drawTexture(activeTab.icon, px + sideW + 10, py + 10, 8, 8, 0, 0, 16, 16, 16, 16);
        String tabTitle = HypeText.get(activeTab.key);
        ctx.drawText(this.textRenderer, tabTitle, px + sideW + 22, py + 10, HypeUiTheme.textPrimary(), false);
        String modeLabel = ConfigManager.get().config().system.activeGameMode.label(HypeText.isTurkish());
        int pillX = px + sideW + 28 + this.textRenderer.getWidth(tabTitle);
        boolean hasToast = System.currentTimeMillis() < toastUntilMs && !toastMsg.isBlank();
        if (!hasToast && pillX + this.textRenderer.getWidth(modeLabel) + 20 < px + panelW) {
            pillX += HypeUiTheme.drawHexPill(ctx, this.textRenderer, pillX, py + 7, modeLabel, 0xFF1F1F27, HypeUiTheme.border(), HypeUiTheme.textSecondary()) + 4;
            String liveBadge = live ? ("LIVE • " + liveSt.getViewers()) : "OFFLINE";
            int lbW = this.textRenderer.getWidth(liveBadge) + 12;
            if (pillX + lbW + 8 < px + panelW) {
                HypeUiTheme.drawHexPill(ctx, this.textRenderer, pillX, py + 7, liveBadge,
                    live ? 0xFF33181C : 0xFF181820,
                    live ? HypeUiTheme.accentLive() : HypeUiTheme.border(),
                    live ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary());
            }
        }
        if (hasToast) {
            int titleEnd = px + sideW + 26 + this.textRenderer.getWidth(tabTitle);
            int maxToastW = Math.max(40, (px + panelW - 8) - titleEnd - 18);
            String shownToast = this.textRenderer.getWidth(toastMsg) <= maxToastW
                ? toastMsg
                : this.textRenderer.trimToWidth(toastMsg, Math.max(24, maxToastW - 6)) + "..";
            int tw = this.textRenderer.getWidth(shownToast) + 20;
            int tx = px + panelW - tw - 6;
            int tCol = toastColor != 0 ? toastColor : HypeUiTheme.accentPositive();
            HypeUiTheme.drawRibbonBanner(ctx, tx, py + 7, tw, 14, 4, 0xFF16161C, tCol, tCol);
            ctx.drawText(this.textRenderer, shownToast, tx + 10, py + 10, tCol, false);
        }
        ctx.fill(px + sideW + 1, py + 26, px + panelW - 1, py + 27, HypeUiTheme.border());

        // Scissored right content area (rendered directly without super.render panorama/blur)
        ctx.enableScissor(px + sideW + 2, py + 28, px + panelW - 2, py + panelH - 4);
        if (form != null) {
            form.renderLabels(ctx, mouseX, mouseY);
            form.renderWidgets(ctx, mouseX, mouseY, delta);
        }
        ctx.disableScissor();

        // Sidebar chrome rendered once cleanly outside scissor
        for (FlatButton b : chromeButtons) {
            b.render(ctx, mouseX, mouseY, delta);
        }
        // Smoothly gliding active-tab pixel rail (frame-rate independent)
        long nowRailNs = System.nanoTime();
        double railDt = lastRailNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowRailNs - lastRailNs) / 1_000_000_000.0));
        lastRailNs = nowRailNs;
        if (activeTabBtnY > 0) {
            if (tabRailY < 0f) tabRailY = activeTabBtnY;
            tabRailY += (activeTabBtnY - tabRailY) * (float) Math.min(1.0, railDt * 16.0);
            int ry = Math.round(tabRailY);
            ctx.fill(px + 4, ry + 2, px + 6, ry + activeTabBtnH - 2, HypeUiTheme.accentLive());
            ctx.fill(px + 4, ry + 2, px + 5, ry + 4, 0xFFF8F8FA);
        }
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, this.width, this.height, 14,
            new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentWarn(), HypeUiTheme.border()}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        boolean showedTip = false;
        for (FlatButton b : chromeButtons) {
            if (b.visible && b.isHovered() && b.getTooltipText() != null && !b.getTooltipText().isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(b.getTooltipText()), HypeUiTheme.accentLive());
                showedTip = true;
                break;
            }
        }
        if (!showedTip && form != null) {
            form.renderTooltips(ctx, mouseX, mouseY, this.width, this.height);
        }
    }
}
