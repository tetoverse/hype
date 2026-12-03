package com.hype.client.ui;

import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Renders the player's actual Minecraft skin as a 2.5D pixel-art character
 * standing on a floating holographic octagonal pedestal on the Title Screen stage.
 * Features SLIM & WIDE arm UVs, 2.5D side-depth shading, cursor head tracking,
 * mode-reactive held props, 3D wrap-around hologram rings, and combo click-wave emotes.
 */
public final class HypeTitleAvatarStage {
    private static final String[] EMOTES_TR = {"HAZIR!", "hype!", "YAYIN ZAMANI!", "GG!"};
    private static final String[] EMOTES_EN = {"READY!", "hype!", "LIVE TIME!", "GG!"};

    private long bounceUntilMs = 0L;
    private long emoteUntilMs = 0L;
    private long lastClickMs = 0L;
    private int clickCombo = 0;
    private int emoteIndex = 0;

    private int lastBoxX = 0;
    private int lastBoxY = 0;
    private int lastBoxW = 0;
    private int lastBoxH = 0;

    private UUID cachedProfileId = null;
    private Supplier<SkinTextures> cachedSkinSupplier = null;

    public boolean isHovered(double mouseX, double mouseY) {
        return lastBoxW > 0 && lastBoxH > 0
            && mouseX >= lastBoxX && mouseX <= lastBoxX + lastBoxW
            && mouseY >= lastBoxY && mouseY <= lastBoxY + lastBoxH;
    }

    public boolean handleClick(double mouseX, double mouseY, long now, int modeAccent) {
        if (!isHovered(mouseX, mouseY)) return false;
        this.bounceUntilMs = now + 500L;
        this.emoteUntilMs = now + 1850L;
        this.clickCombo = (now - this.lastClickMs <= 3200L) ? (this.clickCombo + 1) : 1;
        this.lastClickMs = now;
        this.emoteIndex = (this.emoteIndex + 1) % EMOTES_TR.length;

        int ringX = lastBoxX + lastBoxW / 2;
        int ringY = lastBoxY + lastBoxH - 14;
        HypePixelParticles.spawnRadialRing(
            HypePixelParticles.CHANNEL_UI, ringX, ringY, 24, modeAccent, 12,
            new int[]{modeAccent, HypeUiTheme.accentWarn(), 0xFFF8F8FA}, 0.60
        );
        if (this.clickCombo >= 3) {
            HypePixelParticles.spawnBurst(
                HypePixelParticles.CHANNEL_UI, ringX, lastBoxY + 18, 12,
                new int[]{0xFFD4A338, modeAccent, 0xFFF8F8FA},
                20.0, 62.0, 44.0, 0.58, HypePixelParticles.Shape.STAR
            );
        }
        return true;
    }

