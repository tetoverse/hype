package com.hype.client.ui;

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

/**
 * Mandatory first-launch activation screen. Blocks main menu until activated
 * (or within valid 24-hour signed offline grace period).
 */
public class ActivationScreen extends Screen {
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

    @Override
    protected void init() {
        int cardW = Math.min(320, this.width - 16);
        int cardH = 186;
        int cx = (this.width - cardW) / 2;
        int cy = (this.height - cardH) / 2;

        String prev = codeField != null ? codeField.getText() : "";
        codeField = new StudioTextField(this.textRenderer, cx + 20, cy + 68, cardW - 40, 22, Text.empty())
            .focusAccent(HypeUiTheme.accentPositive());
        codeField.setMaxLength(40);
        codeField.setText(prev);
        codeField.setPlaceholder(Text.literal(HypeText.get("license.placeholder")));
        addDrawableChild(codeField);
        setInitialFocus(codeField);

        int halfW = (cardW - 48) / 2;
        activateButton = new FlatButton(
            cx + 20, cy + 126, halfW, 22,
            Text.literal(HypeText.get("license.activate")),
            this::submitActivation
        ).accent(HypeUiTheme.accentPositive());
        addDrawableChild(activateButton);

        addDrawableChild(new FlatButton(
            cx + cardW - 20 - halfW, cy + 126, halfW, 22,
            Text.literal(HypeText.get("license.quit")),
            () -> MinecraftClient.getInstance().scheduleStop()
        ));

        copyHwidButton = new FlatButton(
            cx + cardW - 102, cy + 156, 82, 18,
            Text.literal(HypeText.get("license.copy_hwid")),
            () -> {
                MinecraftClient.getInstance().keyboard.setClipboard(HwidProvider.getHwid());
                localFeedback = HypeText.get("license.copied");
                feedbackUntilMs = System.currentTimeMillis() + 2500;
                HypePixelParticles.spawnRadialRing(
                    HypePixelParticles.CHANNEL_UI,
                    cx + cardW - 61, cy + 165,
                    16, HypeUiTheme.accentPositive(), 6,
                    new int[]{HypeUiTheme.accentPositive(), 0xFFF8F8FA},
                    0.45
                );
            }
        );
        addDrawableChild(copyHwidButton);

        addDrawableChild(new FlatButton(
            cx + cardW - 44, cy + 14, 28, 16,
            Text.literal(HypeText.isTurkish() ? "TR" : "EN"),
            () -> {
                String next = HypeText.isTurkish() ? "en" : "tr";
                ConfigManager.get().config().system.language = next;
                ConfigManager.get().saveConfig();
                clearAndInit();
            }
        ));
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
        ctx.fill(0, 0, this.width, this.height, 0xFF0E0E12);
        for (int gx = 0; gx < this.width; gx += 32) {
            ctx.fill(gx, 0, gx + 1, this.height, 0xFF14141A);
        }
        for (int gy = 0; gy < this.height; gy += 32) {
            ctx.fill(0, gy, this.width, gy + 1, 0xFF14141A);
        }

        int cardW = Math.min(320, this.width - 16);
        int cardH = 186;
        int cx = (this.width - cardW) / 2;
        int cy = (this.height - cardH) / 2;

        HypeUiTheme.drawStudioCard(ctx, cx, cy, cardW, cardH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentLive(), true);
        ctx.fill(cx + 3, cy + 2, cx + cardW - 2, cy + 56, HypeUiTheme.panel());
        long nowMs = System.currentTimeMillis();
        HypeUiTheme.drawHeaderSweepGlint(ctx, cx + 3, cy + 2, cardW - 5, 54, nowMs);
        HypeUiTheme.drawPixelSparkles(ctx, cx + 4, cy + 4, cardW - 8, 50, nowMs, 5, HypeUiTheme.accentLive(), HypeUiTheme.accentWarn());
        HypeUiTheme.drawPixelDitherRule(ctx, cx + 3, cy + 56, cardW - 5, HypeUiTheme.border(), 0xFF121217);

        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, cx + 18, cy + 14, true);
        ctx.drawText(this.textRenderer, HypeText.get("license.subtitle"), cx + 18, cy + 38, HypeUiTheme.textSecondary(), false);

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
            HypeUiTheme.drawChamferedRect(ctx, cx + 20, cy + 96, cardW - 40, 18, 2, 0xFF16161C);
            HypeUiTheme.drawChamferedBorder(ctx, cx + 20, cy + 96, cardW - 40, 18, 2, statusColor);
            ctx.fill(cx + 20, cy + 98, cx + 22, cy + 112, statusColor);
            int textX = cx + 26;
            if (checking) {
                HypeUiTheme.drawPixelSpinner(ctx, cx + 26, cy + 102, nowMs, statusColor);
                textX = cx + 36;
            }
            ctx.drawText(this.textRenderer, trimmed, textX, cy + 101, statusColor, false);
        }

        int hwidW = Math.max(80, cardW - 128);
        HypeUiTheme.drawMetricWell(ctx, cx + 20, cy + 156, hwidW, 18);
        String hwidTxt = this.textRenderer.trimToWidth("HWID: " + HwidProvider.getShortHwid(), hwidW - 8);
        ctx.drawText(this.textRenderer, hwidTxt, cx + 25, cy + 161, HypeUiTheme.textSecondary(), false);

        super.render(ctx, mouseX, mouseY, delta);
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, this.width, this.height, 12,
            new int[]{HypeUiTheme.accentLive(), HypeUiTheme.accentPositive(), HypeUiTheme.accentWarn()}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
    }
}
