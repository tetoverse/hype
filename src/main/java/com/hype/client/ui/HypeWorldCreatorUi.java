package com.hype.client.ui;

import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.world.HypeWorldManager;
import com.hype.i18n.HypeText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.FlatLevelGeneratorPresets;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import org.lwjgl.glfw.GLFW;

/**
 * Custom anti-AI-slop Void Studio World Creation UI replacing vanilla CreateWorldScreen tabs.
 * Full-card clickable mode schematics live outside com.hype.mixin.* so CreateWorldScreenMixin stays clean.
 */
public class HypeWorldCreatorUi {
    public interface Host {
        CreateWorldScreen hype$asScreen();
        WorldCreator hype$getWorldCreator();
        <T extends Element & Drawable & Selectable> T hype$addWidget(T widget);
        void hype$clearWidgets();
        void hype$invokeCreateLevel();
        void hype$invokeOnCloseScreen();
    }

    private static final Identifier ICON_TNT = Identifier.of("hype", "textures/gui/icons/tnt.png");
    private static final Identifier ICON_FLAG = Identifier.of("hype", "textures/gui/icons/flag.png");
    private static final Identifier ICON_BOLT = Identifier.of("hype", "textures/gui/icons/bolt.png");
    private static volatile GameModeType pendingPresetMode = null;
    private static volatile HypeConfig.ParkourMapType pendingPresetParkourType = null;

    private final Host host;
    private final WorldCreator worldCreator;
    private GameModeType selectedMode = GameModeType.PIT_TNT;
    private HypeConfig.ParkourMapType selectedParkourType = HypeConfig.ParkourMapType.SKY;
    private boolean creativeMode = true;
    private boolean customWorldName = false;
    private String worldName = defaultNameFor(GameModeType.PIT_TNT);
    private TextFieldWidget nameField;

    private int cardW;
    private int cardH;
    private int cardY;
    private int cardGap;
    private int cardStartX;
    private int controlsY;

    public static void openWithPreset(MinecraftClient mc, Screen parent, GameModeType mode, HypeConfig.ParkourMapType parkourType) {
        pendingPresetMode = mode;
        pendingPresetParkourType = parkourType;
        if (mc != null) {
            CreateWorldScreen.create(mc, parent);
        }
    }

    public HypeWorldCreatorUi(Host host) {
        this.host = host;
        this.worldCreator = host.hype$getWorldCreator();
        GameModeType presetMode = pendingPresetMode;
        HypeConfig.ParkourMapType presetParkour = pendingPresetParkourType;
        pendingPresetMode = null;
        pendingPresetParkourType = null;
        if (presetParkour != null) {
            this.selectedParkourType = presetParkour;
        }
        if (presetMode != null) {
            this.selectedMode = presetMode;
            this.worldName = defaultNameFor(presetMode);
        }
    }

