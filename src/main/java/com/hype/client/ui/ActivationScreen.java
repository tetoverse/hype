package com.hype.client.ui;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.i18n.HypeText;
import com.hype.license.HwidProvider;
import com.hype.license.LicenseManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Mandatory first-launch activation screen. Blocks main menu until activated
 * (or within valid 24-hour signed offline grace period).
 */
public class ActivationScreen extends Screen {
    private final List<FlatButton> trackedButtons = new ArrayList<>();
    private TextFieldWidget codeField;
    private FlatButton activateButton;
    private FlatButton copyHwidButton;
    private String localFeedback = "";
    private long feedbackUntilMs = 0;

    public ActivationScreen() {
        super(Text.literal(HypeText.get("license.title")));
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    public static int[] computeCardBounds(int screenW, int screenH) {
        int cardW = Math.min(340, Math.max(220, screenW - 16));
        int topSafe = 28;
        int botSafe = Math.max(topSafe + 166, screenH - 22);
        int cardH = Math.min(182, Math.max(166, botSafe - topSafe - 4));
        int cx = Math.max(4, (screenW - cardW) / 2);
        int cy = topSafe + Math.max(0, (botSafe - topSafe - cardH) / 2);
        return new int[]{cx, cy, cardW, cardH};
    }

    @Override
    protected void init() {
        trackedButtons.clear();
        int[] bounds = computeCardBounds(this.width, this.height);
        int cx = bounds[0], cy = bounds[1], cardW = bounds[2], cardH = bounds[3];

        String prev = codeField != null ? codeField.getText() : "";
        codeField = new StudioTextField(this.textRenderer, cx + 20, cy + 62, cardW - 40, 22, Text.empty())
            .focusAccent(HypeUiTheme.accentPositive());
        codeField.setMaxLength(40);
        codeField.setText(prev);
        codeField.setPlaceholder(Text.literal(HypeText.get("license.placeholder")));
        addDrawableChild(codeField);
        setInitialFocus(codeField);

        int halfW = (cardW - 48) / 2;
        activateButton = new FlatButton(
            cx + 20, cy + 116, halfW, 22,
            Text.literal(HypeText.get("license.activate")),
            this::submitActivation
        ).accent(HypeUiTheme.accentPositive())
         .tooltip(HypeText.tr("Lisans anahtarını doğrula (Enter)", "Verify license key (Enter)"));
        addTracked(activateButton);

        addTracked(new FlatButton(
            cx + cardW - 20 - halfW, cy + 116, halfW, 22,
            Text.literal(HypeText.get("license.quit")),
            () -> MinecraftClient.getInstance().scheduleStop()
        ).accent(HypeUiTheme.accentLive())
         .tooltip(HypeText.tr("Oyundan çık", "Quit Minecraft")));

        int hwidRowY = Math.min(cy + cardH - 24, cy + 148);
        copyHwidButton = new FlatButton(
            cx + cardW - 102, hwidRowY, 82, 18,
            Text.literal(HypeText.get("license.copy_hwid")),
            () -> {
                MinecraftClient.getInstance().keyboard.setClipboard(HwidProvider.getHwid());
                localFeedback = HypeText.get("license.copied");
                feedbackUntilMs = System.currentTimeMillis() + 2500;
                HypePixelParticles.spawnRadialRing(
                    HypePixelParticles.CHANNEL_UI,
                    cx + cardW - 61, hwidRowY + 9,
                    16, HypeUiTheme.accentPositive(), 6,
                    new int[]{HypeUiTheme.accentPositive(), 0xFFF8F8FA},
                    0.45
                );
            }
        ).tooltip(HypeText.tr("Cihaz HWID kimliğini panoya kopyala", "Copy device HWID to clipboard"));
        addTracked(copyHwidButton);

        addTracked(new FlatButton(
            cx + cardW - 44, cy + 12, 28, 16,
            Text.literal(HypeText.isTurkish() ? "TR" : "EN"),
            () -> {
                String next = HypeText.isTurkish() ? "en" : "tr";
                ConfigManager.get().config().system.language = next;
                HypeText.setLanguage(next);
                ConfigManager.get().saveConfig();
                clearAndInit();
            }
        ).tooltip(HypeText.tr("Dili değiştir (TR / EN)", "Switch language (TR / EN)")));
    }

    private void addTracked(FlatButton btn) {
        addDrawableChild(btn);
        trackedButtons.add(btn);
    }

    private void submitActivation() {
        if (LicenseManager.getState() == LicenseManager.LicenseState.CHECKING) {
            return;
        }
        String code = codeField.getText().replaceAll("\\s+", "");
        LicenseManager.activateAsync(code).thenAccept(ok ->
            MinecraftClient.getInstance().execute(() -> {
                if (ok) {
                    dismissAfterActivation();
                }
            })
        );
    }

    private static void dismissAfterActivation() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(mc.world != null ? null : new TitleScreen());
    }

