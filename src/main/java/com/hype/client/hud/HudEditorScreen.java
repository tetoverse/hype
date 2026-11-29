package com.hype.client.hud;

import com.hype.client.ui.FlatButton;
import com.hype.client.ui.HypeUiTheme;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Interactive drag-and-drop HUD layout editor.
 * Left drag: move widget | Mouse wheel: scale | Right click: toggle visibility.
 */
public class HudEditorScreen extends Screen {
    private final Screen parent;
    private Map<String, int[]> lastBounds = new LinkedHashMap<>();
    private String draggingId = null;
    private int dragOffsetX = 0;
    private int dragOffsetY = 0;

    public HudEditorScreen(Screen parent) {
        super(Text.literal("hype HUD"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return parent != null && parent.shouldPause();
    }

    @Override
    protected void init() {
        int barW = 376;
        int bx = (this.width - barW) / 2;
        int by = this.height - 30;

        addDrawableChild(new FlatButton(bx, by, 88, 20, Text.literal(HypeText.tr("16:9 Yatay", "16:9 Wide")), () -> {
            ConfigManager.get().config().hud.applyPreset(HypeConfig.HudPreset.HORIZONTAL_16_9);
            ConfigManager.get().saveConfig();
        }));
        addDrawableChild(new FlatButton(bx + 92, by, 88, 20, Text.literal(HypeText.tr("9:16 Dikey", "9:16 Tall")), () -> {
            ConfigManager.get().config().hud.applyPreset(HypeConfig.HudPreset.VERTICAL_9_16);
            ConfigManager.get().saveConfig();
        }));
        addDrawableChild(new FlatButton(bx + 184, by, 88, 20, Text.literal(HypeText.get("common.reset")), () -> {
            ConfigManager.get().config().hud.applyPreset(ConfigManager.get().config().hud.preset);
            ConfigManager.get().saveConfig();
        }));
        addDrawableChild(new FlatButton(bx + 276, by, 100, 20, Text.literal(HypeText.get("common.save")), () -> {
            ConfigManager.get().saveConfig();
            MinecraftClient.getInstance().setScreen(parent);
        }).accent(HypeUiTheme.accentPositive()));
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
                double nx = (mouseX - dragOffsetX) / this.width;
                double ny = (mouseY - dragOffsetY) / this.height;
                wl.x = Math.max(0.0, Math.min(0.95, nx));
                wl.y = Math.max(0.0, Math.min(0.95, ny));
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
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private String hitTest(double mx, double my) {
        for (var entry : lastBounds.entrySet()) {
            int[] b = entry.getValue();
            if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, this.width, this.height, 0x770E0E11);
        lastBounds = HypeHudRenderer.get().renderAllWidgets(ctx, this.textRenderer, this.width, this.height, true);

        String hovered = hitTest(mouseX, mouseY);
        if (hovered != null && lastBounds.containsKey(hovered)) {
            int[] b = lastBounds.get(hovered);
            HypeUiTheme.drawBorder(ctx, b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, HypeUiTheme.accentWarn());
        }

        String help = HypeText.tr(
            "Sol tık sürükle: Taşı  |  Tekerlek: Boyut  |  Sağ tık: Aç/Kapa",
            "Drag: Move  |  Wheel: Scale  |  Right-click: Toggle"
        );
        int hw = this.textRenderer.getWidth(help) + 16;
        HypeUiTheme.drawPanel(ctx, (this.width - hw) / 2, 6, hw, 18, HypeUiTheme.bg(), HypeUiTheme.border());
        ctx.drawText(this.textRenderer, help, (this.width - hw) / 2 + 8, 11, HypeUiTheme.textSecondary(), false);

        super.render(ctx, mouseX, mouseY, delta);
    }
}
