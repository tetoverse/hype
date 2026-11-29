package com.hype.client.ui;

import com.hype.block.ModBlocks;
import com.hype.client.hud.HudEditorScreen;
import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.game.parkour.ParkourManager;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Organized 6-tab control center exposing every configurable parameter of hype.
 * Anti-AI-slop flat matte styling, zero gradients, zero neon.
 */
public class HypeSettingsScreen extends Screen {
    public enum Tab {
        CONNECTION("tab.connection"),
        RULES("tab.rules"),
        PIT("tab.pit"),
        PARKOUR("tab.parkour"),
        HUD("tab.hud"),
        SYSTEM("tab.system");

        final String key;

        Tab(String key) {
            this.key = key;
        }
    }

    private final Screen parent;
    private final boolean pauseGame;
    private Tab activeTab = Tab.CONNECTION;
    private SettingsForm form;

    // Transient simulator inputs
    private String simUser = "TestIzleyici";
    private String simGift = "Rose";
    private int simCount = 1;

    private final List<FlatButton> chromeButtons = new ArrayList<>();

    public HypeSettingsScreen(Screen parent, boolean pauseGame) {
        super(Text.literal("hype settings"));
        this.parent = parent;
        this.pauseGame = pauseGame;
    }

    @Override
    public boolean shouldPause() {
        return pauseGame;
    }

    @Override
    protected void init() {
        chromeButtons.clear();
        int panelW = Math.min(620, this.width - 20);
        int panelH = Math.min(370, this.height - 20);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;
        int sideW = 126;

        // Sidebar tab buttons
        int ty = py + 44;
        for (Tab tab : Tab.values()) {
            FlatButton tb = new FlatButton(
                px + 8, ty, sideW - 16, 22,
                Text.literal(HypeText.get(tab.key)),
                () -> {
                    activeTab = tab;
                    if (form != null) form.setScrollY(0);
                    clearAndInit();
                },
                () -> activeTab == tab
            );
            addDrawableChild(tb);
            chromeButtons.add(tb);
            ty += 26;
        }

        // Bottom Save & Close button in sidebar
        FlatButton closeBtn = new FlatButton(
            px + 8, py + panelH - 30, sideW - 16, 22,
            Text.literal(HypeText.get("common.close")),
            () -> {
                ConfigManager.get().saveConfig();
                MinecraftClient.getInstance().setScreen(parent);
            }
        ).accent(HypeUiTheme.accentPositive());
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
        }