    public void init(int width, int height, TextRenderer tr) {
        host.hype$clearWidgets();

        int panelW = Math.min(560, width - 16);
        int panelH = Math.min(324, height - 12);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        boolean showSubToggle = selectedMode == GameModeType.PARKOUR;
        this.cardGap = 8;
        this.cardW = Math.max(100, (panelW - 32 - cardGap * 2) / 3);
        this.cardH = showSubToggle
                ? Math.max(66, Math.min(104, panelH - 194))
                : Math.max(76, Math.min(118, panelH - 178));
        this.cardStartX = px + 16;
        this.cardY = py + 38;

        GameModeType[] modes = {GameModeType.PIT_TNT, GameModeType.PARKOUR, GameModeType.NONE};
        for (int i = 0; i < modes.length; i++) {
            final GameModeType mode = modes[i];
            int cx = cardStartX + i * (cardW + cardGap);
            host.hype$addWidget(new ModeCardWidget(cx, cardY, cardW, cardH, mode, () -> {
                selectedMode = mode;
                if (!customWorldName) {
                    worldName = defaultNameFor(mode);
                    if (nameField != null) {
                        nameField.setText(worldName);
                    }
                }
                init(width, height, tr);
            }));
        }

        if (showSubToggle) {
            int subY = cardY + cardH + 6;
            int halfSubW = (panelW - 40) / 2;
            host.hype$addWidget(new FlatButton(
                px + 16, subY, halfSubW, 16,
                Text.literal(HypeText.tr("Sky Parkur (60 Ada • 4 Biyom)", "Sky Parkour (60 Islands • 4 Biomes)")),
                () -> {
                    selectedParkourType = HypeConfig.ParkourMapType.SKY;
                    if (!customWorldName) worldName = defaultNameFor(GameModeType.PARKOUR);
                    init(width, height, tr);
                }
            ).accent(selectedParkourType == HypeConfig.ParkourMapType.SKY ? HypeUiTheme.accentPositive() : 0));
            host.hype$addWidget(new FlatButton(
                px + 24 + halfSubW, subY, halfSubW, 16,
                Text.literal(HypeText.tr("Spiral Parkur (Klasik Kule)", "Spiral Parkour (Classic Tower)")),
                () -> {
                    selectedParkourType = HypeConfig.ParkourMapType.SPIRAL;
                    if (!customWorldName) worldName = defaultNameFor(GameModeType.PARKOUR);
                    init(width, height, tr);
                }
            ).accent(selectedParkourType == HypeConfig.ParkourMapType.SPIRAL ? HypeUiTheme.accentPositive() : 0));
        }

        this.controlsY = showSubToggle ? (cardY + cardH + 38) : (cardY + cardH + 22);
        int fieldW = Math.max(120, panelW - 180);
        nameField = new StudioTextField(tr, px + 16, controlsY, fieldW, 20, Text.empty())
            .focusAccent(modeAccent(selectedMode));
        nameField.setMaxLength(40);
        nameField.setText(worldName);
        nameField.setChangedListener(text -> {
            worldName = text;
            customWorldName = !text.isBlank() && !isDefaultModeName(text);
        });
        host.hype$addWidget(nameField);

        int gmW = Math.max(110, panelW - fieldW - 40);
        host.hype$addWidget(new FlatButton(
            px + 24 + fieldW, controlsY, gmW, 20,
            Text.literal(creativeMode ? HypeText.tr("Mod: Yaratıcı", "Mode: Creative") : HypeText.tr("Mod: Hayatta Kalma", "Mode: Survival")),
            () -> {
                creativeMode = !creativeMode;
                init(width, height, tr);
            }
        ));

        int btnY = py + panelH - 30;
        int btnW = (panelW - 44) / 2;
        host.hype$addWidget(new FlatButton(
            px + 16, btnY, btnW, 22,
            Text.literal(HypeText.tr("İptal", "Cancel")),
            host::hype$invokeOnCloseScreen
        ));

        host.hype$addWidget(new FlatButton(
            px + 28 + btnW, btnY, btnW, 22,
            Text.literal(HypeText.tr("Dünyayı Oluştur", "Create World")),
            this::createConfiguredWorld
        ).accent(HypeUiTheme.accentPositive()));

        host.hype$asScreen().setFocused(nameField);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            host.hype$invokeOnCloseScreen();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && nameField != null && nameField.isFocused()) {
            createConfiguredWorld();
            return true;
        }
        if (nameField != null && nameField.isFocused() && nameField.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return false;
    }

    public void render(DrawContext ctx, TextRenderer tr, int width, int height, int mouseX, int mouseY, float delta) {
        long nowMs = System.currentTimeMillis();
        ctx.fill(0, 0, width, height, 0xFF0C0C11);
        // Subtle matte studio architectural grid + framing marks
        for (int x = 0; x < width; x += 32) {
            ctx.fill(x, 0, x + 1, height, 0xFF13131A);
        }
        for (int y = 0; y < height; y += 32) {
            ctx.fill(0, y, width, y + 1, 0xFF13131A);
        }

        int panelW = Math.min(560, width - 16);
        int panelH = Math.min(324, height - 12);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        int activeAccent = modeAccent(selectedMode);
        HypeUiTheme.drawStudioCard(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border(), activeAccent, true);
        ctx.fill(px + 3, py + 1, px + panelW - 1, py + 28, HypeUiTheme.panel());
        HypeUiTheme.drawHeaderSweepGlint(ctx, px + 4, py + 2, panelW - 8, 25, nowMs);
        ctx.fill(px + 3, py + 28, px + panelW - 1, py + 29, HypeUiTheme.border());

        TitleScreenStudioHelper.drawBrandHeaderLogo(ctx, px + 10, py + 8, true);
        String subtitle = HypeText.tr("Yeni Stüdyo Dünyası • Void", "New Studio World • Void");
        int subW = tr.getWidth(subtitle);
        ctx.drawText(tr, subtitle, px + panelW - subW - 10, py + 10, HypeUiTheme.textSecondary(), false);

        int lblY = this.controlsY;
        ctx.drawText(tr, HypeText.tr("Dünya Adı", "World Name"), px + 16, lblY - 12, HypeUiTheme.textSecondary(), false);
        ctx.drawText(tr, HypeText.tr("Oyun Modu", "Game Mode"), px + 24 + Math.max(120, panelW - 180), lblY - 12, HypeUiTheme.textSecondary(), false);

        String info = HypeText.tr(
            "Otomatik: Temiz Void haritası, öğlen güneşli hava, doğal mob kapalı, eşya koruma açık.",
            "Auto setup: Clean Void world, noon clear sky, natural mob spawn off, keepInventory on."
        );
        HypeUiTheme.drawMetricWell(ctx, px + 16, lblY + 23, panelW - 32, 16);
        ctx.drawText(tr, trim(tr, info, panelW - 42), px + 21, lblY + 27, 0xFF8C8C9E, false);

        for (Element child : host.hype$asScreen().children()) {
            if (child instanceof Drawable drawable) {
                drawable.render(ctx, mouseX, mouseY, delta);
            }
        }
        HypePixelParticles.spawnAmbientMotes(
            HypePixelParticles.CHANNEL_UI, width, height, 14,
            new int[]{activeAccent, HypeUiTheme.accentWarn(), 0xFF68687A}
        );
        HypePixelParticles.tickAndRender(ctx, HypePixelParticles.CHANNEL_UI);
    }

