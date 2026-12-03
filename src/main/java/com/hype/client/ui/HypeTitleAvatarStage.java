package com.hype.client.ui;

import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;

/**
 * Renders the player's actual Minecraft skin as a crisp 2.5D pixel-art character
 * standing on a floating holographic octagonal pedestal on the Title Screen stage.
 * Supports SLIM & WIDE arm UVs, cursor head tracking, click-jump emotes, and nameplate tags.
 */
public final class HypeTitleAvatarStage {
    private static final String[] EMOTES_TR = {"HAZIR!", "hype!", "YAYIN ZAMANI!", "GG!"};
    private static final String[] EMOTES_EN = {"READY!", "hype!", "LIVE TIME!", "GG!"};

    private long bounceUntilMs = 0L;
    private long emoteUntilMs = 0L;
    private int emoteIndex = 0;

    private int lastBoxX = 0;
    private int lastBoxY = 0;
    private int lastBoxW = 0;
    private int lastBoxH = 0;

    public boolean isHovered(double mouseX, double mouseY) {
        return lastBoxW > 0 && lastBoxH > 0
            && mouseX >= lastBoxX && mouseX <= lastBoxX + lastBoxW
            && mouseY >= lastBoxY && mouseY <= lastBoxY + lastBoxH;
    }

    public boolean handleClick(double mouseX, double mouseY, long now, int modeAccent) {
        if (!isHovered(mouseX, mouseY)) return false;
        this.bounceUntilMs = now + 480L;
        this.emoteUntilMs = now + 1700L;
        this.emoteIndex = (this.emoteIndex + 1) % EMOTES_TR.length;
        int ringX = lastBoxX + lastBoxW / 2;
        int ringY = lastBoxY + lastBoxH - 14;
        HypePixelParticles.spawnRadialRing(
            HypePixelParticles.CHANNEL_UI, ringX, ringY, 22, modeAccent, 12,
            new int[]{modeAccent, HypeUiTheme.accentWarn(), 0xFFF8F8FA}, 0.58
        );
        return true;
    }

