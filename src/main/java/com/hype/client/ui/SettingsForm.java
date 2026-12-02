package com.hype.client.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Clean, scrollable flat form builder for Settings and Rule Editor screens.
 * Supports live-updating info rows, hex color swatches, and tight scissor clipping.
 */
public class SettingsForm {
    public record ButtonDef(String label, int accentColor, Runnable action) {}

    private record ScrollWidget(ClickableWidget widget, int baseY) {}

    private record LabelItem(int baseY, int maxWidth, Supplier<String> textSupplier, Supplier<Integer> colorSupplier, boolean isHeader) {}

    private record SwatchItem(int baseY, int x, Supplier<String> hexSupplier) {}

    private record RowBand(int baseY, int height) {}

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
    private int cursorY;
    private int scrollY = 0;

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

    public void setScrollY(int target) {
        int maxScroll = Math.max(0, (cursorY - viewTop + 12) - (viewBottom - viewTop));
        this.scrollY = Math.max(0, Math.min(maxScroll, target));
        applyScroll();
    }

    public void scrollBy(double wheelDelta) {
        setScrollY(scrollY - (int) Math.round(wheelDelta * 22.0));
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

    public void toggleRow(String label, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        rowBands.add(new RowBand(cursorY - 1, 20));
        labels.add(new LabelItem(cursorY + 6, Math.max(20, width - 88), () -> label, HypeUiTheme::textSecondary, false));
        int bw = 72;
        int bx = x + width - bw - 8;
        FlatButton btn = new FlatButton(bx, cursorY, bw, 18, Text.literal(Boolean.TRUE.equals(getter.get()) ? "ON" : "OFF"), () -> {
            boolean next = !Boolean.TRUE.equals(getter.get());
            setter.accept(next);
        }) {
            @Override
            public void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
                boolean val = Boolean.TRUE.equals(getter.get());
                setMessage(Text.literal(val ? "ON" : "OFF"));
                accent(val ? HypeUiTheme.accentPositive() : HypeUiTheme.border());
                super.renderWidget(ctx, mouseX, mouseY, delta);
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
        TextFieldWidget tf = new TextFieldWidget(tr, fx, cursorY, fw, 18, Text.empty());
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

        TextFieldWidget tf = new TextFieldWidget(tr, rx + 22, cursorY, totalW - 22, 18, Text.empty());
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
        TextFieldWidget tf = new TextFieldWidget(tr, rx + 24, cursorY, totalW - 48, 18, Text.empty());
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
        TextFieldWidget tf = new TextFieldWidget(tr, rx + 24, cursorY, totalW - 48, 18, Text.empty());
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
        for (int i = 0; i < rowBands.size(); i++) {
            RowBand rb = rowBands.get(i);
            int y = rb.baseY() - scrollY;
            if (y + rb.height() < viewTop || y > viewBottom) continue;
            int bg = (i & 1) == 0 ? 0x2E1C1C23 : 0x1A18181E;
            ctx.fill(x - 2, y, x + width - 6, y + rb.height(), bg);
            ctx.fill(x - 2, y + rb.height() - 1, x + width - 6, y + rb.height(), 0x222E2E38);
        }
        for (LabelItem item : labels) {
            int y = item.baseY() - scrollY;
            if (y < viewTop - 12 || y > viewBottom) continue;
            String txt = item.textSupplier().get();
            if (txt == null) txt = "";
            if (item.isHeader()) {
                int hdrW = Math.max(20, width - 6);
                ctx.fill(x - 2, y - 3, x + hdrW, y + 12, HypeUiTheme.panel());
                ctx.fill(x - 2, y - 3, x, y + 12, HypeUiTheme.accentLive());
                ctx.fill(x - 2, y + 11, x + hdrW, y + 12, HypeUiTheme.border());
            }
            int textX = item.isHeader() ? (x + 5) : (x + 2);
            int maxW = item.isHeader() ? Math.max(20, item.maxWidth() - 8) : item.maxWidth();
            if (tr.getWidth(txt) > maxW) {
                txt = tr.trimToWidth(txt, Math.max(12, maxW - 6)) + "..";
            }
            ctx.drawText(tr, txt, textX, y, item.colorSupplier().get(), false);
        }
        for (SwatchItem sw : swatches) {
            int y = sw.baseY() - scrollY;
            if (y < viewTop - 16 || y > viewBottom) continue;
            int col = HypeUiTheme.parseHex(sw.hexSupplier().get(), 0x141417);
            HypeUiTheme.drawPanel(ctx, sw.x(), y, 16, 16, col, HypeUiTheme.border());
        }
        int contentHeight = Math.max(1, cursorY - viewTop + 12);
        int viewHeight = Math.max(1, viewBottom - viewTop);
        if (contentHeight > viewHeight) {
            int barX = x + width - 4;
            ctx.fill(barX, viewTop, barX + 3, viewBottom, 0xFF18181E);
            int thumbH = Math.max(18, (int) ((double) viewHeight * viewHeight / contentHeight));
            int maxScroll = contentHeight - viewHeight;
            int thumbY = viewTop + (int) ((double) scrollY / Math.max(1, maxScroll) * (viewHeight - thumbH));
            ctx.fill(barX, thumbY, barX + 3, thumbY + thumbH, 0xFF666678);
            ctx.fill(barX, thumbY, barX + 3, thumbY + 1, 0xFF9E9EA8);
        }
    }

    private static String formatDouble(double d) {
        if (Math.abs(d - Math.rint(d)) < 1e-6) {
            return Long.toString(Math.round(d));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", d);
    }
}
