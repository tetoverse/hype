package com.hype.client.ui;

import com.hype.config.GameModeType;
import com.hype.game.world.HypeWorldManager;
import com.hype.i18n.HypeText;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.FlatLevelGeneratorPresets;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import org.lwjgl.glfw.GLFW;

/**
 * Custom anti-AI-slop Void Studio World Creation UI replacing vanilla CreateWorldScreen tabs.
 * Lives outside com.hype.mixin.* so CreateWorldScreenMixin stays completely free of inner classes.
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

    private final Host host;
    private final WorldCreator worldCreator;
    private GameModeType selectedMode = GameModeType.PIT_TNT;
    private boolean creativeMode = true;
    private boolean customWorldName = false;
    private String worldName = defaultNameFor(GameModeType.PIT_TNT);
    private TextFieldWidget nameField;

    private int cardW;
    private int cardH;
    private int cardY;
    private int cardGap;
    private int cardStartX;

    public HypeWorldCreatorUi(Host host) {
        this.host = host;
        this.worldCreator = host.hype$getWorldCreator();
    }

    public void init(int width, int height, TextRenderer tr) {
        host.hype$clearWidgets();

        int panelW = Math.min(540, width - 20);
        int panelH = Math.min(310, height - 16);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        this.cardGap = 8;
        this.cardW = Math.max(100, (panelW - 32 - cardGap * 2) / 3);
        this.cardH = Math.max(76, Math.min(104, panelH - 178));
        this.cardStartX = px + 16;
        this.cardY = py + 44;

        GameModeType[] modes = {GameModeType.PIT_TNT, GameModeType.PARKOUR, GameModeType.NONE};
        for (int i = 0; i < modes.length; i++) {
            final GameModeType mode = modes[i];
            int cx = cardStartX + i * (cardW + cardGap);
            host.hype$addWidget(new FlatButton(
                cx + 6, cardY + cardH - 22, cardW - 12, 16,
                Text.literal(selectedMode == mode ? HypeText.tr("SEÇİLİ", "SELECTED") : HypeText.tr("Seç", "Select")),
                () -> {
                    selectedMode = mode;
                    if (!customWorldName) {
                        worldName = defaultNameFor(mode);
                        if (nameField != null) {
                            nameField.setText(worldName);
                        }
                    }
                    init(width, height, tr);
                },
                () -> selectedMode == mode
            ).accent(selectedMode == mode ? modeAccent(mode) : 0));
        }

        int controlsY = cardY + cardH + 22;
        int fieldW = Math.max(120, panelW - 180);
        nameField = new TextFieldWidget(tr, px + 16, controlsY, fieldW, 20, Text.empty());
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

        int btnY = py + panelH - 32;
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
        ctx.fill(0, 0, width, height, 0xFF101014);
        int panelW = Math.min(540, width - 20);
        int panelH = Math.min(310, height - 16);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        HypeUiTheme.drawPanel(ctx, px, py, panelW, panelH, HypeUiTheme.bg(), HypeUiTheme.border());
        ctx.fill(px, py, px + panelW, py + 28, HypeUiTheme.panel());
        ctx.fill(px, py, px + 3, py + 28, HypeUiTheme.accentLive());
        ctx.fill(px, py + 28, px + panelW, py + 29, HypeUiTheme.border());

        ctx.drawText(tr, "hype studio", px + 10, py + 10, HypeUiTheme.textPrimary(), false);
        String subtitle = HypeText.tr("Yeni Stüdyo Dünyası (Temiz Boşluk)", "New Studio World (Clean Void)");
        int subW = tr.getWidth(subtitle);
        ctx.drawText(tr, subtitle, px + panelW - subW - 10, py + 10, HypeUiTheme.textSecondary(), false);

        GameModeType[] modes = {GameModeType.PIT_TNT, GameModeType.PARKOUR, GameModeType.NONE};
        for (int i = 0; i < modes.length; i++) {
            GameModeType mode = modes[i];
            int cx = cardStartX + i * (cardW + cardGap);
            boolean sel = selectedMode == mode;
            int accent = modeAccent(mode);
            int cBg = sel ? 0xFF1F1F27 : HypeUiTheme.panel();
            int cBorder = sel ? accent : HypeUiTheme.border();
            HypeUiTheme.drawPanel(ctx, cx, cardY, cardW, cardH, cBg, cBorder);
            ctx.fill(cx, cardY, cx + cardW, cardY + 2, sel ? accent : HypeUiTheme.border());

            String title = cardTitle(mode);
            ctx.drawText(tr, trim(tr, title, cardW - 12), cx + 7, cardY + 8, HypeUiTheme.textPrimary(), false);

            String desc1 = cardDesc1(mode);
            String desc2 = cardDesc2(mode);
            ctx.drawText(tr, trim(tr, desc1, cardW - 12), cx + 7, cardY + 24, HypeUiTheme.textSecondary(), false);
            if (cardH >= 84) {
                ctx.drawText(tr, trim(tr, desc2, cardW - 12), cx + 7, cardY + 36, HypeUiTheme.textSecondary(), false);
            }
        }

        int controlsY = cardY + cardH + 22;
        ctx.drawText(tr, HypeText.tr("Dünya Adı", "World Name"), px + 16, controlsY - 12, HypeUiTheme.textSecondary(), false);
        ctx.drawText(tr, HypeText.tr("Oyun Modu", "Game Mode"), px + 24 + Math.max(120, panelW - 180), controlsY - 12, HypeUiTheme.textSecondary(), false);

        String info = HypeText.tr(
            "Otomatik: Boşluk haritası, öğlen güneşli hava, mob spawn kapalı, eşya koruma açık.",
            "Auto setup: Clean Void world, noon clear sky, natural mob spawn off, keepInventory on."
        );
        ctx.drawText(tr, trim(tr, info, panelW - 32), px + 16, controlsY + 26, 0xFF787886, false);

        for (Element child : host.hype$asScreen().children()) {
            if (child instanceof Drawable drawable) {
                drawable.render(ctx, mouseX, mouseY, delta);
            }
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

        HypeWorldManager.get().setPendingWorldMode(selectedMode);
        host.hype$invokeCreateLevel();
    }

    private static String defaultNameFor(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> "TNT Stadyum";
            case PARKOUR -> "Spiral Parkur";
            default -> "hype Stüdyo";
        };
    }

    private static boolean isDefaultModeName(String s) {
        return "TNT Stadyum".equals(s) || "Spiral Parkur".equals(s) || "hype Stüdyo".equals(s);
    }

    private static int modeAccent(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeUiTheme.accentLive();
            case PARKOUR -> HypeUiTheme.accentPositive();
            default -> HypeUiTheme.accentWarn();
        };
    }

    private static String cardTitle(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("TNT Çukuru Stadyumu", "TNT Pit Stadium");
            case PARKOUR -> HypeText.tr("Spiral Parkur", "Spiral Parkour");
            default -> HypeText.tr("Boş Stüdyo", "Empty Studio");
        };
    }

    private static String cardDesc1(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("Stadyum + Dev 1/2/3", "Stadium + Giant 1/2/3");
            case PARKOUR -> HypeText.tr("281K Spiral Kule", "281K Spiral Tower");
            default -> HypeText.tr("Temiz Boşluk Dünyası", "Clean Void World");
        };
    }

    private static String cardDesc2(GameModeType mode) {
        return switch (mode) {
            case PIT_TNT -> HypeText.tr("MVP Podyum + Canlı TNT", "MVP Podium + Live TNT");
            case PARKOUR -> HypeText.tr("8 Checkpoint + Trol/Destek", "8 Checkpoints + Effects");
            default -> HypeText.tr("Başlangıç Platformu", "Studio Spawn Pad");
        };
    }

    private static String trim(TextRenderer tr, String s, int maxW) {
        if (s == null) return "";
        if (tr.getWidth(s) <= maxW) return s;
        return tr.trimToWidth(s, Math.max(8, maxW - 6)) + "..";
    }
}