        form.setScrollY(prevScroll);
    }

    private void buildConnectionTab(SettingsForm f) {
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.ConnectionConfig c = cfg.connection;
        LiveSessionState st = LiveService.get().getState();
        boolean tr = HypeText.isTurkish();

        f.sectionHeader(HypeText.tr("Yayın Bağlantısı", "Live Connection"));
        String statusStr = switch (st.getStatus()) {
            case CONNECTED -> HypeText.get("status.connected") + " " + st.getStatusDetail();
            case CONNECTING -> HypeText.get("status.connecting") + "...";
            case DISCONNECTED -> HypeText.get("status.disconnected")
                + (st.getStatusDetail().isBlank() ? "" : " (" + st.getStatusDetail() + ")");
        };
        int statusCol = st.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED
            ? HypeUiTheme.accentPositive()
            : (st.getStatus() == LiveSessionState.ConnectionStatus.CONNECTING ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary());
        f.infoRow(statusStr, statusCol);
        f.infoRow(String.format("%s: %d  |  %s: %d  |  %s: %d  |  %s: %d",
            HypeText.tr("İzleyici", "Viewers"), st.getViewers(),
            HypeText.tr("Beğeni", "Likes"), st.getTotalLikes(),
            HypeText.tr("Elmas", "Diamonds"), st.getTotalDiamonds(),
            HypeText.tr("Kuyruk", "Queue"), LiveService.get().getActionQueue().getPendingCount()), HypeUiTheme.textPrimary());

        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Bağlan", "Connect"), HypeUiTheme.accentPositive(), () -> {
                ConfigManager.get().saveConfig();
                LiveService.get().connect();
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Bağlantıyı Kes", "Disconnect"), HypeUiTheme.accentLive(), () ->
                LiveService.get().disconnect()
            )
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
            new SettingsForm.ButtonDef("Rose x1", 0, () -> LiveService.get().simulateGift(simUser, "Rose", 1)),
            new SettingsForm.ButtonDef("Heart x5", 0, () -> LiveService.get().simulateGift(simUser, "Finger Heart", 5)),
            new SettingsForm.ButtonDef("Doughnut", 0, () -> LiveService.get().simulateGift(simUser, "Doughnut", 1)),
            new SettingsForm.ButtonDef("Lion", HypeUiTheme.accentWarn(), () -> LiveService.get().simulateGift(simUser, "Lion", 1))
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef("+300 Like", HypeUiTheme.accentPositive(), () -> LiveService.get().simulateLike(simUser, 300)),
            new SettingsForm.ButtonDef("Follow", 0, () -> LiveService.get().simulateFollow(simUser)),
            new SettingsForm.ButtonDef("Share", 0, () -> LiveService.get().simulateShare(simUser)),
            new SettingsForm.ButtonDef("!tnt Yorum", 0, () -> LiveService.get().simulateComment(simUser, "!tnt"))
        ));
        f.stringRow(HypeText.tr("Test Kullanıcı Adı", "Sim Username"), simUser, 32, v -> simUser = v);
        f.stringRow(HypeText.tr("Özel Hediye Adı", "Sim Gift Name"), simGift, 32, v -> simGift = v);
        f.intRow(HypeText.tr("Adet", "Count"), () -> simCount, 1, 1, 1000, v -> simCount = v);
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Özel Hediye Gönder", "Send Custom Gift"), HypeUiTheme.accentPositive(), () ->
                LiveService.get().simulateGift(simUser, simGift, simCount)
            )
        ));

        f.sectionHeader(HypeText.tr("Son Olaylar", "Recent Events"));
        var feed = st.getFeedSnapshot(5);
        if (feed.isEmpty()) {
            f.infoRow(HypeText.tr("Henüz olay yok.", "No events yet."), HypeUiTheme.textSecondary());
        } else {
            for (var fe : feed) {
                f.infoRow("• " + fe.text(), HypeUiTheme.textPrimary());
            }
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
            HypeRule rule = active.rules.get(i);
            String summary = (rule.enabled ? "[ON] " : "[OFF] ") + rule.name + "  (" + rule.triggerSummary(tr) + " -> " + rule.actions.size() + ")";
            f.infoRow(summary, rule.enabled ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary());
            f.buttonRow(List.of(
                new SettingsForm.ButtonDef(rule.enabled ? HypeText.tr("Kapat", "Disable") : HypeText.tr("Aç", "Enable"), 0, () -> {
                    rule.enabled = !rule.enabled;
                    ConfigManager.get().saveProfile(active);
                    clearAndInit();
                }),
                new SettingsForm.ButtonDef(HypeText.get("common.edit"), HypeUiTheme.accentWarn(), () ->
                    MinecraftClient.getInstance().setScreen(new RuleEditorScreen(this, active, rule, false))
                ),
                new SettingsForm.ButtonDef(HypeText.get("common.copy"), 0, () -> {
                    HypeRule copy = rule.copy();
                    copy.name = rule.name + " (2)";
                    active.rules.add(copy);
                    ConfigManager.get().saveProfile(active);
                    clearAndInit();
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

        f.sectionHeader(HypeText.tr("Arena İşlemleri", "Arena Controls"));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Arena Kur", "Build Arena"), HypeUiTheme.accentPositive(), () ->
                runOnServer((world, player) -> PitArenaManager.get().buildArena(world, player != null ? player.getBlockPos() : null))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Turu Sıfırla", "Reset Round"), HypeUiTheme.accentWarn(), () ->
                runOnServer((world, player) -> PitArenaManager.get().resetRound(world))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Temizle", "Clear Pit"), 0, () ->
                runOnServer((world, player) -> PitArenaManager.get().clearPit(world))
            )
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("+25 Blok Doldur", "Fill +25 Blocks"), 0, () ->
                runOnServer((world, player) -> {
                    var live = LiveService.get().getState();
                    PitArenaManager.get().fillBlocks(world, 25, live.getLatestAvatarUrl(), live.getLatestAvatarUser());
                })
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Profil Bloğu Al", "Give Avatar Block"), 0, () ->
                runOnServer((world, player) -> {
                    if (player != null) player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
                })
            )
        ));

        f.sectionHeader(HypeText.tr("Arena Ölçü & Kuralları", "Arena Dimensions & Rules"));
        f.intRow(HypeText.tr("Genişlik (X)", "Width (X)"), () -> p.width, 1, 3, 31, v -> { p.width = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Derinlik (Z)", "Depth (Z)"), () -> p.depth, 1, 3, 31, v -> { p.depth = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yükseklik (Y)", "Height (Y)"), () -> p.height, 1, 3, 48, v -> { p.height = v; ConfigManager.get().saveConfig(); });
        f.stringRow(HypeText.tr("Duvar Bloğu", "Wall Block"), p.wallBlockId, 64, v -> { p.wallBlockId = v; ConfigManager.get().saveConfig(); });
        f.stringRow(HypeText.tr("Taban Bloğu", "Floor Block"), p.floorBlockId, 64, v -> { p.floorBlockId = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Platform Yükseltisi", "Platform Offset Y"), () -> p.platformOffsetY, 1, 1, 20, v -> { p.platformOffsetY = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Arena Duvarlarını Koru", "Protect Arena Walls"), () -> p.protectArena, v -> { p.protectArena = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Tur Süresi (sn)", "Round Duration (s)"), () -> p.roundDurationSec, 10, 10, 3600, v -> { p.roundDurationSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Kazanma Hedef %", "Win Target %"), () -> p.winTargetPercent, 5, 10, 100, v -> { p.winTargetPercent = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("%0 Olunca Kaybet", "Lose on 0%"), () -> p.loseOnZeroPercent, v -> { p.loseOnZeroPercent = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Süre Bitince Kaybet", "Lose on Timeout"), () -> p.loseOnTimeout, v -> { p.loseOnTimeout = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Otomatik Yeni Tur", "Auto Reset Round"), () -> p.autoResetOnEnd, v -> { p.autoResetOnEnd = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yeni Tur Bekleme (sn)", "Reset Delay (s)"), () -> p.resetDelaySec, 1, 1, 60, v -> { p.resetDelaySec = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Otomatik Dolum", "Auto Fill Pit"), () -> p.autoFillEnabled, v -> { p.autoFillEnabled = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Oto Dolum (blok/sn)", "Auto Fill (blk/s)"), () -> p.autoFillBlocksPerSec, 0.5, 0.1, 50.0, v -> { p.autoFillBlocksPerSec = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Profil Fotoğrafı Bloğu", "Profile Photo Block"));
        f.cycleRow(HypeText.tr("Doku Modu", "Texture Mode"), () -> p.avatarBlockMode.label(tr), () -> {
            p.avatarBlockMode = p.avatarBlockMode == HypeConfig.AvatarBlockMode.PER_BLOCK
                ? HypeConfig.AvatarBlockMode.GLOBAL
                : HypeConfig.AvatarBlockMode.PER_BLOCK;
            ConfigManager.get().saveConfig();
        });
        f.toggleRow(HypeText.tr("Koyduğum Bloğu Dönüştür", "Auto-Convert Placed"), () -> p.autoConvertPlacedBlocks, v -> { p.autoConvertPlacedBlocks = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Foto Çözünürlük (px)", "Avatar Resolution"), () -> p.avatarResolution, 16, 16, 256, v -> { p.avatarResolution = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güncelle: Hediye", "Update on Gift"), () -> p.avatarTriggerGift, v -> { p.avatarTriggerGift = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güncelle: Beğeni", "Update on Like"), () -> p.avatarTriggerLike, v -> { p.avatarTriggerLike = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güncelle: Takip", "Update on Follow"), () -> p.avatarTriggerFollow, v -> { p.avatarTriggerFollow = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güncelle: Paylaşım", "Update on Share"), () -> p.avatarTriggerShare, v -> { p.avatarTriggerShare = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Güncelle: Yorum", "Update on Comment"), () -> p.avatarTriggerComment, v -> { p.avatarTriggerComment = v; ConfigManager.get().saveConfig(); });

        addTntProfileSection(f, HypeText.tr("TNT Profili: Normal", "TNT Profile: Normal"), p.tntNormal);
        addTntProfileSection(f, HypeText.tr("TNT Profili: Hızlı", "TNT Profile: Fast"), p.tntFast);
        addTntProfileSection(f, HypeText.tr("TNT Profili: Mega", "TNT Profile: Mega"), p.tntMega);
        addTntProfileSection(f, HypeText.tr("TNT Profili: Yağmur", "TNT Profile: Rain"), p.tntRain);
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

        f.sectionHeader(HypeText.tr("Spiral Parkur & Tur Kontrolü", "Spiral Parkour & Run"));
        if (SpiralMapBuilder.get().isBuilding()) {
            f.infoRow(HypeText.tr("Harita kuruluyor: ", "Building map: ") + Math.round(SpiralMapBuilder.get().getProgress() * 100) + "%", HypeUiTheme.accentWarn());
        }
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Spiral Parkuru Kur", "Build Spiral Map"), HypeUiTheme.accentPositive(), () ->
                runOnServer((world, player) -> SpiralMapBuilder.get().startBuild(world, pk.mapOrigin))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Turu Başlat", "Start Run"), 0, () ->
                runOnServer((world, player) -> ParkourManager.get().startRun(world))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Turu Sıfırla", "Reset Run"), HypeUiTheme.accentWarn(), () ->
                runOnServer((world, player) -> ParkourManager.get().resetRun(world))
            )
        ));

        f.sectionHeader(HypeText.tr("Özel Harita İşaretleri", "Map Markers"));
        f.infoRow(String.format("Start(%d,%d,%d)  Finish(%d,%d,%d)  CP:%d  FallY:%d",
            pk.startPos.x, pk.startPos.y, pk.startPos.z,
            pk.finishPos.x, pk.finishPos.y, pk.finishPos.z,
            pk.checkpoints.size(), pk.fallY), HypeUiTheme.textPrimary());
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Başlangıç = Burası", "Set Start"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().markStartHere(p))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("+ Checkpoint Ekle", "Add CP"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().addCheckpointHere(p))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("Bitiş = Burası", "Set Finish"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().markFinishHere(p))
            )
        ));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Düşme Y = Burası", "Set Fall Y"), 0, () ->
                runOnServer((w, p) -> ParkourManager.get().setFallYHere(p))
            ),
            new SettingsForm.ButtonDef(HypeText.tr("CP Temizle", "Clear CPs"), HypeUiTheme.accentLive(), () ->
                runOnServer((w, p) -> ParkourManager.get().clearCheckpoints())
            )
        ));

        f.sectionHeader(HypeText.tr("Genel & Trol Parametreleri", "Parkour & Troll Tuning"));
        f.intRow(HypeText.tr("Düşme Sınırı (Y)", "Fall Y"), () -> pk.fallY, 1, -256, 320, v -> { pk.fallY = v; ConfigManager.get().saveConfig(); });
        f.toggleRow(HypeText.tr("Düşünce Otomatik Dön", "Auto Respawn on Fall"), () -> pk.autoRespawnOnFall, v -> { pk.autoRespawnOnFall = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Kurulum Hızı (blok/tick)", "Build Speed (blk/tick)"), () -> pk.blocksPerTickBuild, 512, 256, 16384, v -> { pk.blocksPerTickBuild = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("İtme Gücü", "Knockback Strength"), () -> pk.knockbackStrength, 0.1, 0.1, 5.0, v -> { pk.knockbackStrength = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("İtme Yukarı", "Knockback Upward"), () -> pk.knockbackUpward, 0.05, 0.0, 2.0, v -> { pk.knockbackUpward = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Körlük Süresi (sn)", "Blindness (s)"), () -> pk.blindnessSec, 1, 1, 60, v -> { pk.blindnessSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Bulantı Süresi (sn)", "Nausea (s)"), () -> pk.nauseaSec, 1, 1, 60, v -> { pk.nauseaSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yavaşlık Süresi (sn)", "Slowness (s)"), () -> pk.slownessSec, 1, 1, 60, v -> { pk.slownessSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Hız Süresi (sn)", "Speed (s)"), () -> pk.speedSec, 1, 1, 60, v -> { pk.speedSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Zıplama Süresi (sn)", "Jump Boost (s)"), () -> pk.jumpBoostSec, 1, 1, 60, v -> { pk.jumpBoostSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Yavaş Düşüş (sn)", "Slow Falling (s)"), () -> pk.slowFallingSec, 1, 1, 60, v -> { pk.slowFallingSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Buz Zemin Yarıçap", "Ice Radius"), () -> pk.iceRadius, 1, 1, 5, v -> { pk.iceRadius = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Buz Zemin Süre (sn)", "Ice Duration (s)"), () -> pk.iceDurationSec, 1, 1, 30, v -> { pk.iceDurationSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Cam Duvar Mesafe", "Glass Wall Dist"), () -> pk.glassWallDistance, 1, 1, 6, v -> { pk.glassWallDistance = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Cam Duvar Süre (sn)", "Glass Wall Dur (s)"), () -> pk.glassWallDurationSec, 1, 1, 30, v -> { pk.glassWallDurationSec = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Blok Yok Etme Süre (sn)", "Vanish Block (s)"), () -> pk.vanishBlockDurationSec, 1, 1, 30, v -> { pk.vanishBlockDurationSec = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Güvenli TNT Gücü", "Safe TNT Power"), () -> (double) pk.tntPower, 0.5, 0.5, 10.0, v -> { pk.tntPower = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Güvenli TNT Fitil", "Safe TNT Fuse"), () -> pk.tntFuseTicks, 5, 10, 100, v -> { pk.tntFuseTicks = v; ConfigManager.get().saveConfig(); });
    }

    private void buildHudTab(SettingsForm f) {
        HypeConfig.HudConfig h = ConfigManager.get().config().hud;
        boolean tr = HypeText.isTurkish();

        f.sectionHeader(HypeText.tr("HUD Düzenleyici & Yerleşim", "HUD Layout & Editor"));
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("HUD Yerleşimini Düzenle", "Open HUD Editor"), HypeUiTheme.accentPositive(), () ->
                MinecraftClient.getInstance().setScreen(new HudEditorScreen(this))
            ),
            new SettingsForm.ButtonDef("16:9", 0, () -> { h.applyPreset(HypeConfig.HudPreset.HORIZONTAL_16_9); ConfigManager.get().saveConfig(); }),
            new SettingsForm.ButtonDef("9:16", 0, () -> { h.applyPreset(HypeConfig.HudPreset.VERTICAL_9_16); ConfigManager.get().saveConfig(); })
        ));
        f.toggleRow(HypeText.tr("HUD Göster", "Show HUD"), () -> h.enabled, v -> { h.enabled = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Genel Ölçek", "Global Scale"), () -> (double) h.scaleGlobal, 0.05, 0.5, 2.0, v -> { h.scaleGlobal = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Büyük Hediye Min Coin", "Big Alert Min Coins"), () -> h.bigAlertMinCoins, 10, 1, 100000, v -> { h.bigAlertMinCoins = v; ConfigManager.get().saveConfig(); });
        f.doubleRow(HypeText.tr("Büyük Hediye Süresi (sn)", "Big Alert Dur (s)"), () -> (double) h.bigAlertDurationSec, 0.5, 1.0, 15.0, v -> { h.bigAlertDurationSec = v.floatValue(); ConfigManager.get().saveConfig(); });
        f.cycleRow(HypeText.tr("Hedef Türü", "Goal Type"), () -> h.goalType.label(tr), () -> {
            h.goalType = h.goalType == HypeConfig.GoalType.LIKES ? HypeConfig.GoalType.DIAMONDS : HypeConfig.GoalType.LIKES;
            ConfigManager.get().saveConfig();
        });
        f.intRow(HypeText.tr("Hedef Değeri", "Goal Target"), () -> h.goalTarget, 500, 10, 10_000_000, v -> { h.goalTarget = v; ConfigManager.get().saveConfig(); });
        f.stringRow(HypeText.tr("Hedef Başlığı", "Goal Label"), h.goalLabel, 32, v -> { h.goalLabel = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Rehber Satır Limiti", "Gift Guide Max Rows"), () -> h.giftGuideMaxRows, 1, 1, 12, v -> { h.giftGuideMaxRows = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Canlı Akış Satır Limiti", "Feed Max Rows"), () -> h.eventFeedMaxRows, 1, 1, 12, v -> { h.eventFeedMaxRows = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Liderlik Satır Limiti", "Leaderboard Max Rows"), () -> h.leaderboardMaxRows, 1, 1, 10, v -> { h.leaderboardMaxRows = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Düz Mat Renk Paleti (Hex)", "Flat Matte Colors (Hex)"));
        f.stringRow("Background", h.bgColor, 10, v -> { h.bgColor = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Panel", h.panelColor, 10, v -> { h.panelColor = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Border", h.borderColor, 10, v -> { h.borderColor = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Text Primary", h.textPrimary, 10, v -> { h.textPrimary = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Text Secondary", h.textSecondary, 10, v -> { h.textSecondary = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Accent Live", h.accentLive, 10, v -> { h.accentLive = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Accent Positive", h.accentPositive, 10, v -> { h.accentPositive = v; ConfigManager.get().saveConfig(); });
        f.stringRow("Accent Warn", h.accentWarn, 10, v -> { h.accentWarn = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Widget Görünürlük & Opaklık", "Widgets Visibility & Opacity"));
        for (var entry : h.widgets.entrySet()) {
            String wid = entry.getKey();
            HypeConfig.WidgetLayout wl = entry.getValue();
            f.toggleRow(wid, () -> wl.enabled, v -> { wl.enabled = v; ConfigManager.get().saveConfig(); });
            f.doubleRow("  " + wid + " " + HypeText.tr("Opaklık", "Opacity"), () -> (double) wl.opacity, 0.05, 0.1, 1.0, v -> { wl.opacity = v.floatValue(); ConfigManager.get().saveConfig(); });
        }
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
            s.activeGameMode = modes[(idx + 1) % modes.length];
            ConfigManager.get().saveConfig();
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
            new SettingsForm.ButtonDef("TTS Test", 0, () ->
                TtsService.get().speakRaw(HypeText.tr("hype ses testi başarılı", "hype voice test ready"))
            )
        ));

        f.sectionHeader(HypeText.tr("Kuyruk & Lag Koruması", "Queue & Lag Protection"));
        f.intRow(HypeText.tr("Max Aksiyon / sn", "Max Actions / s"), () -> s.maxActionsPerSecond, 2, 1, 100, v -> { s.maxActionsPerSecond = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Max TNT / sn", "Max TNT / s"), () -> s.maxTntPerSecond, 1, 1, 60, v -> { s.maxTntPerSecond = v; ConfigManager.get().saveConfig(); });
        f.intRow(HypeText.tr("Max Kuyruk Boyutu", "Max Queue Size"), () -> s.maxQueueSize, 50, 10, 5000, v -> { s.maxQueueSize = v; ConfigManager.get().saveConfig(); });

        f.sectionHeader(HypeText.tr("Lisans & Sıfırlama", "License & Reset"));
        var payload = LicenseManager.getCurrentPayload();
        String validUntil = payload == null ? "-" : DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochSecond(payload.verifiedUntil));
        f.infoRow(HypeText.tr("Lisans Kodu: ", "Key: ") + LicenseManager.getMaskedCode() + "  (" + LicenseManager.getState() + ")", HypeUiTheme.textPrimary());
        f.infoRow("HWID: " + HwidProvider.getShortHwid() + "  |  " + HypeText.tr("Offline Bitiş: ", "Offline Until: ") + validUntil, HypeUiTheme.textSecondary());
        f.stringRow(HypeText.tr("Lisans Sunucusu", "License URL"), s.licenseServerUrl, 128, v -> { s.licenseServerUrl = v; ConfigManager.get().saveConfig(); });
        f.buttonRow(List.of(
            new SettingsForm.ButtonDef(HypeText.tr("Lisansı Değiştir", "Change License"), HypeUiTheme.accentWarn(), () -> {
                LicenseManager.clearLocalLicense();
                MinecraftClient.getInstance().setScreen(new ActivationScreen());
            }),
            new SettingsForm.ButtonDef(HypeText.tr("Tüm Ayarları Sıfırla", "Reset All Defaults"), HypeUiTheme.accentLive(), () -> {
                ConfigManager.get().resetAllToDefaults();
                clearAndInit();
            })
        ));
    }

    @FunctionalInterface
    private interface ServerWorldAction {
        void run(ServerWorld world, ServerPlayerEntity player);
    }

    private void runOnServer(ServerWorldAction action) {
        MinecraftClient mc = MinecraftClient.getInstance();
        MinecraftServer server = mc.getServer();
        if (server == null) return;
        server.execute(() -> {
            ServerWorld world = server.getOverworld();
            if (world == null) return;
            ServerPlayerEntity player = world.getPlayers().isEmpty() ? null : world.getPlayers().get(0);
            action.run(world, player);
        });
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
        int sideW = 126;

        // Outer shell + sidebar
        HypeUiTheme.drawPanel(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border());
        ctx.fill(px + 1, py + 1, px + sideW, py + panelH - 1, HypeUiTheme.panel());
        ctx.fill(px + sideW, py + 1, px + sideW + 1, py + panelH - 1, HypeUiTheme.border());

        // Sidebar header
        ctx.drawText(this.textRenderer, "hype", px + 12, py + 14, HypeUiTheme.textPrimary(), false);
        boolean live = LiveService.get().getState().getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        ctx.fill(px + sideW - 18, py + 15, px + sideW - 11, py + 22, live ? HypeUiTheme.accentLive() : 0xFF4E4E5A);
        ctx.fill(px + 8, py + 32, px + sideW - 8, py + 33, HypeUiTheme.border());

        // Right header
        ctx.drawText(this.textRenderer, HypeText.get(activeTab.key), px + sideW + 12, py + 12, HypeUiTheme.textPrimary(), false);
        ctx.fill(px + sideW + 1, py + 26, px + panelW - 1, py + 27, HypeUiTheme.border());

        // Scissored right content area
        ctx.enableScissor(px + sideW + 2, py + 28, px + panelW - 2, py + panelH - 2);
        if (form != null) form.renderLabels(ctx);
        super.render(ctx, mouseX, mouseY, delta);
        ctx.disableScissor();

        // Re-render sidebar chrome outside scissor
        for (FlatButton b : chromeButtons) {
            b.render(ctx, mouseX, mouseY, delta);
        }
    }
}
