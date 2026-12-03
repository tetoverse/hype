package com.hype.client.ui;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import net.minecraft.client.gui.DrawContext;

/**
 * Full-viewport 3-layer mouse-parallax pixel world renderer for HypeTitleScreen.
 * Renders stepped pixel-dithered skies, celestial orbs, sweeping stadium lights,
 * monumental interactive mode vistas (TNT Pit, Sky Parkour, Spiral Tower),
 * and the foreground angled stepped-diagonal navigation wing (zero gradients).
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

    public void onModeChanged(int accentColor) {
        this.modeFlashColor = accentColor;
        this.modeFlashUntilMs = System.currentTimeMillis() + 340L;
    }

    public void triggerStageClick(double mx, double my, int modeIdx, int accent) {
        long now = System.currentTimeMillis();
        this.interactiveX = (int) Math.round(mx);
        this.interactiveY = (int) Math.round(my);
        this.interactivePulseUntilMs = now + 750L;

        if (modeIdx == 0) {
            this.bonusTntStartMs = now;
            this.bonusTntX = this.interactiveX;
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, mx, my, 12,
                new int[]{accent, HypeUiTheme.accentWarn(), 0xFFF8F8FA, 0xFFC94040},
                24.0, 74.0, 88.0, 0.55, HypePixelParticles.Shape.SPARK
            );
        } else if (modeIdx == 1) {
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, mx, my, 14,
                new int[]{0xFFF49AC2, 0xFF56AED4, 0xFF5EE86A, 0xFFA86BF0},
                18.0, 62.0, -34.0, 0.72, HypePixelParticles.Shape.STAR
            );
        } else {
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI, mx, my, 28, accent, 12,
                new int[]{accent, 0xFF56AED4, 0xFFD4A338}, 0.62
            );
        }
    }

    public void render(
        DrawContext ctx,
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

        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.StudioSkyMood skyMood = cfg.system.studioSkyMood != null
            ? cfg.system.studioSkyMood
            : HypeConfig.StudioSkyMood.STUDIO_DAY;

        // === PLANE 0: STEPPED PIXEL-DITHER SKY, STARFIELD & CELESTIAL ORB ===
        renderPixelSky(ctx, width, height, modeIdx, skyMood);
        renderStarfieldAndOrb(ctx, width, height, spineRightX, skyPx, skyPy, modeIdx, modeAccent, skyMood, now);
        renderDistantHorizon(ctx, width, height, Math.round(-smoothParX * 8f), Math.round(-smoothParY * 5f), modeIdx, modeAccent);

        // === PLANE 1: MONUMENTAL MODE STAGE (CENTER-RIGHT OPEN VISTA) ===
        int stageStartX = Math.min(width - 40, Math.max(0, spineRightX - 10));
        int stageW = Math.max(80, width - stageStartX);
        switch (modeIdx) {
            case 1 -> renderSkyArchipelago(ctx, stageStartX, stageW, height, worldPx, worldPy, now);
            case 2 -> renderSpiralMegatower(ctx, stageStartX, stageW, height, worldPx, worldPy, modeAccent, now);
            default -> renderBroadcastStadium(ctx, stageStartX, stageW, height, worldPx, worldPy, cfg.pit.stadiumTheme, modeAccent, now);
        }

        // Brief tactile flash pulse on mode switch
        if (modeFlashUntilMs > now) {
            float t = (modeFlashUntilMs - now) / 340f;
            int flashCol = HypeUiTheme.withAlpha(modeFlashColor, 0.14f * t);
            ctx.fill(stageStartX, 0, width, height, flashCol);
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

    private void renderPixelSky(DrawContext ctx, int width, int height, int modeIdx, HypeConfig.StudioSkyMood mood) {
        int themeBg = HypeUiTheme.bg();
        int top = switch (modeIdx) {
            case 1 -> mixRgb(darkenRgb(themeBg, 0.56f), 0xFF0E162B, 0.55f);
            case 2 -> mixRgb(darkenRgb(themeBg, 0.54f), 0xFF0D1D1E, 0.55f);
            default -> mixRgb(darkenRgb(themeBg, 0.55f), 0xFF1A0E16, 0.45f);
        };
        int mid1 = switch (modeIdx) {
            case 1 -> mixRgb(darkenRgb(themeBg, 0.78f), 0xFF1A2644, 0.50f);
            case 2 -> mixRgb(darkenRgb(themeBg, 0.76f), 0xFF142A2C, 0.50f);
            default -> mixRgb(darkenRgb(themeBg, 0.78f), 0xFF28151D, 0.44f);
        };
        int mid2 = switch (modeIdx) {
            case 1 -> mixRgb(themeBg, 0xFF2B2A48, 0.46f);
            case 2 -> mixRgb(themeBg, 0xFF1A3434, 0.45f);
            default -> mixRgb(themeBg, 0xFF331B24, 0.38f);
        };
        int horizon = switch (mood) {
            case GOLDEN_HOUR -> mixRgb(mid2, 0xFF4A2E1C, 0.55f);
            case OBSIDIAN_NIGHT -> darkenRgb(mid2, 0.72f);
            default -> switch (modeIdx) {
                case 1 -> mixRgb(mid2, 0xFF3F2B46, 0.42f);
                case 2 -> mixRgb(mid2, 0xFF213C38, 0.42f);
                default -> mixRgb(mid2, 0xFF3C2029, 0.40f);
            };
        };
        HypeUiTheme.drawPixelSkyBands(ctx, 0, 0, width, height, new int[]{top, mid1, mid2, horizon});
    }

    private void renderStarfieldAndOrb(
        DrawContext ctx,
        int width,
        int height,
        int spineRightX,
        int px,
        int py,
        int modeIdx,
        int modeAccent,
        HypeConfig.StudioSkyMood mood,
        long now
    ) {
        int skyH = Math.max(60, (int) (height * 0.66f));
        // Deterministic twinkling pixel stars across the full sky
        for (int i = 0; i < 42; i++) {
            int hash1 = (i * 197 + 53) & 0x3FF;
            int hash2 = (i * 313 + 97) & 0x3FF;
            int sx = ((hash1 * width) >> 10) + px;
            int sy = ((hash2 * skyH) >> 10) + py;
            if (sx < 4 || sx >= width - 4 || sy < 4 || sy >= skyH) continue;

            double tw = 0.45 + 0.55 * Math.sin(now / (420.0 + (i % 5) * 140.0) + i * 1.9);
            int baseStar = (i % 7 == 0) ? modeAccent : ((i % 4 == 0) ? 0xFFD9E4F5 : 0xFFA6AFC4);
            int col = HypeUiTheme.withAlpha(baseStar, (float) (0.30 + tw * 0.65));
            ctx.fill(sx, sy, sx + 1, sy + 1, col);
            if ((i % 6 == 0) && tw > 0.84) {
                int arm = HypeUiTheme.withAlpha(baseStar, 0.45f);
                ctx.fill(sx - 1, sy, sx, sy + 1, arm);
                ctx.fill(sx + 1, sy, sx + 2, sy + 1, arm);
                ctx.fill(sx, sy - 1, sx + 1, sy, arm);
                ctx.fill(sx, sy + 1, sx + 1, sy + 2, arm);
            }
        }

        // Crisp pixel celestial orb positioned in the open upper-right sky
        int openLeft = Math.min(width - 60, spineRightX + 24);
        int orbX = openLeft + Math.round((width - openLeft) * 0.72f) + px;
        int orbY = Math.max(28, Math.round(height * 0.19f)) + py;
        int radius = width >= 640 ? 18 : 13;
        if (orbX - radius > spineRightX - 8 && orbY + radius < height - 50) {
            int orbCore = switch (mood) {
                case GOLDEN_HOUR -> 0xFFE9A84C;
                case OBSIDIAN_NIGHT -> 0xFFD8E4FF;
                default -> modeIdx == 1 ? 0xFFF49AC2 : (modeIdx == 2 ? 0xFF7BE8AD : 0xFFE96B6B);
            };
            // Stepped octagonal outer pixel halo rings (zero gradients)
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius - 8, orbY - radius - 8, (radius + 8) * 2, (radius + 8) * 2, 6,
                HypeUiTheme.withAlpha(orbCore, 0.08f));
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius - 4, orbY - radius - 4, (radius + 4) * 2, (radius + 4) * 2, 5,
                HypeUiTheme.withAlpha(orbCore, 0.16f));
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius, orbY - radius, radius * 2, radius * 2, 4,
                HypeUiTheme.withAlpha(orbCore, 0.92f));
            // Inner crescent shadow or highlight facet for crisp pixel craft
            int innerCut = Math.max(2, radius / 3);
            HypeUiTheme.drawChamferedRect(ctx, orbX - radius + 3, orbY - radius + 3, radius - 2, radius - 2, 2,
                0x36FFFFFF);
            if (mood != HypeConfig.StudioSkyMood.GOLDEN_HOUR) {
                ctx.fill(orbX + innerCut - 2, orbY - radius + 4, orbX + radius - 3, orbY + radius - 4, 0x1E0A0A12);
            }
        }
    }

    private void renderDistantHorizon(DrawContext ctx, int width, int height, int px, int py, int modeIdx, int modeAccent) {
        int horizonBase = Math.round(height * 0.72f) + py;
        int ridgeCol = HypeUiTheme.withAlpha(darkenRgb(HypeUiTheme.bg(), 0.44f), 0.88f);
        int ridgeRim = HypeUiTheme.withAlpha(modeAccent, 0.22f);

        int colW = 14;
        for (int x = -colW; x < width + colW; x += colW) {
            int idx = Math.floorDiv(x - px, colW);
            int stepH = 12 + ((Math.abs(idx * 37 + modeIdx * 19) % 5) * 7);
            int topY = Math.min(height - 16, Math.max(horizonBase - stepH, height / 2));
            ctx.fill(x + px, topY, x + px + colW + 1, height, ridgeCol);
            ctx.fill(x + px, topY, x + px + colW + 1, topY + 1, ridgeRim);
        }
    }

    private void renderBroadcastStadium(
        DrawContext ctx,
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
        int pitW = Math.min(180, Math.max(76, Math.round(stageW * 0.34f)));
        int pitH = Math.min(130, Math.max(58, Math.round(height * 0.30f)));
        int pitX = centerX - pitW / 2;
        int pitY = height - pitH - 22 + py;

        // Flanking steel truss stadium light towers with stepped diagonal searchlight beams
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
        // Glowing rim LEDs along upper pit lips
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

        // Dropping giant crisp pixel TNT sequence (cycling Normal / Fast Gold / Mega)
        long loopMs = 2600L;
        int variant = (int) ((now / loopMs) % 3L);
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
            double p = (cycle - 1950L) / 650.0;
            int rad = (int) Math.round(8 + p * 34);
            int shockCol = HypeUiTheme.withAlpha(p < 0.4 ? 0xFFF8F8FA : modeAccent, (float) (1.0 - p * 0.75));
            HypeUiTheme.drawChamferedBorder(ctx, tntCx - rad, landY + 4 - rad / 2, rad * 2, rad, 3, shockCol);
            ctx.fill(tntCx - rad / 2, landY - rad / 3, tntCx - rad / 2 + 3, landY - rad / 3 + 3, HypeUiTheme.accentWarn());
            ctx.fill(tntCx + rad / 2 - 3, landY - rad / 3, tntCx + rad / 2, landY - rad / 3 + 3, modeAccent);
        }

        // Interactive bonus click-TNT if triggered recently
        if (bonusTntStartMs > 0 && now - bonusTntStartMs < 1100L) {
            double p = (now - bonusTntStartMs) / 1100.0;
            int bx = Math.max(pitX + 12, Math.min(pitX + pitW - 22, bonusTntX));
            if (p < 0.65) {
                double f = p / 0.65;
                int by = (int) Math.round(startDropY + (landY - startDropY) * (f * f));
                drawCrispTnt(ctx, bx - 5, by, 10, 1, ((now / 90L) & 1L) == 0L);
            } else {
                int r = (int) Math.round(((p - 0.65) / 0.35) * 26);
                HypeUiTheme.drawChamferedBorder(ctx, bx - r, landY - r / 2, r * 2, r, 2, HypeUiTheme.accentWarn());
            }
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

            // #2 Silver
            ctx.fill(podX, baseY - h2, podX + colW, baseY, 0xFF222630);
            HypeUiTheme.drawBorder(ctx, podX, baseY - h2, colW, h2, 0xFFB8BEC8);
            // #1 Gold + animated pixel crown + twin studio flames
            int p1x = podX + colW + 4;
            ctx.fill(p1x, baseY - h1, p1x + colW, baseY, 0xFF2B2214);
            HypeUiTheme.drawBorder(ctx, p1x, baseY - h1, colW, h1, 0xFFD4A338);
            int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
            HypeUiTheme.drawPixelCrown(ctx, p1x + colW / 2 - 3, baseY - h1 - 10 + crownBob, 0xFFD4A338, 0xFFF8F8FA);
            HypeUiTheme.drawPixelFlame(ctx, podX + 2, baseY - h2 - 8, now, HypeUiTheme.accentLive(), HypeUiTheme.accentWarn());
            // #3 Bronze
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
        // Top lamp pod
        HypeUiTheme.drawChamferedRect(ctx, x - 2, topY - 4, 12, 8, 1, 0xFF191B24);
        HypeUiTheme.drawChamferedBorder(ctx, x - 2, topY - 4, 12, 8, 1, wallCol);
        ctx.fill(x, topY - 2, x + 8, topY + 2, ((now / 360L) & 1L) == 0L ? accent : HypeUiTheme.accentWarn());

        // Sweeping stepped diagonal pixel spotlight beam
        double sweep = Math.sin(now / 1400.0 + (aimRight ? 0.0 : 2.1));
        int dir = aimRight ? 1 : -1;
        int beamLen = 58;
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

        // 4 Floating Biome Islands (Sakura, Quartz Waterfall, Emerald Slime, Celestial Crystal)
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
                // Mini pixel sakura tree + drifting pink petals
                int tx = ix + 8;
                ctx.fill(tx, iy - 12, tx + 3, iy, 0xFF5A3B2E);
                ctx.fill(tx - 5, iy - 18, tx + 8, iy - 11, 0xFFF49AC2);
                ctx.fill(tx - 3, iy - 21, tx + 6, iy - 18, 0xFFFFBCD9);
                int pDrop = (int) ((now / 45L) % 16L);
                ctx.fill(tx + 9, iy - 10 + pDrop, tx + 11, iy - 8 + pDrop, 0x88F49AC2);
            } else if (i == 1) {
                // Cascading pixel waterfall droplets from Quartz island
                int wfX = ix + iw - 8;
                for (int w = 0; w < 4; w++) {
                    int wy = iy + 6 + (int) (((now / 28L + w * 14L) % 44L));
                    ctx.fill(wfX, wy, wfX + 3, wy + 5, 0x8856AED4);
                }
            } else if (i == 2) {
                // Slime bounce pad
                ctx.fill(ix + iw / 2 - 6, iy - 3, ix + iw / 2 + 6, iy, 0xFF5EE86A);
                ctx.fill(ix + iw / 2 - 4, iy - 4, ix + iw / 2 + 4, iy - 3, 0xFFA2FFAA);
            } else if (i == 3) {
                // Rotating gold checkpoint crystal above Celestial citadel
                int bobC = ((now / 360L) & 1L) == 0L ? 0 : -2;
                int crY = iy - 16 + bobC;
                ctx.fill(cxArr[3], crY - 4, cxArr[3] + 2, crY + 5, 0xFFD4A338);
                ctx.fill(cxArr[3] - 4, crY, cxArr[3] + 5, crY + 2, 0xFFD4A338);
                ctx.fill(cxArr[3], crY, cxArr[3] + 2, crY + 2, 0xFFF8F8FA);
            }
        }

        // Animated pixel parkour runner hopping across all 4 islands with motion trail
        double cycle = (now % 3400L) / 3400.0;
        double scaled = cycle * (count - 1);
        int seg = Math.min(count - 2, (int) scaled);
        double frac = scaled - seg;
        int rx = (int) Math.round(cxArr[seg] + (cxArr[seg + 1] - cxArr[seg]) * frac);
        double peak = seg == 2 ? 28.0 : 18.0;
        double arc = Math.sin(frac * Math.PI) * peak;
        int ry = (int) Math.round(cyArr[seg] + (cyArr[seg + 1] - cyArr[seg]) * frac - arc) - 6;

        // Motion trail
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

        // Flanking vertical beacon rails
        ctx.fill(midX - towerW - 14, topY + 20, midX - towerW - 12, botY, HypeUiTheme.withAlpha(accent, 0.24f));
        ctx.fill(midX + towerW + 12, topY + 20, midX + towerW + 14, botY, HypeUiTheme.withAlpha(accent, 0.24f));

        // Central obsidian megastructure pillar
        ctx.fill(midX - towerW / 2, topY, midX + towerW / 2, botY, 0xFF151620);
        HypeUiTheme.drawBorder(ctx, midX - towerW / 2, topY, towerW, Math.max(20, botY - topY), 0xFF2E3244);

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

        // Summit trophy + sparkles
        HypeUiTheme.drawPixelTrophy(ctx, midX - 3, topY - 12, 0xFFD4A338, 0xFFF8F8FA);
        HypeUiTheme.drawPixelSparkles(ctx, midX - 24, topY - 18, 48, 20, now, 4, accent, 0xFFD4A338);
    }

    private void renderLeftAngledWing(DrawContext ctx, int width, int height, int spineRightX, int modeAccent) {
        if (spineRightX <= 12) return;
        int wingFill = HypeUiTheme.withAlpha(darkenRgb(HypeUiTheme.bg(), 0.70f), 0.90f);
        int wingDot = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.28f);

        // Stepped diagonal polygon edge: wider at top (spineRightX + 18), tapering smoothly downward (spineRightX + 4)
        int topEdge = Math.min(width - 20, spineRightX + 18);
        int botEdge = Math.min(width - 20, spineRightX + 2);
        int bandStep = 8;
        for (int y = 0; y < height; y += bandStep) {
            int y1 = Math.min(height, y + bandStep);
            float frac = y / Math.max(1f, (float) height);
            int edgeX = Math.round(topEdge + (botEdge - topEdge) * frac);
            ctx.fill(0, y, edgeX, y1, wingFill);
            // Crisp 2px glowing mode-colored stepped diagonal trim along the right contour
            ctx.fill(edgeX - 2, y, edgeX, y1, HypeUiTheme.withAlpha(modeAccent, 0.88f));
            ctx.fill(edgeX - 3, y, edgeX - 2, y1, 0x44000000);
        }

        // Subtle internal architectural micro-dots
        for (int gx = 20; gx < botEdge - 10; gx += 24) {
            for (int gy = 20; gy < height - 24; gy += 24) {
                ctx.fill(gx, gy, gx + 1, gy + 1, wingDot);
            }
        }

        // Solid 3px vertical left brand accent rail
        ctx.fill(0, 0, 3, height, modeAccent);
    }

    private void renderCameraCropMarks(DrawContext ctx, int width, int height, int spineRightX, int modeAccent) {
        int markCol = HypeUiTheme.withAlpha(HypeUiTheme.border(), 0.90f);
        int accentDot = HypeUiTheme.withAlpha(modeAccent, 0.85f);
        // Top-right corner L-bracket
        ctx.fill(width - 22, 6, width - 8, 7, markCol);
        ctx.fill(width - 9, 6, width - 8, 20, markCol);
        ctx.fill(width - 11, 8, width - 10, 9, accentDot);
        // Bottom-right corner L-bracket above ticker
        ctx.fill(width - 22, height - 20, width - 8, height - 19, markCol);
        ctx.fill(width - 9, height - 34, width - 8, height - 19, markCol);

        // Subtle open-stage hint tag in top center-right when wide enough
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