    private class ModeCardWidget extends PressableWidget {
        private final GameModeType mode;
        private final Runnable onSelect;

        ModeCardWidget(int x, int y, int width, int height, GameModeType mode, Runnable onSelect) {
            super(x, y, width, height, Text.literal(cardTitle(mode)));
            this.mode = mode;
            this.onSelect = onSelect;
        }

        @Override
        public void onPress() {
            int col = modeAccent(mode);
            HypePixelParticles.spawnRadialRing(
                HypePixelParticles.CHANNEL_UI,
                getX() + getWidth() * 0.5, getY() + getHeight() * 0.5,
                22, col, 8,
                new int[]{col, HypeUiTheme.textPrimary(), HypeUiTheme.accentWarn()}, 0.45
            );
            if (onSelect != null) {
                onSelect.run();
            }
        }

        @Override
        protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float delta) {
            TextRenderer tr = MinecraftClient.getInstance().textRenderer;
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean sel = selectedMode == mode;
            int accent = modeAccent(mode);
            int cBg = sel ? 0xFF1D1D25 : (isHovered() ? 0xFF21212A : HypeUiTheme.panel());
            int cBorder = sel ? accent : (isHovered() ? 0xFF4C4C5A : HypeUiTheme.border());
            HypeUiTheme.drawStudioCard(ctx, x, y, w, h, cBg, cBorder, sel ? accent : 0, sel);

            // Top header bar inside card
            Identifier icon = mode == GameModeType.PIT_TNT ? ICON_TNT : (mode == GameModeType.PARKOUR ? ICON_FLAG : ICON_BOLT);
            HypeUiTheme.drawIcon16(ctx, icon, x + 7, y + 6, 8, 8);
            ctx.drawText(tr, trim(tr, cardTitle(mode), w - 24), x + 19, y + 6, HypeUiTheme.textPrimary(), false);

            // Mini schematic preview area (shown when card has height >= 84)
            int bodyY = y + 20;
            if (h >= 86) {
                int schH = Math.min(34, h - 54);
                HypeUiTheme.drawMetricWell(ctx, x + 6, bodyY, w - 12, schH);
                drawSchematic(ctx, x + 6, bodyY, w - 12, schH, mode);
                bodyY += schH + 5;
            }

            ctx.drawText(tr, trim(tr, cardDesc1(mode), w - 12), x + 7, bodyY, HypeUiTheme.textSecondary(), false);
            if (bodyY + 22 <= y + h - 14) {
                ctx.drawText(tr, trim(tr, cardDesc2(mode), w - 12), x + 7, bodyY + 11, 0xFF7A7A8A, false);
            }

            // Bottom tag / active badge strip
            String badge = sel ? HypeText.tr("SEÇİLİ", "SELECTED") : modeTag(mode);
            int pillBg = sel ? 0xFF24242F : 0xFF141419;
            HypeUiTheme.drawPill(ctx, tr, x + 6, y + h - 16, badge, pillBg, sel ? accent : HypeUiTheme.border(), sel ? accent : HypeUiTheme.textSecondary());
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            this.appendDefaultNarrations(builder);
        }
    }

    private void drawSchematic(DrawContext ctx, int x, int y, int w, int h, GameModeType mode) {
        long now = System.currentTimeMillis();
        int midX = x + w / 2;
        if (mode == GameModeType.PIT_TNT) {
            // Left: mini glass pit tank + animated falling red TNT; Right: 3-tier MVP podium bars
            int tankX = x + Math.max(8, w / 5);
            int tankW = Math.min(26, w / 3);
            int tankY = y + 6;
            int tankH = h - 9;
            HypeUiTheme.drawBorder(ctx, tankX, tankY, tankW, tankH, 0xFF567890);
            ctx.fill(tankX + 2, tankY + tankH - 5, tankX + tankW - 2, tankY + tankH - 2, 0xFF4F6B7A);
            long cyc = now % 1800L;
            int tntY = cyc < 1100L
                ? (y + 2 + (int) Math.round((cyc / 1100.0) * Math.max(2, tankH - 9)))
                : (y + 2 + Math.max(2, tankH - 9));
            int tntCol = (cyc >= 1100L && ((cyc / 120L) & 1L) == 0L) ? 0xFFF8F8FA : HypeUiTheme.accentLive();
            ctx.fill(tankX + tankW / 2 - 2, tntY, tankX + tankW / 2 + 2, tntY + 4, tntCol);

            int podX = x + w - Math.max(30, w / 3) - 6;
            int base = y + h - 4;
            ctx.fill(podX, base - 10, podX + 6, base, 0xFFB8BEC8);      // #2
            ctx.fill(podX + 8, base - 16, podX + 16, base, 0xFFD4A338); // #1
            ctx.fill(podX + 18, base - 7, podX + 24, base, 0xFFC27D48); // #3
            int crownBob = ((now / 420L) & 1L) == 0L ? 0 : -1;
            ctx.fill(podX + 10, base - 19 + crownBob, podX + 14, base - 17 + crownBob, 0xFFF8F8FA);
        } else if (mode == GameModeType.PARKOUR) {
            if (selectedParkourType == HypeConfig.ParkourMapType.SKY) {
                // 4-biome floating horizontal islands gently bobbing on integer pixels
                int[] cols = {0xFFF49AC2, 0xFF56AED4, 0xFF3FA363, 0xFFA86BF0};
                int segW = Math.max(12, (w - 18) / 4);
                int baseY = y + h / 2;
                for (int s = 0; s < 4; s++) {
                    int ix = x + 7 + s * segW;
                    int bob = (int) Math.round(Math.sin(now / 520.0 + s * 1.4));
                    int iy = baseY + ((s & 1) == 0 ? 1 : -3) + bob;
                    int iw = Math.max(8, segW - 4);
                    ctx.fill(ix, iy, ix + iw, iy + 3, cols[s]);
                    ctx.fill(ix + 2, iy + 3, ix + iw - 2, iy + 5, 0xFF565864);
                    ctx.fill(ix + iw / 2 - 1, iy + 5, ix + iw / 2 + 1, iy + 7, 0xFFD4A338);
                }
            } else {
                // Rising spiral staircase blocks + animated climber pulse + gold finish node
                int steps = 5;
                int stepW = Math.max(8, (w - 20) / steps);
                int lit = (int) ((now / 360L) % steps);
                for (int s = 0; s < steps; s++) {
                    int sx = x + 10 + s * stepW;
                    int sy = y + h - 6 - s * Math.max(3, (h - 12) / steps);
                    int col = (s == steps - 1) ? 0xFFD4A338 : ((s & 1) == 0 ? HypeUiTheme.accentPositive() : 0xFF34748A);
                    ctx.fill(sx, sy, sx + stepW - 2, sy + 3, col);
                    if (s == lit) {
                        ctx.fill(sx + 2, sy - 3, sx + 5, sy, 0xFFF8F8FA);
                    }
                }
            }
        } else {
            // Clean architectural grid platform + pulsing corner beacons
            int pw = Math.min(54, w - 16);
            int px0 = midX - pw / 2;
            int py0 = y + h / 2 - 4;
            ctx.fill(px0, py0, px0 + pw, py0 + 8, 0xFF2B2B36);
            HypeUiTheme.drawBorder(ctx, px0, py0, pw, 8, 0xFF444454);
            int beacon = ((now / 480L) & 1L) == 0L ? 0xFF7CC0D8 : 0xFFF8F8FA;
            ctx.fill(px0, py0, px0 + 3, py0 + 3, beacon);
            ctx.fill(px0 + pw - 3, py0, px0 + pw, py0 + 3, beacon);
        }
    }

    private void createConfiguredWorld() {
        String cleanName = (worldName == null || worldName.isBlank()) ? defaultNameFor(selectedMode) : worldName.trim();
        worldCreator.setWorldName(cleanName);
        worldCreator.setGameMode(creativeMode ? WorldCreator.Mode.CREATIVE : WorldCreator.Mode.SURVIVAL);
        worldCreator.setDifficulty(Difficulty.NORMAL);
        worldCreator.setCheatsEnabled(true);
        worldCreator.setGenerateStructures(false);
        worldCreator.setBonusChestEnabled(false);

        for (WorldCreator.WorldType wt : worldCreator.getNormalWorldTypes()) {
            if (wt.preset().matchesKey(WorldPresets.FLAT)) {
                worldCreator.setWorldType(wt);
                break;
            }
        }

        worldCreator.applyModifier((registryManager, dimensions) -> {
            var preset = registryManager.get(RegistryKeys.FLAT_LEVEL_GENERATOR_PRESET)
                .getEntry(FlatLevelGeneratorPresets.THE_VOID);
            return preset.isPresent()
                ? dimensions.with(registryManager, new FlatChunkGenerator(preset.get().value().settings()))
                : dimensions;
        });

        GameRules rules = worldCreator.getGameRules();
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, null);
        rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
        rules.get(GameRules.KEEP_INVENTORY).set(true, null);
        rules.get(GameRules.DO_PATROL_SPAWNING).set(false, null);
        rules.get(GameRules.DO_TRADER_SPAWNING).set(false, null);
        rules.get(GameRules.FALL_DAMAGE).set(false, null);

        HypeWorldManager.get().setPendingParkourMapType(selectedParkourType);
        HypeWorldManager.get().setPendingWorldMode(selectedMode);
        host.hype$invokeCreateLevel();
    }

    private String defaultNameFor(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("TNT Stadyum", "TNT Stadium");
            case PARKOUR -> selectedParkourType == HypeConfig.ParkourMapType.SKY
                    ? HypeText.tr("Sky Parkur", "Sky Parkour")
                    : HypeText.tr("Spiral Parkur", "Spiral Parkour");
            default -> HypeText.tr("hype Stüdyo", "hype Studio");
        };
    }

    private static boolean isDefaultModeName(String s) {
        return "TNT Stadyum".equals(s) || "TNT Stadium".equals(s)
            || "Sky Parkur".equals(s) || "Sky Parkour".equals(s)
            || "Spiral Parkur".equals(s) || "Spiral Parkour".equals(s)
            || "hype Stüdyo".equals(s) || "hype Studio".equals(s);
    }

    private static int modeAccent(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeUiTheme.accentLive();
            case PARKOUR -> HypeUiTheme.accentPositive();
            default -> HypeUiTheme.accentWarn();
        };
    }

    private String modeTag(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> "MVP 1/2/3";
            case PARKOUR -> selectedParkourType == HypeConfig.ParkourMapType.SKY
                    ? HypeText.tr("60 Ada • 4 Biyom", "60 Isl • 4 Biomes")
                    : "8 CP";
            default -> "Void Pad";
        };
    }

    private String cardTitle(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("TNT Stadyum", "TNT Stadium");
            case PARKOUR -> selectedParkourType == HypeConfig.ParkourMapType.SKY
                    ? HypeText.tr("Sky Parkur", "Sky Parkour")
                    : HypeText.tr("Spiral Parkur", "Spiral Parkour");
            default -> HypeText.tr("Boş Stüdyo", "Empty Studio");
        };
    }

    private String cardDesc1(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("Stadyum + Dev Podyum", "Stadium + MVP Stage");
            case PARKOUR -> selectedParkourType == HypeConfig.ParkourMapType.SKY
                    ? HypeText.tr("Sakura • Şelale • Hisar", "Sakura • Temple • Citadel")
                    : HypeText.tr("281K Spiral Kule", "281K Spiral Tower");
            default -> HypeText.tr("Temiz Boşluk Dünyası", "Clean Void World");
        };
    }

    private String cardDesc2(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("İnişe Duyarlı TNT", "Landing-Aware TNT");
            case PARKOUR -> selectedParkourType == HypeConfig.ParkourMapType.SKY
                    ? HypeText.tr("Adım Düşüş + Oto Yenile", "Exact Fall + Auto Regen")
                    : HypeText.tr("8 Checkpoint + Trol", "8 Checkpoints + Chaos");
            default -> HypeText.tr("Başlangıç Platformu", "Studio Spawn Pad");
        };
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        return tr.trimToWidth(s, Math.max(8, maxW - 6)) + "..";
    }
}
