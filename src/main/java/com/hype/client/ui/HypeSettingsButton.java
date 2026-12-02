package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.i18n.HypeText;
import com.hype.license.LicenseManager;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Custom matte pixel-art studio button for opening hype settings from TitleScreen & Pause menu.
 * Zero gradients, zero AI-slop glow: stepped pixel bevel, ||hype wordmark, live status LED,
 * optional owner crown, and crisp hover sweep glint.
 */
public class HypeSettingsButton extends PressableWidget {
    private static final Identifier CROWN_ICON = Identifier.of(HypeMod.MOD_ID, "textures/gui/icons/crown.png");

    private final Runnable onPress;

    public HypeSettingsButton(int x, int y, int width, int height, Runnable onPress) {
        super(x, y, width, height, Text.literal(HypeText.get("settings.button")));
        this.onPress = onPress;
    }

    @Override
    public void onPress() {
        if (this.active && this.onPress != null) {
            this.onPress.run();
        }
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        long nowMs = System.currentTimeMillis();
        boolean hovered = this.isHovered() && this.active;

        var liveStatus = LiveService.get().getState().getStatus();
        boolean isLive = liveStatus == LiveSessionState.ConnectionStatus.CONNECTED;
        boolean isConnecting = liveStatus == LiveSessionState.ConnectionStatus.CONNECTING;
        boolean isAdmin = LicenseManager.isAdmin();

        int bg = !this.active
            ? 0xFF121216
            : (hovered ? 0xFF21212A : 0xFF15151B);

        int railColor = !this.active
            ? 0xFF3A3A44
            : (isLive
                ? (((nowMs / 550L) % 2L == 0L) ? HypeUiTheme.accentLive() : HypeUiTheme.accentPositive())
                : (hovered ? HypeUiTheme.accentWarn() : HypeUiTheme.accentLive()));

        int border = !this.active
            ? HypeUiTheme.border()
            : (hovered ? 0xFF646478 : (isLive ? HypeUiTheme.accentPositive() : 0xFF363644));

        // Stepped studio card with optional corner pixel brackets on hover
        HypeUiTheme.drawStudioCard(ctx, x, y, w, h, bg, border, railColor, hovered);

        // Periodic ambient glint (every 4s) or crisp instant hover sweep
        if (this.active) {
            if (hovered) {
                HypeUiTheme.drawHeaderSweepGlint(ctx, x + 2, y + 1, w - 4, h - 2, nowMs * 2L);
            } else if ((nowMs % 4200L) < 520L) {
                HypeUiTheme.drawHeaderSweepGlint(ctx, x + 2, y + 1, w - 4, h - 2, nowMs % 4200L);
            }
        }

        // Right-side indicators: status LED (4x4 pixel dot) + optional owner crown
        int ledX = x + w - 9;
        int ledY = y + (h - 4) / 2;
        int ledCol = !this.active
            ? 0xFF3E3E48
            : (isLive
                ? (((nowMs / 500L) % 2L == 0L) ? HypeUiTheme.accentPositive() : 0xFF56C97E)
                : (isConnecting
                    ? (((nowMs / 350L) % 2L == 0L) ? HypeUiTheme.accentWarn() : 0xFF585866)
                    : (hovered ? HypeUiTheme.accentWarn() : 0xFF525260)));
        ctx.fill(ledX, ledY, ledX + 4, ledY + 4, ledCol);
        ctx.fill(ledX + 1, ledY + 1, ledX + 2, ledY + 2, 0xFFF4F4F6);

        int rightUsed = 12;
        if (isAdmin && w >= 108) {
            int crownX = ledX - 11;
            int crownY = y + (h - 8) / 2;
            ctx.drawTexture(CROWN_ICON, crownX, crownY, 8, 8, 0, 0, 16, 16, 16, 16);
            rightUsed += 12;
        }

        // Center content cleanly inside remaining area: single ||hype wordmark + 1px divider + 'ayarlar'/'settings'
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        String subLabel = HypeText.tr("ayarlar", "settings");
        int wordW = w >= 112 ? 32 : 25;
        int wordH = w >= 112 ? 13 : 10;
        int subW = tr != null ? tr.getWidth(subLabel) : 0;
        int gapDivider = 5;
        int contentTotalW = wordW + gapDivider + 1 + gapDivider + subW;
        int availLeft = x + 5;
        int availRight = x + w - rightUsed;
        int contentStartX = Math.max(availLeft, availLeft + ((availRight - availLeft) - contentTotalW) / 2);

        // Single authentic ||hype wordmark (never paired with mark icon)
        int wordY = y + (h - wordH) / 2;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (!this.active) {
            ctx.setShaderColor(0.55f, 0.55f, 0.60f, 1.0f);
        }
        ctx.drawTexture(TitleScreenStudioHelper.WORDMARK_TEX, contentStartX, wordY, wordW, wordH, 0, 0, 1024, 416, 1024, 416);
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();

        // Crisp 1px separator & label if width permits
        if (tr != null && contentStartX + wordW + gapDivider + 8 < availRight) {
            int divX = contentStartX + wordW + gapDivider;
            ctx.fill(divX, y + 5, divX + 1, y + h - 5, 0xFF343442);
            int textX = divX + 1 + gapDivider;
            int maxTextW = Math.max(6, availRight - textX - 2);
            String shown = tr.getWidth(subLabel) <= maxTextW
                ? subLabel
                : tr.trimToWidth(subLabel, Math.max(4, maxTextW - 4)) + "..";
            int textCol = !this.active
                ? 0xFF62626E
                : (hovered ? 0xFFFFFFFF : HypeUiTheme.textPrimary());
            ctx.drawText(tr, shown, textX, y + (h - 8) / 2, textCol, false);
        }

        // Crisp '+' pixel sparkles along card edges on hover
        if (hovered) {
            HypeUiTheme.drawPixelSparkles(ctx, x, y, w, h, nowMs, 2, HypeUiTheme.accentWarn(), HypeUiTheme.textPrimary());
        }
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
