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
        codeField = new TextFieldWidget(this.textRenderer, cx + 20, cy + 68, cardW - 40, 22, Text.empty());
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
        ctx.fill(0, 0, this.width, this.height, 0xFF0E0E11);

        int cardW = Math.min(320, this.width - 16);
        int cardH = 186;
        int cx = (this.width - cardW) / 2;
        int cy = (this.height - cardH) / 2;

        HypeUiTheme.drawStudioCard(ctx, cx, cy, cardW, cardH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentLive(), true);
        ctx.fill(cx + 3, cy + 1, cx + cardW - 1, cy + 56, HypeUiTheme.panel());
        ctx.fill(cx + 3, cy + 56, cx + cardW - 1, cy + 57, HypeUiTheme.border());

        ctx.drawText(this.textRenderer, HypeText.get("license.title"), cx + 20, cy + 18, HypeUiTheme.textPrimary(), false);
        ctx.drawText(this.textRenderer, HypeText.get("license.subtitle"), cx + 20, cy + 36, HypeUiTheme.textSecondary(), false);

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
            String trimmed = this.textRenderer.trimToWidth(statusMsg, cardW - 40);
            ctx.drawText(this.textRenderer, trimmed, cx + 20, cy + 100, statusColor, false);
        }

        ctx.drawText(this.textRenderer, "HWID: " + HwidProvider.getShortHwid(), cx + 20, cy + 161, HypeUiTheme.textSecondary(), false);

        super.render(ctx, mouseX, mouseY, delta);
    }
}
