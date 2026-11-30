package com.hype.client.hud;

import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.ui.HypeUiTheme;
import com.hype.client.ui.TitleScreenStudioHelper;
import com.hype.config.ActionType;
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
import com.mojang.blaze3d.systems.RenderSystem;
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
 * Editorial / esports-telemetry broadcast HUD for hype.
 * Strictly flat matte palette, zero gradients, zero neon glow, bundled 16x16 studio icons.
 */
public final class HypeHudRenderer implements HudRenderCallback {
    private static final HypeHudRenderer INSTANCE = new HypeHudRenderer();

    private static final Identifier ICON_LIVE = icon("live");
    private static final Identifier ICON_VIEWERS = icon("viewers");
    private static final Identifier ICON_LIKE = icon("like");
    private static final Identifier ICON_DIAMOND = icon("diamond");
    private static final Identifier ICON_TNT = icon("tnt");
    private static final Identifier ICON_CROWN = icon("crown");
    private static final Identifier ICON_CLOCK = icon("clock");
    private static final Identifier ICON_FLAG = icon("flag");
    private static final Identifier ICON_QUEUE = icon("queue");
    private static final Identifier ICON_BOLT = icon("bolt");

    private double smoothedBar = 0.0;

    public record WidgetSize(int w, int h) {}

    private record GuideEntry(String trigger, String action, boolean isTnt, boolean isPositive) {}

    private HypeHudRenderer() {}

    public static HypeHudRenderer get() {
        return INSTANCE;
    }

    private static Identifier icon(String name) {
        return Identifier.of("hype", "textures/gui/icons/" + name + ".png");
    }

    private static void drawIcon(DrawContext ctx, Identifier tex, int x, int y, int size) {
        ctx.drawTexture(tex, x, y, size, size, 0, 0, 16, 16, 16, 16);
    }

    /**
     * Splits a custom "Trigger -> Action" guide label cleanly so both columns stay concise and accurate.
     */
    public static String[] splitCustomGuideLabel(String guideLabel, String fallbackTrigger, String fallbackAction) {
        if (guideLabel != null && guideLabel.contains("->")) {
            int idx = guideLabel.indexOf("->");
            String left = guideLabel.substring(0, idx).trim();
            String right = guideLabel.substring(idx + 2).trim();
            return new String[]{
                left.isEmpty() ? fallbackTrigger : left,
                right.isEmpty() ? fallbackAction : right
            };
        }
        return new String[]{
            fallbackTrigger,
            (guideLabel != null && !guideLabel.isBlank()) ? guideLabel.trim() : fallbackAction
        };
    }

    @Override
    public void onHudRender(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.options.hudHidden || !LicenseManager.isActivated()) return;
        if (mc.currentScreen instanceof HudEditorScreen) return;
        if (mc.world == null) return;

