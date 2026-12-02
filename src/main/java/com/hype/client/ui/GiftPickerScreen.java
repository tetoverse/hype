package com.hype.client.ui;

import com.hype.i18n.HypeText;
import com.hype.live.GiftCatalog;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Searchable, tier-filtered flat matte gift catalog picker opened from RuleEditorScreen.
 */
public class GiftPickerScreen extends Screen {
    private record CardRect(int x, int y, int w, int h, GiftCatalog.GiftInfo gift) {}

    private final Screen parent;
    private final String currentSelection;
    private final Consumer<String> onSelected;

    private GiftCatalog.Tier activeTier = GiftCatalog.Tier.ALL;
    private String searchQuery = "";
    private int scrollY = 0;
    private boolean draggingScrollbar = false;
    private int lastGridX, lastGridY, lastGridW, lastGridBottom, lastTotalH, lastViewH, lastMaxScroll;
    private TextFieldWidget searchBox;
    private final List<CardRect> cards = new ArrayList<>();
    private final List<FlatButton> actionButtons = new ArrayList<>();

    public GiftPickerScreen(Screen parent, String currentSelection, Consumer<String> onSelected) {
        super(Text.literal(HypeText.tr("Hediye Kataloğu", "Gift Catalog")));
        this.parent = parent;
        this.currentSelection = currentSelection == null ? "" : currentSelection;
        this.onSelected = onSelected;
    }

