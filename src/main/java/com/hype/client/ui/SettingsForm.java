package com.hype.client.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Clean, scrollable flat form builder for Settings and Rule Editor screens.
 * Supports live-updating info rows, KPI telemetry strips, studio toggle switches,
 * hex color swatches, draggable scrollbar, and tight scissor clipping.
 */
public class SettingsForm {
    public record ButtonDef(String label, int accentColor, String tooltip, Runnable action) {
        public ButtonDef(String label, int accentColor, Runnable action) {
            this(label, accentColor, null, action);
        }
    }

    public record KpiItem(String label, Supplier<String> valueSupplier, Supplier<Integer> colorSupplier, Identifier icon) {}

    private record ScrollWidget(ClickableWidget widget, int baseY) {}

    private record LabelItem(int baseY, int maxWidth, Supplier<String> textSupplier, Supplier<Integer> colorSupplier, boolean isHeader) {}

    private record SwatchItem(int baseY, int x, Supplier<String> hexSupplier) {}

    private record RowBand(int baseY, int height) {}

    private record KpiStrip(int baseY, int height, List<KpiItem> items) {}

    private final TextRenderer tr;
    private final int x;
    private final int width;
    private final int viewTop;
    private final int viewBottom;
    private final Consumer<ClickableWidget> widgetRegistrar;

    private final List<ScrollWidget> widgets = new ArrayList<>();
    private final List<LabelItem> labels = new ArrayList<>();
    private final List<SwatchItem> swatches = new ArrayList<>();
    private final List<RowBand> rowBands = new ArrayList<>();
    private final List<KpiStrip> kpiStrips = new ArrayList<>();
    private int cursorY;
    private int scrollY = 0;
    private boolean draggingScrollbar = false;

    public SettingsForm(TextRenderer tr, int x, int viewTop, int width, int viewBottom, Consumer<ClickableWidget> widgetRegistrar) {
        this.tr = tr;
        this.x = x;
        this.width = width;
        this.viewTop = viewTop;
        this.viewBottom = viewBottom;
        this.cursorY = viewTop + 4;
        this.widgetRegistrar = widgetRegistrar;
    }

    public int getScrollY() {
        return scrollY;
    }

    public int getMaxScroll() {
        return Math.max(0, (cursorY - viewTop + 12) - (viewBottom - viewTop));
    }

    public void setScrollY(int target) {
        int maxScroll = getMaxScroll();
        this.scrollY = Math.max(0, Math.min(maxScroll, target));
        applyScroll();
    }

    public void scrollBy(double wheelDelta) {
        setScrollY(scrollY - (int) Math.round(wheelDelta * 22.0));
    }