    @Override
    public void tick() {
        super.tick();
        if (LicenseManager.isActivated()) {
            dismissAfterActivation();
            return;
        }
        if (activateButton != null) {
            activateButton.active = LicenseManager.getState() != LicenseManager.LicenseState.CHECKING;
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) { // Enter
            submitActivation();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Rendered explicitly inside render() without MC 1.21.1 panorama/blur wiping widgets.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long nowMs = System.currentTimeMillis();
        // Living pixel-dithered sky + starfield + octagonal security halo
        HypeUiTheme.drawPixelSkyBands(ctx, 0, 26, this.width, Math.max(40, this.height - 46),
            new int[]{0xFF0A0B11, 0xFF12131E, HypeUiTheme.bg()});
        for (int i = 0; i < 34; i++) {
            int sx = ((i * 199 + 31) * this.width) >> 10;
            int sy = 28 + (((i * 223 + 41) * Math.max(40, this.height - 54)) >> 10);
            if (sx >= 4 && sx < this.width - 4 && sy < this.height - 24) {
                double tw = 0.40 + 0.60 * Math.sin(nowMs / (380.0 + (i % 5) * 140.0) + i * 2.1);
                int col = HypeUiTheme.withAlpha((i % 6 == 0) ? HypeUiTheme.accentLive() : 0xFFB8C4DA, (float) (0.25 + tw * 0.55));
                ctx.fill(sx, sy, sx + 1, sy + 1, col);
            }
        }
        int markCol = HypeUiTheme.border();
        ctx.fill(10, 32, 24, 33, markCol);
        ctx.fill(10, 32, 11, 46, markCol);
        ctx.fill(this.width - 24, 32, this.width - 10, 33, markCol);
        ctx.fill(this.width - 11, 32, this.width - 10, 46, markCol);

        // Top studio chrome strip
        ctx.fill(0, 0, this.width, 26, HypeUiTheme.panel());
        ctx.fill(0, 25, this.width, 26, HypeUiTheme.border());
        ctx.fill(0, 0, 3, 26, HypeUiTheme.accentLive());
        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, 10, 7, false);
        if (this.width >= 320) {
            HypeUiTheme.drawHexPill(ctx, this.textRenderer, 56, 7,
                HypeText.tr("LİSANS DOĞRULAMA", "LICENSE GATE"), 0xFF1D1D26, HypeUiTheme.accentWarn(), HypeUiTheme.accentWarn());
        }

        // Bottom studio footer
        int fy = this.height - 20;
        ctx.fill(0, fy, this.width, this.height, HypeUiTheme.bg());
        ctx.fill(0, fy, this.width, fy + 1, HypeUiTheme.border());
        String foot = "hype studio v" + HypeMod.MOD_VERSION + "  •  Fabric 1.21.1  •  Ed25519 HWID";
        ctx.drawText(this.textRenderer, foot, 10, fy + 6, 0xFF727284, false);

        int[] bounds = computeCardBounds(this.width, this.height);
        int cx = bounds[0], cy = bounds[1], cardW = bounds[2], cardH = bounds[3];

        // Subtle octagonal Ed25519 security aura halo rings around card
        HypeUiTheme.drawChamferedBorder(ctx, cx - 6, cy - 6, cardW + 12, cardH + 12, 4,
            HypeUiTheme.withAlpha(HypeUiTheme.accentLive(), 0.22f));
        HypeUiTheme.drawChamferedBorder(ctx, cx - 12, cy - 12, cardW + 24, cardH + 24, 5,
            HypeUiTheme.withAlpha(HypeUiTheme.accentWarn(), 0.10f));

        HypeUiTheme.drawStudioCard(ctx, cx, cy, cardW, cardH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentLive(), true);
        ctx.fill(cx + 3, cy + 2, cx + cardW - 2, cy + 52, HypeUiTheme.panel());
        HypeUiTheme.drawHeaderSweepGlint(ctx, cx + 3, cy + 2, cardW - 5, 50, nowMs);
        HypeUiTheme.drawPixelSparkles(ctx, cx + 4, cy + 4, cardW - 8, 46, nowMs, 5, HypeUiTheme.accentLive(), HypeUiTheme.accentWarn());
        HypeUiTheme.drawPixelDitherRule(ctx, cx + 3, cy + 52, cardW - 5, HypeUiTheme.border(), 0xFF121217);

        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, cx + 18, cy + 12, true);
        ctx.drawText(this.textRenderer, HypeText.get("license.subtitle"), cx + 18, cy + 36, HypeUiTheme.textSecondary(), false);

