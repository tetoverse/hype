package com.hype.client.hud;

import com.hype.client.avatar.AvatarTextureCache;
import com.hype.client.ui.HypePixelParticles;
import com.hype.client.ui.HypeUiTheme;
import com.hype.client.ui.TitleScreenStudioHelper;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SkyParkourBuilder;
import com.hype.game.parkour.SkyParkourCourse;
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
    private double smoothedGoal = 0.0;
    private double smoothedLike = 0.0;
    private long lastFrameNs = 0L;
    private double lastDtSec = 0.016;
    private long seenLikeBumpMs = 0L;
    private long seenDiamondBumpMs = 0L;
    private long seenBannerCreatedMs = 0L;
    private long lastEmberSpawnMs = 0L;
    private int lastGoalMilestoneTier = 0;
    private HypeConfig.GoalType lastGoalType = null;
    private final Map<String, Integer> seenAlertCombos = new LinkedHashMap<>();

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
        Map<String, int[]> bounds = renderAllWidgets(ctx, mc.textRenderer, sw, sh, false);
        spawnHudWidgetParticles(bounds);
        renderGiftAlerts(ctx, mc.textRenderer, sw, sh, hud);
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_HUD);
    }

    private void spawnHudWidgetParticles(Map<String, int[]> bounds) {
        long now = System.currentTimeMillis();
        LiveSessionState live = LiveService.get().getState();
        int[] liveBox = bounds.get("live_bar");
        if (liveBox != null) {
            long lb = live.getLastLikeBumpMs();
            if (lb > 0L && lb != seenLikeBumpMs) {
                seenLikeBumpMs = lb;
                HypePixelParticles.spawnBurst(
                    HypePixelParticles.CHANNEL_HUD,
                    liveBox[0] + liveBox[2] * 0.42,
                    liveBox[1] + liveBox[3] * 0.55,
                    5,
                    new int[]{HypeUiTheme.accentPositive(), HypeUiTheme.accentLive(), 0xFFF8F8FA},
                    16.0, 44.0, 35.0, 0.65,
                    HypePixelParticles.Shape.HEART
                );
            }
            long db = live.getLastDiamondBumpMs();
            if (db > 0L && db != seenDiamondBumpMs) {
                seenDiamondBumpMs = db;
                HypePixelParticles.spawnBurst(
                    HypePixelParticles.CHANNEL_HUD,
                    liveBox[0] + liveBox[2] * 0.68,
                    liveBox[1] + liveBox[3] * 0.55,
                    7,
                    new int[]{HypeUiTheme.accentWarn(), 0xFF56AED4, 0xFFF8F8FA},
                    20.0, 54.0, 40.0, 0.75,
                    HypePixelParticles.Shape.DIAMOND
                );
            }
        }

        int[] bannerBox = bounds.get("studio_banner");
        var activeBanner = live.getActiveBanner();
        if (bannerBox != null && activeBanner != null && activeBanner.createdAtMs() != seenBannerCreatedMs) {
            seenBannerCreatedMs = activeBanner.createdAtMs();
            int accent = activeBanner.accentArgb() == 0 ? HypeUiTheme.accentLive() : activeBanner.accentArgb();
            int[] pal = new int[]{accent, HypeUiTheme.accentWarn(), 0xFFF8F8FA};
            double midY = bannerBox[1] + bannerBox[3] * 0.5;
            HypePixelParticles.spawnBurst(HypePixelParticles.CHANNEL_HUD, bannerBox[0] + 6, midY, 14, pal, 24.0, 68.0, 45.0, 0.9, HypePixelParticles.Shape.STAR);
            HypePixelParticles.spawnBurst(HypePixelParticles.CHANNEL_HUD, bannerBox[0] + bannerBox[2] - 6, midY, 14, pal, 24.0, 68.0, 45.0, 0.9, HypePixelParticles.Shape.CONFETTI);
        }

        if (now - lastEmberSpawnMs >= 160L) {
            lastEmberSpawnMs = now;
            int[] hypeBox = bounds.get("hype_meter");
            if (hypeBox != null && live.getRecentActivityCount() >= 5) {
                HypePixelParticles.spawnEmberStream(
                    HypePixelParticles.CHANNEL_HUD,
                    hypeBox[0] + 6,
                    hypeBox[1] + 4,
                    Math.max(12, hypeBox[2] - 12),
                    2,
                    new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentWarn(), 0xFFF8F8FA}
                );
            }
            int[] goalBox = bounds.get("goal_bar");
            if (goalBox != null) {
                HypeConfig cfg = ConfigManager.get().config();
                long cur = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS ? live.getTotalDiamonds() : live.getTotalLikes();
                long target = Math.max(1L, LiveService.get().getCurrentGoalTarget());
                double goalPct = (double) cur / target;
                int tier = goalPct >= 1.0 ? 4 : (goalPct >= 0.75 ? 3 : (goalPct >= 0.50 ? 2 : (goalPct >= 0.25 ? 1 : 0)));
                if (lastGoalType != cfg.hud.goalType) {
                    lastGoalType = cfg.hud.goalType;
                    lastGoalMilestoneTier = tier;
                } else if (tier > lastGoalMilestoneTier) {
                    lastGoalMilestoneTier = tier;
                    double burstX = goalBox[0] + goalBox[2] * Math.min(0.92, goalPct);
                    double burstY = goalBox[1] + goalBox[3] * 0.5;
                    int[] pal = new int[]{HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn(), 0xFFF8F8FA};
                    HypePixelParticles.spawnRadialRing(
                        HypePixelParticles.CHANNEL_HUD,
                        burstX, burstY,
                        tier == 4 ? 26 : 16,
                        tier == 4 ? 0xFFD4A338 : HypeUiTheme.accentPositive(),
                        tier == 4 ? 10 : 6,
                        pal,
                        tier == 4 ? 0.85 : 0.55
                    );
                    HypePixelParticles.spawnBurst(
                        HypePixelParticles.CHANNEL_HUD,
                        burstX, burstY,
                        tier == 4 ? 18 : 8,
                        pal,
                        22.0, 66.0, 42.0, tier == 4 ? 1.05 : 0.65,
                        tier == 4 ? HypePixelParticles.Shape.CONFETTI : HypePixelParticles.Shape.STAR
                    );
                } else if (tier < lastGoalMilestoneTier) {
                    lastGoalMilestoneTier = tier;
                }
                if (cur >= target * 0.85) {
                    HypePixelParticles.spawnEmberStream(
                        HypePixelParticles.CHANNEL_HUD,
                        goalBox[0] + 8,
                        goalBox[1] + 6,
                        Math.max(12, goalBox[2] - 16),
                        2,
                        new int[]{HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn(), 0xFFF8F8FA}
                    );
                }
            }
        }
    }

    public Map<String, int[]> renderAllWidgets(DrawContext ctx, TextRenderer tr, int sw, int sh, boolean previewMode) {
        long nowNs = System.nanoTime();
        if (lastFrameNs > 0L) {
            lastDtSec = Math.max(0.001, Math.min(0.1, (nowNs - lastFrameNs) / 1_000_000_000.0));
        }
        lastFrameNs = nowNs;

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
            if (!previewMode && "parkour_altimeter".equals(id) && cfg.system.activeGameMode != GameModeType.PARKOUR) {
                continue;
            }
            if (!previewMode && "queue_pill".equals(id) && LiveService.get().getActionQueue().getPendingCount() == 0) {
                continue;
            }
            if (!previewMode && "studio_banner".equals(id) && LiveService.get().getState().getActiveBanner() == null) {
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
            case "live_bar" -> new WidgetSize(244, 38);
            case "game_bar" -> new WidgetSize(234, 60);
            case "hype_meter" -> new WidgetSize(164, 28);
            case "queue_pill" -> new WidgetSize(164, 22);
            case "parkour_altimeter" -> new WidgetSize(52, 122);
            case "gift_guide" -> {
                int actual = countGuideRows(hud.giftGuideMaxRows, mode);
                int rows = previewMode ? Math.max(3, actual) : Math.max(1, actual);
                yield new WidgetSize(192, 22 + rows * 14);
            }
            case "event_feed" -> {
                int feedCount = LiveService.get().getState().getFeedSnapshot(hud.eventFeedMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.eventFeedMaxRows, feedCount == 0 ? 2 : feedCount))
                    : Math.max(1, Math.min(hud.eventFeedMaxRows, Math.max(1, feedCount)));
                yield new WidgetSize(190, 22 + rows * 15);
            }
            case "goal_bar" -> new WidgetSize(192, 40);
            case "leaderboard" -> {
                boolean pitMode = mode == GameModeType.PIT_TNT && hud.leaderboardShowMvpDestroyers;
                int destroyerCount = pitMode
                    ? PitArenaManager.get().getRoundTopDestroyers(hud.leaderboardMaxRows).size()
                    : 0;
                boolean showMvp = pitMode && (destroyerCount > 0 || previewMode);
                int count = showMvp
                    ? (destroyerCount > 0 ? destroyerCount : 3)
                    : LiveService.get().getState().getTopGifters(hud.leaderboardMaxRows).size();
                int rows = previewMode
                    ? Math.max(2, Math.min(hud.leaderboardMaxRows, count == 0 ? 3 : count))
                    : Math.max(1, Math.min(hud.leaderboardMaxRows, Math.max(1, count)));
                yield new WidgetSize(190, 22 + rows * 15);
            }
            case "studio_banner" -> new WidgetSize(222, 50);
            case "brand_mark" -> new WidgetSize(74, 24);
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
            case "hype_meter" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, HypeUiTheme.accentWarn(), true);
                renderHypeMeter(ctx, tr, w, h, live, previewMode, isTr);
            }
            case "queue_pill" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, HypeUiTheme.accentWarn(), false);
                renderQueuePill(ctx, tr, w, h, cfg, previewMode);
            }
            case "parkour_altimeter" -> {
                HypeUiTheme.drawStudioCard(ctx, 0, 0, w, h, bg, border, HypeUiTheme.accentPositive(), false);
                renderParkourAltimeter(ctx, tr, w, h, cfg, previewMode);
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
            case "studio_banner" -> renderStudioBannerWidget(ctx, tr, w, h, ((bg >>> 24) & 0xFF) / 255.0f, previewMode, isTr);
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
        ctx.drawTexture(TitleScreenStudioHelper.WORDMARK_TEX, 7, 3, 45, 18, 0, 0, 1024, 416, 1024, 416);
        RenderSystem.disableBlend();

        long now = System.currentTimeMillis();
        boolean pulse = isLive && ((now / 750L) & 1L) == 0L;
        int dotCol = isLive ? (pulse ? HypeUiTheme.accentLive() : 0xFF9C3030) : 0xFF4E4E5A;
        int dx = w - 9;
        int dy = 11;
        ctx.fill(dx, dy - 2, dx + 1, dy + 3, dotCol);
        ctx.fill(dx - 2, dy, dx + 3, dy + 1, dotCol);
        ctx.fill(dx - 1, dy - 1, dx + 2, dy + 2, isLive && pulse ? 0xFFF8F8FA : dotCol);
    }

    private void renderLiveBar(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, boolean previewMode) {
        long now = System.currentTimeMillis();
        var status = live.getStatus();
        boolean isLive = previewMode || status == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean pulseAlt = isLive && ((now / 750L) & 1L) == 0L;
        int actCount = previewMode ? 8 : live.getRecentActivityCount();
        int activityBoost = actCount >= 10 ? 2 : (actCount >= 3 ? 1 : 0);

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

        // Top header shine glint when connected
        if (isLive) {
            HypeUiTheme.drawHeaderSweepGlint(ctx, 3, 1, w - 34, 13, now);
        }

        // Top row: stepped pulse LIVE pill + pixel audio EQ + streamer handle + HYPE burst pill
        String pillTxt = isLive ? "LIVE" : (status == LiveSessionState.ConnectionStatus.CONNECTING ? "SYNC" : "OFF");
        int pillBg = isLive ? (pulseAlt ? 0xFF3E181D : 0xFF2D1519) : 0xFF1F1F26;
        int pw = HypeUiTheme.drawPill(ctx, tr, 6, 3, pillTxt, pillBg, pulseAlt && isLive ? HypeUiTheme.textPrimary() : railColor, isLive ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary());
        int cursorX = 6 + pw + 4;
        if (isLive) {
            HypeUiTheme.drawPixelEqBars(ctx, cursorX, 4, 8, now, activityBoost, HypeUiTheme.accentPositive(), HypeUiTheme.accentLive());
            cursorX += 14;
        } else {
            drawIcon(ctx, ICON_LIVE, cursorX, 5, 8);
            cursorX += 10;
        }
        int hypeW = 0;
        if (isLive && activityBoost >= 2) {
            boolean flash = ((now / 180L) & 1L) == 0L;
            String hypeTag = "HYPE";
            hypeW = tr.getWidth(hypeTag) + 8;
            if (cursorX + hypeW + 30 < rightGuard) {
                HypeUiTheme.drawPill(ctx, tr, rightGuard - hypeW - 2, 3, hypeTag,
                    flash ? 0xFF3A181D : 0xFF282016,
                    flash ? HypeUiTheme.accentLive() : HypeUiTheme.accentWarn(),
                    HypeUiTheme.textPrimary());
                HypeUiTheme.drawPixelSparkles(ctx, rightGuard - hypeW - 4, 1, hypeW + 4, 14, now, 3, HypeUiTheme.accentWarn(), HypeUiTheme.accentLive());
            } else {
                hypeW = 0;
            }
        }
        ctx.drawText(tr, trim(tr, user, Math.max(24, rightGuard - cursorX - hypeW - 4)), cursorX, 5, HypeUiTheme.textPrimary(), false);

        // Middle row: recessed metric wells with crisp stepped pixel reaction flash + floating delta
        int wellY = 16;
        int mx = 6;
        String vStr = compactNum(viewers);
        int vw = 16 + tr.getWidth(vStr);
        HypeUiTheme.drawMetricWell(ctx, mx, wellY, vw, 11);
        drawIcon(ctx, ICON_VIEWERS, mx + 3, wellY + 1, 8);
        ctx.drawText(tr, vStr, mx + 13, wellY + 2, HypeUiTheme.textPrimary(), false);
        mx += vw + 4;

        long likeAge = now - live.getLastLikeBumpMs();
        boolean likeHot = !previewMode && likeAge < 450L;
        int likePopY = (!previewMode && likeAge < 160L) ? -1 : 0;
        String lStr = compactNum(likes);
        int lw = 16 + tr.getWidth(lStr);
        if (mx + lw < rightGuard) {
            int ly = wellY + likePopY;
            HypeUiTheme.drawMetricWell(ctx, mx, ly, lw, 11);
            if (likeHot) {
                HypeUiTheme.drawBorder(ctx, mx, ly, lw, 11, HypeUiTheme.accentLive());
            }
            drawIcon(ctx, ICON_LIKE, mx + 3, ly + 1, 8);
            ctx.drawText(tr, lStr, mx + 13, ly + 2, likeHot ? HypeUiTheme.textPrimary() : HypeUiTheme.textSecondary(), false);
            if (likeHot && live.getLastLikeDelta() > 0 && likeAge < 420L) {
                String dlt = "+" + compactNum(live.getLastLikeDelta());
                ctx.drawText(tr, dlt, mx + lw - tr.getWidth(dlt), ly - 8, HypeUiTheme.accentPositive(), false);
            }
            mx += lw + 4;
        }

        long diaAge = now - live.getLastDiamondBumpMs();
        boolean diaHot = !previewMode && diaAge < 550L;
        int diaPopY = (!previewMode && diaAge < 180L) ? -1 : 0;
        String dStr = compactNum(dia);
        int dw = 16 + tr.getWidth(dStr);
        if (mx + dw < rightGuard) {
            int dy = wellY + diaPopY;
            HypeUiTheme.drawMetricWell(ctx, mx, dy, dw, 11);
            if (diaHot) {
                HypeUiTheme.drawBorder(ctx, mx, dy, dw, 11, HypeUiTheme.accentWarn());
            }
            drawIcon(ctx, ICON_DIAMOND, mx + 3, dy + 1, 8);
            ctx.drawText(tr, dStr, mx + 13, dy + 2, diaHot ? 0xFFF4F4F6 : HypeUiTheme.accentWarn(), false);
            if (diaHot && live.getLastDiamondDelta() > 0 && diaAge < 520L) {
                String dlt = "+" + compactNum(live.getLastDiamondDelta());
                ctx.drawText(tr, dlt, mx + dw - tr.getWidth(dlt), dy - 8, HypeUiTheme.accentWarn(), false);
            }
        }

        // Bottom strip: live pixel activity sparkline + events/sec readout
        int spY = 29;
        ctx.fill(4, spY - 1, rightGuard - 2, spY, 0x332E2E36);
        int[] spark = previewMode ? new int[]{1, 2, 1, 4, 6, 3, 5, 8, 7, 10, 9, 11, 8, 12} : live.getActivitySparkline(14);
        HypeUiTheme.drawPixelSparkline(ctx, 6, spY + 1, rightGuard - 54, 6, spark, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
        String epsTxt = String.format(Locale.ROOT, "%.1f/s", previewMode ? 3.5 : live.getEventsPerSecond());
        int ew = tr.getWidth(epsTxt);
        ctx.drawText(tr, epsTxt, rightGuard - ew - 3, spY, activityBoost >= 2 ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary(), false);

        int ax = w - 28;
        Identifier tex = hasCustomAvatar ? AvatarTextureCache.getOrRequest(avUrl) : TitleScreenStudioHelper.BADGE_TEX;
        ctx.drawTexture(tex, ax, 5, 24, 24, 0, 0, 24, 24, 24, 24);
        HypeUiTheme.drawBorder(ctx, ax, 5, 24, 24, (likeHot || diaHot) ? HypeUiTheme.accentWarn() : HypeUiTheme.border());
        ctx.fill(ax, 5, ax + 4, 6, railColor);
        ctx.fill(ax, 5, ax + 1, 9, railColor);
        ctx.fill(ax + 20, 28, ax + 24, 29, railColor);
        ctx.fill(ax + 23, 25, ax + 24, 29, railColor);
        if (diaHot || previewMode) {
            HypeUiTheme.drawPixelSparkles(ctx, ax - 1, 4, 26, 26, now, 3, HypeUiTheme.accentWarn(), 0xFFF4F4F6);
        }
    }

    private void renderGameBar(DrawContext ctx, TextRenderer tr, int w, int h, HypeConfig cfg, boolean previewMode, boolean isTr) {
        if (cfg.system.activeGameMode == GameModeType.PARKOUR) {
            long now = System.currentTimeMillis();
            // Top tinted header band with pixel dither rule
            ctx.fill(3, 1, w - 1, 16, HypeUiTheme.panel());
            HypeUiTheme.drawPixelDitherRule(ctx, 3, 16, w - 4, HypeUiTheme.border(), 0xFF121217);

            if (SkyParkourBuilder.get().isBuilding() || SpiralMapBuilder.get().isBuilding()) {
                boolean skyB = SkyParkourBuilder.get().isBuilding();
                float prog = skyB ? SkyParkourBuilder.get().getProgress() : SpiralMapBuilder.get().getProgress();
                drawIcon(ctx, ICON_FLAG, 7, 5, 8);
                String phaseTxt = (skyB ? SkyParkourBuilder.get().getBuildPhaseLabel() : SpiralMapBuilder.get().getBuildPhaseLabel())
                        + " " + Math.round(prog * 100) + "%";
                ctx.drawText(tr, trim(tr, phaseTxt, w - 24), 18, 5, HypeUiTheme.accentWarn(), false);
                HypeUiTheme.drawSegmentedBar(ctx, 7, 23, w - 14, 14, prog, 0xFF101014, HypeUiTheme.accentWarn(), HypeUiTheme.border());
                return;
            }

            ParkourManager pk = ParkourManager.get();
            boolean skyMode = pk.isSkyMode() || (previewMode && cfg.parkour.mapType == HypeConfig.ParkourMapType.SKY);
            int cp = previewMode ? (skyMode ? 1 : 4) : pk.getCurrentCheckpoint();
            int totalCp = Math.max(1, skyMode ? 3 : pk.getTotalCheckpoints());
            int secs = previewMode ? 87 : pk.getElapsedSeconds();
            int alt = previewMode ? (skyMode ? 102 : 52) : pk.getPlayerAltitude();
            double pct = previewMode ? 58.0 : pk.getProgressPercent();
            smoothedBar = smoothTowards(smoothedBar, pct / 100.0, 9.0, lastDtSec);

            drawIcon(ctx, ICON_FLAG, 7, 5, 8);
            if (skyMode) {
                SkyParkourCourse.ZoneTheme zone = pk.getCurrentZone();
                String titleTxt = zone.label(isTr).toUpperCase(Locale.ROOT);
                ctx.drawText(tr, trim(tr, titleTxt, w - 98), 18, 5, zone.primaryArgb, false);
                int stepCur = previewMode ? 28 : pk.getActiveStepIndex();
                int stepTot = Math.max(1, pk.getTotalSkySteps());
                int regenSec = previewMode ? 0 : pk.getPendingAutoRegenSeconds();
                String rightBadge = regenSec > 0
                        ? (HypeText.tr("YENİ: ", "NEW: ") + regenSec + "s")
                        : ((isTr ? "Adım " : "Step ") + stepCur + "/" + stepTot);
                int rw = tr.getWidth(rightBadge);
                int rightCol = regenSec > 0 ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary();
                ctx.drawText(tr, rightBadge, w - rw - 6, 5, rightCol, false);
            } else {
                ctx.drawText(tr, isTr ? "SPİRAL PARKUR" : "SPIRAL PARKOUR", 18, 5, HypeUiTheme.textPrimary(), false);
                String clk = formatClock(secs);
                int cw = tr.getWidth(clk);
                drawIcon(ctx, ICON_CLOCK, w - cw - 17, 5, 8);
                ctx.drawText(tr, clk, w - cw - 6, 5, HypeUiTheme.accentWarn(), false);
            }

            // Middle: Checkpoint stepper track (3 for Sky biomes, up to 8 for Spiral)
            int trackY = 19;
            int nodes = Math.min(8, totalCp);
            int trackX = 7;
            int trackW = w - 14;
            int slotW = trackW / (nodes + 2);
            boolean bob = ((now / 320L) & 1L) == 0L;
            ctx.fill(trackX + 3, trackY + 5, trackX + (nodes + 1) * slotW + 3, trackY + 6, HypeUiTheme.border());
            for (int n = 0; n <= nodes + 1; n++) {
                int nx = trackX + n * slotW;
                int nw = Math.max(6, slotW - 2);
                boolean passed = (n == 0) || (n <= cp) || (n == nodes + 1 && pct >= 99.5);
                boolean current = (n == Math.min(nodes + 1, cp + 1)) && pct < 99.5;
                int nBg = passed ? HypeUiTheme.accentPositive() : (current ? HypeUiTheme.accentWarn() : 0xFF121218);
                int nBd = current ? HypeUiTheme.textPrimary() : HypeUiTheme.border();
                int ny = trackY + (current && bob ? -1 : 0);
                HypeUiTheme.drawPanel(ctx, nx, ny, nw, 11, nBg, nBd);
                String lbl = n == 0 ? "S" : (n == nodes + 1 ? "F" : Integer.toString(n));
                int lw = tr.getWidth(lbl);
                ctx.drawText(tr, lbl, nx + (nw - lw) / 2, ny + 2, (passed || current) ? 0xFF101014 : HypeUiTheme.textSecondary(), false);
            }

            HypeUiTheme.drawSegmentedBar(ctx, 7, 33, w - 14, 7, smoothedBar, 0xFF101014, HypeUiTheme.accentPositive(), HypeUiTheme.border());

            // Dedicated dark footer strip
            ctx.fill(3, 42, w - 1, h - 1, 0xFF101015);
            String bestLabel = HypeText.tr("Rekor ", "Best ");
            String best = pk.getBestTimeSec() > 0 ? (bestLabel + formatClock(pk.getBestTimeSec())) : (bestLabel + "-");
            String falls = (isTr ? "Düşme:" : "Falls:") + (previewMode ? 2 : pk.getFalls());
            String eff = pk.getActiveEffectsSummary();
            String midStat = skyMode
                    ? (formatClock(secs) + " • x" + (previewMode ? 12 : pk.getStepCombo()))
                    : ("Y:" + alt);
            String foot = best + " • " + falls + " • " + midStat + (eff.isBlank() ? "" : " • " + eff);
            ctx.drawText(tr, trim(tr, foot, w - 28), 7, 45, eff.isBlank() ? HypeUiTheme.textSecondary() : HypeUiTheme.accentWarn(), false);
            HypeUiTheme.drawPixelChevronPulse(ctx, w - 16, 46, now, 0xFF343440, HypeUiTheme.accentPositive());
            return;
        }

        // PIT & TNT Mode (3-zone pixel broadcast studio telemetry)
        long now = System.currentTimeMillis();
        ctx.fill(3, 1, w - 1, 16, HypeUiTheme.panel());
        HypeUiTheme.drawHeaderSweepGlint(ctx, 3, 1, w - 4, 15, now);
        HypeUiTheme.drawPixelDitherRule(ctx, 3, 16, w - 4, HypeUiTheme.border(), 0xFF121217);

        PitArenaManager pit = PitArenaManager.get();
        double pct = previewMode && !pit.isArenaBuilt() ? 64.0 : pit.getFillPercent();
        smoothedBar = smoothTowards(smoothedBar, pct / 100.0, 9.0, lastDtSec);
        int secs = previewMode && !pit.isArenaBuilt() ? 134 : pit.getRemainingSeconds();
        int filled = previewMode && !pit.isArenaBuilt() ? 1240 : pit.getFilledBlocks();
        int total = previewMode && !pit.isArenaBuilt() ? 1936 : pit.getTotalVolume();

        drawIcon(ctx, ICON_TNT, 7, 4, 8);
        String pitTitle = isTr ? "TNT ÇUKURU" : "TNT PIT";
        ctx.drawText(tr, pitTitle, 18, 4, HypeUiTheme.textPrimary(), false);

        int wlX = 18 + tr.getWidth(pitTitle) + 6;
        boolean shieldActive = !previewMode && pit.isShieldActive();
        boolean overdriveActive = !previewMode && pit.isOverdriveActive();
        int streak = previewMode ? 0 : pit.getWinStreak();
        if (shieldActive) {
            String shTxt = (isTr ? "KALKAN " : "SHIELD ") + pit.getShieldRemainingSeconds() + "s";
            HypeUiTheme.drawPill(ctx, tr, wlX, 2, shTxt, 0xFF132630, 0xFF56AED4, 0xFF9BE4FF);
        } else if (overdriveActive) {
            boolean ovFlash = ((now / 180L) & 1L) == 0L;
            HypeUiTheme.drawPill(ctx, tr, wlX, 2, "OVERDRIVE",
                ovFlash ? 0xFF3E181D : 0xFF281216, HypeUiTheme.accentLive(), 0xFFF4F4F6);
        } else if (streak >= 2) {
            String stTxt = (isTr ? "SERİ x" : "STREAK x") + streak;
            HypeUiTheme.drawPill(ctx, tr, wlX, 2, stTxt, 0xFF2B2416, 0xFFD4A338, 0xFFD4A338);
        } else {
            String wl = "W:" + pit.getWins() + " L:" + pit.getLosses();
            HypeUiTheme.drawPill(ctx, tr, wlX, 2, wl, 0xFF1A1A22, HypeUiTheme.border(), HypeUiTheme.textSecondary());
        }

        String clk = formatClock(secs);
        boolean urgent = !previewMode && secs > 0 && secs <= 15;
        boolean urgentFlash = urgent && ((now / 240L) & 1L) == 0L;
        if (urgent || overdriveActive) {
            HypeUiTheme.drawAnimatedMarqueeBorder(ctx, 0, 0, w, h, now, HypeUiTheme.accentLive());
        }
        int clkColor = urgent ? (urgentFlash ? 0xFFF4F4F6 : HypeUiTheme.accentLive())
            : (secs <= 45 ? HypeUiTheme.accentWarn() : HypeUiTheme.textPrimary());
        int cw = tr.getWidth(clk);
        if (urgent) {
            HypeUiTheme.drawPanel(ctx, w - cw - 20, 2, cw + 16, 12, urgentFlash ? 0xFF3E181D : 0xFF1C1215, urgentFlash ? HypeUiTheme.accentLive() : HypeUiTheme.border());
        }
        drawIcon(ctx, ICON_CLOCK, w - cw - 17, 4, 8);
        ctx.drawText(tr, clk, w - cw - 6, 4, clkColor, false);

        // Middle zone: discrete pixel-cell fill bar + % well + block ratio + round MVP chip
        int fillColor = pct >= 85 ? HypeUiTheme.accentPositive() : (pct >= 40 ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive());
        HypeUiTheme.drawSegmentedBar(ctx, 7, 19, w - 58, 9, smoothedBar, 0xFF101014, fillColor, urgentFlash ? HypeUiTheme.accentLive() : HypeUiTheme.border());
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
            if (((now / 260L) % 9L) == 0L) {
                ctx.fill(w - mw - 18, 29, w - mw - 17, 30, 0xFFF4F1D0);
            }
        }

        // Dedicated dark footer strip: Live Like-to-TNT progress with 2-pixel dancing fuse ember
        ctx.fill(3, 42, w - 1, h - 1, 0xFF101015);
        HypeUiTheme.drawPixelDitherRule(ctx, 3, 42, w - 4, HypeUiTheme.border(), 0xFF121217);
        if (cfg.hud.showLikeTntProgress) {
            LiveService.LikeRuleProgress lp = LiveService.get().getActiveLikeRuleProgress();
            int curL = lp != null ? lp.currentLikes() : (previewMode ? 185 : 0);
            int maxL = lp != null ? lp.threshold() : 300;
            if (previewMode && curL == 0) curL = Math.round(maxL * 0.62f);
            String act = lp != null && !lp.actionLabel().isBlank() ? lp.actionLabel() : "2x TNT";

            drawIcon(ctx, ICON_LIKE, 7, 46, 8);
            String label = curL + "/" + maxL + " -> " + act;
            ctx.drawText(tr, trim(tr, label, w - 76), 17, 46, HypeUiTheme.textSecondary(), false);
            smoothedLike = smoothTowards(smoothedLike, (double) curL / Math.max(1, maxL), 10.0, lastDtSec);
            int lbX = w - 58;
            int lbW = 52;
            HypeUiTheme.drawSegmentedBar(ctx, lbX, 46, lbW, 8, smoothedLike, 0xFF0A0A0E, HypeUiTheme.accentLive(), HypeUiTheme.border());
            if (smoothedLike > 0.04) {
                int tipX = lbX + 1 + Math.max(0, Math.min(lbW - 4, (int) Math.round((lbW - 2) * smoothedLike) - 1));
                int frame = (int) ((now / 95L) % 3L);
                ctx.fill(tipX, 47, tipX + 2, 49, frame == 0 ? 0xFFF8F8FA : HypeUiTheme.accentWarn());
                ctx.fill(tipX + (frame - 1), 45, tipX + (frame - 1) + 1, 46, HypeUiTheme.accentLive());
            }
        }
    }

    private void renderHypeMeter(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, boolean previewMode, boolean isTr) {
        long now = System.currentTimeMillis();
        int act = previewMode ? 12 : live.getRecentActivityCount();
        double eps = previewMode ? 3.2 : live.getEventsPerSecond();
        int level = act >= 14 ? 5 : (act >= 9 ? 4 : (act >= 5 ? 3 : (act >= 2 ? 2 : (act >= 1 ? 1 : 0))));
        String tierLabel = switch (level) {
            case 5 -> isTr ? "TAŞTI" : "OVERDRIVE";
            case 4 -> isTr ? "ALEV" : "ON FIRE";
            case 3 -> "HYPE";
            case 2 -> isTr ? "ISINIYOR" : "WARMING";
            case 1 -> isTr ? "AKTİF" : "ACTIVE";
            default -> isTr ? "SAKİN" : "CALM";
        };
        int tierCol = level >= 5 ? HypeUiTheme.accentLive() : (level >= 3 ? HypeUiTheme.accentWarn() : (level >= 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary()));
        if (level >= 4) {
            HypeUiTheme.drawAnimatedMarqueeBorder(ctx, 0, 0, w, h, now, tierCol);
            HypeUiTheme.drawPixelSparkles(ctx, 2, 1, w - 4, h - 2, now, 5, tierCol, 0xFFF4F4F6);
        }

        if (level >= 4) {
            HypeUiTheme.drawPixelFlame(ctx, 6, 3, now, HypeUiTheme.accentLive(), 0xFFF8F8FA);
        } else if (level >= 1) {
            HypeUiTheme.drawPixelBolt(ctx, 7, 4, tierCol);
        } else {
            drawIcon(ctx, ICON_BOLT, 6, 4, 8);
        }
        ctx.drawText(tr, "HYPE", 17, 4, HypeUiTheme.textPrimary(), false);
        int pw = tr.getWidth(tierLabel) + 8;
        HypeUiTheme.drawPill(ctx, tr, w - pw - 5, 2, tierLabel, level >= 4 ? 0xFF34181C : 0xFF181820, tierCol, tierCol);

        int blocks = 5;
        int bx0 = 6;
        int bwTotal = w - 42;
        int gap = 2;
        int cellW = Math.max(6, (bwTotal - gap * (blocks - 1)) / blocks);
        for (int b = 0; b < blocks; b++) {
            int cx = bx0 + b * (cellW + gap);
            boolean lit = (b + 1) <= level;
            boolean pulseTip = lit && (b + 1) == level && ((now / 160L) & 1L) == 0L;
            int col = !lit ? 0xFF1A1A22 : (b >= 4 ? HypeUiTheme.accentLive() : (b >= 2 ? HypeUiTheme.accentWarn() : HypeUiTheme.accentPositive()));
            HypeUiTheme.drawChamferedRect(ctx, cx, 16, cellW, 7, 1, col);
            HypeUiTheme.drawChamferedBorder(ctx, cx, 16, cellW, 7, 1, pulseTip ? 0xFFF4F4F6 : (lit ? col : HypeUiTheme.border()));
        }
        String epsStr = String.format(Locale.ROOT, "%.1f/s", eps);
        int ew = tr.getWidth(epsStr);
        ctx.drawText(tr, epsStr, w - ew - 5, 16, tierCol, false);
    }

    private void renderQueuePill(DrawContext ctx, TextRenderer tr, int w, int h, HypeConfig cfg, boolean previewMode) {
        long now = System.currentTimeMillis();
        int q = previewMode ? 24 : LiveService.get().getActionQueue().getPendingCount();
        int tnt = previewMode ? 42 : LiveService.get().getActionQueue().getPendingTntCount();
        if (q > 0) {
            HypeUiTheme.drawPixelSpinner(ctx, 6, 8, now, HypeUiTheme.accentWarn());
        } else {
            drawIcon(ctx, ICON_QUEUE, 6, 7, 8);
        }
        String txt = HypeText.tr("Kuyruk ", "Queue ") + q;
        ctx.drawText(tr, txt, 16, 7, HypeUiTheme.textPrimary(), false);
        int barX = 16 + tr.getWidth(txt) + 5;
        int rightReserve = tnt > 0 ? (tr.getWidth(tnt + " TNT") + 16) : 6;
        int barW = w - barX - rightReserve;
        if (barW >= 14) {
            double pressure = Math.min(1.0, (double) q / Math.max(8, cfg.system.maxActionsPerSecond * 3));
            HypeUiTheme.drawSegmentedBar(ctx, barX, 8, barW, 6, pressure, 0xFF0E0E13, HypeUiTheme.accentWarn(), HypeUiTheme.border());
        }
        if (tnt > 0) {
            String tStr = tnt + " TNT";
            int pw = tr.getWidth(tStr) + 8;
            boolean hot = tnt >= 10 && ((now / 220L) & 1L) == 0L;
            HypeUiTheme.drawPill(ctx, tr, w - pw - 5, 5, tStr, hot ? 0xFF44181E : 0xFF33181C, hot ? 0xFFF4F4F6 : HypeUiTheme.accentLive(), HypeUiTheme.textPrimary());
        }
    }

    private void renderParkourAltimeter(DrawContext ctx, TextRenderer tr, int w, int h, HypeConfig cfg, boolean previewMode) {
        ParkourManager pk = ParkourManager.get();
        boolean skyMode = pk.isSkyMode() || (previewMode && cfg.parkour.mapType == HypeConfig.ParkourMapType.SKY);
        int startY = cfg.parkour.startPos != null ? cfg.parkour.startPos.y : -11;
        int finishY = cfg.parkour.finishPos != null ? cfg.parkour.finishPos.y : 149;
        int spanY = Math.max(1, finishY - startY);
        int alt = previewMode ? (startY + Math.round(spanY * 0.58f)) : pk.getPlayerAltitude();
        double pct = previewMode ? 58.0 : pk.getProgressPercent();
        double norm = skyMode
                ? Math.max(0.0, Math.min(1.0, pct / 100.0))
                : Math.max(0.0, Math.min(1.0, (double) (alt - startY) / spanY));

        // Top header (Step count in Sky mode, Altitude Y in Spiral mode)
        ctx.fill(3, 1, w - 1, 15, HypeUiTheme.panel());
        ctx.fill(3, 15, w - 1, 16, HypeUiTheme.border());
        String yTxt = skyMode
                ? ((previewMode ? 35 : pk.getActiveStepIndex()) + "/" + Math.max(1, pk.getTotalSkySteps()))
                : ("Y:" + alt);
        yTxt = trim(tr, yTxt, w - 6);
        int ytw = tr.getWidth(yTxt);
        ctx.drawText(tr, yTxt, Math.max(4, (w - ytw) / 2), 4, HypeUiTheme.textPrimary(), false);

        // Vertical spine track
        int trackTop = 21;
        int trackBot = h - 18;
        int trackH = Math.max(24, trackBot - trackTop);
        int spineX = 16;
        ctx.fill(spineX, trackTop, spineX + 2, trackBot, HypeUiTheme.border());

        // Filled progress up spine
        int fillH = (int) Math.round(trackH * norm);
        if (fillH > 0) {
            ctx.fill(spineX, trackBot - fillH, spineX + 2, trackBot, HypeUiTheme.accentPositive());
        }

        // Finish crown notch at top & Start base at bottom
        HypeUiTheme.drawPixelCrown(ctx, 13, trackTop - 6, 0xFFD4A338, HypeUiTheme.accentLive());
        ctx.fill(10, trackTop, 24, trackTop + 2, 0xFFD4A338);
        ctx.drawText(tr, "F", 28, trackTop - 2, 0xFFD4A338, false);
        ctx.fill(11, trackBot - 1, 23, trackBot + 1, HypeUiTheme.textSecondary());
        ctx.drawText(tr, "S", 28, trackBot - 5, HypeUiTheme.textSecondary(), false);

        // Checkpoint horizontal notches
        List<HypeConfig.Pos3> rawCps = cfg.parkour.checkpoints;
        List<HypeConfig.Pos3> cps = rawCps != null ? List.copyOf(rawCps) : List.of();
        int activeCp = previewMode ? (skyMode ? 1 : 4) : pk.getCurrentCheckpoint();
        if (skyMode) {
            for (int i = 0; i < 3; i++) {
                double cNorm = (i + 1) * 0.25;
                int cy = trackBot - (int) Math.round(trackH * cNorm);
                boolean passed = (i + 1) <= activeCp;
                int notchCol = passed ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary();
                ctx.fill(11, cy, 22, cy + 1, notchCol);
                ctx.drawText(tr, String.valueOf(i + 1), 27, cy - 3, notchCol, false);
            }
        } else if (!cps.isEmpty()) {
            for (int i = 0; i < cps.size(); i++) {
                HypeConfig.Pos3 cpPos = cps.get(i);
                if (cpPos == null) continue;
                double cNorm = Math.max(0.0, Math.min(1.0, (double) (cpPos.y - startY) / spanY));
                int cy = trackBot - (int) Math.round(trackH * cNorm);
                boolean passed = (i + 1) <= activeCp;
                int notchCol = passed ? HypeUiTheme.accentPositive() : HypeUiTheme.textSecondary();
                ctx.fill(11, cy, 22, cy + 1, notchCol);
                if ((i & 1) == 0 || cps.size() <= 5) {
                    ctx.drawText(tr, String.valueOf(i + 1), 27, cy - 3, notchCol, false);
                }
            }
        }

        // Player live elevation pointer (stepped pixel arrow + pulsing diamond head)
        int py = trackBot - fillH;
        boolean pointerPulse = ((System.currentTimeMillis() / 240L) & 1L) == 0L;
        ctx.fill(6, py - 2, 19, py + 2, HypeUiTheme.accentLive());
        ctx.fill(19, py - 1, 22, py + 1, pointerPulse ? 0xFFF8F8FA : HypeUiTheme.accentLive());
        ctx.fill(22, py, 24, py + 1, 0xFFF8F8FA);
        ctx.fill(7, py - 1, 18, py + 1, HypeUiTheme.textPrimary());

        // Bottom % badge
        ctx.fill(3, h - 15, w - 1, h - 1, 0xFF101015);
        ctx.fill(3, h - 15, w - 1, h - 14, HypeUiTheme.border());
        String pStr = Math.round(pct) + "%";
        int pw = tr.getWidth(pStr);
        ctx.drawText(tr, pStr, Math.max(4, (w - pw) / 2), h - 11, HypeUiTheme.accentPositive(), false);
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
                        new GuideEntry("Rose", isTr ? "Trol İtme" : "Knockback", false, false),
                        new GuideEntry(isTr ? "Paylaşım" : "Share", isTr ? "Altın Köprü" : "Gold Bridge", false, true),
                        new GuideEntry(isTr ? "100 Beğeni" : "100 Likes", isTr ? "Hız+Zıpl" : "Spd+Jump", false, true)
                    )
                    : List.of(
                        new GuideEntry(isTr ? "300 Beğeni" : "300 Likes", "2x TNT", true, false),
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
        long now = System.currentTimeMillis();
        ctx.fill(1, 1, w - 1, 17, HypeUiTheme.panel());
        ctx.fill(0, 0, 3, 17, HypeUiTheme.accentWarn());
        drawIcon(ctx, ICON_BOLT, 7, 4, 8);
        ctx.drawText(tr, HypeText.tr("CANLI AKIŞ", "LIVE FEED"), 18, 5, HypeUiTheme.textPrimary(), false);
        HypeUiTheme.drawPixelDitherRule(ctx, 1, 17, w - 2, HypeUiTheme.border(), 0xFF121217);

        var entries = live.getFeedSnapshot(cfg.hud.eventFeedMaxRows);
        int maxLines = Math.max(1, (h - 22) / 15);
        int y = 20;
        if (entries.isEmpty()) {
            if (previewMode) {
                entries = List.of(
                    new LiveSessionState.FeedEntry("Ali -> Rose x5 (5x TNT)", "sim://Ali", now - 120L, 2),
                    new LiveSessionState.FeedEntry("Selin +300 like", "sim://Selin", now - 2000L, 1)
                );
            } else {
                ctx.drawText(tr, HypeText.tr("Bekleniyor...", "Waiting..."), 7, 22, HypeUiTheme.textSecondary(), false);
                return;
            }
        }
        ctx.enableScissor(1, 18, w - 1, h - 1);
        for (int i = 0; i < Math.min(entries.size(), maxLines); i++) {
            var fe = entries.get(i);
            long ageMs = fe.timestampMs() > 0L ? Math.max(0L, now - fe.timestampMs()) : 9999L;
            boolean freshSlide = ageMs < 180L;
            boolean freshFlash = ageMs < 520L;
            int slideX = freshSlide ? (int) Math.round(Math.pow(1.0 - ageMs / 180.0, 2) * 14.0) : 0;

            if (freshFlash) {
                ctx.fill(2, y, w - 2, y + 14, fe.accentType() == 2 ? 0x3A342212 : 0x36163022);
                ctx.fill(2, y, w - 2, y + 1, fe.accentType() == 2 ? HypeUiTheme.accentWarn() : HypeUiTheme.accentPositive());
            } else if ((i & 1) == 1) {
                ctx.fill(2, y, w - 2, y + 14, 0x33262632);
            }
            ctx.fill(3, y + 14, w - 3, y + 15, 0x242E2E38);
            int rail = fe.accentType() == 2 ? HypeUiTheme.accentWarn()
                : (fe.accentType() == 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.border());
            ctx.fill(2, y + 1, freshFlash ? 5 : 4, y + 13, rail);

            int textX = 7 + slideX;
            if (fe.avatarUrl() != null && !fe.avatarUrl().isBlank()) {
                Identifier tex = AvatarTextureCache.getOrRequest(fe.avatarUrl());
                ctx.drawTexture(tex, 6 + slideX, y + 2, 11, 11, 0, 0, 11, 11, 11, 11);
                HypeUiTheme.drawBorder(ctx, 6 + slideX, y + 2, 11, 11, freshFlash ? rail : HypeUiTheme.border());
                textX = 20 + slideX;
            }
            Identifier rowIcon = fe.accentType() == 2 ? ICON_DIAMOND : (fe.accentType() == 1 ? ICON_LIKE : ICON_BOLT);
            drawIcon(ctx, rowIcon, textX, y + 3, 8);
            textX += 10;

            int col = freshFlash ? HypeUiTheme.textPrimary()
                : (fe.accentType() == 2 ? HypeUiTheme.accentWarn()
                : (fe.accentType() == 1 ? HypeUiTheme.accentPositive() : HypeUiTheme.textPrimary()));
            ctx.drawText(tr, trim(tr, fe.text(), Math.max(16, w - textX - 5)), textX, y + 3, col, false);
            y += 15;
        }
        ctx.disableScissor();
    }

    private void renderGoalBar(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, HypeConfig cfg, boolean previewMode) {
        long now = System.currentTimeMillis();
        boolean isDia = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS;
        long cur = isDia ? live.getTotalDiamonds() : live.getTotalLikes();
        long target = LiveService.get().getCurrentGoalTarget();
        if (previewMode && cur == 0) cur = Math.round(target * 0.72);
        double pct = Math.min(1.0, (double) cur / Math.max(1L, target));
        smoothedGoal = smoothTowards(smoothedGoal, pct, 8.0, lastDtSec);
        String label = (cfg.hud.goalLabel == null || cfg.hud.goalLabel.isBlank()) ? "Goal" : cfg.hud.goalLabel;

        boolean hot = pct >= 0.95;
        if (hot) {
            HypeUiTheme.drawAnimatedMarqueeBorder(ctx, 0, 0, w, h, now, HypeUiTheme.accentPositive());
            HypeUiTheme.drawPixelSparkles(ctx, 2, 1, w - 4, h - 2, now, 6, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
        }
        HypeUiTheme.drawHeaderSweepGlint(ctx, 3, 1, w - 4, 14, now);
        if (pct >= 1.0) {
            HypeUiTheme.drawPixelTrophy(ctx, 7, 5, 0xFFD4A338, 0xFFF8F8FA);
        } else {
            drawIcon(ctx, isDia ? ICON_DIAMOND : ICON_LIKE, 7, 5, 8);
        }
        ctx.drawText(tr, trim(tr, label, 66), 18, 5, hot ? HypeUiTheme.accentPositive() : HypeUiTheme.textPrimary(), false);

        String nums = compactNum(cur) + "/" + compactNum(target) + " (" + Math.round(pct * 100) + "%)";
        int nw = tr.getWidth(nums);
        ctx.drawText(tr, nums, w - nw - 6, 5, hot ? HypeUiTheme.accentWarn() : HypeUiTheme.textSecondary(), false);
        HypeUiTheme.drawSegmentedBar(ctx, 7, 19, w - 13, 11, smoothedGoal, 0xFF101014, hot ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive(), HypeUiTheme.border());

        // Crisp 25 / 50 / 75% milestone pixel diamonds below track
        HypeUiTheme.drawPixelDitherRule(ctx, 7, 33, w - 14, 0xFF22222C, 0xFF14141A);
        for (int q = 1; q <= 3; q++) {
            int mx = 7 + ((w - 14) * q) / 4;
            boolean reached = smoothedGoal >= (q * 0.25);
            int dCol = reached ? HypeUiTheme.accentWarn() : HypeUiTheme.border();
            ctx.fill(mx, 31, mx + 1, 36, dCol);
            ctx.fill(mx - 1, 32, mx + 2, 35, dCol);
            if (reached) {
                ctx.fill(mx, 33, mx + 1, 34, 0xFFF8F8FA);
            }
        }
    }

    private void renderLeaderboard(DrawContext ctx, TextRenderer tr, int w, int h, LiveSessionState live, HypeConfig cfg, boolean previewMode) {
        long now = System.currentTimeMillis();
        boolean pitMode = cfg.system.activeGameMode == GameModeType.PIT_TNT && cfg.hud.leaderboardShowMvpDestroyers;
        List<PitArenaManager.DestroyerScore> destroyers = pitMode
            ? PitArenaManager.get().getRoundTopDestroyers(cfg.hud.leaderboardMaxRows)
            : List.of();
        boolean showMvp = pitMode && (!destroyers.isEmpty() || previewMode);

        ctx.fill(1, 1, w - 1, 17, HypeUiTheme.panel());
        ctx.fill(0, 0, 3, 17, HypeUiTheme.accentWarn());
        HypeUiTheme.drawHeaderSweepGlint(ctx, 3, 1, w - 4, 16, now);
        drawIcon(ctx, ICON_CROWN, 7, 4, 8);
        String title = showMvp
            ? HypeText.tr("TUR MVP • BLOK", "ROUND MVP • BLK")
            : HypeText.tr("TOP DESTEKÇİLER", "TOP GIFTERS");
        ctx.drawText(tr, title, 18, 5, HypeUiTheme.textPrimary(), false);
        HypeUiTheme.drawPixelDitherRule(ctx, 1, 17, w - 2, HypeUiTheme.border(), 0xFF121217);
        HypeUiTheme.drawPixelSparkles(ctx, 2, 18, w - 4, 15, now, 3, 0xFFD4A338, 0xFFF4F1D0);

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
        boolean mvpGlint = rank == 1 && ((System.currentTimeMillis() / 180L) % 12L) == 0L;
        int pillW = HypeUiTheme.drawPill(ctx, tr, 5, y + 1, badge, mvpGlint ? 0xFF3A3018 : 0xFF1A1A22, mvpGlint ? 0xFFF4F1D0 : rankCol, mvpGlint ? 0xFFF4F1D0 : rankCol);

        int nameX = 9 + pillW;
        if (rank == 1) {
            HypeUiTheme.drawPixelTrophy(ctx, nameX, y + 4, 0xFFD4A338, mvpGlint ? 0xFFF8F8FA : HypeUiTheme.accentLive());
            nameX += 10;
        }
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            Identifier tex = AvatarTextureCache.getOrRequest(avatarUrl);
            ctx.drawTexture(tex, nameX, y + 2, 11, 11, 0, 0, 11, 11, 11, 11);
            HypeUiTheme.drawBorder(ctx, nameX, y + 2, 11, 11, rank == 1 ? rankCol : HypeUiTheme.border());
            nameX += 14;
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

            // Stepped 220ms ease-out slide-in + 110ms impact settle + 320ms slide-out on expiry
            long ageMs = Math.max(0L, now - alert.createdAtMs());
            long remMs = Math.max(0L, alert.expiresAtMs() - now);
            double tIn = Math.min(1.0, ageMs / 220.0);
            double easeOutIn = 1.0 - Math.pow(1.0 - tIn, 3);
            double exitFade = remMs < 320L ? Math.max(0.0, remMs / 320.0) : 1.0;
            int impactNudge = ageMs < 90L ? -2 : (ageMs < 150L ? 1 : 0);
            int slideY = (int) Math.round((1.0 - easeOutIn) * 16.0) + impactNudge;
            int slideOutX = (int) Math.round((1.0 - exitFade) * 24.0);
            int drawY = y + slideY;
            int baseX = (sw - cardW) / 2 + slideOutX;

            int railCol = isMega ? HypeUiTheme.accentLive() : (isGold ? 0xFFD4A338 : HypeUiTheme.accentLive());
            int borderCol = isMega ? 0xFFD4A338 : (isGold ? 0xFFD4A338 : HypeUiTheme.border());
            int cardBg = HypeUiTheme.withAlpha(HypeUiTheme.bg(), (float) (0.95 * exitFade));

            // Trigger pixel particle burst once per new alert or combo step-up
            String alertKey = alert.viewerName() + "|" + alert.giftLabel() + "|" + alert.createdAtMs();
            Integer prevCombo = seenAlertCombos.get(alertKey);
            if (prevCombo == null || alert.comboCount() > prevCombo) {
                if (seenAlertCombos.size() > 32) {
                    seenAlertCombos.clear();
                }
                seenAlertCombos.put(alertKey, alert.comboCount());
                int[] burstPalette = isMega
                    ? new int[]{0xFFD4A338, HypeUiTheme.accentLive(), 0xFF56AED4, 0xFFF8F8FA}
                    : (isGold
                        ? new int[]{0xFFD4A338, HypeUiTheme.accentWarn(), 0xFFF8F8FA}
                        : new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentPositive(), 0xFFF8F8FA});
                int pCount = isMega ? 18 : (isGold ? 12 : 7);
                HypePixelParticles.Shape shape = isMega
                    ? HypePixelParticles.Shape.CONFETTI
                    : (isGold ? HypePixelParticles.Shape.STAR : HypePixelParticles.Shape.HEART);
                HypePixelParticles.spawnBurst(HypePixelParticles.CHANNEL_HUD, baseX + 10, drawY + cardH * 0.4, pCount, burstPalette, 26.0, 78.0, 55.0, 0.95, shape);
                HypePixelParticles.spawnBurst(HypePixelParticles.CHANNEL_HUD, baseX + cardW - 10, drawY + cardH * 0.4, pCount, burstPalette, 26.0, 78.0, 55.0, 0.95, HypePixelParticles.Shape.DIAMOND);
                if (isMega || isGold) {
                    HypePixelParticles.spawnRadialRing(
                        HypePixelParticles.CHANNEL_HUD,
                        baseX + cardW * 0.5, drawY + cardH * 0.5,
                        isMega ? 32 : 22,
                        0xFFD4A338,
                        isMega ? 10 : 6,
                        burstPalette,
                        0.75
                    );
                }
            }

            HypeUiTheme.drawStudioCard(ctx, baseX, drawY, cardW, cardH, cardBg, borderCol, railCol, isMega || isGold);

            if (isMega) {
                HypeUiTheme.drawAnimatedMarqueeBorder(ctx, baseX, drawY, cardW, cardH, now, 0xFFD4A338);
                HypeUiTheme.drawHeaderSweepGlint(ctx, baseX + 4, drawY + 2, cardW - 8, 16, now);
                HypeUiTheme.drawPixelSparkles(ctx, baseX, drawY, cardW, cardH, now, 10, 0xFFD4A338, 0xFFF8F8FA);
            } else if (isGold) {
                HypeUiTheme.drawPixelSparkles(ctx, baseX, drawY, cardW, cardH, now, 6, 0xFFD4A338, HypeUiTheme.accentLive());
            }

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
            if (alert.comboCount() > 1) {
                String comboStr = "x" + alert.comboCount() + " COMBO";
                int comboW = tr.getWidth(comboStr) + 12;
                HypeUiTheme.drawPixelHexBadge(ctx, rightX - comboW, drawY + 4, comboW, 13, 0xFF3A181D, HypeUiTheme.accentLive());
                ctx.drawText(tr, comboStr, rightX - comboW + 6, drawY + 7, HypeUiTheme.textPrimary(), false);
                rightX -= (comboW + 4);
            }

            int topY = drawY + 6;
            if (isMega || isGold) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                ctx.drawTexture(TitleScreenStudioHelper.MARK_LIGHT_TEX, tx, topY - 1, 10, 10, 0, 0, 256, 256, 256, 256);
                RenderSystem.disableBlend();
                String tierTag = isMega
                    ? HypeText.tr("MEGA DESTEK", "MEGA GIFT")
                    : HypeText.tr("ÖNE ÇIKAN", "SPOTLIGHT");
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

            // Stepped pixel-cell depleting fuse bar
            long span = Math.max(1L, alert.expiresAtMs() - alert.createdAtMs());
            double rem = Math.max(0.0, Math.min(1.0, (double) (alert.expiresAtMs() - now) / span));
            int totalBarW = Math.max(6, cardW - 6);
            int barW = (int) Math.round(totalBarW * rem);
            int barCol = isMega ? 0xFFD4A338 : railCol;
            for (int bx = 0; bx < barW; bx += 4) {
                int cw = Math.min(3, barW - bx);
                ctx.fill(baseX + 3 + bx, drawY + cardH - 3, baseX + 3 + bx + cw, drawY + cardH - 1, barCol);
            }
        }
    }

    private void renderStudioBannerWidget(DrawContext ctx, TextRenderer tr, int w, int h, float effOpacity, boolean previewMode, boolean isTr) {
        LiveSessionState.StudioBanner banner = LiveService.get().getState().getActiveBanner();
        long now = System.currentTimeMillis();
        boolean isPreview = false;
        if (banner == null || banner.title() == null || banner.title().isBlank()) {
            if (!previewMode) return;
            isPreview = true;
            banner = new LiveSessionState.StudioBanner(
                isTr ? "BÖLGE 2 • KUVARS TAPINAĞI" : "ZONE 2 • QUARTZ TEMPLE",
                isTr ? "Checkpoint 1/3 • Adım 15/60" : "Checkpoint 1/3 • Step 15/60",
                isTr ? "YENİ BİYOM • CP #1" : "NEW BIOME • CP #1",
                0xFF56AED4,
                now - 500L,
                now + 2200L
            );
        }

        long ageMs = Math.max(0L, now - banner.createdAtMs());
        long remMs = Math.max(0L, banner.expiresAtMs() - now);
        if (!isPreview && remMs == 0L) return;

        double tIn = Math.min(1.0, ageMs / 220.0);
        double easeIn = 1.0 - Math.pow(1.0 - tIn, 3);
        int slideY = isPreview ? 0 : (int) Math.round((1.0 - easeIn) * -10.0);
        float exitAlpha = (!isPreview && remMs < 300L) ? Math.max(0.05f, remMs / 300.0f) : 1.0f;
        float alpha = Math.max(0.05f, effOpacity * exitAlpha);

        String rawTitle = banner.title();
        String rawSub = banner.subtitle() == null ? "" : banner.subtitle();
        String rawTag = banner.tag() == null ? "" : banner.tag();
        boolean hasSub = !rawSub.isBlank();

        int notch = 9;
        int maxCardW = Math.max(120, w);
        int cardW = Math.max(100, maxCardW - notch * 2);
        int cardH = h;
        int x = notch;
        int y = slideY;

        int accent = banner.accentArgb() == 0 ? HypeUiTheme.accentLive() : banner.accentArgb();
        int cardBg = HypeUiTheme.withAlpha(HypeUiTheme.bg(), 0.94f * alpha);

        HypeUiTheme.drawRibbonBanner(ctx, 0, y, w, cardH, notch, cardBg, accent, accent);
        HypeUiTheme.drawHeaderSweepGlint(ctx, x + 4, y + 1, cardW - 8, 14, now);
        HypeUiTheme.drawPixelSparkles(ctx, x, y, cardW, cardH, now, 8, accent, 0xFFF4F4F6);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.drawTexture(TitleScreenStudioHelper.MARK_LIGHT_TEX, x + 8, y + 4, 9, 9, 0, 0, 256, 256, 256, 256);
        RenderSystem.disableBlend();
        HypeUiTheme.drawPixelCrown(ctx, x + cardW - 15, y + 5, 0xFFD4A338, accent);

        if (!rawTag.isBlank()) {
            HypeUiTheme.drawPill(ctx, tr, x + 20, y + 3, trim(tr, rawTag, Math.max(24, cardW - 48)), 0xFF1A1A22, accent, accent);
        }

        float titleScale = 1.25f;
        int maxUnscaledTitleW = Math.max(40, Math.round((cardW - 20) / titleScale));
        String shownTitle = trim(tr, rawTitle, maxUnscaledTitleW);
        int centerX = x + cardW / 2;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(centerX, y + 17, 0f);
        ctx.getMatrices().scale(titleScale, titleScale, 1f);
        ctx.drawText(tr, shownTitle, -tr.getWidth(shownTitle) / 2, 0, HypeUiTheme.withAlpha(HypeUiTheme.textPrimary(), alpha), false);
        ctx.getMatrices().pop();

        if (hasSub) {
            String shownSub = trim(tr, rawSub, cardW - 16);
            int swText = tr.getWidth(shownSub);
            ctx.drawText(tr, shownSub, centerX - swText / 2, y + 33, HypeUiTheme.withAlpha(HypeUiTheme.textSecondary(), alpha), false);
        }

        long span = Math.max(1L, banner.expiresAtMs() - banner.createdAtMs());
        double rem = isPreview ? 0.78 : Math.max(0.0, Math.min(1.0, (double) remMs / span));
        int totalBarW = Math.max(6, cardW - 6);
        int barW = (int) Math.round(totalBarW * rem);
        int barCol = HypeUiTheme.withAlpha(accent, alpha);
        for (int bx = 0; bx < barW; bx += 4) {
            int cw = Math.min(3, barW - bx);
            ctx.fill(x + 3 + bx, y + cardH - 3, x + 3 + bx + cw, y + cardH - 1, barCol);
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
                    || a.type == ActionType.PIT_SHIELD
                    || a.type == ActionType.PIT_DEFUSE_TNT
                    || a.type == ActionType.PIT_WELCOME_SPARK
                    || a.type == ActionType.PARKOUR_GOLDEN_BRIDGE
                    || a.type == ActionType.PARKOUR_WELCOME_SPARK
                    || ("speed".equalsIgnoreCase(a.stringValue)
                        || "jump_boost".equalsIgnoreCase(a.stringValue)
                        || "slow_falling".equalsIgnoreCase(a.stringValue))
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

    private static double smoothTowards(double current, double target, double speed, double dtSec) {
        if (Double.isNaN(current) || Double.isInfinite(current)) return target;
        double alpha = 1.0 - Math.exp(-speed * Math.max(0.001, dtSec));
        return current + (target - current) * alpha;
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