        HypeConfig.HudConfig hud = ConfigManager.get().config().hud;
        if (!hud.enabled) return;

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        renderAllWidgets(ctx, mc.textRenderer, sw, sh, false);
        renderGiftAlerts(ctx, mc.textRenderer, sw, sh, hud);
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
        GameModeType mode = cfg.system.activeGameMode;
        return switch (id) {
            case "live_bar" -> new WidgetSize(236, 30);
            case "game_bar" -> new WidgetSize(226, 56);
            case "queue_pill" -> new WidgetSize(144, 20);
            case "gift_guide" -> {
                int actual = countGuideRows(hud.giftGuideMaxRows, mode);
                int rows = previewMode ? Math.max(3, actual) : Math.max(1, actual);
                yield new WidgetSize(186, 22 + rows * 14);
            }
            case "event_feed" -> {
                int feedCount = LiveService.get().getState().getFeedSnapshot(hud.eventFeedMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.eventFeedMaxRows, feedCount == 0 ? 2 : feedCount))
                    : Math.max(1, Math.min(hud.eventFeedMaxRows, Math.max(1, feedCount)));
                yield new WidgetSize(182, 22 + rows * 15);
            }
            case "goal_bar" -> new WidgetSize(186, 36);
            case "leaderboard" -> {
                int count = mode == GameModeType.PIT_TNT && hud.leaderboardShowMvpDestroyers
                    ? Math.max(PitArenaManager.get().getRoundTopDestroyers(hud.leaderboardMaxRows).size(),
                        LiveService.get().getState().getTopGifters(hud.leaderboardMaxRows).size())
                    : LiveService.get().getState().getTopGifters(hud.leaderboardMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.leaderboardMaxRows, count == 0 ? 3 : count))
                    : Math.max(1, Math.min(hud.leaderboardMaxRows, Math.max(1, count)));
                yield new WidgetSize(182, 22 + rows * 15);
            }
            case "brand_mark" -> new WidgetSize(92, 24);
            default -> new WidgetSize(128, 24);
        };
    }

    private void drawWidgetBody(DrawContext ctx, TextRenderer tr, String id, int w, int h, int bg, int border, HypeConfig cfg, boolean previewMode) {
        LiveSessionState live = LiveService.get().getState();
        boolean isTr = HypeText.isTurkish();

        switch (id) {
            case "live_bar" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, 0, true);
                renderLiveBar(ctx, tr, w, h, live, previewMode);
            }
            case "game_bar" -> {
                int rail = cfg.system.activeGameMode == GameModeType.PARKOUR ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive();
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, rail, true);
                renderGameBar(ctx, tr, w, h, cfg, previewMode, isTr);
            }
            case "queue_pill" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, HypeUiTheme.accentWarn(), false);
                renderQueuePill(ctx, tr, w, h, previewMode);
            }
            case "gift_guide" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, 0, false);
                renderGiftGuide(ctx, tr, w, h, cfg, previewMode, isTr);
            }
            case "event_feed" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, 0, false);
                renderEventFeed(ctx, tr, w, h, live, cfg, previewMode);
            }
            case "goal_bar" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, HypeUiTheme.accentLive(), false);
                renderGoalBar(ctx, tr, w, h, live, cfg, previewMode);
            }
            case "leaderboard" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, 0, false);
                renderLeaderboard(ctx, tr, w, h, live, cfg, previewMode);
            }
            case "brand_mark" -> {
                boolean isLive = previewMode || live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, isLive ? HypeUiTheme.accentLive() : HypeUiTheme.border(), true);
                renderBrandMark(ctx, w, h, isLive);
            }
            default -> HypeUiTheme.drawPanel(ctx, 0, 0, w, h, bg, border);
        }
    }

    private void renderBrandMark(DrawContext ctx, int w, int h, boolean isLive) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(TitleScreenStudioHelper.MARK_LIGHT_TEX, 7, 5, 14, 14, 0, 0, 256, 256, 256, 256);
        ctx.drawTexture(TitleScreenStudioHelper.WORDMARK_TEX, 26, 4, 40, 16, 0, 0, 1024, 416, 1024, 416);
        RenderSystem.disableBlend();

        boolean pulse = isLive && ((System.currentTimeMillis() / 750L) & 1L) == 0L;
        int dotCol = isLive ? (pulse ? HypeUiTheme.accentLive() : 0xFF9C3030) : 0xFF4E4E5A;
        ctx.fill(w - 11, 9, w - 6, 14, dotCol);
    }

    private void renderLiveBar(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, boolean previewMode) {
        var status = live.getStatus();
        boolean isLive = previewMode || status == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean pulseAlt = isLive && ((System.currentTimeMillis() / 750L) & 1L) == 0L;
        int railColor = isLive
            ? (pulseAlt ? HypeUiTheme.accentLive() : 0xFFA33232)
            : (status == LiveSessionState.ConnectionStatus.CONNECTING ? HypeUiTheme.accentWarn() : 0xFF4E4E5A);
        ctx.fill(0, 0, 3, h, railColor);

        String user = live.getActiveUsername().isBlank()
            ? HypeText.tr("@yayinci", "@streamer")
            : "@" + live.getActiveUsername().replace("@", "");
        int viewers = previewMode && live.getViewers() == 0 ? 142 : live.getViewers();
        long likes = previewMode && live.getTotalLikes() == 0 ? 18400 : live.getTotalLikes();
        long dia = previewMode && live.getTotalDiamonds() == 0 ? 320 : live.getTotalDiamonds();

        String avUrl = live.getLatestAvatarUrl();
        if ((avUrl == null || avUrl.isBlank()) && previewMode) avUrl = "sim://Ahmet";
        boolean hasCustomAvatar = avUrl != null && !avUrl.isBlank();
        int rightGuard = w - 30;

        // Top row: stepped pulse LIVE pill + icon + streamer handle
        String pillTxt = isLive ? "LIVE" : (status == LiveSessionState.ConnectionStatus.CONNECTING ? "SYNC" : "OFF");
        int pillBg = isLive ? (pulseAlt ? 0xFF3E181D : 0xFF2D1519) : 0xFF1F1F26;
        int pw = HypeUiTheme.drawPill(ctx, tr, 6, 3, pillTxt, pillBg, railColor, isLive ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary());
        drawIcon(ctx, ICON_LIVE, 6 + pw + 4, 5, 8);
        ctx.drawText(tr, trim(tr, user, Math.max(30, rightGuard - (6 + pw + 16))), 6 + pw + 14, 5, HypeUiTheme.textPrimary(), false);

        // Bottom row: recessed metric wells (Viewers, Likes, Diamonds)
        int wellY = 16;
        int mx = 6;
        String vStr = compactNum(viewers);
        int vw = 16 + tr.getWidth(vStr);
        HypeUiTheme.drawMetricWell(ctx, mx, wellY, vw, 11);
        drawIcon(ctx, ICON_VIEWERS, mx + 3, wellY + 1, 8);
        ctx.drawText(tr, vStr, mx + 13, wellY + 2, HypeUiTheme.textPrimary(), false);
        mx += vw + 4;

        String lStr = compactNum(likes);
        int lw = 16 + tr.getWidth(lStr);
        if (mx + lw < rightGuard) {
            HypeUiTheme.drawMetricWell(ctx, mx, wellY, lw, 11);
            drawIcon(ctx, ICON_LIKE, mx + 3, wellY + 1, 8);
            ctx.drawText(tr, lStr, mx + 13, wellY + 2, HypeUiTheme.textSecondary(), false);
            mx += lw + 4;
        }

        String dStr = compactNum(dia);
        int dw = 16 + tr.getWidth(dStr);
        if (mx + dw < rightGuard) {
            HypeUiTheme.drawMetricWell(ctx, mx, wellY, dw, 11);
            drawIcon(ctx, ICON_DIAMOND, mx + 3, wellY + 1, 8);
            ctx.drawText(tr, dStr, mx + 13, wellY + 2, HypeUiTheme.accentWarn(), false);
        }

        int ax = w - 26;
        Identifier tex = hasCustomAvatar ? AvatarTextureCache.getOrRequest(avUrl) : TitleScreenStudioHelper.BADGE_TEX;
        ctx.drawTexture(tex, ax, 4, 22, 22, 0, 0, 22, 22, 22, 22);
        HypeUiTheme.drawBorder(ctx, ax, 4, 22, 22, HypeUiTheme.border());
        ctx.fill(ax, 4, ax + 4, 5, railColor);
        ctx.fill(ax, 4, ax + 1, 8, railColor);
    }

    private void renderGameBar(DrawContext ctx, TextRenderer tr, int w, int h, HypeConfig cfg, boolean previewMode, boolean isTr) {
        if (cfg.system.activeGameMode == GameModeType.PARKOUR) {
            // Top tinted header band
            ctx.fill(3, 1, w - 1, 16, HypeUiTheme.panel());
            ctx.fill(3, 16, w - 1, 17, HypeUiTheme.border());

            if (SpiralMapBuilder.get().isBuilding()) {
                float prog = SpiralMapBuilder.get().getProgress();
                drawIcon(ctx, ICON_FLAG, 7, 5, 8);
                String phaseTxt = SpiralMapBuilder.get().getBuildPhaseLabel() + " " + Math.round(prog * 100) + "%";
                ctx.drawText(tr, trim(tr, phaseTxt, w - 24), 18, 5, HypeUiTheme.accentWarn(), false);
                HypeUiTheme.drawSegmentedBar(ctx, 7, 23, w - 14, 14, prog, 0xFF101014, HypeUiTheme.accentWarn(), HypeUiTheme.border());
                return;
            }

            ParkourManager pk = ParkourManager.get();
            int cp = previewMode ? 4 : pk.getCurrentCheckpoint();
            int totalCp = Math.max(1, pk.getTotalCheckpoints());
            int secs = previewMode ? 87 : pk.getElapsedSeconds();
            int alt = previewMode ? 52 : pk.getPlayerAltitude();
            double pct = previewMode ? 58.0 : pk.getProgressPercent();
            if (Double.isNaN(smoothedBar) || Double.isInfinite(smoothedBar)) smoothedBar = 0.0;
            smoothedBar += (pct / 100.0 - smoothedBar) * 0.25;

            drawIcon(ctx, ICON_FLAG, 7, 5, 8);
            ctx.drawText(tr, isTr ? "SPİRAL PARKUR" : "SPIRAL PARKOUR", 18, 5, HypeUiTheme.textPrimary(), false);

            String clk = formatClock(secs);
            int cw = tr.getWidth(clk);
            drawIcon(ctx, ICON_CLOCK, w - cw - 17, 5, 8);
            ctx.drawText(tr, clk, w - cw - 6, 5, HypeUiTheme.accentWarn(), false);

            // Middle: 8-node Checkpoint stepper track with horizontal backbone line
            int trackY = 19;
            int nodes = Math.min(8, totalCp);
            int trackX = 7;
            int trackW = w - 14;
            int slotW = trackW / (nodes + 2);
            ctx.fill(trackX + 3, trackY + 5, trackX + (nodes + 1) * slotW + 3, trackY + 6, HypeUiTheme.border());
            for (int n = 0; n <= nodes + 1; n++) {
                int nx = trackX + n * slotW;
                int nw = Math.max(6, slotW - 2);
                boolean passed = (n == 0) || (n <= cp) || (n == nodes + 1 && pct >= 99.5);
                boolean current = (n == cp && cp <= nodes);
                int nBg = passed ? HypeUiTheme.accentPositive() : (current ? HypeUiTheme.accentWarn() : 0xFF121218);
                int nBd = current ? HypeUiTheme.textPrimary() : HypeUiTheme.border();
                HypeUiTheme.drawPanel(ctx, nx, trackY, nw, 11, nBg, nBd);
                String lbl = n == 0 ? "S" : (n == nodes + 1 ? "F" : Integer.toString(n));
                int lw = tr.getWidth(lbl);
                ctx.drawText(tr, lbl, nx + (nw - lw) / 2, trackY + 2, passed ? 0xFF101014 : HypeUiTheme.textSecondary(), false);
            }

            HypeUiTheme.drawSegmentedBar(ctx, 7, 33, w - 14, 7, smoothedBar, 0xFF101014, HypeUiTheme.accentPositive(), HypeUiTheme.border());

            // Dedicated dark footer strip
            ctx.fill(3, 42, w - 1, h - 1, 0xFF101015);
            String best = pk.getBestTimeSec() > 0 ? ("Best " + formatClock(pk.getBestTimeSec())) : "Best -";
            String falls = (isTr ? "Düşme:" : "Falls:") + (previewMode ? 2 : pk.getFalls());
            String eff = pk.getActiveEffectsSummary();
            String foot = best + " • " + falls + " • Y:" + alt + (eff.isBlank() ? "" : " • " + eff);
            ctx.drawText(tr, trim(tr, foot, w - 14), 7, 45, eff.isBlank() ? HypeUiTheme.textSecondary() : HypeUiTheme.accentWarn(), false);
            return;
        }

        // PIT & TNT Mode (3-zone broadcast studio telemetry)
        ctx.fill(3, 1, w - 1, 16, HypeUiTheme.panel());
        ctx.fill(3, 16, w - 1, 17, HypeUiTheme.border());

        PitArenaManager pit = PitArenaManager.get();
        double pct = previewMode && !pit.isArenaBuilt() ? 64.0 : pit.getFillPercent();
        if (Double.isNaN(smoothedBar) || Double.isInfinite(smoothedBar)) smoothedBar = 0.0;
        smoothedBar += (pct / 100.0 - smoothedBar) * 0.25;
        int secs = previewMode && !pit.isArenaBuilt() ? 134 : pit.getRemainingSeconds();
        int filled = previewMode && !pit.isArenaBuilt() ? 1240 : pit.getFilledBlocks();
        int total = previewMode && !pit.isArenaBuilt() ? 1936 : pit.getTotalVolume();

        drawIcon(ctx, ICON_TNT, 7, 4, 8);
        String pitTitle = isTr ? "TNT ÇUKURU" : "TNT PIT";
        ctx.drawText(tr, pitTitle, 18, 4, HypeUiTheme.textPrimary(), false);

        int wlX = 18 + tr.getWidth(pitTitle) + 6;
        String wl = "W:" + pit.getWins() + " L:" + pit.getLosses();
        HypeUiTheme.drawPill(ctx, tr, wlX, 2, wl, 0xFF1A1A22, HypeUiTheme.border(), HypeUiTheme.textSecondary());

        String clk = formatClock(secs);
        int clkColor = secs <= 20 ? HypeUiTheme.accentLive() : (secs <= 45 ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary());
        int cw = tr.getWidth(clk);
        drawIcon(ctx, ICON_CLOCK, w - cw - 17, 4, 8);
        ctx.drawText(tr, clk, w - cw - 6, 4, clkColor, false);

        // Middle zone: segmented fill bar + % well + block ratio + round MVP chip
        int fillColor = pct >= 85 ? HypeUiTheme.accentPositive() : (pct >= 40 ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive());
        HypeUiTheme.drawSegmentedBar(ctx, 7, 19, w - 58, 9, smoothedBar, 0xFF101014, fillColor, HypeUiTheme.border());
        String pctStr = Math.round(pct) + "%";
        int pw = Math.max(30, tr.getWidth(pctStr) + 8);
        HypeUiTheme.drawMetricWell(ctx, w - pw - 5, 19, pw, 10);
        ctx.drawText(tr, pctStr, w - pw - 1, 20, HypeUiTheme.textPrimary(), false);
        ctx.drawText(tr, filled + "/" + total, 7, 30, 0xFF848494, false);

        var roundMvp = pit.getCurrentRoundMvp();
        if (roundMvp != null || previewMode) {
            String mvpName = roundMvp != null ? roundMvp.name() : "Ahmet";
            int mvpBlk = roundMvp != null ? roundMvp.blocks() : 284;
            String mvpTxt = trim(tr, mvpName, 62) + " " + mvpBlk + "b";
            int mw = tr.getWidth(mvpTxt);
            drawIcon(ctx, ICON_CROWN, w - mw - 17, 30, 8);
            ctx.drawText(tr, mvpTxt, w - mw - 6, 30, HypeUiTheme.accentWarn(), false);
        }

        // Dedicated dark footer strip: Live Like-to-TNT progress mini-bar
        ctx.fill(3, 40, w - 1, h - 1, 0xFF101015);
        ctx.fill(3, 40, w - 1, 41, HypeUiTheme.border());
        if (cfg.hud.showLikeTntProgress) {
            LiveService.LikeRuleProgress lp = LiveService.get().getActiveLikeRuleProgress();
            int curL = lp != null ? lp.currentLikes() : (previewMode ? 185 : 0);
            int maxL = lp != null ? lp.threshold() : 300;
            if (previewMode && curL == 0) curL = Math.round(maxL * 0.62f);
            String act = lp != null && !lp.actionLabel().isBlank() ? lp.actionLabel() : "2x TNT";

            drawIcon(ctx, ICON_LIKE, 7, 44, 8);
            String label = curL + "/" + maxL + " -> " + act;
            ctx.drawText(tr, trim(tr, label, w - 76), 17, 44, HypeUiTheme.textSecondary(), false);
            HypeUiTheme.drawSegmentedBar(ctx, w - 58, 44, 52, 8, (double) curL / Math.max(1, maxL), 0xFF0A0A0E, HypeUiTheme.accentLive(), HypeUiTheme.border());
        }
    }

    private void renderQueuePill(DrawContext ctx, TextRenderer tr, int w, int h, boolean previewMode) {
        int q = previewMode ? 24 : LiveService.get().getActionQueue().getPendingCount();
        int tnt = previewMode ? 42 : LiveService.get().getActionQueue().getPendingTntCount();
        drawIcon(ctx, ICON_QUEUE, 6, 6, 8);
        String txt = HypeText.tr("Kuyruk ", "Queue ") + q;
        ctx.drawText(tr, txt, 17, 6, HypeUiTheme.textPrimary(), false);
        if (tnt > 0) {
            String tStr = tnt + " TNT";
            int pw = tr.getWidth(tStr) + 8;
            HypeUiTheme.drawPill(ctx, tr, w - pw - 5, 4, tStr, 0xFF33181C, HypeUiTheme.accentLive(), HypeUiTheme.textPrimary());
        }
    }

    private void renderGiftGuide(DrawContext ctx, TextRenderer tr, int w, int h, HypeConfig cfg, boolean previewMode, boolean isTr) {
        GameModeType mode = cfg.system.activeGameMode;
        boolean parkour = mode == GameModeType.PARKOUR;
        ctx.fill(1, 1, w - 1, 17, HypeUiTheme.panel());
        ctx.fill(0, 0, 3, 17, parkour ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive());
        drawIcon(ctx, parkour ? ICON_FLAG : ICON_TNT, 7, 4, 8);
        String header = parkour
            ? (isTr ? "HEDİYE • PARKUR" : "GIFTS • PARKOUR")
            : (mode == GameModeType.PIT_TNT
                ? (isTr ? "HEDİYE • ÇUKUR" : "GIFTS • PIT")
                : (isTr ? "HEDİYE REHBERİ" : "GIFT GUIDE"));
        ctx.drawText(tr, header, 18, 5, HypeUiTheme.textPrimary(), false);
        ctx.fill(1, 17, w - 1, 18, HypeUiTheme.border());

        List<GuideEntry> entries = buildGuideEntries(cfg.hud.giftGuideMaxRows, mode, isTr);
        if (entries.isEmpty()) {
            if (previewMode) {
                entries = parkour
                    ? List.of(
                        new GuideEntry("Rose", "Trol İtme", false, false),
                        new GuideEntry("Doughnut", "Blok Sil", false, false),
                        new GuideEntry("200 Like", "Hız 6s", false, true)
                    )
                    : List.of(
                        new GuideEntry("300 Beğeni", "2x TNT", true, false),
                        new GuideEntry("Rose", "1x TNT", true, false),
                        new GuideEntry("Doughnut", "Mega TNT", true, false)
                    );
            } else {
                ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, 22, HypeUiTheme.textSecondary(), false);
                return;
            }
        }

        int maxLines = Math.max(1, (h - 22) / 14);
        int y = 20;
        for (int i = 0; i < Math.min(entries.size(), maxLines); i++) {
            GuideEntry ge = entries.get(i);
            if ((i & 1) == 1) {
                ctx.fill(2, y, w - 2, y + 13, 0x33262632);
            }
            ctx.fill(3, y + 13, w - 3, y + 14, 0x242E2E38);
            int pillBg = ge.isTnt() ? 0xFF33181C : (ge.isPositive() ? 0xFF183022 : 0xFF28241A);
            int pillBd = ge.isTnt() ? HypeUiTheme.accentLive() : (ge.isPositive() ? HypeUiTheme.accentPositive() : HypeUiTheme.accentWarn());
            String act = trim(tr, ge.action(), 82);
            int aw = tr.getWidth(act) + 8;
            HypeUiTheme.drawPill(ctx, tr, w - aw - 5, y + 1, act, pillBg, pillBd, HypeUiTheme.textPrimary());
            ctx.drawText(tr, trim(tr, ge.trigger(), Math.max(24, w - aw - 14)), 6, y + 3, HypeUiTheme.textPrimary(), false);
            y += 14;
        }
    }

    private void renderEventFeed(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, HypeConfig cfg, boolean previewMode) {
        ctx.fill(1, 1, w - 1, 17, HypeUiTheme.panel());
        ctx.fill(0, 0, 3, 17, HypeUiTheme.accentWarn());
        drawIcon(ctx, ICON_BOLT, 7, 4, 8);
        ctx.drawText(tr, HypeText.tr("CANLI AKIŞ", "LIVE FEED"), 18, 5, HypeUiTheme.textPrimary(), false);
        ctx.fill(1, 17, w - 1, 18, HypeUiTheme.border());

        var entries = live.getFeedSnapshot(cfg.hud.eventFeedMaxRows);
        int maxLines = Math.max(1, (h - 22) / 15);
        int y = 20;
        if (entries.isEmpty()) {
            if (previewMode) {
                entries = List.of(
                    new LiveSessionState.FeedEntry("Ali -> Rose x5 (5x TNT)", "sim://Ali", 0L, 2),
                    new LiveSessionState.FeedEntry("Selin +300 like", "sim://Selin", 0L, 1)
                );
            } else {
                ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, 22, HypeUiTheme.textSecondary(), false);
                return;
            }
        }
        for (int i = 0; i < Math.min(entries.size(), maxLines); i++) {
            var fe = entries.get(i);
            if ((i & 1) == 1) {
                ctx.fill(2, y, w - 2, y + 14, 0x33262632);
            }
            ctx.fill(3, y + 14, w - 3, y + 15, 0x242E2E38);
            int rail = fe.accentType() == 2 ? HypeUiTheme.accentWarn()
                : (fe.accentType() == 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.border());
            ctx.fill(2, y + 1, 4, y + 13, rail);

            int textX = 7;
            if (fe.avatarUrl() != null && !fe.avatarUrl().isBlank()) {
                Identifier tex = AvatarTextureCache.getOrRequest(fe.avatarUrl());
                ctx.drawTexture(tex, 6, y + 2, 11, 11, 0, 0, 11, 11, 11, 11);
                HypeUiTheme.drawBorder(ctx, 6, y + 2, 11, 11, HypeUiTheme.border());
                textX = 20;
            }
            int col = fe.accentType() == 2 ? HypeUiTheme.accentWarn()
                : (fe.accentType() == 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.textPrimary());
            ctx.drawText(tr, trim(tr, fe.text(), w - textX - 5), textX, y + 3, col, false);
            y += 15;
        }
    }

    private void renderGoalBar(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, HypeConfig cfg, boolean previewMode) {
        boolean isDia = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS;
        long cur = isDia ? live.getTotalDiamonds() : live.getTotalLikes();
        long target = LiveService.get().getCurrentGoalTarget();
        if (previewMode && cur == 0) cur = Math.round(target * 0.72);
        double pct = Math.min(1.0, (double) cur / Math.max(1L, target));
        String label = (cfg.hud.goalLabel == null || cfg.hud.goalLabel.isBlank()) ? "Goal" : cfg.hud.goalLabel;

        drawIcon(ctx, isDia ? ICON_DIAMOND : ICON_LIKE, 7, 5, 8);
        ctx.drawText(tr, trim(tr, label, 66), 18, 5, HypeUiTheme.textPrimary(), false);

        String nums = compactNum(cur) + "/" + compactNum(target) + " (" + Math.round(pct * 100) + "%)";
        int nw = tr.getWidth(nums);
        ctx.drawText(tr, nums, w - nw - 6, 5, HypeUiTheme.textSecondary(), false);
        HypeUiTheme.drawSegmentedBar(ctx, 7, 19, w - 13, 11, pct, 0xFF101014, HypeUiTheme.accentLive(), HypeUiTheme.border());
    }

    private void renderLeaderboard(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, HypeConfig cfg, boolean previewMode) {
        boolean pitMode = cfg.system.activeGameMode == GameModeType.PIT_TNT && cfg.hud.leaderboardShowMvpDestroyers;
        List<PitArenaManager.DestroyerScore> destroyers = pitMode
            ? PitArenaManager.get().getRoundTopDestroyers(cfg.hud.leaderboardMaxRows)
            : List.of();
        boolean showMvp = pitMode && (!destroyers.isEmpty() || previewMode);

        ctx.fill(1, 1, w - 1, 17, HypeUiTheme.panel());
        ctx.fill(0, 0, 3, 17, HypeUiTheme.accentWarn());
        drawIcon(ctx, ICON_CROWN, 7, 4, 8);
        String title = showMvp
            ? HypeText.tr("TUR MVP • BLOK", "ROUND MVP • BLK")
            : HypeText.tr("TOP DESTEKÇİLER", "TOP GIFTERS");
        ctx.drawText(tr, title, 18, 5, HypeUiTheme.textPrimary(), false);
        ctx.fill(1, 17, w - 1, 18, HypeUiTheme.border());

        int maxLines = Math.max(1, (h - 22) / 15);
        int y = 20;

        if (showMvp) {
            if (destroyers.isEmpty() && previewMode) {
                destroyers = List.of(
                    new PitArenaManager.DestroyerScore("Ahmet", "sim://Ahmet", 284),
                    new PitArenaManager.DestroyerScore("Kerem", "sim://Kerem", 190),
                    new PitArenaManager.DestroyerScore("Selin", "sim://Selin", 115)
                );
            }
            for (int i = 0; i < Math.min(destroyers.size(), maxLines); i++) {
                var d = destroyers.get(i);
                drawLeaderboardRow(ctx, tr, w, y, i + 1, d.name(), d.avatarUrl(), d.blocks() + "b");
                y += 15;
            }
            return;
        }

        var top = live.getTopGifters(cfg.hud.leaderboardMaxRows);
        if (top.isEmpty()) {
            if (previewMode) {
                top = List.of(
                    new LiveSessionState.GifterScore("Ahmet", "sim://Ahmet", 450),
                    new LiveSessionState.GifterScore("Kerem", "sim://Kerem", 180)
                );
            } else {
                ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, 22, HypeUiTheme.textSecondary(), false);
                return;
            }
        }
        for (int i = 0; i < Math.min(top.size(), maxLines); i++) {
            var g = top.get(i);
            drawLeaderboardRow(ctx, tr, w, y, i + 1, g.name(), g.avatarUrl(), compactNum(g.coins()) + "D");
            y += 15;
        }
    }

    private static void drawLeaderboardRow(DrawContext ctx, TextRenderer tr, int w, int y, int rank, String name, String avatarUrl, String scoreText) {
        if (rank == 1) {
            ctx.fill(2, y, w - 2, y + 14, 0x24D4A338);
            ctx.fill(1, y, 3, y + 14, 0xFFD4A338);
        } else if ((rank & 1) == 0) {
            ctx.fill(2, y, w - 2, y + 14, 0x33262632);
        }
        ctx.fill(3, y + 14, w - 3, y + 15, 0x242E2E38);
        int rankCol = switch (rank) {
            case 1 -> 0xFFD4A338;
            case 2 -> 0xFFB8BEC8;
            case 3 -> 0xFFC27D48;
            default -> HypeUiTheme.textSecondary();
        };
        String badge = "#" + rank;
        HypeUiTheme.drawPill(ctx, tr, 5, y + 1, badge, 0xFF1A1A22, rankCol, rankCol);

        int nameX = 28;
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            Identifier tex = AvatarTextureCache.getOrRequest(avatarUrl);
            ctx.drawTexture(tex, 27, y + 2, 11, 11, 0, 0, 11, 11, 11, 11);
            HypeUiTheme.drawBorder(ctx, 27, y + 2, 11, 11, rank == 1 ? rankCol : HypeUiTheme.border());
            nameX = 41;
        }
        int sw = tr.getWidth(scoreText);
        ctx.drawText(tr, trim(tr, name, Math.max(24, w - nameX - sw - 10)), nameX, y + 3, rank == 1 ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary(), false);
        ctx.drawText(tr, scoreText, w - sw - 6, y + 3, rankCol, false);
    }

    private void renderGiftAlerts(DrawContext ctx, TextRenderer tr, int sw, int sh, HypeConfig.HudConfig hud) {
        List<LiveSessionState.BigAlert> alerts = LiveService.get().getState().getActiveAlerts(Math.max(1, hud.giftAlertMaxCards));
        if (alerts.isEmpty()) return;

        long now = System.currentTimeMillis();
        int curBottomY = sh - 64;

        for (int i = 0; i < alerts.size(); i++) {
            LiveSessionState.BigAlert alert = alerts.get(i);
            int coins = alert.coins();
            boolean isMega = coins >= 500;
            boolean isGold = !isMega && (alert.spotlight() || coins >= 50);

            int cardW = Math.min(isMega ? 270 : (isGold ? 258 : 246), sw - 20);
            int cardH = isMega ? 52 : (isGold ? 48 : 44);
            int y = curBottomY - cardH;
            if (y < 6) break;
            curBottomY = y - 5;

            // Smooth 220ms cubic ease-out slide-in
            long ageMs = Math.max(0L, now - alert.createdAtMs());
            double t = Math.min(1.0, ageMs / 220.0);
            double easeOut = 1.0 - Math.pow(1.0 - t, 3);
            int slideY = (int) Math.round((1.0 - easeOut) * 16.0);
            int drawY = y + slideY;
            int baseX = (sw - cardW) / 2;

            int railCol = isMega ? HypeUiTheme.accentLive() : (isGold ? 0xFFD4A338 : HypeUiTheme.accentLive());
            int borderCol = isMega ? 0xFFD4A338 : (isGold ? 0xFFD4A338 : HypeUiTheme.border());
            int cardBg = HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.95f);

            HypeUiTheme.drawStudioCard(ctx, baseX, drawY, cardW, cardH, cardBg, borderCol, railCol, isMega || isGold);

            int avSize = isMega ? 36 : (isGold ? 34 : 30);
            int avY = drawY + (cardH - avSize) / 2;
            int tx = baseX + 10;
            boolean hasAvatar = alert.avatarUrl() != null && !alert.avatarUrl().isBlank();
            if (hasAvatar) {
                Identifier tex = AvatarTextureCache.getOrRequest(alert.avatarUrl());
                ctx.drawTexture(tex, baseX + 7, avY, avSize, avSize, 0, 0, avSize, avSize, avSize, avSize);
                HypeUiTheme.drawBorder(ctx, baseX + 7, avY, avSize, avSize, borderCol);
                tx = baseX + 13 + avSize;
            }

            int rightX = baseX + cardW - 6;
            if (coins > 0) {
                String cStr = "+" + compactNum(coins) + "D";
                int cw = tr.getWidth(cStr) + 8;
                HypeUiTheme.drawPill(ctx, tr, rightX - cw, drawY + 5, cStr, 0xFF282218, 0xFFD4A338, 0xFFD4A338);
                rightX -= (cw + 4);
            }

            int topY = drawY + 6;
            if (isMega || isGold) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                ctx.drawTexture(TitleScreenStudioHelper.MARK_LIGHT_TEX, tx, topY - 1, 10, 10, 0, 0, 256, 256, 256, 256);
                RenderSystem.disableBlend();
                String tierTag = isMega ? "MEGA DESTEK" : "SPOTLIGHT";
                int tw = HypeUiTheme.drawPill(ctx, tr, tx + 13, topY - 1, tierTag,
                    isMega ? 0xFF3A181D : 0xFF2B2416, borderCol, borderCol);
                ctx.drawText(tr, trim(tr, alert.viewerName().toUpperCase(Locale.ROOT), Math.max(36, rightX - (tx + 18 + tw))),
                    tx + 17 + tw, topY + 1, HypeUiTheme.textPrimary(), false);
            } else {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                ctx.drawTexture(TitleScreenStudioHelper.MARK_LIGHT_TEX, tx, topY, 9, 9, 0, 0, 256, 256, 256, 256);
                RenderSystem.disableBlend();
                ctx.drawText(tr, trim(tr, alert.viewerName().toUpperCase(Locale.ROOT), Math.max(40, rightX - (tx + 12))),
                    tx + 12, topY + 1, HypeUiTheme.accentWarn(), false);
            }

            // Bottom line: gift label + triggered action badge
            int line2Y = drawY + cardH - 18;
            String act = alert.actionSummary();
            int actW = 0;
            if (act != null && !act.isBlank()) {
                String trimmedAct = trim(tr, act, 96);
                actW = tr.getWidth(trimmedAct) + 8;
                HypeUiTheme.drawPill(ctx, tr, baseX + cardW - actW - 6, line2Y - 1, trimmedAct, 0xFF32181C, HypeUiTheme.accentLive(), HypeUiTheme.textPrimary());
            }
            int maxGiftW = Math.max(40, (baseX + cardW - actW - 10) - tx);
            ctx.drawText(tr, trim(tr, alert.giftLabel(), maxGiftW), tx, line2Y + 1, HypeUiTheme.textPrimary(), false);

            // Depleting duration hairline
            long span = Math.max(1L, alert.expiresAtMs() - alert.createdAtMs());
            double rem = Math.max(0.0, Math.min(1.0, (double) (alert.expiresAtMs() - now) / span));
            int barW = (int) Math.round((cardW - 6) * rem);
            if (barW > 0) {
                ctx.fill(baseX + 3, drawY + cardH - 2, baseX + 3 + barW, drawY + cardH - 1, isMega ? 0xFFD4A338 : railCol);
            }
        }
    }

    private static List<GuideEntry> buildGuideEntries(int maxRows, GameModeType activeMode, boolean isTr) {
        var profile = ConfigManager.get().getActiveProfile();
        List<GuideEntry> out = new ArrayList<>();
        if (profile == null || profile.rules == null) return out;
        for (HypeRule r : profile.rules) {
            if (r == null || !r.enabled || !r.showInGuide) continue;
            if (r.gameModeFilter != null
                && r.gameModeFilter != GameModeType.ALL
                && activeMode != null
                && activeMode != GameModeType.ALL
                && r.gameModeFilter != activeMode) {
                continue;
            }
            String trigger = r.triggerSummary(isTr);
            String summarized = LiveService.summarizeActions(r.actions);
            String fallbackAct = !summarized.isBlank() ? summarized : (r.name == null ? "" : r.name);
            String[] cols = splitCustomGuideLabel(r.guideLabel, trigger, fallbackAct);

            boolean isTnt = r.actions != null && r.actions.stream().anyMatch(a -> a != null && a.type != null && a.type.isTntAction());
            boolean isPos = !isTnt && r.actions != null && r.actions.stream().anyMatch(a -> a != null && a.type != null && (
                a.type == ActionType.PIT_FILL_BLOCKS
                    || ("speed".equalsIgnoreCase(a.stringValue) || "slow_falling".equalsIgnoreCase(a.stringValue))
            ));
            out.add(new GuideEntry(cols[0], cols[1], isTnt, isPos));
            if (out.size() >= Math.max(1, maxRows)) break;
        }
        return out;
    }

    private static int countGuideRows(int maxRows, GameModeType activeMode) {
        var profile = ConfigManager.get().getActiveProfile();
        if (profile == null || profile.rules == null) return 1;
        int c = 0;
        for (HypeRule r : profile.rules) {
            if (r == null || !r.enabled || !r.showInGuide) continue;
            if (r.gameModeFilter != null
                && r.gameModeFilter != GameModeType.ALL
                && activeMode != null
                && activeMode != GameModeType.ALL
                && r.gameModeFilter != activeMode) {
                continue;
            }
            c++;
        }
        return Math.min(Math.max(1, maxRows), Math.max(1, c));
    }

    private static String formatClock(int totalSec) {
        int s = Math.max(0, totalSec);
        int m = s / 60;
        int rem = s % 60;
        return String.format(Locale.ROOT, "%02d:%02d", m, rem);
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