        String statusMsg;
        int statusColor;
        if (LicenseManager.getState() == LicenseManager.LicenseState.CHECKING) {
            statusMsg = HypeText.get("license.checking");
            statusColor = HypeUiTheme.accentWarn();
        } else if (System.currentTimeMillis() < feedbackUntilMs && !localFeedback.isEmpty()) {
            statusMsg = localFeedback;
            statusColor = HypeUiTheme.accentPositive();
        } else {
            statusMsg = LicenseManager.getStatusErrorMessage();
            statusColor = HypeUiTheme.accentLive();
        }

        if (!statusMsg.isEmpty()) {
            boolean checking = LicenseManager.getState() == LicenseManager.LicenseState.CHECKING;
            String trimmed = this.textRenderer.trimToWidth(statusMsg, cardW - (checking ? 62 : 50));
            HypeUiTheme.drawChamferedRect(ctx, cx + 20, cy + 90, cardW - 40, 18, 2, 0xFF16161C);
            if (checking) {
                HypeUiTheme.drawAnimatedMarqueeBorder(ctx, cx + 20, cy + 90, cardW - 40, 18, nowMs, statusColor);
                int scanW = Math.max(8, (cardW - 48) / 4);
                int scanX = cx + 23 + (int) ((nowMs / 18L) % Math.max(8, (cardW - 48) - scanW));
                ctx.fill(scanX, cy + 106, scanX + scanW, cy + 107, statusColor);
            } else {
                HypeUiTheme.drawChamferedBorder(ctx, cx + 20, cy + 90, cardW - 40, 18, 2, statusColor);
            }
            ctx.fill(cx + 20, cy + 92, cx + 22, cy + 106, statusColor);
            int textX = cx + 26;
            if (checking) {
                HypeUiTheme.drawPixelSpinner(ctx, cx + 26, cy + 96, nowMs, statusColor);
                textX = cx + 36;
            }
            ctx.drawText(this.textRenderer, trimmed, textX, cy + 95, statusColor, false);
        }

        int hwidRowY = Math.min(cy + cardH - 24, cy + 148);
        int hwidW = Math.max(80, cardW - 128);
        HypeUiTheme.drawMetricWell(ctx, cx + 20, hwidRowY, hwidW, 18);
        String hwidTxt = this.textRenderer.trimToWidth("HWID: " + HwidProvider.getShortHwid(), hwidW - 8);
        ctx.drawText(this.textRenderer, hwidTxt, cx + 25, hwidRowY + 5, HypeUiTheme.textSecondary(), false);

        super.render(ctx, mouseX, mouseY, delta);
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, this.width, this.height, 14,
            new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn()}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        for (FlatButton btn : trackedButtons) {
            String tip = btn.getTooltipText();
            if (btn.visible && btn.isMouseOver(mouseX, mouseY) && tip != null && !tip.isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(tip), HypeUiTheme.accentWarn());
                break;
            }
        }
    }
}
