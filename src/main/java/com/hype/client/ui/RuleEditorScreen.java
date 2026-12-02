package com.hype.client.ui;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;
import com.hype.i18n.HypeText;
import com.hype.live.GiftCatalog;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dedicated flat editor for configuring a HypeRule's trigger and multi-action chain.
 */
public class RuleEditorScreen extends Screen {
    private static final String[] EFFECT_PRESETS = {
        "speed", "jump_boost", "slow_falling", "blindness", "nausea", "slowness"
    };
    private static final String[] SOUND_PRESETS = {
        "entity.tnt.primed",
        "entity.experience_orb.pickup",
        "entity.player.levelup",
        "entity.wither.spawn",
        "block.glass.break",
        "entity.enderman.teleport"
    };

    private final Screen parent;
    private final RuleProfile profile;
    private final HypeRule originalRule;
    private final HypeRule draft;
    private final boolean isNew;

    private SettingsForm form;
    private final List<FlatButton> footerButtons = new ArrayList<>();

    public RuleEditorScreen(Screen parent, RuleProfile profile, HypeRule rule, boolean isNew) {
        super(Text.literal(HypeText.tr("Kural Düzenle", "Edit Rule")));
        this.parent = parent;
        this.profile = profile;
        this.originalRule = rule;
        this.draft = rule.copy();
        this.draft.id = rule.id;
        this.isNew = isNew;
    }

