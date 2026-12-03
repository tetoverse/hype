package com.hype.client.ui;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/**
 * Full-viewport 3-layer mouse-parallax pixel world renderer for HypeTitleScreen.
 * Renders stepped pixel-dithered skies, shooting stars, interactive sky fireworks,
 * 2-tier parallax mountains, sweeping stage scanlines, TNT Pit micro-shake detonations,
 * Sky Parkour aurora/petals/waterfall mist, Spiral rune beams, and foreground embers.
 * (Zero gradients).
 */
public final class HypeTitleBackdropRenderer {
    private float smoothParX = 0f;
    private float smoothParY = 0f;

    private long modeFlashUntilMs = 0L;
    private int modeFlashColor = 0;

    private long interactivePulseUntilMs = 0L;
    private int interactiveX = 0;
    private int interactiveY = 0;

    private long bonusTntStartMs = 0L;
    private int bonusTntX = -1;

    private boolean rocketActive = false;
    private long rocketStartMs = 0L;
    private int rocketTargetX = 0;
    private int rocketTargetY = 0;
    private int rocketAccent = 0;

    private long shakeUntilMs = 0L;
    private long lastBlastCycleId = -1L;
    private long popupUntilMs = 0L;
    private int popupX = 0;
    private int popupY = 0;
    private String popupLabel = "BOOM!";

    public void onModeChanged(int accentColor) {
        this.modeFlashColor = accentColor;
        this.modeFlashUntilMs = System.currentTimeMillis() + 380L;
        this.lastBlastCycleId = -1L;
    }