    public void render(
        DrawContext ctx,
        TextRenderer tr,
        int centerX,
        int pedestalBaseY,
        int scale,
        int maxStageW,
        int modeIdx,
        int modeAccent,
        int mouseX,
        int mouseY,
        long now
    ) {
        if (ctx == null || scale <= 0) {
            this.lastBoxW = 0;
            this.lastBoxH = 0;
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        SkinTextures skin = null;
        String username = "Player";
        if (mc != null) {
            if (mc.getSession() != null && mc.getSession().getUsername() != null && !mc.getSession().getUsername().isBlank()) {
                username = mc.getSession().getUsername();
            }
            if (mc.getSkinProvider() != null && mc.getGameProfile() != null) {
                GameProfile profile = mc.getGameProfile();
                if (cachedSkinSupplier == null || !Objects.equals(cachedProfileId, profile.getId())) {
                    cachedProfileId = profile.getId();
                    cachedSkinSupplier = mc.getSkinProvider().getSkinTexturesSupplier(profile);
                }
                if (cachedSkinSupplier != null) {
                    skin = cachedSkinSupplier.get();
                }
            }
        }
        Identifier skinTex = skin != null ? skin.texture() : null;
        boolean slim = skin != null && skin.model() == SkinTextures.Model.SLIM;

        int figH = 32 * scale;
        int pedW = Math.max(46, 19 * scale + 10);
        int pedH = Math.max(10, 4 * scale + 4);
        int pedX = centerX - pedW / 2;
        int pedY = pedestalBaseY - pedH;

        this.lastBoxX = pedX - 8;
        this.lastBoxY = pedY - figH - 18;
        this.lastBoxW = pedW + 16;
        this.lastBoxH = figH + pedH + 22;

        boolean hov = isHovered(mouseX, mouseY);
        LiveSessionState live = LiveService.get().getState();
        boolean isLive = live.getStatus() == LiveSessionState.ConnectionStatus.CONNECTED;
        int rimAccent = isLive ? HypeUiTheme.accentPositive() : modeAccent;

        // Subtle holographic projection shimmer pillars (intensify on hover or LIVE)
        float beamAlpha = (hov || isLive) ? 0.24f : 0.13f;
        ctx.fill(pedX + 5, pedY - figH + 6, pedX + 6, pedY - 2, HypeUiTheme.withAlpha(rimAccent, beamAlpha));
        ctx.fill(pedX + pedW - 6, pedY - figH + 6, pedX + pedW - 5, pedY - 2, HypeUiTheme.withAlpha(rimAccent, beamAlpha));

        // 3D wrap-around hologram back arc (drawn BEHIND player legs)
        int orbitRx = pedW / 2 + 8;
        int orbitY = pedY - 6 * scale;
        double orbitAngle = (now / 900.0);
        ctx.fill(centerX - orbitRx, orbitY - 1, centerX + orbitRx, orbitY, HypeUiTheme.withAlpha(rimAccent, 0.26f));
        if (Math.sin(orbitAngle) < 0) {
            int orbX = centerX + (int) Math.round(Math.cos(orbitAngle) * orbitRx);
            ctx.fill(orbX - 1, orbitY - 2, orbX + 2, orbitY + 1, HypeUiTheme.accentWarn());
        }

        // Floating octagonal holographic pedestal
        HypeUiTheme.drawChamferedRect(ctx, pedX + 2, pedY + 3, pedW - 4, pedH, 3, 0x8805060A);
        HypeUiTheme.drawChamferedRect(ctx, pedX, pedY, pedW, pedH, 3, hov ? 0xFF1A1E2A : 0xFF13151E);
        HypeUiTheme.drawChamferedBorder(ctx, pedX, pedY, pedW, pedH, 3, hov ? HypeUiTheme.textPrimary() : rimAccent);
        ctx.fill(pedX + 4, pedY + 1, pedX + pedW - 4, pedY + 2, HypeUiTheme.withAlpha(rimAccent, 0.58f));
        int scanX = pedX + 4 + (int) ((now / 30L) % Math.max(8, pedW - 14));
        ctx.fill(scanX, pedY + pedH / 2, Math.min(pedX + pedW - 4, scanX + 7), pedY + pedH / 2 + 1, HypeUiTheme.accentWarn());

        // Jump bounce + right-arm wave + idle breathing bob
        int jumpOffset = 0;
        int waveRaise = 0;
        if (bounceUntilMs > now) {
            double p = 1.0 - (bounceUntilMs - now) / 500.0;
            jumpOffset = (int) Math.round(Math.sin(p * Math.PI) * (5 * scale + 5));
            waveRaise = (int) Math.round(Math.sin(p * Math.PI) * (3 * scale + 2));
        }
        int idleBob = (int) Math.round(Math.sin(now / 520.0) * 1.2);
        int feetY = pedY + 1 - jumpOffset;
        int armW = (slim ? 3 : 4) * scale;
        int bodyW = 8 * scale;
        int depthW = Math.max(1, scale);

        // Ground shadow on pedestal surface
        int shadowHalf = Math.max(4, (bodyW / 2 + 2) - jumpOffset / 3);
        ctx.fill(centerX - shadowHalf, pedY + 1, centerX + shadowHalf, pedY + 3, 0x99040407);

        if (skinTex != null) {
            int legW = 4 * scale;
            int legH = 12 * scale;
            int legTopY = feetY - legH;
            int torsoH = 12 * scale;
            int torsoTopY = legTopY - torsoH + idleBob;
            int headSize = 8 * scale;
            int headTopY = torsoTopY - headSize;

            int lookX = Math.max(-2, Math.min(2, Math.round((mouseX - centerX) / 85.0f)));
            int lookY = Math.max(-1, Math.min(1, Math.round((mouseY - (headTopY + headSize / 2)) / 95.0f)));
            int armSwing = (int) Math.round(Math.sin(now / 640.0) * 1.2);

            // Batch all 12 skin body-part texture draws under a single GL blend state
            int rLegX = centerX - legW;
            int lLegX = centerX;
            int armUvW = slim ? 3 : 4;
            int rArmX = centerX - bodyW / 2 - armW;
            int lArmX = centerX + bodyW / 2;
            int rArmY = torsoTopY + armSwing - waveRaise;
            int lArmY = torsoTopY - armSwing;
            int torsoX = centerX - bodyW / 2;
            int hx = centerX - headSize / 2 + lookX;
            int hy = headTopY + lookY;
            final Identifier fSkin = skinTex;
            HypeUiTheme.withAlphaBlend(() -> {
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, rLegX, legTopY, legW, legH, 4, 20, 4, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, rLegX, legTopY, legW, legH, 4, 36, 4, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, lLegX, legTopY, legW, legH, 20, 52, 4, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, lLegX, legTopY, legW, legH, 4, 52, 4, 12, 64, 64);

                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, rArmX, rArmY, armW, torsoH, 44, 20, armUvW, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, rArmX, rArmY, armW, torsoH, 44, 36, armUvW, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, lArmX, lArmY, armW, torsoH, 36, 52, armUvW, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, lArmX, lArmY, armW, torsoH, 52, 52, armUvW, 12, 64, 64);

                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, torsoX, torsoTopY, bodyW, torsoH, 20, 20, 8, 12, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, torsoX, torsoTopY, bodyW, torsoH, 20, 36, 8, 12, 64, 64);

                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, hx, hy, headSize, headSize, 8, 8, 8, 8, 64, 64);
                HypeUiTheme.drawTextureRegionUnblended(ctx, fSkin, hx - 1, hy - 1, headSize + 2, headSize + 2, 40, 8, 8, 8, 64, 64);
            });

            // 2.5D side-depth shading & left rim highlights
            ctx.fill(lLegX + legW, legTopY + 1, lLegX + legW + depthW, feetY, 0x5506070B);
            ctx.fill(rArmX, rArmY, rArmX + 1, rArmY + torsoH, 0x26FFFFFF);
            ctx.fill(lArmX + armW, lArmY + 1, lArmX + armW + depthW, lArmY + torsoH, 0x5506070B);
            ctx.fill(torsoX, torsoTopY, torsoX + 1, torsoTopY + torsoH, 0x20FFFFFF);
            ctx.fill(hx + headSize + 1, hy, hx + headSize + 1 + depthW, hy + headSize + 1, 0x6205060A);
            ctx.fill(hx - 1, hy - 1, hx, hy + headSize, 0x28FFFFFF);

            // Mode-reactive animated held prop in viewer-left (character's right hand)
            renderHeldModeProp(ctx, rArmX - 2, rArmY + torsoH - 2 * scale, scale, modeIdx, modeAccent, now);

            // Admin crown or Pro star sparkles (crown stays centered above cursor-tracking head)
            if (LicenseManager.isAdmin()) {
                int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
                HypeUiTheme.drawPixelCrown(ctx, hx + headSize / 2 - 3, hy - 8 + crownBob, 0xFFD4A338, 0xFFF8F8FA);
            } else {
                HypeUiTheme.drawPixelSparkles(ctx, hx - 6, hy - 6, headSize + 12, 10, now, 2, rimAccent, 0xFFD4A338);
            }
        } else {
            int torsoX = centerX - bodyW / 2;
            ctx.fill(torsoX, feetY - 22 * scale, torsoX + bodyW, feetY, 0xFF2B2E3C);
            HypeUiTheme.drawBorder(ctx, torsoX, feetY - 22 * scale, bodyW, 22 * scale, rimAccent);
        }

        // 3D wrap-around hologram front arc (drawn IN FRONT of legs)
        ctx.fill(centerX - orbitRx, orbitY + 2, centerX + orbitRx, orbitY + 3, HypeUiTheme.withAlpha(rimAccent, 0.55f));
        if (Math.sin(orbitAngle) >= 0) {
            int orbX = centerX + (int) Math.round(Math.cos(orbitAngle) * orbitRx);
            ctx.fill(orbX - 1, orbitY + 1, orbX + 2, orbitY + 4, 0xFFF8F8FA);
        }

        // Click emote speech bubble above character (upgrades to Combo counter on repeat clicks!)
        if (emoteUntilMs > now && tr != null) {
            String[] pool = HypeText.isTurkish() ? EMOTES_TR : EMOTES_EN;
            String emote = clickCombo >= 3
                ? ("COMBO x" + clickCombo + "!")
                : pool[emoteIndex % pool.length];
            int ew = tr.getWidth(emote) + 12;
            int ex = centerX - ew / 2;
            int ey = Math.max(6, pedY - figH - jumpOffset - 22);
            HypeUiTheme.drawChamferedRect(ctx, ex, ey, ew, 14, 2, 0xF012131B);
            HypeUiTheme.drawChamferedBorder(ctx, ex, ey, ew, 14, 2, clickCombo >= 3 ? 0xFFD4A338 : HypeUiTheme.accentWarn());
            ctx.drawText(tr, emote, ex + 6, ey + 3, HypeUiTheme.textPrimary(), false);
        }

        // Compact floating nameplate directly below pedestal, strictly clamped inside stage span
        if (tr != null) {
            boolean admin = LicenseManager.isAdmin();
            String rank = admin ? "ADMIN" : "PRO";
            int rankBg = admin ? 0xFF332614 : 0xFF1A202E;
            int rankBd = admin ? 0xFFD4A338 : rimAccent;
            int rankW = tr.getWidth(rank) + 10;
            int eqW = isLive ? 14 : 0;
            int maxPlateW = Math.max(76, maxStageW - 8);
            int maxNameW = Math.min(74, Math.max(18, maxPlateW - rankW - eqW - 18));
            String nameTrim = tr.getWidth(username) > maxNameW ? tr.trimToWidth(username, Math.max(8, maxNameW - 6)) + ".." : username;
            int nameW = tr.getWidth(nameTrim);
            int plateW = Math.min(maxPlateW, Math.max(pedW + 10, nameW + rankW + eqW + 20));
            int px = centerX - plateW / 2;
            int py = pedY + pedH + 4;
            HypeUiTheme.drawChamferedRect(ctx, px, py, plateW, 15, 2, 0xD80E1017);
            HypeUiTheme.drawChamferedBorder(ctx, px, py, plateW, 15, 2, hov ? HypeUiTheme.textPrimary() : HypeUiTheme.border());
            ctx.drawText(tr, nameTrim, px + 6, py + 4, HypeUiTheme.textPrimary(), false);
            int rx = px + 6 + nameW + 5;
            HypeUiTheme.drawHexPill(ctx, tr, rx, py + 2, rank, rankBg, rankBd, HypeUiTheme.textPrimary());
            if (isLive) {
                HypeUiTheme.drawPixelEqBars(ctx, rx + rankW + 3, py + 3, 8, now, 1, HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn());
            }
        }
    }

    private static void renderHeldModeProp(DrawContext ctx, int x, int y, int scale, int modeIdx, int accent, long now) {
        int size = Math.max(5, scale * 3);
        int bob = ((now / 340L) & 1L) == 0L ? 0 : -1;
        int py = y + bob - size / 2;
        if (modeIdx == 0) {
            // Held mini pixel TNT block + flashing fuse
            ctx.fill(x, py, x + size, py + size, 0xFFC94040);
            ctx.fill(x, py + size / 3, x + size, py + (size * 2) / 3, 0xFFF2F2F6);
            boolean spark = ((now / 120L) & 1L) == 0L;
            ctx.fill(x + size / 2, py - 2, x + size / 2 + 1, py, 0xFF9E9EA8);
            ctx.fill(x + size / 2 - 1, py - 3, x + size / 2 + 2, py - 2, spark ? 0xFFF8F8FA : HypeUiTheme.accentWarn());
        } else if (modeIdx == 1) {
            // Held glowing emerald slime orb
            HypeUiTheme.drawChamferedRect(ctx, x, py, size, size, 1, 0xFF3FA363);
            HypeUiTheme.drawChamferedBorder(ctx, x, py, size, size, 1, 0xFF88FF9A);
            ctx.fill(x + 1, py + 1, x + 3, py + 3, 0x88FFFFFF);
        } else {
            // Held golden spiral crystal trophy shard
            HypeUiTheme.drawChamferedRect(ctx, x, py, size, size, 1, 0xFFD4A338);
            HypeUiTheme.drawChamferedBorder(ctx, x, py, size, size, 1, accent);
            ctx.fill(x + size / 2 - 1, py + 1, x + size / 2 + 1, py + size - 1, 0xFFF8F8FA);
        }
    }
}