    public boolean handleMouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        int maxScroll = getMaxScroll();
        if (maxScroll <= 0) return false;
        int barX = x + width - 6;
        if (mx >= barX - 2 && mx <= barX + 6 && my >= viewTop && my <= viewBottom) {
            draggingScrollbar = true;
            updateScrollFromMouse(my);
            return true;
        }
        return false;
    }

    public boolean handleMouseDragged(double mx, double my, int button) {
        if (draggingScrollbar && button == 0) {
            updateScrollFromMouse(my);
            return true;
        }
        return false;
    }

    public boolean handleMouseReleased(int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return false;
    }

    private void updateScrollFromMouse(double my) {
        int contentHeight = Math.max(1, cursorY - viewTop + 12);
        int viewHeight = Math.max(1, viewBottom - viewTop);
        int thumbH = Math.max(18, (int) ((double) viewHeight * viewHeight / contentHeight));
        int trackSpan = Math.max(1, viewHeight - thumbH);
        double norm = Math.max(0.0, Math.min(1.0, (my - viewTop - thumbH / 2.0) / trackSpan));
        setScrollY((int) Math.round(norm * getMaxScroll()));
    }

    public void applyScroll() {
        for (ScrollWidget sw : widgets) {
            int ny = sw.baseY() - scrollY;
            sw.widget().setY(ny);
            boolean visible = (ny + sw.widget().getHeight() > viewTop) && (ny < viewBottom);
            sw.widget().visible = visible;
            if (!visible && sw.widget().isFocused()) {
                sw.widget().setFocused(false);
            }
        }
    }

    public boolean isInsideViewport(double mx, double my) {
        return mx >= x - 2 && mx <= x + width + 2 && my >= viewTop && my <= viewBottom;
    }

    public void renderWidgets(DrawContext ctx, int mouseX, int mouseY, float delta) {
        for (ScrollWidget sw : widgets) {
            if (sw.widget().visible) {
                sw.widget().render(ctx, mouseX, mouseY, delta);
            }
        }
    }

    public void renderTooltips(DrawContext ctx, int mouseX, int mouseY, int screenW, int screenH) {
        if (!isInsideViewport(mouseX, mouseY)) return;
        for (ScrollWidget sw : widgets) {
            if (sw.widget().visible && sw.widget().isHovered() && sw.widget() instanceof FlatButton fb) {
                String tip = fb.getTooltipText();
                if (tip != null && !tip.isBlank()) {
                    HypeUiTheme.drawTooltipBox(ctx, tr, mouseX, mouseY, screenW, screenH, List.of(tip), HypeUiTheme.accentWarn());
                    return;
                }
            }
        }
    }

    private void addWidget(ClickableWidget w) {
        widgets.add(new ScrollWidget(w, w.getY()));
        widgetRegistrar.accept(w);
    }

    public void space(int px) {
        cursorY += px;
    }

    public void sectionHeader(String title) {
        cursorY += 4;
        labels.add(new LabelItem(cursorY, Math.max(20, width - 8), () -> title, HypeUiTheme::textPrimary, true));
        cursorY += 18;
    }

    public void infoRow(String text, int color) {
        infoRow(() -> text, () -> color);
    }

    public void infoRow(Supplier<String> textSupplier, Supplier<Integer> colorSupplier) {
        labels.add(new LabelItem(cursorY + 3, Math.max(20, width - 8), textSupplier, colorSupplier, false));
        cursorY += 16;
    }

    public void kpiStripRow(List<KpiItem> items) {
        if (items == null || items.isEmpty()) return;
        kpiStrips.add(new KpiStrip(cursorY, 32, items));
        cursorY += 36;
    }

    public void toggleRow(String label, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 78), () -> label, HypeUiTheme::textSecondary, false));
        int bw = 60;
        int bx = x + width - bw - 8;
        final boolean initVal = Boolean.TRUE.equals(getter.get());
        FlatButton btn = new FlatButton(bx, cursorY, bw, 18, Text.literal(initVal ? "ON" : "OFF"), null) {
            private float thumbAnim = initVal ? 1.0f : 0.0f;
            private long lastNs = 0L;

            @Override
            public void onPress() {
                if (!this.active) return;
                boolean next = !Boolean.TRUE.equals(getter.get());
                setter.accept(next);
                int col = next ? HypeUiTheme.accentPositive() : HypeUiTheme.accentWarn();
                HypePixelParticles.spawnBurst(
                    HypePixelParticles.CHANNEL_UI,
                    getX() + (next ? getWidth() - 10.0 : 10.0),
                    getY() + getHeight() * 0.5,
                    6,
                    new int[]{col, 0xFFF4F4F6},
                    16.0, 44.0, 30.0, 0.38,
                    HypePixelParticles.Shape.SPARK
                );
            }

            @Override
            public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
                boolean val = Boolean.TRUE.equals(getter.get());
                long nowNs = System.nanoTime();
                double dt = lastNs == 0L ? 0.016 : Math.max(0.001, Math.min(0.08, (nowNs - lastNs) / 1_000_000_000.0));
                lastNs = nowNs;
                float target = val ? 1.0f : 0.0f;
                thumbAnim += (target - thumbAnim) * (float) Math.min(1.0, dt * 18.0);
                HypeUiTheme.drawStudioToggleSwitch(ctx, tr, getX(), getY(), getWidth(), getHeight(), val, isHovered(), this.active, thumbAnim);
            }
        };
        addWidget(btn);
        cursorY += 22;
    }

    public void cycleRow(String label, Supplier<String> valueLabel, Runnable onNext) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 166), () -> label, HypeUiTheme::textSecondary, false));
        int bw = 152;
        int bx = x + width - bw - 8;
        FlatButton btn = new FlatButton(bx, cursorY, bw, 18, Text.literal(valueLabel.get()), onNext) {
            @Override
            public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
                setMessage(Text.literal(valueLabel.get()));
                super.renderWidget(ctx, mouseX, mouseY, delta);
            }
        };
        addWidget(btn);
        cursorY += 22;
    }

    public TextFieldWidget stringRow(String label, String initial, int maxLen, Consumer<String> onChange) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 166), () -> label, HypeUiTheme::textSecondary, false));
        int fw = 152;
        int fx = x + width - fw - 8;
        StudioTextField tf = new StudioTextField(tr, fx, cursorY, fw, 18, Text.empty());
        tf.setMaxLength(maxLen);
        tf.setText(initial == null ? "" : initial);
        tf.setChangedListener(onChange);
        addWidget(tf);
        cursorY += 22;
        return tf;
    }

    public void colorRow(String label, Supplier<String> getter, Consumer<String> setter) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 166), () -> label, HypeUiTheme::textSecondary, false));
        int totalW = 152;
        int rx = x + width - totalW - 8;
        swatches.add(new SwatchItem(cursorY + 1, rx, getter));

        StudioTextField tf = new StudioTextField(tr, rx + 22, cursorY, totalW - 22, 18, Text.empty());
        tf.setMaxLength(10);
        String init = getter.get();
        tf.setText(init == null ? "" : init);
        tf.setChangedListener(setter);
        addWidget(tf);
        cursorY += 22;
    }

    public void intRow(String label, Supplier<Integer> getter, int step, int min, int max, Consumer<Integer> setter) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 166), () -> label, HypeUiTheme::textSecondary, false));
        int totalW = 152;
        int rx = x + width - totalW - 8;
        StudioTextField tf = new StudioTextField(tr, rx + 24, cursorY, totalW - 48, 18, Text.empty());
        tf.setMaxLength(16);
        tf.setText(String.valueOf(getter.get()));
        tf.setChangedListener(s -> {
            try {
                int v = Math.max(min, Math.min(max, Integer.parseInt(s.trim())));
                if (v != getter.get()) {
                    setter.accept(v);
                }
            } catch (NumberFormatException ignored) {
            }
        });
        addWidget(new FlatButton(rx, cursorY, 22, 18, Text.literal("-"), () -> {
            int next = Math.max(min, Math.min(max, getter.get() - step));
            setter.accept(next);
            tf.setText(String.valueOf(next));
        }));
        addWidget(tf);
        addWidget(new FlatButton(rx + totalW - 22, cursorY, 22, 18, Text.literal("+"), () -> {
            int next = Math.max(min, Math.min(max, getter.get() + step));
            setter.accept(next);
            tf.setText(String.valueOf(next));
        }));
        cursorY += 22;
    }

    public void doubleRow(String label, Supplier<Double> getter, double step, double min, double max, Consumer<Double> setter) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 166), () -> label, HypeUiTheme::textSecondary, false));
        int totalW = 152;
        int rx = x + width - totalW - 8;
        StudioTextField tf = new StudioTextField(tr, rx + 24, cursorY, totalW - 48, 18, Text.empty());
        tf.setMaxLength(16);
        tf.setText(formatDouble(getter.get()));
        tf.setChangedListener(s -> {
            try {
                double v = Math.max(min, Math.min(max, Double.parseDouble(s.trim().replace(',', '.'))));
                if (Math.abs(v - getter.get()) > 1e-6) {
                    setter.accept(v);
                }
            } catch (NumberFormatException ignored) {
            }
        });
        addWidget(new FlatButton(rx, cursorY, 22, 18, Text.literal("-"), () -> {
            double next = Math.max(min, Math.min(max, Math.round((getter.get() - step) * 100.0) / 100.0));
            setter.accept(next);
            tf.setText(formatDouble(next));
        }));
        addWidget(tf);
        addWidget(new FlatButton(rx + totalW - 22, cursorY, 22, 18, Text.literal("+"), () -> {
            double next = Math.max(min, Math.min(max, Math.round((getter.get() + step) * 100.0) / 100.0));
            setter.accept(next);
            tf.setText(formatDouble(next));
        }));
        cursorY += 22;
    }

    public void buttonRow(List<ButtonDef> defs) {
        if (defs == null || defs.isEmpty()) return;
        int gap = 4;
        int usableW = width - 6;
        int bw = (usableW - gap * (defs.size() - 1)) / defs.size();
        for (int i = 0; i < defs.size(); i++) {
            ButtonDef d = defs.get(i);
            FlatButton b = new FlatButton(x + i * (bw + gap), cursorY, bw, 20, Text.literal(d.label()), d.action());
            if (d.accentColor() != 0) b.accent(d.accentColor());
            if (d.tooltip() != null && !d.tooltip().isBlank()) b.tooltip(d.tooltip());
            addWidget(b);
        }
        cursorY += 24;
    }

    public void palettePreviewRow(String label, List<Supplier<String>> hexSuppliers) {
        rowBands.add(new RowBand(cursorY - 1, 22));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 170), () -> label, HypeUiTheme::textSecondary, false));
        int count = hexSuppliers == null ? 0 : hexSuppliers.size();
        int totalW = count * 20 - 4;
        int sx = x + width - Math.max(20, totalW) - 8;
        if (hexSuppliers != null) {
            for (int i = 0; i < count; i++) {
                swatches.add(new SwatchItem(cursorY + 2, sx + i * 20, hexSuppliers.get(i)));
            }
        }
        cursorY += 24;
    }

    public void renderLabels(DrawContext ctx) {
        renderLabels(ctx, -1, -1);
    }

    public void renderLabels(DrawContext ctx, int mouseX, int mouseY) {
        boolean mouseInView = mouseX >= x - 2 && mouseX <= x + width - 6 && mouseY >= viewTop && mouseY <= viewBottom;
        for (int i = 0; i < rowBands.size(); i++) {
            RowBand rb = rowBands.get(i);
            int y = rb.baseY() - scrollY;
            if (y + rb.height() < viewTop || y > viewBottom) continue;
            boolean rowHover = mouseInView && mouseY >= y && mouseY < y + rb.height();
            int bg = rowHover ? 0x42242430 : ((i & 1) == 0 ? 0x2E1C1C23 : 0x1A18181E);
            ctx.fill(x - 2, y, x + width - 6, y + rb.height(), bg);
            if (rowHover) {
                ctx.fill(x - 2, y, x - 1, y + rb.height(), HypeUiTheme.accentWarn());
            }
            ctx.fill(x - 2, y + rb.height() - 1, x + width - 6, y + rb.height(), 0x222E2E38);
        }
        for (KpiStrip strip : kpiStrips) {
            int y = strip.baseY() - scrollY;
            if (y + strip.height() < viewTop || y > viewBottom) continue;
            List<KpiItem> items = strip.items();
            int count = items.size();
            int gap = 4;
            int usableW = width - 8;
            int cw = Math.max(40, (usableW - gap * (count - 1)) / count);
            for (int i = 0; i < count; i++) {
                KpiItem item = items.get(i);
                int cx = x + i * (cw + gap);
                HypeUiTheme.drawMetricWell(ctx, cx, y, cw, strip.height());
                int textX = cx + 6;
                if (item.icon() != null) {
                    ctx.drawTexture(item.icon(), cx + 5, y + 5, 8, 8, 0, 0, 16, 16, 16, 16);
                    textX = cx + 16;
                }
                String lbl = item.label();
                int maxLblW = Math.max(16, (cx + cw - 4) - textX);
                if (tr.getWidth(lbl) > maxLblW) {
                    lbl = tr.trimToWidth(lbl, Math.max(10, maxLblW - 6)) + "..";
                }
                ctx.drawText(tr, lbl, textX, y + 5, HypeUiTheme.textSecondary(), false);
                String val = item.valueSupplier().get();
                if (val == null) val = "-";
                int maxValW = Math.max(16, cw - 10);
                if (tr.getWidth(val) > maxValW) {
                    val = tr.trimToWidth(val, Math.max(10, maxValW - 6)) + "..";
                }
                ctx.drawText(tr, val, cx + 6, y + 18, item.colorSupplier().get(), false);
            }
        }
        for (LabelItem item : labels) {
            int y = item.baseY() - scrollY;
            if (y < viewTop - 12 || y > viewBottom) continue;
            String txt = item.textSupplier().get();
            if (txt == null) txt = "";
            if (item.isHeader()) {
                int hdrW = Math.max(20, width - 6);
                HypeUiTheme.drawSectionBanner(ctx, tr, x - 2, y - 3, hdrW, txt, HypeUiTheme.accentLive());
                continue;
            }
            int textX = x + 2;
            int maxW = item.maxWidth();
            if (tr.getWidth(txt) > maxW) {
                txt = tr.trimToWidth(txt, Math.max(12, maxW - 6)) + "..";
            }
            ctx.drawText(tr, txt, textX, y, item.colorSupplier().get(), false);
        }
        for (SwatchItem sw : swatches) {
            int y = sw.baseY() - scrollY;
            if (y < viewTop - 16 || y > viewBottom) continue;
            int col = HypeUiTheme.parseHex(sw.hexSupplier().get(), 0x141417);
            HypeUiTheme.drawChamferedRect(ctx, sw.x(), y, 16, 16, 2, col);
            HypeUiTheme.drawChamferedBorder(ctx, sw.x(), y, 16, 16, 2, HypeUiTheme.border());
            ctx.fill(sw.x() + 3, y + 1, sw.x() + 13, y + 2, 0x26FFFFFF);
        }
        int contentHeight = Math.max(1, cursorY - viewTop + 12);
        int viewHeight = Math.max(1, viewBottom - viewTop);
        if (contentHeight > viewHeight) {
            int barX = x + width - 4;
            ctx.fill(barX, viewTop, barX + 3, viewBottom, 0xFF141419);
            int thumbH = Math.max(18, (int) ((double) viewHeight * viewHeight / contentHeight));
            int maxScroll = contentHeight - viewHeight;
            int thumbY = viewTop + (int) ((double) scrollY / Math.max(1, maxScroll) * (viewHeight - thumbH));
            boolean barHover = draggingScrollbar || (mouseX >= barX - 2 && mouseX <= barX + 5 && mouseY >= viewTop && mouseY <= viewBottom);
            int thumbCol = barHover ? HypeUiTheme.accentWarn() : 0xFF666678;
            ctx.fill(barX, thumbY, barX + 3, thumbY + thumbH, thumbCol);
            ctx.fill(barX, thumbY, barX + 3, thumbY + 1, 0xFFCBCBD6);
        }
    }

    private static String formatDouble(double d) {
        if (Math.abs(d - Math.rint(d)) < 1e-6) {
            return Long.toString(Math.round(d));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", d);
    }
}