    public void triggerStageClick(double mx, double my, int height, int modeIdx, int accent) {
        long now = System.currentTimeMillis();
        this.interactiveX = (int) Math.round(mx);
        this.interactiveY = (int) Math.round(my);
        this.interactivePulseUntilMs = now + 750L;

        // Upper-sky click launches a visible rising firework rocket anywhere!
        if (my < height * 0.50) {
            this.rocketActive = true;
            this.rocketStartMs = now;
            this.rocketTargetX = this.interactiveX;
            this.rocketTargetY = this.interactiveY;
            this.rocketAccent = accent != 0 ? accent : HypeUiTheme.accentWarn();
            return;
        }

        if (modeIdx == 0) {
            this.bonusTntStartMs = now;
            this.bonusTntX = this.interactiveX;
            this.shakeUntilMs = now + 220L;
            this.popupUntilMs = now + 900L;
            this.popupX = this.interactiveX;
            this.popupY = Math.max(40, this.interactiveY - 12);
            this.popupLabel = "+TNT!";
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, mx, my, 14,
                new int[]{accent, HypeUiTheme.accentWarn(), 0xFFF8F8FA, 0xFFC94040},
                24.0, 78.0, 88.0, 0.58, HypePixelParticles.Shape.SPARK
            );
        } else if (modeIdx == 1) {
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, mx, my, 16,
                new int[]{0xFFF49AC2, 0xFF7AD2F2, 0xFF5EE86A, 0xFFA86BF0},
                18.0, 66.0, -36.0, 0.78, HypePixelParticles.Shape.STAR
            );
        } else {
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI, mx, my, 30, accent, 14,
                new int[]{accent, 0xFF56AED4, 0xFFD4A338}, 0.65
            );
        }
    }

    public void render(
        DrawContext ctx,
        TextRenderer tr,
        int width,
        int height,
        int spineRightX,
        int modeIdx,
        int modeAccent,
        int mouseX,
        int mouseY,
        long now,
        double dt
    ) {
        if (ctx == null || width <= 0 || height <= 0) return;

        // Smooth mouse-parallax vector normalized to [-1 .. +1]
        float targetX = Math.max(-1f, Math.min(1f, (mouseX / Math.max(1f, (float) width) - 0.5f) * 2f));
        float targetY = Math.max(-1f, Math.min(1f, (mouseY / Math.max(1f, (float) height) - 0.5f) * 2f));
        float alpha = (float) Math.min(1.0, Math.max(0.02, 1.0 - Math.exp(-6.5 * dt)));
        smoothParX += (targetX - smoothParX) * alpha;
        smoothParY += (targetY - smoothParY) * alpha;

        int skyPx = Math.round(-smoothParX * 6f);
        int skyPy = Math.round(-smoothParY * 4f);
        int worldPx = Math.round(-smoothParX * 14f);
        int worldPy = Math.round(-smoothParY * 8f);

        // Micro-shake offset during stadium detonation
        int shakeX = 0;
        int shakeY = 0;
        if (modeIdx == 0 && shakeUntilMs > now) {
            float decay = (shakeUntilMs - now) / 220f;
            int amp = Math.max(1, Math.round(2.5f * decay));
            shakeX = (((now / 28L) & 1L) == 0L ? amp : -amp);
            shakeY = (((now / 41L) & 1L) == 0L ? 1 : -1);
        }

        HypeConfig cfg = ConfigManager.get().config();
        // Continuous 48-second smooth atmospheric sky cycle (Day -> Golden Hour -> Starry Night -> Dawn -> Day)
        float skyPhase = (float) ((now % 48_000L) / 48_000.0);

        // === PLANE 0: HIGH-PERF STEPPED PIXEL SKY, AURORA, STARFIELD & 2-TIER MOUNTAINS ===
        renderPixelSky(ctx, width, height, modeIdx, skyPhase);
        if (modeIdx == 1) {
            renderSkyAuroraRibbon(ctx, width, height, skyPx, skyPy, now);
        }
        renderStarfieldShootingStarAndOrb(ctx, width, height, spineRightX, skyPx, skyPy, modeIdx, modeAccent, skyPhase, now);
        renderTwoTierHorizon(ctx, width, height, Math.round(-smoothParX * 6f), Math.round(-smoothParX * 10f), skyPy, modeIdx, modeAccent);

        // === PLANE 1: MONUMENTAL MODE STAGE ===
        int stageStartX = Math.min(width - 40, Math.max(0, spineRightX - 10));
        int stageW = Math.max(80, width - stageStartX);
        switch (modeIdx) {
            case 1 -> renderSkyArchipelago(ctx, stageStartX, stageW, height, worldPx, worldPy, now);
            case 2 -> renderSpiralMegatower(ctx, stageStartX, stageW, height, worldPx, worldPy, modeAccent, now);
            default -> renderBroadcastStadium(ctx, tr, stageStartX, stageW, height, worldPx + shakeX, worldPy + shakeY, cfg.pit.stadiumTheme, modeAccent, now);
        }

        // Interactive rising & bursting pixel firework rocket in upper sky
        renderSkyRocket(ctx, height, modeAccent, now);

        // Foreground atmospheric depth specks drifting across stage (1.15x parallax)
        renderForegroundSpecks(ctx, stageStartX, stageW, height, Math.round(-smoothParX * 20f), modeIdx, modeAccent, now);

        // Vertical scanline sweep transition on mode change
        if (modeFlashUntilMs > now) {
            float p = 1f - (modeFlashUntilMs - now) / 380f;
            int sweepX = stageStartX + Math.round(p * stageW);
            ctx.fill(Math.max(stageStartX, sweepX - 10), 0, Math.min(width, sweepX + 10), height, HypeUiTheme.withAlpha(modeFlashColor, 0.12f * (1f - p)));
            ctx.fill(Math.max(stageStartX, sweepX - 1), 0, Math.min(width, sweepX + 2), height, HypeUiTheme.withAlpha(modeFlashColor, 0.55f * (1f - p)));
        }

        // Interactive cursor pulse ring inside open stage
        if (interactivePulseUntilMs > now) {
            float p = 1f - (interactivePulseUntilMs - now) / 750f;
            int r = Math.round(6 + p * 34);
            int ringCol = HypeUiTheme.withAlpha(modeAccent, (1f - p) * 0.85f);
            HypeUiTheme.drawChamferedBorder(ctx, interactiveX - r, interactiveY - r / 2, r * 2, r, 3, ringCol);
        }

        // === PLANE 2: ANGLED LEFT NAVIGATION WING & VIEWFINDER CHROME ===
        renderLeftAngledWing(ctx, width, height, spineRightX, modeAccent);
        renderCameraCropMarks(ctx, width, height, spineRightX, modeAccent);
    }

    private void renderPixelSky(DrawContext ctx, int width, int height, int modeIdx, float skyPhase) {
        int themeBg = HypeUiTheme.bg();
        int baseTop = switch (modeIdx) {
            case 1 -> mixRgb(darkenRgb(themeBg, 0.54f), 0xFF0E162B, 0.55f);
            case 2 -> mixRgb(darkenRgb(themeBg, 0.52f), 0xFF0D1D1E, 0.55f);
            default -> mixRgb(darkenRgb(themeBg, 0.54f), 0xFF1A0E16, 0.45f);
        };
        int baseMid1 = switch (modeIdx) {
            case 1 -> mixRgb(darkenRgb(themeBg, 0.76f), 0xFF1A2644, 0.50f);
            case 2 -> mixRgb(darkenRgb(themeBg, 0.74f), 0xFF142A2C, 0.50f);
            default -> mixRgb(darkenRgb(themeBg, 0.76f), 0xFF28151D, 0.44f);
        };
        int baseMid2 = switch (modeIdx) {
            case 1 -> mixRgb(themeBg, 0xFF2B2A48, 0.46f);
            case 2 -> mixRgb(themeBg, 0xFF1A3434, 0.45f);
            default -> mixRgb(themeBg, 0xFF331B24, 0.38f);
        };

        // Smooth sinusoidal day / golden-hour / night weights (zero abrupt jumps)
        float goldenW = Math.max(0f, (float) Math.sin(skyPhase * Math.PI * 2.0));
        float nightW = Math.max(0f, (float) -Math.sin(skyPhase * Math.PI * 2.0));
        int top = mixRgb(mixRgb(baseTop, 0xFF1D1322, goldenW * 0.38f), darkenRgb(baseTop, 0.62f), nightW * 0.55f);
        int mid1 = mixRgb(mixRgb(baseMid1, 0xFF321E28, goldenW * 0.38f), darkenRgb(baseMid1, 0.68f), nightW * 0.48f);
        int mid2 = mixRgb(mixRgb(baseMid2, 0xFF452822, goldenW * 0.42f), darkenRgb(baseMid2, 0.70f), nightW * 0.45f);
        int dayHorizon = switch (modeIdx) {
            case 1 -> mixRgb(baseMid2, 0xFF3F2B46, 0.42f);
            case 2 -> mixRgb(baseMid2, 0xFF213C38, 0.42f);
            default -> mixRgb(baseMid2, 0xFF3C2029, 0.40f);
        };
        int horizon = mixRgb(mixRgb(dayHorizon, 0xFF5A331C, goldenW * 0.56f), darkenRgb(dayHorizon, 0.65f), nightW * 0.50f);
        HypeUiTheme.drawPixelSkyBands(ctx, 0, 0, width, height, new int[]{top, mid1, mid2, horizon});
    }

    private static void renderSkyAuroraRibbon(DrawContext ctx, int width, int height, int px, int py, long now) {
        int bandY = Math.max(24, Math.round(height * 0.14f)) + py;
        int segW = 24;
        for (int x = 0; x < width; x += segW) {
            double wave = Math.sin((x + now * 0.04) * 0.025) * 6.0;
            int ry = bandY + (int) Math.round(wave);
            int c1 = ((x / segW) % 2 == 0) ? 0x1E7AD2F2 : 0x1AF49AC2;
            ctx.fill(x + px, ry, x + px + segW, ry + 5, c1);
            ctx.fill(x + px, ry + 5, x + px + segW, ry + 8, 0x10A86BF0);
        }
    }

    private void renderStarfieldShootingStarAndOrb(
        DrawContext ctx,
        int width,
        int height,
        int spineRightX,
        int px,
        int py,
        int modeIdx,
        int modeAccent,
        float skyPhase,
        long now
    ) {
        int skyH = Math.max(60, (int) (height * 0.66f));
        float nightBoost = Math.max(0f, (float) -Math.sin(skyPhase * Math.PI * 2.0));
        for (int i = 0; i < 24; i++) {
            int hash1 = (i * 197 + 53) & 0x3FF;
            int hash2 = (i * 313 + 97) & 0x3FF;
            int sx = ((hash1 * width) >> 10) + px;
            int sy = ((hash2 * skyH) >> 10) + py;
            if (sx < 4 || sx >= width - 4 || sy < 4 || sy >= skyH) continue;

            double tw = 0.45 + 0.55 * Math.sin(now / (420.0 + (i % 5) * 140.0) + i * 1.9);
            int baseStar = (i % 6 == 0) ? modeAccent : ((i % 3 == 0) ? 0xFFD9E4F5 : 0xFFA6AFC4);
            float a = Math.min(0.95f, (float) (0.28 + tw * 0.52 + nightBoost * 0.20));
            ctx.fill(sx, sy, sx + 1, sy + 1, HypeUiTheme.withAlpha(baseStar, a));
            if ((i % 6 == 0) && tw > 0.86) {
                int arm = HypeUiTheme.withAlpha(baseStar, 0.42f);
                ctx.fill(sx - 1, sy, sx + 2, sy + 1, arm);
                ctx.fill(sx, sy - 1, sx + 1, sy + 2, arm);
            }
        }

        // Periodic diagonal pixel shooting star every ~6.5s
        long shootMod = now % 6500L;
        if (shootMod < 650L) {
            double p = shootMod / 650.0;
            int sx = Math.round(spineRightX + 40 + (float) p * (width * 0.45f)) + px;
            int sy = Math.round(height * 0.10f + (float) p * (height * 0.22f)) + py;
            for (int t = 0; t < 4; t++) {
                int tx = sx - t * 6;
                int ty = sy - t * 3;
                int tc = HypeUiTheme.withAlpha(t == 0 ? 0xFFF8F8FA : modeAccent, 0.90f - t * 0.22f);
                ctx.fill(tx, ty, tx + 3, ty + 2, tc);
            }
        }

        // Crisp pixel celestial orb smoothly tinting across the auto sky cycle
        int openLeft = Math.min(width - 60, spineRightX + 24);
        int orbX = openLeft + Math.round((width - openLeft) * 0.72f) + px;
        int orbY = Math.max(28, Math.round(height * 0.19f)) + py;
        int radius = width >= 640 ? 18 : 13;
        if (orbX - radius > spineRightX - 8 && orbY + radius < height - 50) {
            float goldenW = Math.max(0f, (float) Math.sin(skyPhase * Math.PI * 2.0));
            int dayOrb = modeIdx == 1 ? 0xFFF49AC2 : (modeIdx == 2 ? 0xFF7BE8AD : 0xFFE96B6B);
            int orbCore = mixRgb(mixRgb(dayOrb, 0xFFE9A84C, goldenW * 0.75f), 0xFFD8E4FF, nightBoost * 0.75f);
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius - 8, orbY - radius - 8, (radius + 8) * 2, (radius + 8) * 2, 6,
                HypeUiTheme.withAlpha(orbCore, 0.08f));
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius - 4, orbY - radius - 4, (radius + 4) * 2, (radius + 4) * 2, 5,
                HypeUiTheme.withAlpha(orbCore, 0.16f));
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius, orbY - radius, radius * 2, radius * 2, 4,
                HypeUiTheme.withAlpha(orbCore, 0.94f));
            int innerCut = Math.max(2, radius / 3);
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius + 3, orbY - radius + 3, radius - 2, radius - 2, 2, 0x36FFFFFF);
            if (nightBoost > 0.25f) {
                ctx.fill(orbX + innerCut - 2, orbY - radius + 4, orbX + radius - 3, orbY + radius - 4, 0x220A0A12);
            }
        }
    }

    private void renderTwoTierHorizon(
        DrawContext ctx,
        int width,
        int height,
        int farPx,
        int nearPx,
        int py,
        int modeIdx,
        int modeAccent
    ) {
        // Tier 1 (Far misty peaks - wide sculptural pixel steps for high FPS)
        int farBase = Math.round(height * 0.67f) + py;
        int farCol = HypeUiTheme.withAlpha(darkenRgb(HypeUiTheme.bg(), 0.56f), 0.72f);
        int farRim = HypeUiTheme.withAlpha(modeAccent, 0.14f);
        int farW = 36;
        for (int x = -farW; x < width + farW; x += farW) {
            int idx = Math.floorDiv(x - farPx, farW);
            int stepH = 16 + ((Math.abs(idx * 53 + modeIdx * 23) % 5) * 9);
            int topY = Math.min(height - 16, Math.max(farBase - stepH, height / 2 - 10));
            ctx.fill(x + farPx, topY, x + farPx + farW + 1, height, farCol);
            ctx.fill(x + farPx, topY, x + farPx + farW + 1, topY + 1, farRim);
        }

        // Tier 2 (Closer crisp jagged skyline - optimized step width)
        int nearBase = Math.round(height * 0.75f) + py;
        int nearCol = HypeUiTheme.withAlpha(darkenRgb(HypeUiTheme.bg(), 0.36f), 0.90f);
        int nearRim = HypeUiTheme.withAlpha(modeAccent, 0.28f);
        int nearW = 28;
        for (int x = -nearW; x < width + nearW; x += nearW) {
            int idx = Math.floorDiv(x - nearPx, nearW);
            int stepH = 10 + ((Math.abs(idx * 37 + modeIdx * 17) % 4) * 7);
            int topY = Math.min(height - 16, Math.max(nearBase - stepH, height / 2 + 12));
            ctx.fill(x + nearPx, topY, x + nearPx + nearW + 1, height, nearCol);
            ctx.fill(x + nearPx, topY, x + nearPx + nearW + 1, topY + 1, nearRim);
        }
    }

    private void renderBroadcastStadium(
        DrawContext ctx,
        TextRenderer tr,
        int stageX,
        int stageW,
        int height,
        int px,
        int py,
        HypeConfig.PitStadiumTheme theme,
        int modeAccent,
        long now
    ) {
        if (theme == null) theme = HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
        int wallCol = switch (theme) {
            case SAKURA_ARENA -> 0xFFE68BB8;
            case VOLCANIC_CRATER -> 0xFFD96432;
            case CELESTIAL_AMETHYST -> 0xFFA268E6;
            default -> 0xFF5682A2;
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

        int centerX = stageX + Math.round(stageW * 0.44f) + px;
        int pitW = Math.min(182, Math.max(76, Math.round(stageW * 0.34f)));
        int pitH = Math.min(130, Math.max(58, Math.round(height * 0.30f)));
        int pitX = centerX - pitW / 2;
        int pitY = height - pitH - 22 + py;

        // Flanking light truss towers
        int trussLeft = pitX - 18;
        int trussRight = pitX + pitW + 12;
        int trussTop = Math.max(36, pitY - 72);
        renderLightTower(ctx, trussLeft, trussTop, pitY + pitH, wallCol, modeAccent, now, true);
        if (trussRight + 10 < stageX + stageW) {
            renderLightTower(ctx, trussRight, trussTop + 6, pitY + pitH, wallCol, modeAccent, now, false);
        }

        // Monumental cutaway stadium pit tank
        ctx.fill(pitX, pitY, pitX + pitW, pitY + pitH, 0xEB0D0E14);
        ctx.fill(pitX, pitY, pitX + 3, pitY + pitH, wallCol);
        ctx.fill(pitX + pitW - 3, pitY, pitX + pitW, pitY + pitH, wallCol);
        ctx.fill(pitX, pitY + pitH - 3, pitX + pitW, pitY + pitH, 0xFF282A36);
        int ledStep = (int) ((now / 180L) % 4L);
        for (int lx = pitX + 6; lx < pitX + pitW - 6; lx += 8) {
            int col = (((lx / 8) + ledStep) % 2 == 0) ? modeAccent : HypeUiTheme.accentWarn();
            ctx.fill(lx, pitY + 2, lx + 4, pitY + 4, col);
        }

        // Stacked pixel blocks inside cutaway pit
        int rows = Math.max(3, Math.min(6, (pitH - 24) / 7));
        int cellW = 10;
        for (int r = 0; r < rows; r++) {
            int by = pitY + pitH - 5 - (r + 1) * 6;
            for (int bx = pitX + 5; bx + cellW <= pitX + pitW - 5; bx += cellW + 1) {
                int col = ((bx + r) & 1) == 0 ? blockA : blockB;
                ctx.fill(bx, by, bx + cellW, by + 5, col);
                ctx.fill(bx, by, bx + cellW, by + 1, 0x22FFFFFF);
            }
        }

        // Dropping TNT + Multi-frame detonation fireball + Micro-shake + Particle burst
        long loopMs = 2600L;
        long cycleId = now / loopMs;
        int variant = (int) (cycleId % 3L);
        long cycle = now % loopMs;
        int tntCx = pitX + pitW / 2;
        int landY = pitY + pitH - 6 - rows * 6 - 14;
        int startDropY = Math.max(24, trussTop + 8);
        if (cycle < 1150L) {
            double t = cycle / 1150.0;
            int ty = (int) Math.round(startDropY + (landY - startDropY) * (t * t));
            drawCrispTnt(ctx, tntCx - 7, ty, 14, variant, false);
        } else if (cycle < 1950L) {
            boolean flash = ((cycle / 100L) & 1L) == 0L;
            drawCrispTnt(ctx, tntCx - 7, landY, 14, variant, flash);
            ctx.fill(tntCx, landY - 4, tntCx + 2, landY, 0xFF9E9EA8);
            ctx.fill(tntCx - 2, landY - 6, tntCx + 4, landY - 4, flash ? 0xFFF8F8FA : HypeUiTheme.accentWarn());
        } else {
            if (cycleId != lastBlastCycleId) {
                lastBlastCycleId = cycleId;
                shakeUntilMs = now + 200L;
                popupUntilMs = now + 820L;
                popupX = tntCx;
                popupY = landY - 6;
                popupLabel = variant == 2 ? "MEGA!" : (variant == 1 ? "+GOLD" : "BOOM!");
                HypePixelParticles.spawnBurst(
                    HypePixelParticles.CHANNEL_UI, tntCx, landY + 4, 14,
                    new int[]{0xFFF8F8FA, HypeUiTheme.accentWarn(), modeAccent, blockB},
                    22.0, 68.0, 82.0, 0.55, HypePixelParticles.Shape.SPARK
                );
            }
            double p = (cycle - 1950L) / 650.0;
            int fireR = Math.max(4, (int) Math.round(14 * (1.0 - p * 0.75)));
            if (p < 0.55) {
                HypeUiTheme.drawChamferedRect(ctx, tntCx - fireR, landY + 4 - fireR, fireR * 2, fireR * 2, 2,
                    p < 0.25 ? 0xFFF8F8FA : HypeUiTheme.accentWarn());
            }
            int rad = (int) Math.round(8 + p * 36);
            int shockCol = HypeUiTheme.withAlpha(p < 0.4 ? 0xFFF8F8FA : modeAccent, (float) (1.0 - p * 0.75));
            HypeUiTheme.drawChamferedBorder(ctx, tntCx - rad, landY + 4 - rad / 2, rad * 2, rad, 3, shockCol);
        }

        // Interactive bonus click-TNT
        if (bonusTntStartMs > 0 && now - bonusTntStartMs < 1100L) {
            double p = (now - bonusTntStartMs) / 1100.0;
            int bx = Math.max(pitX + 12, Math.min(pitX + pitW - 22, bonusTntX));
            if (p < 0.65) {
                double f = p / 0.65;
                int by = (int) Math.round(startDropY + (landY - startDropY) * (f * f));
                drawCrispTnt(ctx, bx - 5, by, 10, 1, ((now / 90L) & 1L) == 0L);
            } else {
                int r = (int) Math.round(((p - 0.65) / 0.35) * 28);
                HypeUiTheme.drawChamferedBorder(ctx, bx - r, landY - r / 2, r * 2, r, 2, HypeUiTheme.accentWarn());
            }
        }

        // Rising crisp pixel popup label ("BOOM!" / "MEGA!" / "+TNT!")
        if (popupUntilMs > now && tr != null) {
            double p = 1.0 - (popupUntilMs - now) / 900.0;
            int pyPop = popupY - (int) Math.round(p * 22.0);
            int col = HypeUiTheme.withAlpha(HypeUiTheme.accentWarn(), (float) Math.max(0.2, 1.0 - p));
            ctx.drawText(tr, popupLabel, popupX - tr.getWidth(popupLabel) / 2, pyPop, col, true);
        }

        // Illuminated 3-tier MVP podium terrace right of the pit
        int podX = pitX + pitW + 18;
        int podAvail = stageX + stageW - podX - 24;
        if (podAvail >= 56) {
            int colW = Math.min(20, (podAvail - 8) / 3);
            int baseY = pitY + pitH;
            int h1 = Math.min(54, Math.max(26, pitH - 22));
            int h2 = Math.round(h1 * 0.68f);
            int h3 = Math.round(h1 * 0.48f);

            ctx.fill(podX, baseY - h2, podX + colW, baseY, 0xFF222630);
            HypeUiTheme.drawBorder(ctx, podX, baseY - h2, colW, h2, 0xFFB8BEC8);

            int p1x = podX + colW + 4;
            ctx.fill(p1x, baseY - h1, p1x + colW, baseY, 0xFF2B2214);
            HypeUiTheme.drawBorder(ctx, p1x, baseY - h1, colW, h1, 0xFFD4A338);
            int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
            HypeUiTheme.drawPixelCrown(ctx, p1x + colW / 2 - 3, baseY - h1 - 10 + crownBob, 0xFFD4A338, 0xFFF8F8FA);
            HypeUiTheme.drawPixelFlame(ctx, podX + 2, baseY - h2 - 8, now, HypeUiTheme.accentLive(), HypeUiTheme.accentWarn());

            int p3x = p1x + colW + 4;
            ctx.fill(p3x, baseY - h3, p3x + colW, baseY, 0xFF281D18);
            HypeUiTheme.drawBorder(ctx, p3x, baseY - h3, colW, h3, 0xFFC27D48);
            HypeUiTheme.drawPixelFlame(ctx, p3x + colW - 7, baseY - h3 - 8, now + 180L, HypeUiTheme.accentLive(), HypeUiTheme.accentWarn());
        }
    }

    private static void renderLightTower(DrawContext ctx, int x, int topY, int botY, int wallCol, int accent, long now, boolean aimRight) {
        if (botY <= topY + 12) return;
        ctx.fill(x, topY, x + 2, botY, 0xFF2A2D38);
        ctx.fill(x + 6, topY, x + 8, botY, 0xFF2A2D38);
        for (int ry = topY + 6; ry < botY - 4; ry += 10) {
            ctx.fill(x + 2, ry, x + 6, ry + 1, wallCol);
        }
        HypeUiTheme.drawChamferedRect(ctx, x - 2, topY - 4, 12, 8, 1, 0xFF191B24);
        HypeUiTheme.drawChamferedBorder(ctx, x - 2, topY - 4, 12, 8, 1, wallCol);
        ctx.fill(x, topY - 2, x + 8, topY + 2, ((now / 360L) & 1L) == 0L ? accent : HypeUiTheme.accentWarn());

        double sweep = Math.sin(now / 1400.0 + (aimRight ? 0.0 : 2.1));
        int dir = aimRight ? 1 : -1;
        int beamLen = 62;
        int step = 4;
        for (int s = 0; s < beamLen; s += step) {
            int bx = x + 4 + dir * Math.round((float) (s * (0.65 + sweep * 0.25)));
            int by = topY - 2 - s / 2;
            int spread = 2 + s / 9;
            ctx.fill(bx, by - spread, bx + step, by + spread, HypeUiTheme.withAlpha(wallCol, 0.08f));
        }
    }

    private static void drawCrispTnt(DrawContext ctx, int x, int y, int size, int variant, boolean flashWhite) {
        int base = flashWhite
            ? 0xFFF8F8FA
            : (variant == 1 ? 0xFFD4A338 : (variant == 2 ? 0xFF7B3CE0 : 0xFFC94040));
        int band = flashWhite ? 0xFFE6E6EC : 0xFFF2F2F6;
        ctx.fill(x, y, x + size, y + size, base);
        ctx.fill(x, y, x + size, y + 1, 0x33FFFFFF);
        ctx.fill(x, y + size - 1, x + size, y + size, 0x44000000);
        int bandY = y + size / 3;
        int bandH = Math.max(3, size / 3);
        ctx.fill(x, bandY, x + size, bandY + bandH, band);
        if (!flashWhite && size >= 10) {
            ctx.fill(x + 2, bandY + 1, x + 4, bandY + bandH - 1, 0xFF14141A);
            ctx.fill(x + size / 2 - 1, bandY + 1, x + size / 2 + 1, bandY + bandH - 1, 0xFF14141A);
            ctx.fill(x + size - 4, bandY + 1, x + size - 2, bandY + bandH - 1, 0xFF14141A);
        }
    }

    private void renderSkyArchipelago(DrawContext ctx, int stageX, int stageW, int height, int px, int py, long now) {
        // Drifting blocky pixel clouds
        for (int c = 0; c < 4; c++) {
            int cw = 36 + (c % 2) * 18;
            int speed = 12 + c * 4;
            int cx = stageX + (int) (((now / speed + c * 95L) % Math.max(120, stageW + cw))) - cw + px / 2;
            int cy = 44 + (c * 24) + py / 2;
            ctx.fill(cx, cy, cx + cw, cy + 6, 0x26E6ECFF);
            ctx.fill(cx + 6, cy - 4, cx + cw - 8, cy, 0x22E6ECFF);
        }

        // Free-drifting sakura blossom petals across sky stage
        for (int pt = 0; pt < 6; pt++) {
            int sx = stageX + (int) (((now / (22 + pt * 3) + pt * 71L) % Math.max(60, stageW))) + px;
            int sy = 56 + (int) (((now / (32 + pt * 4) + pt * 43L) % Math.max(40, height - 90))) + py;
            ctx.fill(sx, sy, sx + 2, sy + 2, 0x7CF49AC2);
        }

        int[] tops = {0xFFF49AC2, 0xFF7AD2F2, 0xFF44BD72, 0xFFA86BF0};
        int[] hulls = {0xFF6B4258, 0xFF3E5F72, 0xFF28583D, 0xFF4F386E};
        int count = 4;
        int padX = Math.max(12, stageW / 12);
        int spanW = Math.max(90, stageW - padX * 2);
        int stepW = spanW / count;
        int baseY = Math.round(height * 0.56f) + py;

        int[] cxArr = new int[count];
        int[] cyArr = new int[count];
        for (int i = 0; i < count; i++) {
            int iw = Math.min(54, Math.max(22, stepW - 14));
            int ix = stageX + padX + i * stepW + (stepW - iw) / 2 + px;
            int bob = (int) Math.round(Math.sin(now / 540.0 + i * 1.45) * 2.0);
            int iy = baseY + ((i & 1) == 0 ? 10 : -12) + bob;
            cxArr[i] = ix + iw / 2;
            cyArr[i] = iy;

            ctx.fill(ix, iy, ix + iw, iy + 6, tops[i]);
            ctx.fill(ix, iy, ix + iw, iy + 1, 0x38FFFFFF);
            ctx.fill(ix + 3, iy + 6, ix + iw - 3, iy + 11, hulls[i]);
            ctx.fill(ix + 8, iy + 11, ix + iw - 8, iy + 15, 0xFF262834);
            ctx.fill(ix + iw / 2 - 2, iy + 15, ix + iw / 2 + 2, iy + 18, 0xFF1C1D28);

            if (i == 0) {
                int tx = ix + 8;
                ctx.fill(tx, iy - 12, tx + 3, iy, 0xFF5A3B2E);
                ctx.fill(tx - 5, iy - 18, tx + 8, iy - 11, 0xFFF49AC2);
                ctx.fill(tx - 3, iy - 21, tx + 6, iy - 18, 0xFFFFBCD9);
                int pDrop = (int) ((now / 45L) % 16L);
                ctx.fill(tx + 9, iy - 10 + pDrop, tx + 11, iy - 8 + pDrop, 0x88F49AC2);
            } else if (i == 1) {
                int wfX = ix + iw - 8;
                for (int w = 0; w < 4; w++) {
                    int wy = iy + 6 + (int) (((now / 28L + w * 14L) % 44L));
                    ctx.fill(wfX, wy, wfX + 3, wy + 5, 0x8856AED4);
                }
                // Splash mist beneath waterfall
                int mistBob = (int) ((now / 150L) % 4L);
                ctx.fill(wfX - 3, iy + 48 + mistBob, wfX + 6, iy + 50 + mistBob, 0x44A2ECFF);
            } else if (i == 2) {
                ctx.fill(ix + iw / 2 - 6, iy - 3, ix + iw / 2 + 6, iy, 0xFF5EE86A);
                ctx.fill(ix + iw / 2 - 4, iy - 4, ix + iw / 2 + 4, iy - 3, 0xFFA2FFAA);
            } else if (i == 3) {
                int bobC = ((now / 360L) & 1L) == 0L ? 0 : -2;
                int crY = iy - 16 + bobC;
                ctx.fill(cxArr[3], crY - 4, cxArr[3] + 2, crY + 5, 0xFFD4A338);
                ctx.fill(cxArr[3] - 4, crY, cxArr[3] + 5, crY + 2, 0xFFD4A338);
                ctx.fill(cxArr[3], crY, cxArr[3] + 2, crY + 2, 0xFFF8F8FA);
            }
        }

        // Animated pixel runner hopping across islands with slime launch ring on segment 2
        double cycle = (now % 3400L) / 3400.0;
        double scaled = cycle * (count - 1);
        int seg = Math.min(count - 2, (int) scaled);
        double frac = scaled - seg;
        int rx = (int) Math.round(cxArr[seg] + (cxArr[seg + 1] - cxArr[seg]) * frac);
        double peak = seg == 2 ? 28.0 : 18.0;
        double arc = Math.sin(frac * Math.PI) * peak;
        int ry = (int) Math.round(cyArr[seg] + (cyArr[seg + 1] - cyArr[seg]) * frac - arc) - 6;

        if (seg == 2 && frac < 0.35) {
            int sr = Math.round((float) (frac / 0.35) * 12) + 4;
            HypeUiTheme.drawChamferedBorder(ctx, cxArr[2] - sr, cyArr[2] - 4, sr * 2, 6, 1, 0x995EE86A);
        }
        for (int tr = 1; tr <= 3; tr++) {
            double bf = Math.max(0.0, frac - tr * 0.08);
            int bx = (int) Math.round(cxArr[seg] + (cxArr[seg + 1] - cxArr[seg]) * bf);
            double barc = Math.sin(bf * Math.PI) * peak;
            int by = (int) Math.round(cyArr[seg] + (cyArr[seg + 1] - cyArr[seg]) * bf - barc) - 6;
            ctx.fill(bx, by + 2, bx + 3, by + 5, HypeUiTheme.withAlpha(0xFF7AD2F2, 0.35f / tr));
        }
        ctx.fill(rx - 2, ry, rx + 3, ry + 6, 0xFFF4F4F8);
        ctx.fill(rx - 2, ry, rx + 3, ry + 2, 0xFF56AED4);
    }

    private void renderSpiralMegatower(DrawContext ctx, int stageX, int stageW, int height, int px, int py, int accent, long now) {
        int midX = stageX + Math.round(stageW * 0.48f) + px;
        int towerW = Math.min(36, Math.max(18, stageW / 8));
        int topY = Math.max(40, Math.round(height * 0.16f)) + py;
        int botY = height - 16;

        // Flanking vertical beacon rails with climbing light-beads
        int railLx = midX - towerW - 14;
        int railRx = midX + towerW + 12;
        ctx.fill(railLx, topY + 20, railLx + 2, botY, HypeUiTheme.withAlpha(accent, 0.24f));
        ctx.fill(railRx, topY + 20, railRx + 2, botY, HypeUiTheme.withAlpha(accent, 0.24f));
        int spanRail = Math.max(30, botY - topY - 24);
        int beadY1 = botY - (int) ((now / 14L) % spanRail);
        int beadY2 = botY - (int) (((now / 14L) + spanRail / 2) % spanRail);
        ctx.fill(railLx - 1, beadY1, railLx + 3, beadY1 + 5, 0xAA7BE8AD);
        ctx.fill(railRx - 1, beadY2, railRx + 3, beadY2 + 5, 0xAA56AED4);

        // Central obsidian megastructure pillar
        ctx.fill(midX - towerW / 2, topY, midX + towerW / 2, botY, 0xFF151620);
        HypeUiTheme.drawBorder(ctx, midX - towerW / 2, topY, towerW, Math.max(20, botY - topY), 0xFF2E3244);

        // Ascending glowing pulse ring sweeping up the megatower
        int ringY = botY - (int) ((now / 18L) % Math.max(40, botY - topY));
        ctx.fill(midX - towerW / 2 - 4, ringY, midX + towerW / 2 + 4, ringY + 2, HypeUiTheme.withAlpha(accent, 0.65f));

        // Levitating crystal rune shards flanking tower
        for (int s = 0; s < 4; s++) {
            int side = (s % 2 == 0) ? -1 : 1;
            int bob = (int) Math.round(Math.sin(now / 420.0 + s * 1.6) * 3.0);
            int rx = midX + side * (towerW / 2 + 24 + (s / 2) * 14);
            int ry = topY + 34 + s * 28 + bob;
            if (ry < botY - 12) {
                HypeUiTheme.drawChamferedRect(ctx, rx - 3, ry - 4, 6, 8, 1, 0xFF1E292E);
                HypeUiTheme.drawChamferedBorder(ctx, rx - 3, ry - 4, 6, 8, 1, accent);
                ctx.fill(rx - 1, ry - 1, rx + 1, ry + 1, 0xFFD4A338);
            }
        }

        // Wrapping spiral ledges + ascending beacon runner
        int tiers = 8;
        int spanH = Math.max(40, botY - topY - 24);
        int activeTier = (int) ((now / 360L) % tiers);
        int ledgeReach = Math.min(48, Math.max(18, stageW / 5));
        for (int t = 0; t < tiers; t++) {
            int ly = botY - 16 - (t * spanH) / tiers;
            int dir = (t % 2 == 0) ? -1 : 1;
            int lx = midX + dir * (towerW / 2 + 4);
            int x0 = dir < 0 ? lx - ledgeReach : lx;
            int x1 = dir < 0 ? lx + 6 : lx + ledgeReach;
            int col = (t == tiers - 1) ? 0xFFD4A338 : ((t & 1) == 0 ? accent : 0xFF56AED4);
            ctx.fill(x0, ly, x1, ly + 4, col);
            ctx.fill(x0, ly, x1, ly + 1, 0x33FFFFFF);
            if (t == activeTier) {
                int rx = (x0 + x1) / 2 - 2;
                ctx.fill(rx, ly - 6, rx + 5, ly, 0xFFF8F8FA);
                ctx.fill(rx, ly - 6, rx + 5, ly - 4, HypeUiTheme.accentWarn());
            }
        }

        HypeUiTheme.drawPixelTrophy(ctx, midX - 3, topY - 12, 0xFFD4A338, 0xFFF8F8FA);
        HypeUiTheme.drawPixelSparkles(ctx, midX - 24, topY - 18, 48, 20, now, 4, accent, 0xFFD4A338);
    }

    private void renderSkyRocket(DrawContext ctx, int height, int modeAccent, long now) {
        if (!rocketActive) return;
        long elapsed = now - rocketStartMs;
        if (elapsed > 480L) {
            rocketActive = false;
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, rocketTargetX, rocketTargetY, 22,
                new int[]{rocketAccent, modeAccent, HypeUiTheme.accentWarn(), 0xFFF8F8FA, 0xFF56AED4},
                28.0, 92.0, 72.0, 0.78, HypePixelParticles.Shape.STAR
            );
            return;
        }
        double p = elapsed / 480.0;
        int startY = height - 20;
        int ry = (int) Math.round(startY + (rocketTargetY - startY) * (1.0 - (1.0 - p) * (1.0 - p)));
        ctx.fill(rocketTargetX - 1, ry - 4, rocketTargetX + 2, ry + 2, 0xFFF8F8FA);
        ctx.fill(rocketTargetX - 1, ry + 2, rocketTargetX + 2, ry + 7, HypeUiTheme.accentWarn());
        ctx.fill(rocketTargetX, ry + 7, rocketTargetX + 1, ry + 13, HypeUiTheme.withAlpha(rocketAccent, 0.55f));
    }

    private static void renderForegroundSpecks(DrawContext ctx, int stageX, int stageW, int height, int fxPx, int modeIdx, int accent, long now) {
        int speckCol = HypeUiTheme.withAlpha(modeIdx == 1 ? 0xFFF49AC2 : accent, 0.36f);
        for (int i = 0; i < 8; i++) {
            int sx = stageX + (int) (((i * 89L + now / (28 + i * 3)) % Math.max(80, stageW))) + fxPx;
            int sy = height - 24 - (int) (((i * 53L + now / (24 + i * 2)) % Math.max(40, height - 48)));
            ctx.fill(sx, sy, sx + 2, sy + 2, speckCol);
        }
    }

    private void renderLeftAngledWing(DrawContext ctx, int width, int height, int spineRightX, int modeAccent) {
        if (spineRightX <= 12) return;
        int wingFill = HypeUiTheme.withAlpha(darkenRgb(HypeUiTheme.bg(), 0.70f), 0.90f);
        int borderCol = HypeUiTheme.withAlpha(modeAccent, 0.88f);

        int topEdge = Math.min(width - 20, spineRightX + 18);
        int botEdge = Math.min(width - 20, spineRightX + 2);
        int bandStep = 16;
        for (int y = 0; y < height; y += bandStep) {
            int y1 = Math.min(height, y + bandStep);
            float frac = y / Math.max(1f, (float) height);
            int edgeX = Math.round(topEdge + (botEdge - topEdge) * frac);
            ctx.fill(0, y, edgeX, y1, wingFill);
            ctx.fill(edgeX - 2, y, edgeX, y1, borderCol);
            ctx.fill(edgeX - 3, y, edgeX - 2, y1, 0x44000000);
        }

        // Crisp left-rail architectural ticks (6 quads instead of ~200 dot matrix quads)
        int tickCol = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.50f);
        int tickStep = Math.max(36, height / 6);
        for (int ty = 24; ty < height - 24; ty += tickStep) {
            ctx.fill(4, ty, 8, ty + 1, tickCol);
        }
        ctx.fill(0, 0, 3, height, modeAccent);
    }

    private void renderCameraCropMarks(DrawContext ctx, int width, int height, int spineRightX, int modeAccent) {
        int markCol = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.90f);
        int accentDot = HypeUiTheme.withAlpha(modeAccent, 0.85f);
        ctx.fill(width - 22, 6, width - 8, 7, markCol);
        ctx.fill(width - 9, 6, width - 8, 20, markCol);
        ctx.fill(width - 11, 8, width - 10, 9, accentDot);
        ctx.fill(width - 22, height - 20, width - 8, height - 19, markCol);
        ctx.fill(width - 9, height - 34, width - 8, height - 19, markCol);

        if (width >= 600 && spineRightX < width - 220) {
            ctx.fill(spineRightX + 26, 12, spineRightX + 28, 14, accentDot);
        }
    }

    private static int darkenRgb(int argb, float factor) {
        int r = Math.max(0, Math.min(255, Math.round(((argb >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((argb >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((argb & 0xFF) * factor)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int mixRgb(int colA, int colB, float tB) {
        float tA = 1f - tB;
        int r = Math.min(255, Math.round(((colA >> 16) & 0xFF) * tA + ((colB >> 16) & 0xFF) * tB));
        int g = Math.min(255, Math.round(((colA >> 8) & 0xFF) * tA + ((colB >> 8) & 0xFF) * tB));
        int b = Math.min(255, Math.round((colA & 0xFF) * tA + (colB & 0xFF) * tB));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
