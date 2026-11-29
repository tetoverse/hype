package com.hype.client.hud;

import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.ui.HypeUiTheme;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.pit.PitArenaManager;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Flat, zero-gradient, zero-neon live HUD for hype.
 */
public final class HypeHudRenderer implements HudRenderCallback {
    private static final HypeHudRenderer INSTANCE = new HypeHudRenderer();
    private double smoothedBar = 0.0;

    public record WidgetSize(int w, int h) {}

    private HypeHudRenderer() {}

    public static HypeHudRenderer get() {
        return INSTANCE;
    }

    @Override
    public void onHudRender(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.options.hudHidden || !LicenseManager.isActivated()) return;
        if (mc.currentScreen instanceof HudEditorScreen) return;
        if (mc.world == null) return;

        HypeConfig.HudConfig hud = ConfigManager.get().config().hud;
        if (!hud.enabled) return;

        renderAllWidgets(ctx, mc.textRenderer, mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight(), false);
        renderBigAlert(ctx, mc.textRenderer, mc.getWindow().getScaledWidth(), mc.getWindow().getScaledHeight());
    }

    public Map<String, int[]> renderAllWidgets(DrawContext ctx, TextRenderer tr, int sw, int sh, boolean previewMode) {
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.HudConfig hud = cfg.hud;
        hud.ensureDefaults();
        Map<String, int[]> boundsOut = new LinkedHashMap<>();

        for (var entry : hud.widgets.entrySet()) {
            String id = entry.getKey();
            HypeConfig.WidgetLayout wl = entry.getValue();
            if (!previewMode && !wl.enabled) continue;
            if (!previewMode && "game_bar".equals(id) && cfg.system.activeGameMode == GameModeType.NONE) {
                continue;
            }
            if (!previewMode && "queue_pill".equals(id) && LiveService.get().getActionQueue().getPendingCount() == 0) {
                continue;
            }

            WidgetSize base = computeBaseSize(id, cfg, previewMode);
            float scale = Math.max(0.5f, Math.min(2.0f, wl.scale * hud.scaleGlobal));
            int px = (int) Math.round(wl.x * sw);
            int py = (int) Math.round(wl.y * sh);
            int scaledW = Math.round(base.w() * scale);
            int scaledH = Math.round(base.h() * scale);
            px = Math.max(2, Math.min(Math.max(2, sw - scaledW - 2), px));
            py = Math.max(2, Math.min(Math.max(2, sh - scaledH - 2), py));

            boundsOut.put(id, new int[]{px, py, scaledW, scaledH});

            ctx.getMatrices().push();
            ctx.getMatrices().translate(px, py, 0f);
            ctx.getMatrices().scale(scale, scale, 1f);

            float effOpacity = previewMode && !wl.enabled ? wl.opacity * 0.45f : wl.opacity;
            int bg = HypeUiTheme.withAlpha(HypeUiTheme.bg(), effOpacity);
            int border = wl.enabled ? HypeUiTheme.border() : HypeUiTheme.accentLive();
            drawWidgetBody(ctx, tr, id, base.w(), base.h(), bg, border, cfg, previewMode);

            ctx.getMatrices().pop();
        }
        return boundsOut;
    }

    private WidgetSize computeBaseSize(String id, HypeConfig cfg, boolean previewMode) {
        HypeConfig.HudConfig hud = cfg.hud;
        return switch (id) {
            case "live_bar" -> new WidgetSize(210, 24);
            case "game_bar" -> new WidgetSize(200, 40);
            case "queue_pill" -> new WidgetSize(128, 18);
            case "gift_guide" -> {
                int actual = countGuideRows(hud.giftGuideMaxRows);
                int rows = previewMode ? Math.max(2, actual) : Math.max(1, actual);
                yield new WidgetSize(172, 20 + rows * 12);
            }
            case "event_feed" -> {
                int feedCount = LiveService.get().getState().getFeedSnapshot(hud.eventFeedMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.eventFeedMaxRows, feedCount == 0 ? 2 : feedCount))
                    : Math.max(1, Math.min(hud.eventFeedMaxRows, Math.max(1, feedCount)));
                yield new WidgetSize(166, 20 + rows * 12);
            }
            case "goal_bar" -> new WidgetSize(172, 32);
            case "leaderboard" -> {
                int topCount = LiveService.get().getState().getTopGifters(hud.leaderboardMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.leaderboardMaxRows, topCount == 0 ? 2 : topCount))
                    : Math.max(1, Math.min(hud.leaderboardMaxRows, Math.max(1, topCount)));
                yield new WidgetSize(166, 20 + rows * 12);
            }
            default -> new WidgetSize(120, 24);
        };
    }

    private void drawWidgetBody(DrawContext ctx, TextRenderer tr, String id, int w, int h, int bg, int border, HypeConfig cfg, boolean previewMode) {
        HypeUiTheme.drawPanel(ctx, 0, 0, w, h, bg, border);
        LiveSessionState live = LiveService.get().getState();
        boolean isTr = HypeText.isTurkish();

        switch (id) {
            case "live_bar" -> {
                var connStatus = live.getStatus();
                int dotColor = previewMode || connStatus == LiveSessionState.ConnectionStatus.CONNECTED
                    ? HypeUiTheme.accentLive()
                    : (connStatus == LiveSessionState.ConnectionStatus.CONNECTING ? HypeUiTheme.accentWarn() : 0xFF555562);
                ctx.fill(6, 7, 13, 14, dotColor);

                String user = live.getActiveUsername().isBlank()
                    ? HypeText.tr("@yayinci", "@streamer")
                    : "@" + live.getActiveUsername().replace("@", "");
                int viewers = previewMode && live.getViewers() == 0 ? 142 : live.getViewers();
                long likes = previewMode && live.getTotalLikes() == 0 ? 18400 : live.getTotalLikes();
                long dia = previewMode && live.getTotalDiamonds() == 0 ? 320 : live.getTotalDiamonds();

                String avUrl = live.getLatestAvatarUrl();
                if ((avUrl == null || avUrl.isBlank()) && previewMode) avUrl = "sim://Ahmet";
                boolean hasAvatar = avUrl != null && !avUrl.isBlank();

                String line = trim(tr, user, 72) + " | " + viewers + "v | " + compactNum(likes) + "L | " + compactNum(dia) + "D";
                ctx.drawText(tr, trim(tr, line, hasAvatar ? (w - 42) : (w - 24)), 18, 8, HypeUiTheme.textPrimary(), false);

                if (hasAvatar) {
                    Identifier tex = AvatarTextureCache.getOrRequest(avUrl);
                    ctx.drawTexture(tex, w - 20, 4, 16, 16, 0, 0, 16, 16, 16, 16);
                    HypeUiTheme.drawBorder(ctx, w - 20, 4, 16, 16, HypeUiTheme.border());
                }
            }
            case "game_bar" -> {
                if (cfg.system.activeGameMode == GameModeType.PARKOUR) {
                    if (SpiralMapBuilder.get().isBuilding()) {
                        float prog = SpiralMapBuilder.get().getProgress();
                        String phaseTxt = SpiralMapBuilder.get().getBuildPhaseLabel() + " " + Math.round(prog * 100) + "%";
                        ctx.drawText(tr, trim(tr, phaseTxt, w - 14), 7, 6, HypeUiTheme.textPrimary(), false);
                        HypeUiTheme.drawFlatBar(ctx, 7, 20, w - 14, 10, prog, 0xFF101014, HypeUiTheme.accentWarn(), HypeUiTheme.border());
                    } else {
                        ParkourManager pk = ParkourManager.get();
                        double pct = previewMode ? 48.0 : pk.getProgressPercent();
                        if (Double.isNaN(smoothedBar) || Double.isInfinite(smoothedBar)) smoothedBar = 0.0;
                        smoothedBar += (pct / 100.0 - smoothedBar) * 0.25;
                        String extra = pk.getActiveEffectsSummary();
                        String tail = !extra.isBlank()
                            ? extra
                            : (pk.getBestTimeSec() > 0
                                ? HypeText.tr("Enİyi:", "Best:") + pk.getBestTimeSec() + "s"
                                : HypeText.tr("Düşme:", "Falls:") + pk.getFalls());
                        String header = "CP " + pk.getCurrentCheckpoint() + "/" + pk.getTotalCheckpoints()
                            + " | " + pk.getElapsedSeconds() + "s | " + tail;
                        ctx.drawText(tr, trim(tr, header, w - 14), 7, 6, HypeUiTheme.textPrimary(), false);
                        HypeUiTheme.drawFlatBar(ctx, 7, 20, w - 14, 10, smoothedBar, 0xFF101014, HypeUiTheme.accentPositive(), HypeUiTheme.border());
                    }
                } else {
                    PitArenaManager pit = PitArenaManager.get();
                    double pct = previewMode && !pit.isArenaBuilt() ? 64.0 : pit.getFillPercent();
                    if (Double.isNaN(smoothedBar) || Double.isInfinite(smoothedBar)) smoothedBar = 0.0;
                    smoothedBar += (pct / 100.0 - smoothedBar) * 0.25;
                    int secs = previewMode && !pit.isArenaBuilt() ? 134 : pit.getRemainingSeconds();
                    String header = String.format("%s %d%%  |  %ds  |  W:%d L:%d",
                        HypeText.tr("Çukur", "Pit"), Math.round(pct), secs, pit.getWins(), pit.getLosses());
                    ctx.drawText(tr, trim(tr, header, w - 14), 7, 6, HypeUiTheme.textPrimary(), false);
                    HypeUiTheme.drawFlatBar(ctx, 7, 20, w - 14, 10, smoothedBar, 0xFF101014, HypeUiTheme.accentPositive(), HypeUiTheme.border());
                }
            }
            case "queue_pill" -> {
                int q = previewMode ? 24 : LiveService.get().getActionQueue().getPendingCount();
                int tnt = previewMode ? 42 : LiveService.get().getActionQueue().getPendingTntCount();
                String txt = HypeText.tr("Kuyruk: ", "Queue: ") + q + (tnt > 0 ? " (" + tnt + " TNT)" : "");
                ctx.drawText(tr, trim(tr, txt, w - 12), 7, 5, HypeUiTheme.accentWarn(), false);
            }
            case "gift_guide" -> {
                ctx.drawText(tr, HypeText.tr("HEDİYE REHBERİ", "GIFT GUIDE"), 7, 5, HypeUiTheme.textSecondary(), false);
                ctx.fill(6, 15, w - 6, 16, HypeUiTheme.border());
                List<String> lines = buildGuideLines(cfg.hud.giftGuideMaxRows, isTr);
                if (lines.isEmpty()) {
                    if (previewMode) {
                        lines = List.of("300 Like -> 2x TNT", "Rose -> 1x TNT");
                    } else {
                        ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, 19, HypeUiTheme.textSecondary(), false);
                        break;
                    }
                }
                int maxLines = Math.max(1, (h - 20) / 12);
                int y = 19;
                int drawn = 0;
                for (String line : lines) {
                    if (drawn >= maxLines) break;
                    ctx.drawText(tr, trim(tr, line, w - 14), 7, y, HypeUiTheme.textPrimary(), false);
                    y += 12;
                    drawn++;
                }
            }
            case "event_feed" -> {
                ctx.drawText(tr, HypeText.tr("CANLI AKIŞ", "LIVE FEED"), 7, 5, HypeUiTheme.textSecondary(), false);
                ctx.fill(6, 15, w - 6, 16, HypeUiTheme.border());
                var entries = live.getFeedSnapshot(cfg.hud.eventFeedMaxRows);
                int maxLines = Math.max(1, (h - 20) / 12);
                int y = 19;
                if (entries.isEmpty()) {
                    if (previewMode) {
                        ctx.drawText(tr, "Ali -> Rose x5", 7, y, HypeUiTheme.textPrimary(), false);
                        ctx.drawText(tr, "Selin +300 like", 7, y + 12, HypeUiTheme.accentPositive(), false);
                    } else {
                        ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, y, HypeUiTheme.textSecondary(), false);
                    }
                } else {
                    int drawn = 0;
                    for (var fe : entries) {
                        if (drawn >= maxLines) break;
                        int col = fe.accentType() == 2 ? HypeUiTheme.accentWarn()
                            : (fe.accentType() == 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.textPrimary());
                        ctx.drawText(tr, trim(tr, fe.text(), w - 14), 7, y, col, false);
                        y += 12;
                        drawn++;
                    }
                }
            }
            case "goal_bar" -> {
                long cur = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS ? live.getTotalDiamonds() : live.getTotalLikes();
                long target = LiveService.get().getCurrentGoalTarget();
                if (previewMode && cur == 0) cur = Math.round(target * 0.72);
                String label = (cfg.hud.goalLabel == null || cfg.hud.goalLabel.isBlank()) ? "Goal" : cfg.hud.goalLabel;
                String txt = trim(tr, label, 74) + ": " + compactNum(cur) + " / " + compactNum(target);
                ctx.drawText(tr, trim(tr, txt, w - 14), 7, 5, HypeUiTheme.textPrimary(), false);
                HypeUiTheme.drawFlatBar(ctx, 7, 17, w - 14, 9, (double) cur / Math.max(1L, target), 0xFF101014, HypeUiTheme.accentLive(), HypeUiTheme.border());
            }
            case "leaderboard" -> {
                ctx.drawText(tr, HypeText.tr("TOP GÖNDERENLER", "TOP GIFTERS"), 7, 5, HypeUiTheme.textSecondary(), false);
                ctx.fill(6, 15, w - 6, 16, HypeUiTheme.border());
                var top = live.getTopGifters(cfg.hud.leaderboardMaxRows);
                int maxLines = Math.max(1, (h - 20) / 12);
                int y = 19;
                if (top.isEmpty()) {
                    if (previewMode) {
                        ctx.drawText(tr, "1. Ahmet", 7, y, HypeUiTheme.accentWarn(), false);
                        int sw1 = tr.getWidth("450D");
                        ctx.drawText(tr, "450D", w - 7 - sw1, y, HypeUiTheme.accentWarn(), false);
                        ctx.drawText(tr, "2. Kerem", 7, y + 12, HypeUiTheme.textPrimary(), false);
                        int sw2 = tr.getWidth("180D");
                        ctx.drawText(tr, "180D", w - 7 - sw2, y + 12, HypeUiTheme.textSecondary(), false);
                    } else {
                        ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, y, HypeUiTheme.textSecondary(), false);
                    }
                } else {
                    int rank = 1;
                    int drawn = 0;
                    for (var g : top) {
                        if (drawn >= maxLines) break;
                        int col = rank == 1 ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary();
                        String score = compactNum(g.coins()) + "D";
                        int sw2 = tr.getWidth(score);
                        String left = rank + ". " + g.name();
                        ctx.drawText(tr, trim(tr, left, Math.max(20, w - 18 - sw2)), 7, y, col, false);
                        ctx.drawText(tr, score, w - 7 - sw2, y, col, false);
                        y += 12;
                        rank++;
                        drawn++;
                    }
                }
            }
        }
    }

    private void renderBigAlert(DrawContext ctx, TextRenderer tr, int sw, int sh) {
        LiveSessionState.BigAlert alert = LiveService.get().getState().getActiveBigAlert();
        if (alert == null) return;
        int w = 220;
        int h = 42;
        int x = (sw - w) / 2;
        int y = Math.max(8, sh - 92);

        HypeUiTheme.drawPanel(ctx, x, y, w, h, HypeUiTheme.bg(), HypeUiTheme.accentWarn());
        ctx.fill(x, y, x + 3, y + h, HypeUiTheme.accentWarn());

        int textX = x + 10;
        boolean hasAvatar = alert.avatarUrl() != null && !alert.avatarUrl().isBlank();
        if (hasAvatar) {
            Identifier tex = AvatarTextureCache.getOrRequest(alert.avatarUrl());
            ctx.drawTexture(tex, x + 8, y + 7, 28, 28, 0, 0, 28, 28, 28, 28);
            HypeUiTheme.drawBorder(ctx, x + 8, y + 7, 28, 28, HypeUiTheme.border());
            textX = x + 42;
        }
        int maxTextW = hasAvatar ? (w - 50) : (w - 20);
        ctx.drawText(tr, trim(tr, alert.title(), maxTextW), textX, y + 9, HypeUiTheme.accentWarn(), false);
        ctx.drawText(tr, trim(tr, alert.subtitle(), maxTextW), textX, y + 23, HypeUiTheme.textPrimary(), false);
    }

    private static List<String> buildGuideLines(int maxRows, boolean isTr) {
        var profile = ConfigManager.get().getActiveProfile();
        List<String> out = new ArrayList<>();
        if (profile == null || profile.rules == null) return out;
        for (HypeRule r : profile.rules) {
            if (!r.enabled || !r.showInGuide) continue;
            String label = (r.guideLabel != null && !r.guideLabel.isBlank()) ? r.guideLabel : (r.triggerSummary(isTr) + " -> " + r.name);
            out.add(label);
            if (out.size() >= Math.max(1, maxRows)) break;
        }
        return out;
    }

    private static int countGuideRows(int maxRows) {
        var profile = ConfigManager.get().getActiveProfile();
        if (profile == null || profile.rules == null) return 1;
        int c = 0;
        for (HypeRule r : profile.rules) {
            if (r.enabled && r.showInGuide) c++;
        }
        return Math.min(Math.max(1, maxRows), Math.max(1, c));
    }

    private static String compactNum(long v) {
        if (v >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", v / 1_000_000.0);
        if (v >= 10_000) return String.format(Locale.ROOT, "%.1fK", v / 1_000.0);
        return Long.toString(v);
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() > 2 && tr.getWidth(sb + "..") > maxW) {
            sb.setLength(sb.length() - 1);
        }
        return sb + "..";
    }
}