    public void render(
        DrawContext ctx,
        TextRenderer tr,
        int centerX,
        int pedestalBaseY,
        int scale,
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
                skin = mc.getSkinProvider().getSkinTextures(mc.getGameProfile());
            }
        }
        Identifier skinTex = skin != null ? skin.texture() : null;
        boolean slim = skin != null && skin.model() == SkinTextures.Model.SLIM;

        // Character metrics at integer pixel scale
        int figH = 32 * scale;
        int pedW = Math.max(44, 18 * scale + 10);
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

        // Faint holographic upward light ticks behind figure
        ctx.fill(pedX + 6, pedY - figH + 6, pedX + 7, pedY - 2, HypeUiTheme.withAlpha(rimAccent, 0.16f));
        ctx.fill(pedX + pedW - 7, pedY - figH + 6, pedX + pedW - 6, pedY - 2, HypeUiTheme.withAlpha(rimAccent, 0.16f));

        // Floating octagonal holographic pedestal
        HypeUiTheme.drawChamferedRect(ctx, pedX + 2, pedY + 3, pedW - 4, pedH, 3, 0x8805060A);
        HypeUiTheme.drawChamferedRect(ctx, pedX, pedY, pedW, pedH, 3, hov ? 0xFF1A1E2A : 0xFF13151E);
        HypeUiTheme.drawChamferedBorder(ctx, pedX, pedY, pedW, pedH, 3, hov ? HypeUiTheme.textPrimary() : rimAccent);
        ctx.fill(pedX + 4, pedY + 1, pedX + pedW - 4, pedY + 2, HypeUiTheme.withAlpha(rimAccent, 0.55f));
        // Animated horizontal scanline sweep across pedestal face
        int scanX = pedX + 4 + (int) ((now / 32L) % Math.max(8, pedW - 14));
        ctx.fill(scanX, pedY + pedH / 2, Math.min(pedX + pedW - 4, scanX + 6), pedY + pedH / 2 + 1, HypeUiTheme.accentWarn());

        // Jump bounce + gentle idle breathing bob
        int jumpOffset = 0;
        if (bounceUntilMs > now) {
            double p = 1.0 - (bounceUntilMs - now) / 480.0;
            jumpOffset = (int) Math.round(Math.sin(p * Math.PI) * (5 * scale + 4));
        }
        int idleBob = (int) Math.round(Math.sin(now / 520.0) * 1.2);
        int feetY = pedY + 1 - jumpOffset;
        int armW = (slim ? 3 : 4) * scale;
        int bodyW = 8 * scale;

        // Ground shadow on pedestal surface (shrinks slightly while jumping)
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

            // Head cursor tracking (+-2px)
            int lookX = Math.max(-2, Math.min(2, Math.round((mouseX - centerX) / 85.0f)));
            int lookY = Math.max(-1, Math.min(1, Math.round((mouseY - (headTopY + headSize / 2)) / 95.0f)));
            int armSwing = (int) Math.round(Math.sin(now / 640.0) * 1.2);

            // Legs
            int rLegX = centerX - legW;
            int lLegX = centerX;
            HypeUiTheme.drawTextureRegion(ctx, skinTex, rLegX, legTopY, legW, legH, 4, 20, 4, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, rLegX, legTopY, legW, legH, 4, 36, 4, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, lLegX, legTopY, legW, legH, 20, 52, 4, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, lLegX, legTopY, legW, legH, 4, 52, 4, 12, 64, 64);

            // Arms
            int armUvW = slim ? 3 : 4;
            int rArmX = centerX - bodyW / 2 - armW;
            int lArmX = centerX + bodyW / 2;
            HypeUiTheme.drawTextureRegion(ctx, skinTex, rArmX, torsoTopY + armSwing, armW, torsoH, 44, 20, armUvW, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, rArmX, torsoTopY + armSwing, armW, torsoH, 44, 36, armUvW, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, lArmX, torsoTopY - armSwing, armW, torsoH, 36, 52, armUvW, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, lArmX, torsoTopY - armSwing, armW, torsoH, 52, 52, armUvW, 12, 64, 64);

            // Torso + Jacket overlay
            int torsoX = centerX - bodyW / 2;
            HypeUiTheme.drawTextureRegion(ctx, skinTex, torsoX, torsoTopY, bodyW, torsoH, 20, 20, 8, 12, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, torsoX, torsoTopY, bodyW, torsoH, 20, 36, 8, 12, 64, 64);

            // Head + Hat overlay with subtle cursor-tracking offset
            int hx = centerX - headSize / 2 + lookX;
            int hy = headTopY + lookY;
            HypeUiTheme.drawTextureRegion(ctx, skinTex, hx, hy, headSize, headSize, 8, 8, 8, 8, 64, 64);
            HypeUiTheme.drawTextureRegion(ctx, skinTex, hx - 1, hy - 1, headSize + 2, headSize + 2, 40, 8, 8, 8, 64, 64);

            // Crown for Admin or sparkle glint for Pro
            if (LicenseManager.isAdmin()) {
                int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
                HypeUiTheme.drawPixelCrown(ctx, centerX - 3, hy - 8 + crownBob, 0xFFD4A338, 0xFFF8F8FA);
            } else {
                HypeUiTheme.drawPixelSparkles(ctx, hx - 6, hy - 6, headSize + 12, 10, now, 2, rimAccent, 0xFFD4A338);
            }
        } else {
            // Headless-safe fallback silhouette if SkinProvider isn't ready
            int torsoX = centerX - bodyW / 2;
            ctx.fill(torsoX, feetY - 22 * scale, torsoX + bodyW, feetY, 0xFF2B2E3C);
            HypeUiTheme.drawBorder(ctx, torsoX, feetY - 22 * scale, bodyW, 22 * scale, rimAccent);
        }

        // Click emote speech bubble above character
        if (emoteUntilMs > now && tr != null) {
            String[] pool = HypeText.isTurkish() ? EMOTES_TR : EMOTES_EN;
            String emote = pool[emoteIndex % pool.length];
            int ew = tr.getWidth(emote) + 12;
            int ex = centerX - ew / 2;
            int ey = pedY - figH - jumpOffset - 22;
            HypeUiTheme.drawChamferedRect(ctx, ex, ey, ew, 14, 2, 0xF012131B);
            HypeUiTheme.drawChamferedBorder(ctx, ex, ey, ew, 14, 2, HypeUiTheme.accentWarn());
            ctx.drawText(tr, emote, ex + 6, ey + 3, HypeUiTheme.textPrimary(), false);
        }

        // Compact floating nameplate directly below pedestal
        if (tr != null) {
            boolean admin = LicenseManager.isAdmin();
            String rank = admin ? "ADMIN" : "PRO";
            int rankBg = admin ? 0xFF332614 : 0xFF1A202E;
            int rankBd = admin ? 0xFFD4A338 : rimAccent;
            String nameTrim = tr.getWidth(username) > 74 ? tr.trimToWidth(username, 68) + ".." : username;
            int nameW = tr.getWidth(nameTrim);
            int rankW = tr.getWidth(rank) + 10;
            int eqW = isLive ? 14 : 0;
            int plateW = Math.max(pedW + 10, nameW + rankW + eqW + 20);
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
}