    @Override
    public boolean shouldPause() {
        return parent != null && parent.shouldPause();
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    protected void init() {
        footerButtons.clear();
        boolean tr = HypeText.isTurkish();
        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 28);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        int prevScroll = form != null ? form.getScrollY() : 0;
        form = new SettingsForm(this.textRenderer, px + 14, py + 32, panelW - 28, py + panelH - 36, this::addDrawableChild);

        form.sectionHeader(HypeText.tr("Tetikleyici Ayarları", "Trigger Settings"));
        form.stringRow(HypeText.tr("Kural Adı", "Rule Name"), draft.name, 64, v -> draft.name = v);
        form.toggleRow(HypeText.tr("Aktif", "Enabled"), () -> draft.enabled, v -> draft.enabled = v);
        form.cycleRow(HypeText.tr("Oyun Modu", "Game Mode"), () -> draft.gameModeFilter.label(tr), () -> {
            GameModeType[] modes = {GameModeType.ALL, GameModeType.PIT_TNT, GameModeType.PARKOUR};
            int idx = 0;
            for (int i = 0; i < modes.length; i++) if (modes[i] == draft.gameModeFilter) idx = i;
            draft.gameModeFilter = modes[(idx + 1) % modes.length];
        });
        form.cycleRow(HypeText.tr("Olay Türü", "Trigger Type"), () -> draft.triggerType.label(tr), () -> {
            TriggerType[] vals = TriggerType.values();
            draft.triggerType = vals[(draft.triggerType.ordinal() + 1) % vals.length];
            clearAndInit();
        });

        switch (draft.triggerType) {
            case GIFT_NAME -> {
                form.buttonRow(List.of(
                    new SettingsForm.ButtonDef(
                        HypeText.tr("Katalogdan Seç: ", "Browse Catalog: ") + draft.giftName + " (" + GiftCatalog.lookupCoins(draft.giftName) + "c)",
                        HypeUiTheme.accentWarn(),
                        () -> MinecraftClient.getInstance().setScreen(new GiftPickerScreen(this, draft.giftName, picked -> {
                            draft.giftName = picked;
                            clearAndInit();
                        }))
                    )
                ));
                form.stringRow(HypeText.tr("Özel Hediye (* = Hepsi)", "Gift Name (* = Any)"), draft.giftName, 96, v -> draft.giftName = v);
            }
            case GIFT_COIN_RANGE -> {
                form.intRow(HypeText.tr("Min Coin", "Min Coins"), () -> draft.minCoins, 5, 0, 1_000_000, v -> draft.minCoins = v);
                form.intRow(HypeText.tr("Max Coin", "Max Coins"), () -> draft.maxCoins, 50, 1, 1_000_000, v -> draft.maxCoins = v);
            }
            case LIKE_THRESHOLD ->
                form.intRow(HypeText.tr("Beğeni Eşiği", "Like Threshold"), () -> draft.likeThreshold, 50, 1, 1_000_000, v -> draft.likeThreshold = v);
            case COMMENT_KEYWORD ->
                form.stringRow(HypeText.tr("Anahtar Kelime", "Keyword"), draft.commentKeyword, 48, v -> draft.commentKeyword = v);
            case VIEWER_MILESTONE ->
                form.intRow(HypeText.tr("İzleyici Eşiği", "Viewer Threshold"), () -> draft.viewerThreshold, 10, 1, 1_000_000, v -> draft.viewerThreshold = v);
            default -> {
            }
        }

        form.doubleRow(HypeText.tr("Bekleme Süresi (sn)", "Cooldown (sec)"), () -> draft.cooldownSec, 1.0, 0.0, 3600.0, v -> draft.cooldownSec = v);
        form.toggleRow(HypeText.tr("Rehberde Göster", "Show in Guide"), () -> draft.showInGuide, v -> draft.showInGuide = v);
        form.stringRow(HypeText.tr("Rehber Etiketi", "Guide Label"), draft.guideLabel, 64, v -> draft.guideLabel = v);

        form.sectionHeader(HypeText.tr("Aksiyon Zinciri", "Action Chain") + " (" + draft.actions.size() + ")");
        for (int i = 0; i < draft.actions.size(); i++) {
            final int idx = i;
            ActionSpec act = draft.actions.get(i);
            form.cycleRow("#" + (i + 1) + " " + HypeText.tr("Aksiyon", "Action"), () -> act.type.label(tr), () -> {
                ActionType[] vals = ActionType.values();
                act.type = vals[(act.type.ordinal() + 1) % vals.length];
                clearAndInit();
            });
            if (needsIntParam(act.type)) {
                int minInt = (act.type == ActionType.PIT_WIN_DELTA || act.type == ActionType.PIT_LOSE_DELTA) ? -100 : 1;
                form.intRow("  " + HypeText.tr("Adet / Değer", "Count / Int"), () -> act.intValue, 1, minInt, 1000, v -> act.intValue = v);
            }
            if (act.type == ActionType.PARKOUR_EFFECT) {
                form.cycleRow("  " + HypeText.tr("Hazır Efekt", "Effect Preset"), () -> act.stringValue.isBlank() ? "speed" : act.stringValue, () -> {
                    act.stringValue = nextPreset(EFFECT_PRESETS, act.stringValue);
                    clearAndInit();
                });
            } else if (act.type == ActionType.PLAY_SOUND) {
                form.cycleRow("  " + HypeText.tr("Hazır Ses", "Sound Preset"), () -> act.stringValue.isBlank() ? SOUND_PRESETS[0] : act.stringValue, () -> {
                    act.stringValue = nextPreset(SOUND_PRESETS, act.stringValue);
                    clearAndInit();
                });
            }
            if (needsStringParam(act.type)) {
                form.stringRow("  " + stringParamLabel(act.type), act.stringValue, 120, v -> act.stringValue = v);
            }
            if (act.type == ActionType.TITLE_ANNOUNCE) {
                form.stringRow("  " + HypeText.tr("Alt Başlık (opsiyonel)", "Subtitle (optional)"), act.stringValue2, 120, v -> act.stringValue2 = v);
            }
            if (act.type == ActionType.PARKOUR_EFFECT
                    || act.type == ActionType.PARKOUR_GOLDEN_BRIDGE
                    || act.type == ActionType.PIT_SHIELD) {
                form.intRow("  " + HypeText.tr("Süre (sn)", "Duration (sec)"), () -> act.durationSec, 1, 1, 120, v -> act.durationSec = v);
            }
            if (act.type == ActionType.PARKOUR_KNOCKBACK) {
                form.doubleRow("  " + HypeText.tr("İtme Gücü", "Strength"), () -> act.doubleValue, 0.1, 0.1, 5.0, v -> act.doubleValue = v);
            }
            form.buttonRow(List.of(
                new SettingsForm.ButtonDef("^", 0, HypeText.tr("Yukarı taşı", "Move up"), () -> {
                    if (idx > 0) {
                        Collections.swap(draft.actions, idx, idx - 1);
                        clearAndInit();
                    }
                }),
                new SettingsForm.ButtonDef("v", 0, HypeText.tr("Aşağı taşı", "Move down"), () -> {
                    if (idx + 1 < draft.actions.size()) {
                        Collections.swap(draft.actions, idx, idx + 1);
                        clearAndInit();
                    }
                }),
                new SettingsForm.ButtonDef(HypeText.tr("Sil", "Remove"), HypeUiTheme.accentLive(), HypeText.tr("Bu aksiyonu kaldır", "Remove this action"), () -> {
                    if (idx < draft.actions.size()) {
                        draft.actions.remove(idx);
                        clearAndInit();
                    }
                })
            ));
            form.space(4);
        }

        form.buttonRow(List.of(
            new SettingsForm.ButtonDef("+ " + HypeText.tr("Aksiyon Ekle", "Add Action"), HypeUiTheme.accentPositive(), () -> {
                draft.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1));
                clearAndInit();
            })
        ));
        form.setScrollY(prevScroll);

        // Footer Save / Cancel
        FlatButton saveBtn = new FlatButton(px + panelW - 196, py + panelH - 28, 90, 20, Text.literal(HypeText.get("common.save")), () -> {
            if (draft.name == null || draft.name.isBlank()) {
                draft.name = HypeText.tr("Kural", "Rule");
            }
            if (isNew) {
                profile.rules.add(draft);
            } else {
                int pos = profile.rules.indexOf(originalRule);
                if (pos >= 0) {
                    profile.rules.set(pos, draft);
                } else {
                    profile.rules.add(draft);
                }
            }
            ConfigManager.get().saveProfile(profile);
            MinecraftClient.getInstance().setScreen(parent);
        }).accent(HypeUiTheme.accentPositive());
        addDrawableChild(saveBtn);
        footerButtons.add(saveBtn);

        FlatButton closeBtn = new FlatButton(px + panelW - 100, py + panelH - 28, 86, 20, Text.literal(HypeText.get("common.close")), () ->
            MinecraftClient.getInstance().setScreen(parent)
        );
        addDrawableChild(closeBtn);
        footerButtons.add(closeBtn);
    }

    private static String nextPreset(String[] presets, String current) {
        for (int i = 0; i < presets.length; i++) {
            if (presets[i].equalsIgnoreCase(current == null ? "" : current.trim())) {
                return presets[(i + 1) % presets.length];
            }
        }
        return presets[0];
    }

    private static boolean needsIntParam(ActionType type) {
        return switch (type) {
            case SPAWN_TNT_NORMAL, SPAWN_TNT_FAST, SPAWN_TNT_MEGA, SPAWN_TNT_RAIN,
                 SPAWN_TNT_CLUSTER, SPAWN_TNT_DRILL, SPAWN_TNT_NUKE,
                 PIT_FILL_BLOCKS, PIT_REMOVE_BLOCKS, PIT_WIN_DELTA, PIT_LOSE_DELTA,
                 PARKOUR_CHECKPOINT_BACK, PARKOUR_CHECKPOINT_FORWARD, PARKOUR_SAFE_TNT,
                 PARKOUR_GOLDEN_BRIDGE, SPAWN_MOB, GIVE_ITEM, FIREWORK -> true;
            default -> false;
        };
    }

    private static boolean needsStringParam(ActionType type) {
        return switch (type) {
            case SPAWN_MOB, GIVE_ITEM, TITLE_ANNOUNCE, PLAY_SOUND, TTS_SPEAK, RUN_COMMAND, PARKOUR_EFFECT -> true;
            default -> false;
        };
    }

    private static String stringParamLabel(ActionType type) {
        return switch (type) {
            case SPAWN_MOB -> HypeText.tr("Mob ID (zombie)", "Mob ID (zombie)");
            case GIVE_ITEM -> HypeText.tr("Eşya ID (golden_apple)", "Item ID");
            case TITLE_ANNOUNCE -> HypeText.tr("Duyuru ({user})", "Title ({user})");
            case PLAY_SOUND -> HypeText.tr("Ses ID", "Sound ID");
            case TTS_SPEAK -> HypeText.tr("Okuma Şablonu", "TTS Template");
            case RUN_COMMAND -> HypeText.tr("Komut (/...)", "Command (/...)");
            case PARKOUR_EFFECT -> HypeText.tr("Efekt (speed/blindness/..)", "Effect");
            default -> "Param";
        };
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit backdrop drawn inside render() without MC 1.21.1 panorama/blur corrupting scissor layers.
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (FlatButton fb : footerButtons) {
            if (fb.mouseClicked(mouseX, mouseY, button)) {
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
        ctx.fill(0, 0, this.width, this.height, 0xAA0C0C0F);
        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 28);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        HypeUiTheme.drawStudioCard(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentWarn(), true);
        ctx.fill(px + 3, py + 2, px + panelW - 2, py + 28, HypeUiTheme.panel());
        long nowMs = System.currentTimeMillis();
        HypeUiTheme.drawHeaderSweepGlint(ctx, px + 3, py + 2, panelW - 5, 26, nowMs);
        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, px + 12, py + 8, false);
        String statusStr = draft.enabled ? "ON" : "OFF";
        String actStr = draft.actions.size() + " " + HypeText.tr("aksiyon", "act");
        int stW = this.textRenderer.getWidth(statusStr) + 12;
        int acW = this.textRenderer.getWidth(actStr) + 12;
        int pillRightW = stW + acW + 16;
        String title = HypeText.tr("Kural Düzenleyici", "Rule Editor") + " • " + draft.name;
        int maxTitleW = Math.max(40, panelW - 80 - pillRightW);
        if (this.textRenderer.getWidth(title) > maxTitleW) {
            title = this.textRenderer.trimToWidth(title, Math.max(24, maxTitleW - 6)) + "..";
        }
        ctx.drawText(this.textRenderer, title, px + 62, py + 11, HypeUiTheme.textPrimary(), false);

        int rx = px + panelW - 10 - acW;
        HypeUiTheme.drawPixelHexBadge(ctx, rx, py + 8, acW, 13, 0xFF1A1A22, HypeUiTheme.accentWarn());
        ctx.drawText(this.textRenderer, actStr, rx + 6, py + 11, HypeUiTheme.accentWarn(), false);
        int stCol = draft.enabled ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary();
        HypeUiTheme.drawPixelHexBadge(ctx, rx - stW - 4, py + 8, stW, 13,
            draft.enabled ? 0xFF183022 : 0xFF1F1F26,
            draft.enabled ? HypeUiTheme.accentPositive() : HypeUiTheme.border());
        ctx.drawText(this.textRenderer, statusStr, rx - stW + 2, py + 11, stCol, false);

        HypeUiTheme.drawPixelDitherRule(ctx, px + 3, py + 28, panelW - 5, HypeUiTheme.border(), 0xFF121217);
        HypeUiTheme.drawPixelDitherRule(ctx, px + 3, py + panelH - 34, panelW - 5, HypeUiTheme.border(), 0xFF121217);

        ctx.enableScissor(px + 2, py + 30, px + panelW - 2, py + panelH - 35);
        if (form != null) {
            form.renderLabels(ctx, mouseX, mouseY);
            form.renderWidgets(ctx, mouseX, mouseY, delta);
        }
        ctx.disableScissor();

        for (FlatButton fb : footerButtons) {
            fb.render(ctx, mouseX, mouseY, delta);
        }
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, this.width, this.height, 10,
            new int[]{HypeUiTheme.accentWarn(), HypeUiTheme.accentPositive(), HypeUiTheme.border()}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        if (form != null) {
            form.renderTooltips(ctx, mouseX, mouseY, this.width, this.height);
        }
    }
}
