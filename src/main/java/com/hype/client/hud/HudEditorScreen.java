package com.hype.client.hud;

import com.hype.client.ui.FlatButton;
import com.hype.client.ui.HypePixelParticles;
import com.hype.client.ui.HypeUiTheme;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Interactive drag-and-drop HUD layout editor.
 * Left drag: move widget (Shift to snap) | Mouse wheel: scale | Right click: toggle visibility.
 */
public class HudEditorScreen extends Screen {
    private final Screen parent;
    private Map<String, int[]> lastBounds = new LinkedHashMap<>();
    private String draggingId = null;
    private int dragOffsetX = 0;
    private int dragOffsetY = 0;
    private boolean showVerticalGuide;
    private final List<FlatButton> toolbarButtons = new ArrayList<>();

    public HudEditorScreen(Screen parent) {
        super(Text.literal("hype HUD"));
        this.parent = parent;
        this.showVerticalGuide = ConfigManager.get().config().hud.preset == HypeConfig.HudPreset.VERTICAL_9_16;
    }

    @Override
    public boolean shouldPause() {
        return parent != null && parent.shouldPause();
    }

    @Override
    public void close() {
        ConfigManager.get().saveConfig();
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    protected void init() {
        toolbarButtons.clear();
        int barW = Math.min(440, this.width - 16);
        int gap = 4;
        int bw = (barW - gap * 4) / 5;
        int bx = (this.width - barW) / 2;
        int by = this.height - 30;

        FlatButton b1 = new FlatButton(bx, by, bw, 20, Text.literal(HypeText.tr("16:9 Yatay", "16:9 Wide")), () -> {
            ConfigManager.get().config().hud.applyPreset(HypeConfig.HudPreset.HORIZONTAL_16_9);
            ConfigManager.get().saveConfig();
            showVerticalGuide = false;
        }).tooltip(HypeText.tr("Yatay 16:9 yayın düzenini uygula", "Apply 16:9 horizontal layout"));
        FlatButton b2 = new FlatButton(bx + (bw + gap), by, bw, 20, Text.literal(HypeText.tr("9:16 Dikey", "9:16 Tall")), () -> {
            ConfigManager.get().config().hud.applyPreset(HypeConfig.HudPreset.VERTICAL_9_16);
            ConfigManager.get().saveConfig();
            showVerticalGuide = true;
        }).tooltip(HypeText.tr("Dikey 9:16 TikTok düzenini uygula", "Apply 9:16 vertical TikTok layout"));
        FlatButton b3 = new FlatButton(bx + (bw + gap) * 2, by, bw, 20, Text.literal(HypeText.tr("9:16 Çerçeve", "9:16 Frame")), () ->
            showVerticalGuide = !showVerticalGuide, () -> showVerticalGuide
        ).tooltip(HypeText.tr("9:16 güvenli alan kılavuzunu aç/kapat", "Toggle 9:16 safe-frame guide"));
        FlatButton b4 = new FlatButton(bx + (bw + gap) * 3, by, bw, 20, Text.literal(HypeText.get("common.reset")), () -> {
            ConfigManager.get().config().hud.applyPreset(ConfigManager.get().config().hud.preset);
            ConfigManager.get().saveConfig();
        }).tooltip(HypeText.tr("Mevcut düzeni varsayılana sıfırla", "Reset current layout preset"));
        FlatButton b5 = new FlatButton(bx + (bw + gap) * 4, by, bw, 20, Text.literal(HypeText.get("common.save")), () -> {
            ConfigManager.get().saveConfig();
            MinecraftClient.getInstance().setScreen(parent);
        }).accent(HypeUiTheme.accentPositive())
         .tooltip(HypeText.tr("HUD düzenini kaydet ve çık", "Save HUD layout and exit"));

        for (FlatButton b : List.of(b1, b2, b3, b4, b5)) {
            addDrawableChild(b);
            toolbarButtons.add(b);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        String hit = hitTest(mouseX, mouseY);
        if (hit != null) {
            HypeConfig.WidgetLayout wl = ConfigManager.get().config().hud.widgets.get(hit);
            if (wl != null) {
                if (button == 1) {
                    wl.enabled = !wl.enabled;
                    ConfigManager.get().saveConfig();
                    int[] b = lastBounds.get(hit);
                    if (b != null) {
                        int toggleCol = wl.enabled ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive();
                        HypePixelParticles.spawnRadialRing(
                            HypePixelParticles.CHANNEL_UI,
                            b[0] + b[2] * 0.5, b[1] + b[3] * 0.5,
                            18, toggleCol, 8,
                            new int[]{toggleCol, HypeUiTheme.accentWarn(), 0xFFF8F8FA},
                            0.5
                        );
                    }
                    return true;
                }
                if (button == 0) {
                    int[] b = lastBounds.get(hit);
                    draggingId = hit;
                    dragOffsetX = (int) mouseX - b[0];
                    dragOffsetY = (int) mouseY - b[1];
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingId != null && button == 0) {
            HypeConfig.WidgetLayout wl = ConfigManager.get().config().hud.widgets.get(draggingId);
            if (wl != null && this.width > 0 && this.height > 0) {
                int[] b = lastBounds.get(draggingId);
                int bw = b != null ? b[2] : 100;
                int bh = b != null ? b[3] : 24;
                double targetX = mouseX - dragOffsetX;
                double targetY = mouseY - dragOffsetY;
                if (Screen.hasShiftDown()) {
                    targetX = Math.round(targetX / 16.0) * 16.0;
                    targetY = Math.round(targetY / 16.0) * 16.0;
                }
                double maxNormX = Math.max(0.0, (this.width - bw - 2.0) / this.width);
                double maxNormY = Math.max(0.0, (this.height - bh - 2.0) / this.height);
                wl.x = Math.max(0.0, Math.min(maxNormX, targetX / this.width));
                wl.y = Math.max(0.0, Math.min(maxNormY, targetY / this.height));
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingId != null) {
            draggingId = null;
            ConfigManager.get().saveConfig();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        String hit = hitTest(mouseX, mouseY);
        if (hit != null) {
            HypeConfig.WidgetLayout wl = ConfigManager.get().config().hud.widgets.get(hit);
            if (wl != null) {
                wl.scale = Math.max(0.6f, Math.min(1.8f, wl.scale + (float) (verticalAmount * 0.05)));
                ConfigManager.get().saveConfig();
                HypePixelParticles.spawnBurst(
                    HypePixelParticles.CHANNEL_UI,
                    mouseX, mouseY, 4,
                    new int[]{HypeUiTheme.accentWarn(), 0xFFF8F8FA},
                    12.0, 34.0, 15.0, 0.35, HypePixelParticles.Shape.SPARK
                );
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private String hitTest(double mx, double my) {
        List<Map.Entry<String, int[]>> entries = new ArrayList<>(lastBounds.entrySet());
        for (int i = entries.size() - 1; i >= 0; i--) {
            var entry = entries.get(i);
            int[] b = entry.getValue();
            if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit dim drawn in render() so HUD previews remain crisp without vanilla blur.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, this.width, this.height, 0x880B0B0E);

        if (showVerticalGuide) {
            int frameW = Math.max(96, Math.min(this.width - 16, (this.height * 9) / 16));
            int fx0 = (this.width - frameW) / 2;
            int fx1 = fx0 + frameW;
            ctx.fill(0, 0, fx0, this.height, 0x66060608);
            ctx.fill(fx1, 0, this.width, this.height, 0x66060608);
            HypeUiTheme.drawChamferedBorder(ctx, fx0, 2, frameW, this.height - 4, 3, 0xAA3FA363);
            String vTag = "9:16 SAFE FRAME";
            HypeUiTheme.drawHexPill(ctx, this.textRenderer, fx0 + 6, 4, vTag, 0xFF142219, HypeUiTheme.accentPositive(), HypeUiTheme.accentPositive());
        }

        if (draggingId != null || Screen.hasShiftDown()) {
            int gridCol = Screen.hasShiftDown() ? 0x26FFFFFF : 0x12FFFFFF;
            for (int gx = 0; gx < this.width; gx += 16) {
                ctx.fill(gx, 0, gx + 1, this.height, gridCol);
            }
            for (int gy = 0; gy < this.height; gy += 16) {
                ctx.fill(0, gy, this.width, gy + 1, gridCol);
            }
        }

        lastBounds = HypeHudRenderer.get().renderAllWidgets(ctx, this.textRenderer, this.width, this.height, true);

        if (draggingId != null && lastBounds.containsKey(draggingId)) {
            int[] db = lastBounds.get(draggingId);
            int cx = db[0] + db[2] / 2;
            int cy = db[1] + db[3] / 2;
            if (Math.abs(cx - this.width / 2) <= 8) {
                ctx.fill(this.width / 2, 0, this.width / 2 + 1, this.height, 0x883FA363);
            }
            if (Math.abs(cy - this.height / 2) <= 8) {
                ctx.fill(0, this.height / 2, this.width, this.height / 2 + 1, 0x883FA363);
            }
        }

        String active = draggingId != null ? draggingId : hitTest(mouseX, mouseY);
        if (active != null && lastBounds.containsKey(active)) {
            int[] b = lastBounds.get(active);
            int bx0 = b[0] - 2;
            int by0 = b[1] - 2;
            int bw0 = b[2] + 4;
            int bh0 = b[3] + 4;
            HypeUiTheme.drawChamferedBorder(ctx, bx0, by0, bw0, bh0, 3, HypeUiTheme.accentWarn());
            // Crisp 4-corner pixel reticle ticks
            int rCol = draggingId != null ? 0xFFF8F8FA : HypeUiTheme.accentWarn();
            ctx.fill(bx0 - 2, by0 - 2, bx0 + 3, by0 - 1, rCol);
            ctx.fill(bx0 - 2, by0 - 2, bx0 - 1, by0 + 3, rCol);
            ctx.fill(bx0 + bw0 - 3, by0 - 2, bx0 + bw0 + 2, by0 - 1, rCol);
            ctx.fill(bx0 + bw0 + 1, by0 - 2, bx0 + bw0 + 2, by0 + 3, rCol);
            ctx.fill(bx0 - 2, by0 + bh0 + 1, bx0 + 3, by0 + bh0 + 2, rCol);
            ctx.fill(bx0 - 2, by0 + bh0 - 3, bx0 - 1, by0 + bh0 + 2, rCol);
            ctx.fill(bx0 + bw0 - 3, by0 + bh0 + 1, bx0 + bw0 + 2, by0 + bh0 + 2, rCol);
            ctx.fill(bx0 + bw0 + 1, by0 + bh0 - 3, bx0 + bw0 + 2, by0 + bh0 + 2, rCol);
            if (draggingId != null) {
                HypeUiTheme.drawAnimatedMarqueeBorder(ctx, bx0, by0, bw0, bh0, System.currentTimeMillis(), 0xFFF8F8FA);
            }
            HypeConfig.WidgetLayout wl = ConfigManager.get().config().hud.widgets.get(active);
            if (wl != null) {
                String badge = active
                    + " • " + Math.round(wl.x * 100) + "%," + Math.round(wl.y * 100) + "%"
                    + " • " + String.format(Locale.ROOT, "%.2fx", wl.scale)
                    + (wl.enabled ? " [ON]" : " [OFF]");
                int bw = this.textRenderer.getWidth(badge) + 10;
                int bx = Math.max(2, Math.min(this.width - bw - 2, b[0]));
                int by = b[1] > 18 ? (b[1] - 16) : (b[1] + b[3] + 3);
                HypeUiTheme.drawStudioCard(ctx, bx, by, bw, 14, HypeUiTheme.bg(), HypeUiTheme.accentWarn(), wl.enabled ? HypeUiTheme.accentPositive() : HypeUiTheme.accentLive(), false);
                ctx.drawText(this.textRenderer, badge, bx + 5, by + 3, HypeUiTheme.textPrimary(), false);
            }
        }

        String help = HypeText.tr(
            "Sol sürükle: Taşı (Shift: 16px Hizala)  |  Tekerlek: Boyut  |  Sağ: Aç/Kapa",
            "Drag: Move (Shift: 16px Snap)  |  Wheel: Scale  |  Right: Toggle"
        );
        int hw = Math.min(this.width - 12, this.textRenderer.getWidth(help) + 26);
        String shownHelp = this.textRenderer.getWidth(help) <= hw - 26
            ? help
            : this.textRenderer.trimToWidth(help, Math.max(40, hw - 32)) + "..";
        HypeUiTheme.drawRibbonBanner(ctx, (this.width - hw) / 2, 6, hw, 18, 5, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentLive());
        ctx.drawText(this.textRenderer, shownHelp, (this.width - hw) / 2 + 14, 11, HypeUiTheme.textSecondary(), false);

        int barW = Math.min(440, this.width - 16);
        int barX = (this.width - barW) / 2;
        HypeUiTheme.drawStudioCard(ctx, barX - 4, this.height - 34, barW + 8, 28, HypeUiTheme.bg(), HypeUiTheme.border(), 0, true);

        super.render(ctx, mouseX, mouseY, delta);
        HypePixelParticles.spawnAmbientMotes(HypePixelParticles.CHANNEL_UI, this.width, this.height, 14, new int[]{HypeUiTheme.accentWarn(), HypeUiTheme.accentPositive(), 0xFF64647A});
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        for (FlatButton b : toolbarButtons) {
            if (b.visible && b.isHovered() && b.getTooltipText() != null && !b.getTooltipText().isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(b.getTooltipText()), HypeUiTheme.accentPositive());
                break;
            }
        }
    }
}
