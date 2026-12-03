package com.hype.client.ui;

import com.google.gson.Gson;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.world.HypeWorldState;
import com.hype.i18n.HypeText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.world.level.storage.LevelSummary;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Reads saved worlds' hype_world.json asynchronously and renders flat matte mode badges
 * on SelectWorldScreen rows plus resolves the latest studio world for TitleScreen quick-launch.
 */
public final class HypeWorldListBadgeHelper {
    private static final Gson GSON = new Gson();
    private static final Optional<HypeWorldState> LOADING_SENTINEL = Optional.empty();
    private static final Map<String, Optional<HypeWorldState>> CACHE = new ConcurrentHashMap<>();

    public enum WorldFilter {
        ALL("Tümü", "All"),
        PINNED("Sabitli", "Pinned"),
        PIT_TNT("TNT Çukuru", "TNT Pit"),
        SKY_PARKOUR("Sky Parkur", "Sky Parkour"),
        SPIRAL_PARKOUR("Spiral", "Spiral"),
        CLASSIC("Klasik", "Classic");

        private final String tr;
        private final String en;

        WorldFilter(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }
    }

    private HypeWorldListBadgeHelper() {}

    public static void invalidateCache() {
        CACHE.clear();
    }

    public static Optional<HypeWorldState> readWorldMetaSync(Path worldDir) {
        if (worldDir == null) return Optional.empty();
        Path meta = worldDir.resolve("hype_world.json");
        if (!Files.isRegularFile(meta)) return Optional.empty();
        try {
            String raw = Files.readString(meta, StandardCharsets.UTF_8);
            HypeWorldState parsed = GSON.fromJson(raw, HypeWorldState.class);
            if (parsed == null || parsed.mode == null) return Optional.empty();
            return Optional.of(parsed);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    public static void renderWorldBadge(DrawContext ctx, LevelSummary level, int x, int y, int entryWidth) {
        if (!TitleScreenStudioHelper.isCustomThemeEnabled() || level == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.textRenderer == null || mc.getLevelStorage() == null) return;

        String folderName = level.getName();
        if (folderName == null || folderName.isBlank()) return;

        Optional<HypeWorldState> cached = CACHE.get(folderName);
        if (cached == null) {
            CACHE.put(folderName, LOADING_SENTINEL);
            Path savesDir = mc.getLevelStorage().getSavesDirectory();
            Path worldDir = savesDir.resolve(folderName);
            CompletableFuture.runAsync(() -> CACHE.put(folderName, readWorldMetaSync(worldDir)));
            return;
        }
        if (cached.isEmpty()) return;

        GameModeType mode = cached.get().mode;
        boolean isSkyParkour = mode == GameModeType.PARKOUR
                && cached.get().parkourMapType == HypeConfig.ParkourMapType.SKY;
        boolean tr = HypeText.isTurkish();
        String label = switch (mode) {
            case PIT_TNT -> tr ? "TNT STADYUM" : "TNT PIT";
            case PARKOUR -> isSkyParkour
                    ? (tr ? "SKY PARKUR" : "SKY PARKOUR")
                    : (tr ? "SPİRAL PARKUR" : "SPIRAL PARKOUR");
            case NONE, ALL -> tr ? "BOŞ STÜDYO" : "FREE STUDIO";
        };
        int bg = switch (mode) {
            case PIT_TNT -> 0xFF281619;
            case PARKOUR -> isSkyParkour ? 0xFF14242A : 0xFF15261C;
            case NONE, ALL -> 0xFF17212A;
        };
        int border = switch (mode) {
            case PIT_TNT -> HypeUiTheme.accentLive();
            case PARKOUR -> isSkyParkour ? 0xFF56AED4 : HypeUiTheme.accentPositive();
            case NONE, ALL -> 0xFF56AED4;
        };
        int fg = switch (mode) {
            case PIT_TNT -> 0xFFF29B9B;
            case PARKOUR -> isSkyParkour ? 0xFF8BE8F5 : 0xFF8BE2AD;
            case NONE, ALL -> 0xFF8BD0EC;
        };

        TextRenderer textRenderer = mc.textRenderer;
        int pillW = textRenderer.getWidth(label) + 10;
        int px = x + entryWidth - pillW - 6;
        int py = y + 2;
        if (px <= x + 36) return;
        HypeUiTheme.drawPill(ctx, textRenderer, px, py, label, bg, border, fg);
    }

    public static String modeBadgeLabel(Optional<HypeWorldState> meta, boolean tr) {
        if (meta == null || meta.isEmpty() || meta.get().mode == null) {
            return tr ? "KLASİK" : "CLASSIC";
        }
        GameModeType mode = meta.get().mode;
        boolean isSkyParkour = mode == GameModeType.PARKOUR
                && meta.get().parkourMapType == HypeConfig.ParkourMapType.SKY;
        return switch (mode) {
            case PIT_TNT -> tr ? "TNT STADYUM" : "TNT PIT";
            case PARKOUR -> isSkyParkour
                    ? (tr ? "SKY PARKUR" : "SKY PARKOUR")
                    : (tr ? "SPİRAL PARKUR" : "SPIRAL PARKOUR");
            case NONE, ALL -> tr ? "BOŞ STÜDYO" : "FREE STUDIO";
        };
    }

    public static int modeAccentColor(Optional<HypeWorldState> meta) {
        if (meta == null || meta.isEmpty() || meta.get().mode == null) {
            return HypeUiTheme.accentWarn();
        }
        GameModeType mode = meta.get().mode;
        boolean isSkyParkour = mode == GameModeType.PARKOUR
                && meta.get().parkourMapType == HypeConfig.ParkourMapType.SKY;
        return switch (mode) {
            case PIT_TNT -> HypeUiTheme.accentLive();
            case PARKOUR -> isSkyParkour ? 0xFF56AED4 : HypeUiTheme.accentPositive();
            case NONE, ALL -> 0xFF56AED4;
        };
    }

    public static boolean isWorldPinned(String folderName, Optional<HypeWorldState> meta) {
        if (folderName != null && !folderName.isBlank()) {
            var pinnedList = ConfigManager.get().config().system.pinnedWorldFolders;
            if (pinnedList != null && pinnedList.contains(folderName)) {
                return true;
            }
        }
        return meta != null && meta.isPresent() && meta.get().pinned;
    }

    public static boolean toggleWorldPin(String folderName) {
        if (folderName == null || folderName.isBlank()) return false;
        var sys = ConfigManager.get().config().system;
        if (sys.pinnedWorldFolders == null) {
            sys.pinnedWorldFolders = new java.util.ArrayList<>();
        }
        boolean nowPinned;
        if (sys.pinnedWorldFolders.contains(folderName)) {
            sys.pinnedWorldFolders.remove(folderName);
            nowPinned = false;
        } else {
            sys.pinnedWorldFolders.add(folderName);
            nowPinned = true;
        }
        ConfigManager.get().saveConfig();
        return nowPinned;
    }

    public static boolean matchesCategory(Optional<HypeWorldState> meta, WorldFilter filter, boolean pinned) {
        if (filter == null || filter == WorldFilter.ALL) return true;
        if (filter == WorldFilter.PINNED) return pinned;
        if (meta == null || meta.isEmpty() || meta.get().mode == null) {
            return filter == WorldFilter.CLASSIC;
        }
        GameModeType mode = meta.get().mode;
        boolean isSky = mode == GameModeType.PARKOUR
                && meta.get().parkourMapType == HypeConfig.ParkourMapType.SKY;
        return switch (filter) {
            case PIT_TNT -> mode == GameModeType.PIT_TNT;
            case SKY_PARKOUR -> mode == GameModeType.PARKOUR && isSky;
            case SPIRAL_PARKOUR -> mode == GameModeType.PARKOUR && !isSky;
            case CLASSIC -> mode == GameModeType.NONE || mode == GameModeType.ALL;
            default -> true;
        };
    }

    public static String formatRelativeTime(long lastPlayedMs, long nowMs, boolean isTr) {
        if (lastPlayedMs <= 0L) {
            return isTr ? "Hiç oynanmadı" : "Never played";
        }
        long diffSec = Math.max(0L, (nowMs - lastPlayedMs) / 1000L);
        if (diffSec < 60L) {
            return isTr ? "Az önce" : "Just now";
        }
        long mins = diffSec / 60L;
        if (mins < 60L) {
            return isTr ? (mins + " dk önce") : (mins + "m ago");
        }
        long hours = mins / 60L;
        if (hours < 24L) {
            return isTr ? (hours + " sa önce") : (hours + "h ago");
        }
        long days = hours / 24L;
        if (days < 30L) {
            return isTr ? (days + " gün önce") : (days + "d ago");
        }
        long months = days / 30L;
        return isTr ? (months + " ay önce") : (months + "mo ago");
    }

    public record StudioWorldSummary(
        String folderName,
        long lastModifiedMs,
        Optional<HypeWorldState> meta,
        boolean pinned
    ) {}

    public record StudioSavesOverview(
        int totalWorlds,
        int studioWorlds,
        int pinnedWorlds,
        Optional<StudioWorldSummary> latestStudioWorld,
        Optional<StudioWorldSummary> latestAnyWorld
    ) {
        public static final StudioSavesOverview EMPTY = new StudioSavesOverview(0, 0, 0, Optional.empty(), Optional.empty());
    }

    public static StudioSavesOverview scanStudioSummary(Path savesDir) {
        if (savesDir == null || !Files.isDirectory(savesDir)) {
            return StudioSavesOverview.EMPTY;
        }
        int total = 0;
        int studio = 0;
        int pinnedCount = 0;
        StudioWorldSummary latestStudio = null;
        StudioWorldSummary latestAny = null;
        try (Stream<Path> dirs = Files.list(savesDir)) {
            for (Path p : dirs.toList()) {
                if (!Files.isDirectory(p)) continue;
                Path levelDat = p.resolve("level.dat");
                if (!Files.isRegularFile(levelDat)) continue;
                total++;
                String folder = p.getFileName().toString();
                long mtime = 0L;
                try {
                    mtime = Files.getLastModifiedTime(levelDat).toMillis();
                } catch (Exception ignored) {
                }
                Optional<HypeWorldState> meta = readWorldMetaSync(p);
                boolean pinned = isWorldPinned(folder, meta);
                if (pinned) pinnedCount++;
                StudioWorldSummary summary = new StudioWorldSummary(folder, mtime, meta, pinned);
                if (latestAny == null || mtime > latestAny.lastModifiedMs()) {
                    latestAny = summary;
                }
                if (meta.isPresent()) {
                    studio++;
                    if (latestStudio == null || mtime > latestStudio.lastModifiedMs()) {
                        latestStudio = summary;
                    }
                }
            }
        } catch (Exception ignored) {
            return StudioSavesOverview.EMPTY;
        }
        return new StudioSavesOverview(
            total,
            studio,
            pinnedCount,
            Optional.ofNullable(latestStudio),
            Optional.ofNullable(latestAny)
        );
    }

    public static Optional<String> findMostRecentStudioWorld() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getLevelStorage() == null) return Optional.empty();
        return scanStudioSummary(mc.getLevelStorage().getSavesDirectory())
            .latestStudioWorld()
            .map(StudioWorldSummary::folderName);
    }
}