    @Override
    public boolean shouldPause() {
        return parent != null && parent.shouldPause();
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    protected void init() {
        actionButtons.clear();
        boolean tr = HypeText.isTurkish();
        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 28);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        // Tier tabs row
        GiftCatalog.Tier[] tiers = GiftCatalog.Tier.values();
        int gap = 4;
        int tabAreaW = panelW - 28;
        int tabW = (tabAreaW - gap * (tiers.length - 1)) / tiers.length;
        for (int i = 0; i < tiers.length; i++) {
            final GiftCatalog.Tier t = tiers[i];
            addDrawableChild(new FlatButton(
                px + 14 + i * (tabW + gap),
                py + 30,
                tabW,
                18,
                Text.literal(t.label(tr)),
                () -> {
                    activeTier = t;
                    scrollY = 0;
                    clearAndInit();
                },
                () -> activeTier == t
            ).accent(HypeUiTheme.accentWarn()));
        }

        // Search input + Any (*) shortcut
        int anyW = 86;
        searchBox = new StudioTextField(
            this.textRenderer,
            px + 14,
            py + 54,
            panelW - 34 - anyW,
            18,
            Text.literal(HypeText.tr("Ara", "Search"))
        ).focusAccent(HypeUiTheme.accentWarn());
        searchBox.setMaxLength(48);
        searchBox.setText(searchQuery);
        searchBox.setPlaceholder(Text.literal(HypeText.tr("Hediye ara (ör. Rose, Lion)...", "Search gift (e.g. Rose, Lion)...")));
        searchBox.setChangedListener(q -> {
            searchQuery = q;
            scrollY = 0;
        });
        addDrawableChild(searchBox);
        setInitialFocus(searchBox);

        FlatButton anyBtn = new FlatButton(
            px + panelW - 14 - anyW,
            py + 54,
            anyW,
            18,
            Text.literal(HypeText.tr("Tümü (*)", "Any (*)")),
            () -> {
                onSelected.accept("*");
                close();
            }
        ).accent(HypeUiTheme.accentPositive())
         .tooltip(HypeText.tr("Tüm hediyeleri eşleştir (*)", "Match any gift (*)"));
        addDrawableChild(anyBtn);
        actionButtons.add(anyBtn);

        FlatButton cancelBtn = new FlatButton(
            px + panelW - 92,
            py + panelH - 26,
            78,
            18,
            Text.literal(HypeText.get("common.cancel")),
            this::close
        );
        addDrawableChild(cancelBtn);
        actionButtons.add(cancelBtn);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int next = scrollY - (int) Math.round(verticalAmount * 22.0);
        scrollY = Math.max(0, lastMaxScroll > 0 ? Math.min(lastMaxScroll, next) : next);
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (lastMaxScroll > 0) {
                int barX = lastGridX + lastGridW + 4;
                if (mouseX >= barX - 2 && mouseX <= barX + 6 && mouseY >= lastGridY && mouseY <= lastGridBottom) {
                    draggingScrollbar = true;
                    updateScrollFromMouse(mouseY);
                    return true;
                }
            }
            if (mouseX >= lastGridX && mouseX <= lastGridX + lastGridW && mouseY >= lastGridY && mouseY <= lastGridBottom) {
                for (CardRect c : cards) {
                    if (mouseX >= c.x() && mouseX <= c.x() + c.w() && mouseY >= c.y() && mouseY <= c.y() + c.h()) {
                        int tc = tierColor(c.gift().tier());
                        HypePixelParticles.spawnRadialRing(
                            HypePixelParticles.CHANNEL_UI,
                            c.x() + c.w() * 0.5,
                            c.y() + c.h() * 0.5,
                            18,
                            tc,
                            8,
                            new int[]{tc, 0xFFF8F8FA, HypeUiTheme.accentPositive()},
                            0.45
                        );
                        onSelected.accept(c.gift().name());
                        close();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingScrollbar && button == 0) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double my) {
        if (lastMaxScroll <= 0 || lastViewH <= 0) return;
        int thumbH = Math.max(16, (int) ((double) lastViewH * lastViewH / Math.max(1, lastTotalH)));
        int trackSpan = Math.max(1, lastViewH - thumbH);
        double norm = Math.max(0.0, Math.min(1.0, (my - lastGridY - thumbH / 2.0) / trackSpan));
        scrollY = (int) Math.round(norm * lastMaxScroll);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Explicit matte backdrop drawn inside render() so MC 1.21.1 blur doesn't wash out modal panel/cards.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, this.width, this.height, 0xCC0D0D11);
        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 28);
        int px = (this.width - panelW) / 2;
        int py = (this.height - panelH) / 2;

        HypeUiTheme.drawStudioCard(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border(), HypeUiTheme.accentWarn(), true);
        ctx.fill(px + 3, py + 2, px + panelW - 2, py + 24, HypeUiTheme.panel());
        HypeUiTheme.drawHeaderSweepGlint(ctx, px + 3, py + 2, panelW - 5, 22, System.currentTimeMillis());
        HypeUiTheme.drawPixelDitherRule(ctx, px + 3, py + 24, panelW - 5, HypeUiTheme.border(), 0xFF121217);
        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, px + 10, py + 6, false);
        ctx.drawText(this.textRenderer, HypeText.tr("Hediye Kataloğu", "Gift Catalog"), px + 60, py + 8, HypeUiTheme.textPrimary(), false);

        int gridX = px + 14;
        int gridY = py + 78;
        int gridW = panelW - 34;
        int gridBottom = py + panelH - 32;

        List<GiftCatalog.GiftInfo> items = GiftCatalog.filter(activeTier, searchQuery);
        String countBadge = items.size() + " " + HypeText.tr("hediye", "gifts");
        int cbW = this.textRenderer.getWidth(countBadge) + 12;
        HypeUiTheme.drawHexPill(ctx, this.textRenderer, px + panelW - cbW - 10, py + 6, countBadge, 0xFF1A1A22, HypeUiTheme.border(), HypeUiTheme.textSecondary());
        int cols = gridW >= 420 ? 3 : 2;
        int colGap = 6;
        int rowGap = 6;
        int cardW = (gridW - colGap * (cols - 1)) / cols;
        int cardH = 34;

        int totalRows = Math.max(1, (items.size() + cols - 1) / cols);
        int totalH = totalRows * (cardH + rowGap);
        int viewH = Math.max(40, gridBottom - gridY);
        int maxScroll = Math.max(0, totalH - viewH);
        if (scrollY > maxScroll) scrollY = maxScroll;
        this.lastGridX = gridX;
        this.lastGridY = gridY;
        this.lastGridW = gridW;
        this.lastGridBottom = gridBottom;
        this.lastTotalH = totalH;
        this.lastViewH = viewH;
        this.lastMaxScroll = maxScroll;

        cards.clear();
        ctx.enableScissor(gridX - 1, gridY, gridX + gridW + 1, gridBottom);
        for (int i = 0; i < items.size(); i++) {
            GiftCatalog.GiftInfo g = items.get(i);
            int col = i % cols;
            int row = i / cols;
            int cx = gridX + col * (cardW + colGap);
            int cy = gridY + row * (cardH + rowGap) - scrollY;
            if (cy + cardH < gridY || cy > gridBottom) continue;

            boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH
                && mouseY >= gridY && mouseY <= gridBottom;
            boolean selected = g.name().equalsIgnoreCase(currentSelection.trim());

            int railCol = tierColor(g.tier());
            int bg = selected ? 0xFF1F2722 : (hovered ? HypeUiTheme.panelRaised() : HypeUiTheme.panel());
            int bd = selected ? HypeUiTheme.accentPositive() : (hovered ? railCol : HypeUiTheme.border());
            HypeUiTheme.drawStudioCard(ctx, cx, cy, cardW, cardH, bg, bd, railCol, false);
            if (hovered || selected) {
                HypeUiTheme.drawHeaderSweepGlint(ctx, cx + 3, cy + 1, cardW - 6, 12, System.currentTimeMillis());
            }

            String coinStr = g.coins() + "c";
            int cw = this.textRenderer.getWidth(coinStr) + 12;
            int bx = cx + cardW - cw - 5;
            int by = cy + 8;
            HypeUiTheme.drawPixelHexBadge(ctx, bx, by, cw, 13, 0xFF121217, railCol);
            ctx.drawText(this.textRenderer, coinStr, bx + 6, by + 3, railCol, false);

            String name = g.name();
            int maxNameW = Math.max(30, cardW - cw - 20);
            if (this.textRenderer.getWidth(name) > maxNameW) {
                while (name.length() > 2 && this.textRenderer.getWidth(name + "..") > maxNameW) {
                    name = name.substring(0, name.length() - 1);
                }
                name += "..";
            }
            ctx.drawText(this.textRenderer, name, cx + 8, cy + 7, HypeUiTheme.textPrimary(), false);
            ctx.drawText(this.textRenderer, g.tier().label(HypeText.isTurkish()), cx + 8, cy + 19, HypeUiTheme.textSecondary(), false);
            cards.add(new CardRect(cx, cy, cardW, cardH, g));
        }
        ctx.disableScissor();

        if (maxScroll > 0) {
            int barX = gridX + gridW + 4;
            boolean barHover = draggingScrollbar || (mouseX >= barX - 2 && mouseX <= barX + 6 && mouseY >= gridY && mouseY <= gridBottom);
            HypeUiTheme.drawPixelScrollbar(
                ctx, barX, gridY, 4, viewH,
                scrollY, maxScroll, viewH, totalH,
                barHover, HypeUiTheme.accentWarn()
            );
        }

        if (items.isEmpty()) {
            HypeUiTheme.drawMetricWell(ctx, gridX, gridY + 4, gridW, 28);
            ctx.drawText(this.textRenderer, HypeText.tr("Eşleşen hediye yok", "No matching gifts"), gridX + 10, gridY + 14, HypeUiTheme.textSecondary(), false);
        }

        super.render(ctx, mouseX, mouseY, delta);
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, this.width, this.height, 10,
            new int[]{HypeUiTheme.accentWarn(), 0xFF56AED4, HypeUiTheme.accentLive()}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
        for (FlatButton b : actionButtons) {
            if (b.visible && b.isHovered() && b.getTooltipText() != null && !b.getTooltipText().isBlank()) {
                HypeUiTheme.drawTooltipBox(ctx, this.textRenderer, mouseX, mouseY, this.width, this.height, List.of(b.getTooltipText()), HypeUiTheme.accentPositive());
                break;
            }
        }
    }

    private static int tierColor(GiftCatalog.Tier tier) {
        return switch (tier) {
            case MINI -> 0xFF9E9EA8;
            case MEDIUM -> 0xFF56AED4;
            case HIGH -> 0xFFD4A338;
            case LEGENDARY, ALL -> 0xFFC94040;
        };
    }
}
