package com.hype.game.pit;

import com.hype.block.AvatarBlockEntity;
import com.hype.block.ModBlocks;
import com.hype.block.MvpBillboardBlockEntity;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import com.hype.live.LiveService;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages the TNT / Pit Fill minigame: Studio Stadium generation, Giant 1/2/3 MVP Podium,
 * block-destroyer ranking, impact-aware TNT fuse, Win/Lose loop, and avatar block filling.
 */
public final class PitArenaManager {
    private static final PitArenaManager INSTANCE = new PitArenaManager();

    public enum TntType {
        NORMAL,
        FAST,
        MEGA,
        RAIN,
        CLUSTER,
        DRILL,
        NUKE
    }

    public record DestroyerScore(String name, String avatarUrl, int blocks) {}

    public record FloatingPopup(
        double x,
        double y,
        double z,
        String mainText,
        String subText,
        int accentArgb,
        long createdAtMs,
        long durationMs
    ) {}

    private static final class PendingRainDrop {
        final HypeConfig.TntProfile profile;
        final String senderName;
        final String senderAvatar;
        final String giftLabel;
        final double centerX;
        final double centerZ;
        final double spawnY;
        final double spread;
        final int initialFuse;
        final int impactFuse;
        final int floorY;
        final boolean waitsForLanding;
        final boolean protectArena;
        final boolean tntPlayerDamage;

        PendingRainDrop(
            HypeConfig.TntProfile profile, String senderName, String senderAvatar, String giftLabel,
            double centerX, double centerZ, double spawnY, double spread,
            int initialFuse, int impactFuse, int floorY,
            boolean waitsForLanding, boolean protectArena, boolean tntPlayerDamage
        ) {
            this.profile = profile;
            this.senderName = senderName;
            this.senderAvatar = senderAvatar;
            this.giftLabel = giftLabel;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.spawnY = spawnY;
            this.spread = spread;
            this.initialFuse = initialFuse;
            this.impactFuse = impactFuse;
            this.floorY = floorY;
            this.waitsForLanding = waitsForLanding;
            this.protectArena = protectArena;
            this.tntPlayerDamage = tntPlayerDamage;
        }
    }

    private static final class PendingDrillBlast {
        final double x;
        final double z;
        final int targetY;
        final String senderName;
        final String senderAvatar;
        int ticksRemaining;

        PendingDrillBlast(double x, double z, int targetY, String senderName, String senderAvatar, int ticksRemaining) {
            this.x = x;
            this.z = z;
            this.targetY = targetY;
            this.senderName = senderName;
            this.senderAvatar = senderAvatar;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private record PitStadiumPalette(
        BlockState primaryTile,
        BlockState secondaryTile,
        BlockState trim,
        BlockState borderBrick,
        BlockState axisStripe,
        BlockState frameInlay,
        BlockState gantryCap,
        BlockState lampMain,
        BlockState lampAccent,
        BlockState glassFloor,
        BlockState towerDecor
    ) {}

    private volatile boolean arenaBuilt = false;
    private volatile int wins = 0;
    private volatile int losses = 0;
    private volatile int winStreak = 0;
    private volatile int filledBlocks = 0;
    private volatile int highestFilledY = 65;
    private volatile int totalVolume = 1;
    private volatile double fillPercent = 0.0;
    private volatile int remainingTicks = 0;
    private volatile boolean roundEnded = false;
    private volatile int pendingResetTicks = -1;
    private volatile boolean hadFillThisRound = false;
    private volatile int shieldRemainingTicks = 0;
    private volatile boolean overdriveActive = false;
    private double autoFillAccumulator = 0.0;
    private int scanTickCounter = 0;
    private int rainTickCounter = 0;
    private volatile RegistryKey<World> arenaWorldKey = World.OVERWORLD;

    private final Map<String, DestroyerScore> roundDestroyers = new LinkedHashMap<>();
    private final Map<String, DestroyerScore> roundSupporters = new LinkedHashMap<>();
    private final Map<String, DestroyerScore> roundRescuers = new LinkedHashMap<>();
    private volatile List<DestroyerScore> podiumMvp = List.of();
    private volatile boolean podiumDirty = false;

    private final ConcurrentLinkedDeque<FloatingPopup> activePopups = new ConcurrentLinkedDeque<>();
    private final Deque<PendingRainDrop> pendingRainDrops = new ArrayDeque<>();
    private final List<PendingDrillBlast> pendingDrillBlasts = new ArrayList<>();

    private PitArenaManager() {}

    public static PitArenaManager get() {
        return INSTANCE;
    }

    public static int clampedWidth(HypeConfig.PitConfig pit) {
        return Math.max(3, Math.min(31, pit.width));
    }

    public static int clampedDepth(HypeConfig.PitConfig pit) {
        return Math.max(3, Math.min(31, pit.depth));
    }

    public static int clampedHeight(HypeConfig.PitConfig pit) {
        return Math.max(3, Math.min(48, pit.height));
    }

    public void loadFromConfig(ServerWorld world) {
        if (world != null) {
            this.arenaWorldKey = world.getRegistryKey();
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        this.arenaBuilt = pit.arenaBuilt;
        this.wins = Math.max(0, pit.savedWins);
        this.losses = Math.max(0, pit.savedLosses);
        this.totalVolume = Math.max(1, clampedWidth(pit) * clampedDepth(pit) * clampedHeight(pit));
        this.highestFilledY = pit.arenaOrigin.y + 1;
        if (this.remainingTicks <= 0) {
            this.remainingTicks = Math.max(20, pit.roundDurationSec * 20);
        }
        if (this.arenaBuilt && world != null) {
            scanPitInterior(world, pit, false);
            this.hadFillThisRound = this.filledBlocks > 0;
            syncPodiumBillboards(world, this.podiumMvp);
        }
    }

    private void persistScoreAndBuiltState() {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        pit.arenaBuilt = this.arenaBuilt;
        pit.savedWins = this.wins;
        pit.savedLosses = this.losses;
        ConfigManager.get().saveConfig();
    }

    public boolean isArenaBuilt() {
        return arenaBuilt;
    }

    public int getWins() {
        return wins;
    }

    public int getLosses() {
        return losses;
    }

    public void addWins(int delta) {
        wins = Math.max(0, wins + delta);
        persistScoreAndBuiltState();
    }

    public void addLosses(int delta) {
        losses = Math.max(0, losses + delta);
        persistScoreAndBuiltState();
    }

    public void resetScore() {
        wins = 0;
        losses = 0;
        winStreak = 0;
        persistScoreAndBuiltState();
    }

    public int getWinStreak() {
        return winStreak;
    }

    public boolean isShieldActive() {
        return shieldRemainingTicks > 0;
    }

    public int getShieldRemainingSeconds() {
        return Math.max(0, (shieldRemainingTicks + 19) / 20);
    }

    public boolean isOverdriveActive() {
        return overdriveActive && !roundEnded;
    }

    public void pushPopup(double x, double y, double z, String mainText, String subText, int accentArgb, long durationMs) {
        if (!ConfigManager.get().config().pit.floatingDamagePopupsEnabled) return;
        if (mainText == null || mainText.isBlank()) return;
        activePopups.addLast(new FloatingPopup(
            x, y, z, mainText, subText == null ? "" : subText,
            accentArgb, System.currentTimeMillis(), Math.max(600L, durationMs)
        ));
        while (activePopups.size() > 32) {
            activePopups.pollFirst();
        }
    }

    public List<FloatingPopup> getActivePopups() {
        long now = System.currentTimeMillis();
        activePopups.removeIf(p -> (now - p.createdAtMs()) >= p.durationMs());
        return List.copyOf(activePopups);
    }

    public void clearPopups() {
        activePopups.clear();
    }

    public int getFilledBlocks() {
        return filledBlocks;
    }

    public int getHighestFilledY() {
        return highestFilledY;
    }

    public int getTotalVolume() {
        return totalVolume;
    }

    public double getFillPercent() {
        return fillPercent;
    }

    public int getRemainingSeconds() {
        return Math.max(0, remainingTicks / 20);
    }

    public synchronized void recordBlocksDestroyed(ServerWorld world, String senderName, String avatarUrl, int count) {
        if (senderName == null || senderName.isBlank() || count <= 0) return;
        DestroyerScore prev = roundDestroyers.get(senderName);
        int total = (prev == null ? 0 : prev.blocks()) + count;
        String effectiveUrl = (avatarUrl != null && !avatarUrl.isBlank())
            ? avatarUrl
            : (prev != null && !prev.avatarUrl().isBlank() ? prev.avatarUrl() : "sim://" + senderName);
        roundDestroyers.put(senderName, new DestroyerScore(senderName, effectiveUrl, total));

        if (world != null && ConfigManager.get().config().pit.mvpLiveUpdate) {
            this.podiumMvp = computePodiumDisplayLocked();
            syncPodiumBillboards(world, this.podiumMvp);
        }
    }

    public synchronized void recordLiveSupporter(String senderName, String avatarUrl, int points) {
        if (senderName == null || senderName.isBlank() || points <= 0) return;
        DestroyerScore prev = roundSupporters.get(senderName);
        int total = (prev == null ? 0 : prev.blocks()) + points;
        String effectiveUrl = (avatarUrl != null && !avatarUrl.isBlank())
            ? avatarUrl
            : (prev != null && !prev.avatarUrl().isBlank() ? prev.avatarUrl() : "sim://" + senderName);
        roundSupporters.put(senderName, new DestroyerScore(senderName, effectiveUrl, total));
        if (ConfigManager.get().config().pit.mvpLiveUpdate) {
            this.podiumMvp = computePodiumDisplayLocked();
            this.podiumDirty = true;
        }
    }

    public synchronized List<DestroyerScore> getRoundTopDestroyers(int maxRows) {
        return computeTopDestroyersLocked(maxRows);
    }

    public synchronized DestroyerScore getCurrentRoundMvp() {
        List<DestroyerScore> top = computeTopDestroyersLocked(1);
        return top.isEmpty() ? null : top.get(0);
    }

    public List<DestroyerScore> getPodiumMvp() {
        return podiumMvp;
    }

    public synchronized void recordBlocksRescued(String ownerName, String avatarUrl, int count) {
        if (ownerName == null || ownerName.isBlank() || count <= 0) return;
        DestroyerScore prev = roundRescuers.get(ownerName);
        int total = (prev == null ? 0 : prev.blocks()) + count;
        String effectiveUrl = (avatarUrl != null && !avatarUrl.isBlank())
            ? avatarUrl
            : (prev != null && !prev.avatarUrl().isBlank() ? prev.avatarUrl() : "sim://" + ownerName);
        roundRescuers.put(ownerName, new DestroyerScore(ownerName, effectiveUrl, total));
    }

    public synchronized DestroyerScore getTopRescuer() {
        return roundRescuers.values().stream()
            .max(Comparator.comparingInt(DestroyerScore::blocks).thenComparing(DestroyerScore::name))
            .orElse(null);
    }

    public synchronized void resetRoundDestroyers() {
        roundDestroyers.clear();
        roundSupporters.clear();
        roundRescuers.clear();
    }

    public synchronized void refreshMvpPodiumFromRound(ServerWorld world) {
        this.podiumMvp = computePodiumDisplayLocked();
        this.podiumDirty = false;
        if (world != null && arenaBuilt) {
            syncPodiumBillboards(world, this.podiumMvp);
        }
    }

    private List<DestroyerScore> computePodiumDisplayLocked() {
        List<DestroyerScore> merged = new java.util.ArrayList<>(computeTopDestroyersLocked(3));
        if (merged.size() < 3 && !roundSupporters.isEmpty()) {
            var used = new java.util.HashSet<String>();
            for (DestroyerScore d : merged) used.add(d.name());
            roundSupporters.values().stream()
                .filter(s -> !used.contains(s.name()))
                .sorted(Comparator.comparingInt(DestroyerScore::blocks).reversed().thenComparing(DestroyerScore::name))
                .limit(3 - merged.size())
                .forEach(merged::add);
        }
        return List.copyOf(merged);
    }

    private List<DestroyerScore> computeTopDestroyersLocked(int maxRows) {
        return roundDestroyers.values().stream()
            .sorted(Comparator.comparingInt(DestroyerScore::blocks).reversed().thenComparing(DestroyerScore::name))
            .limit(Math.max(1, maxRows))
            .toList();
    }

    public boolean isInsidePitInterior(BlockPos pos) {
        if (!arenaBuilt || pos == null) return false;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int minX = pit.arenaOrigin.x + 1;
        int maxX = pit.arenaOrigin.x + clampedWidth(pit);
        int minY = pit.arenaOrigin.y + 1;
        int maxY = pit.arenaOrigin.y + clampedHeight(pit);
        int minZ = pit.arenaOrigin.z + 1;
        int maxZ = pit.arenaOrigin.z + clampedDepth(pit);
        return pos.getX() >= minX && pos.getX() <= maxX
            && pos.getY() >= minY && pos.getY() <= maxY
            && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }

    public boolean isArenaWorld(World world) {
        return world != null && world.getRegistryKey().equals(arenaWorldKey);
    }

    public ServerWorld resolveArenaWorld(MinecraftServer server, ServerWorld fallback) {
        if (arenaBuilt && server != null && arenaWorldKey != null) {
            ServerWorld arenaWorld = server.getWorld(arenaWorldKey);
            if (arenaWorld != null) {
                return arenaWorld;
            }
        }
        if (fallback != null) {
            return fallback;
        }
        return server != null ? server.getOverworld() : null;
    }

    public boolean isNearArena(double x, double y, double z, double margin) {
        if (!arenaBuilt) return false;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        double minX = pit.arenaOrigin.x - margin;
        double maxX = pit.arenaOrigin.x + clampedWidth(pit) + 1 + margin;
        double minY = pit.arenaOrigin.y - margin;
        double maxY = pit.arenaOrigin.y + clampedHeight(pit) + pit.platformOffsetY + margin;
        double minZ = pit.arenaOrigin.z - margin;
        double maxZ = pit.arenaOrigin.z + clampedDepth(pit) + 1 + margin;
        return x >= minX && x <= maxX
            && y >= minY && y <= maxY
            && z >= minZ && z <= maxZ;
    }

    public void notifyBlockPlaced(BlockPos pos) {
        if (isInsidePitInterior(pos)) {
            hadFillThisRound = true;
        }
    }

    public void markArenaOriginHere(ServerWorld world, BlockPos pos) {
        if (pos == null) return;
        if (world != null) {
            this.arenaWorldKey = world.getRegistryKey();
        }
        HypeConfig cfg = ConfigManager.get().config();
        cfg.pit.arenaOrigin = new HypeConfig.Pos3(pos.getX(), pos.getY(), pos.getZ());
        cfg.pit.arenaBuilt = true;
        ConfigManager.get().switchGameMode(GameModeType.PIT_TNT);
        this.arenaBuilt = true;
        this.roundEnded = false;
        this.remainingTicks = Math.max(20, cfg.pit.roundDurationSec * 20);
        if (world != null) {
            scanPitInterior(world, cfg.pit, false);
        }
    }

    public void buildArena(ServerWorld world, BlockPos centerAroundPlayer) {
        buildArena(world, centerAroundPlayer, true);
    }

    public void applyStadiumTheme(ServerWorld world, HypeConfig.PitStadiumTheme theme) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        pit.stadiumTheme = theme == null ? HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS : theme;
        ConfigManager.get().saveConfig();
        if (world != null && arenaBuilt) {
            buildArena(world, null, false);
            LiveService.get().getState().pushStudioBanner(
                pit.stadiumTheme.label(HypeText.isTurkish()),
                HypeText.tr("Yeni Stadyum Teması", "New Stadium Theme"),
                HypeText.tr("ARENA", "ARENA"),
                accentForTheme(pit.stadiumTheme),
                2.4f
            );
        }
    }

    private static int accentForTheme(HypeConfig.PitStadiumTheme theme) {
        return switch (theme) {
            case SAKURA_ARENA -> 0xFFF49AC2;
            case VOLCANIC_CRATER -> 0xFFC94040;
            case CELESTIAL_AMETHYST -> 0xFFA86BF0;
            case OBSIDIAN_ESPORTS -> 0xFFD4A338;
        };
    }

    private static PitStadiumPalette paletteForTheme(HypeConfig.PitStadiumTheme theme) {
        HypeConfig.PitStadiumTheme t = theme == null ? HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS : theme;
        return switch (t) {
            case SAKURA_ARENA -> new PitStadiumPalette(
                Blocks.MOSS_BLOCK.getDefaultState(),
                Blocks.CHERRY_PLANKS.getDefaultState(),
                Blocks.POLISHED_DEEPSLATE.getDefaultState(),
                Blocks.RED_NETHER_BRICKS.getDefaultState(),
                Blocks.PINK_CONCRETE.getDefaultState(),
                Blocks.CHERRY_PLANKS.getDefaultState(),
                Blocks.GOLD_BLOCK.getDefaultState(),
                Blocks.OCHRE_FROGLIGHT.getDefaultState(),
                Blocks.PEARLESCENT_FROGLIGHT.getDefaultState(),
                Blocks.PINK_STAINED_GLASS.getDefaultState(),
                Blocks.CHERRY_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true)
            );
            case VOLCANIC_CRATER -> new PitStadiumPalette(
                Blocks.BASALT.getDefaultState(),
                Blocks.BLACKSTONE.getDefaultState(),
                Blocks.POLISHED_BLACKSTONE.getDefaultState(),
                Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState(),
                Blocks.ORANGE_CONCRETE.getDefaultState(),
                Blocks.GILDED_BLACKSTONE.getDefaultState(),
                Blocks.REDSTONE_BLOCK.getDefaultState(),
                Blocks.SHROOMLIGHT.getDefaultState(),
                Blocks.MAGMA_BLOCK.getDefaultState(),
                Blocks.RED_STAINED_GLASS.getDefaultState(),
                Blocks.MAGMA_BLOCK.getDefaultState()
            );
            case CELESTIAL_AMETHYST -> new PitStadiumPalette(
                Blocks.PURPUR_BLOCK.getDefaultState(),
                Blocks.END_STONE_BRICKS.getDefaultState(),
                Blocks.CRYING_OBSIDIAN.getDefaultState(),
                Blocks.AMETHYST_BLOCK.getDefaultState(),
                Blocks.MAGENTA_CONCRETE.getDefaultState(),
                Blocks.SMOOTH_QUARTZ.getDefaultState(),
                Blocks.DIAMOND_BLOCK.getDefaultState(),
                Blocks.PEARLESCENT_FROGLIGHT.getDefaultState(),
                Blocks.SEA_LANTERN.getDefaultState(),
                Blocks.PURPLE_STAINED_GLASS.getDefaultState(),
                Blocks.AMETHYST_BLOCK.getDefaultState()
            );
            case OBSIDIAN_ESPORTS -> new PitStadiumPalette(
                Blocks.DEEPSLATE_TILES.getDefaultState(),
                Blocks.GRAY_CONCRETE.getDefaultState(),
                Blocks.POLISHED_BLACKSTONE.getDefaultState(),
                Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState(),
                Blocks.RED_CONCRETE.getDefaultState(),
                Blocks.SMOOTH_QUARTZ.getDefaultState(),
                Blocks.BLACKSTONE.getDefaultState(),
                Blocks.SEA_LANTERN.getDefaultState(),
                Blocks.OCHRE_FROGLIGHT.getDefaultState(),
                Blocks.GRAY_STAINED_GLASS.getDefaultState(),
                Blocks.IRON_BARS.getDefaultState()
            );
        };
    }

    public void buildArena(ServerWorld world, BlockPos centerAroundPlayer, boolean teleportPlayers) {
        if (world == null) return;
        this.arenaWorldKey = world.getRegistryKey();
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.PitConfig pit = cfg.pit;
        int w = Math.max(3, Math.min(31, pit.width));
        int d = Math.max(3, Math.min(31, pit.depth));
        int h = Math.max(3, Math.min(48, pit.height));

        int minAllowedY = world.getBottomY() + 2;
        int topClearance = Math.max(16, Math.max(2, pit.platformOffsetY) + 3);
        int maxAllowedY = Math.max(minAllowedY, world.getTopY() - h - topClearance);

        if (centerAroundPlayer != null) {
            int oyClamped = (centerAroundPlayer.getY() - 1) - h - Math.max(2, pit.platformOffsetY);
            oyClamped = Math.max(minAllowedY, Math.min(maxAllowedY, oyClamped));
            pit.arenaOrigin = new HypeConfig.Pos3(
                centerAroundPlayer.getX() - (w + 2) / 2,
                oyClamped,
                centerAroundPlayer.getZ() - (d + 2) / 2
            );
        } else if (pit.arenaOrigin == null) {
            pit.arenaOrigin = new HypeConfig.Pos3(-6, Math.max(minAllowedY, Math.min(maxAllowedY, -12)), -6);
        } else if (pit.arenaOrigin.y < minAllowedY || pit.arenaOrigin.y > maxAllowedY) {
            int clampedOriginY = Math.max(minAllowedY, Math.min(maxAllowedY, pit.arenaOrigin.y));
            pit.arenaOrigin = new HypeConfig.Pos3(pit.arenaOrigin.x, clampedOriginY, pit.arenaOrigin.z);
        }

        HypeConfig.PitStadiumTheme activeTheme = pit.stadiumTheme != null ? pit.stadiumTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS;
        PitStadiumPalette pal = paletteForTheme(activeTheme);
        Block wallBlock = resolveBlock(pit.wallBlockId, Blocks.GLASS);
        Block floorBlock = resolveBlock(pit.floorBlockId, Blocks.BEDROCK);
        BlockState wall = wallBlock.getDefaultState();
        BlockState floor = floorBlock.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();
        BlockState deepTile = pal.primaryTile();
        BlockState blackstone = pal.trim();
        BlockState blackstoneBrick = pal.borderBrick();
        BlockState grayConc = pal.secondaryTile();
        BlockState darkConc = Blocks.BLACK_CONCRETE.getDefaultState();
        BlockState redConc = pal.axisStripe();
        BlockState orangeConc = Blocks.ORANGE_CONCRETE.getDefaultState();
        BlockState limeConc = Blocks.LIME_CONCRETE.getDefaultState();
        BlockState goldBlock = Blocks.GOLD_BLOCK.getDefaultState();
        BlockState quartz = pal.frameInlay();
        BlockState grayGlass = pal.glassFloor();
        BlockState darkPane = Blocks.BLACK_STAINED_GLASS_PANE.getDefaultState();
        BlockState ironBars = Blocks.IRON_BARS.getDefaultState();
        BlockState lantern = pal.lampMain();
        BlockState froglight = pal.lampAccent();

        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int topY = oy + h;
        int midX = ox + (w + 2) / 2;

        // 1. Clear generous studio stadium sky envelope
        if (pit.stadiumThemeEnabled) {
            int minCx = ox - 14;
            int maxCx = ox + w + 15;
            int minCz = oz - 16;
            int maxCz = oz + d + 15;
            int minClearY = Math.max(world.getBottomY(), oy - 1);
            int maxClearY = Math.min(world.getTopY() - 1, topY + 26);
            for (int y = minClearY; y <= maxClearY; y++) {
                for (int x = minCx; x <= maxCx; x++) {
                    for (int z = minCz; z <= maxCz; z++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (!world.getBlockState(p).isAir()) {
                            world.setBlockState(p, air, 2);
                        }
                    }
                }
            }
        }

        // 2. Illuminated pit tank with 25/50/75/100% corner depth gauges and broadcast lip
        int q25 = Math.max(1, h / 4);
        int q50 = Math.max(2, h / 2);
        int q75 = Math.max(3, (h * 3) / 4);
        for (int y = -1; y <= h + 2; y++) {
            for (int x = 0; x <= w + 1; x++) {
                for (int z = 0; z <= d + 1; z++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    boolean isXEdge = (x == 0 || x == w + 1);
                    boolean isZEdge = (z == 0 || z == d + 1);
                    boolean isCorner = isXEdge && isZEdge;
                    boolean isEdge = isXEdge || isZEdge;

                    if (y == -1) {
                        world.setBlockState(p, floor, 3);
                    } else if (y == 0) {
                        if (isEdge) {
                            world.setBlockState(p, blackstone, 3);
                        } else {
                            boolean innerRingGlow = (x == 1 || x == w) && (z == 1 || z == d || z == (d + 1) / 2);
                            boolean checker = ((x + z) & 1) == 0;
                            world.setBlockState(p, innerRingGlow ? lantern : (checker ? deepTile : blackstone), 3);
                        }
                    } else if (y <= h) {
                        if (isCorner) {
                            BlockState colSt;
                            if (y == h) colSt = goldBlock;
                            else if (y == q75) colSt = limeConc;
                            else if (y == q50) colSt = orangeConc;
                            else if (y == q25) colSt = redConc;
                            else if (y % 4 == 0) colSt = lantern;
                            else colSt = blackstone;
                            world.setBlockState(p, colSt, 3);
                        } else if (isEdge) {
                            if (y == h) {
                                boolean redTick = ((x + z) % 3 == 0);
                                world.setBlockState(p, redTick ? redConc : blackstoneBrick, 3);
                            } else {
                                world.setBlockState(p, wall, 3);
                            }
                        } else {
                            world.setBlockState(p, air, 3);
                        }
                    }
                }
            }
        }

        // 3. Monumental broadcast studio floor, axis runway, recessed floor lamps, 2-tier walls & cantilevered truss gantries
        if (pit.stadiumThemeEnabled) {
            int cxMin = ox - 12;
            int cxMax = ox + w + 13;
            int czMin = oz - 14;
            int czMax = oz + d + 12;

            for (int x = cxMin; x <= cxMax; x++) {
                for (int z = czMin; z <= czMax; z++) {
                    boolean insidePitFootprint = x >= ox && x <= ox + w + 1 && z >= oz && z <= oz + d + 1;
                    if (insidePitFootprint) continue;

                    boolean outerBorder = (x == cxMin || x == cxMax || z == czMin || z == czMax);
                    boolean innerRim = (x == ox - 1 || x == ox + w + 2 || z == oz - 1 || z == oz + d + 2);
                    boolean quartzFrame = (x == cxMin + 2 || x == cxMax - 2 || z == czMin + 2 || z == czMax - 2);
                    boolean centerAxis = (x == midX);
                    boolean floorLight = ((Math.abs(x - midX) == 6 || Math.abs(x - midX) == 3) && (z == oz - 2 || z == oz + d + 3))
                        || ((z == oz + (d + 2) / 2) && (x == ox - 4 || x == ox + w + 5));

                    if (floorLight) {
                        world.setBlockState(new BlockPos(x, topY - 1, z), lantern, 3);
                        world.setBlockState(new BlockPos(x, topY, z), grayGlass, 3);
                    } else {
                        BlockState floorSt = outerBorder ? blackstoneBrick
                            : (innerRim ? blackstone
                            : (centerAxis ? redConc
                            : (quartzFrame ? quartz : (((x + z) & 1) == 0 ? deepTile : grayConc))));
                        world.setBlockState(new BlockPos(x, topY, z), floorSt, 3);
                        world.setBlockState(new BlockPos(x, topY - 1, z), darkConc, 3);
                    }

                    // 2-tier stepped acoustic walls with theme broadcast stripe & recessed light band
                    if (outerBorder) {
                        boolean midAccent = (Math.abs(x - midX) <= 2 || Math.abs(z - (oz + d / 2)) <= 2);
                        for (int wy = 1; wy <= 5; wy++) {
                            BlockState ws = switch (wy) {
                                case 5 -> blackstone;
                                case 4 -> midAccent ? lantern : blackstoneBrick;
                                case 3 -> redConc;
                                case 1 -> blackstoneBrick;
                                default -> grayConc;
                            };
                            world.setBlockState(new BlockPos(x, topY + wy, z), ws, 3);
                        }
                    }
                }
            }

            // 4 cantilevered corner studio truss lighting gantries + theme signature crowns
            int[][] pylons = {
                {cxMin, czMin, 1, 1},
                {cxMax, czMin, -1, 1},
                {cxMin, czMax, 1, -1},
                {cxMax, czMax, -1, -1}
            };
            for (int[] py : pylons) {
                int px = py[0], pz = py[1], sx = py[2], sz = py[3];
                for (int dy = 1; dy <= 11; dy++) {
                    BlockState ps = dy >= 10 ? blackstone : (dy % 2 == 0 ? pal.towerDecor() : blackstone);
                    world.setBlockState(new BlockPos(px, topY + dy, pz), ps, 3);
                }
                for (int step = 1; step <= 3; step++) {
                    int gx = px + sx * step;
                    int gz = pz + sz * step;
                    world.setBlockState(new BlockPos(gx, topY + 11, gz), blackstone, 3);
                    if (step >= 2) {
                        world.setBlockState(new BlockPos(gx, topY + 10, gz), step == 3 ? froglight : lantern, 3);
                    }
                }
                if (activeTheme == HypeConfig.PitStadiumTheme.SAKURA_ARENA) {
                    for (int oxL = -1; oxL <= 1; oxL++) {
                        for (int ozL = -1; ozL <= 1; ozL++) {
                            world.setBlockState(new BlockPos(px + sx + oxL, topY + 12, pz + sz + ozL), pal.towerDecor(), 3);
                        }
                    }
                } else if (activeTheme == HypeConfig.PitStadiumTheme.CELESTIAL_AMETHYST) {
                    world.setBlockState(new BlockPos(px, topY + 12, pz), pal.towerDecor(), 3);
                    world.setBlockState(new BlockPos(px, topY + 13, pz), Blocks.END_ROD.getDefaultState(), 3);
                }
            }

            // Broadcast overhead truss bridge gantry high above North & South rims (clear of TNT fall zone)
            for (int x = cxMin; x <= cxMax; x++) {
                boolean trussLight = (Math.abs(x - midX) % 5 == 0);
                for (int gz : new int[]{oz - 3, oz + d + 4}) {
                    world.setBlockState(new BlockPos(x, topY + 14, gz), trussLight ? froglight : blackstoneBrick, 3);
                    world.setBlockState(new BlockPos(x, topY + 15, gz), (x == cxMin || x == cxMax || trussLight) ? pal.gantryCap() : ironBars, 3);
                }
            }
            for (int y = topY + 12; y <= topY + 14; y++) {
                for (int cx : new int[]{cxMin, cxMax}) {
                    for (int gz : new int[]{oz - 3, oz + d + 4}) {
                        world.setBlockState(new BlockPos(cx, y, gz), blackstone, 3);
                    }
                }
            }

            // Sleek corner safety stanchions flanking side court edges
            for (int sx : new int[]{ox - 2, ox + w + 3}) {
                for (int sz : new int[]{oz - 1, oz + d + 2}) {
                    world.setBlockState(new BlockPos(sx, topY + 1, sz), ironBars, 3);
                    world.setBlockState(new BlockPos(sx, topY + 2, sz), lantern, 3);
                }
            }
        }

        // 4. Grand 3-Tier MVP Podium on North side facing South (+Z) toward streamer
        if (pit.mvpPodiumEnabled) {
            buildMvpPodiumStructure(world, midX, topY, oz - 6, blackstone, darkConc, lantern, froglight);
            syncPodiumBillboards(world, this.podiumMvp);
        }

        // 5. Panoramic 9x5 broadcast viewing deck on South side with glass floor window & modern glass railings
        int platY = topY + Math.max(2, pit.platformOffsetY);
        int deckZ0 = oz + d + 3;
        int deckZ1 = oz + d + 7;
        for (int dx = -4; dx <= 4; dx++) {
            for (int z = deckZ0; z <= deckZ1; z++) {
                boolean isSideWall = Math.abs(dx) == 4;
                boolean isBackWall = z == deckZ1;
                boolean isCornerPost = isSideWall && (z == deckZ0 || z == deckZ1);
                boolean isFrontWindow = Math.abs(dx) <= 2 && z == deckZ0;
                BlockState deckSt = isFrontWindow ? wall : (dx == 0 ? redConc : (isSideWall || isBackWall ? blackstoneBrick : blackstone));
                world.setBlockState(new BlockPos(midX + dx, platY, z), deckSt, 3);

                if (isCornerPost) {
                    world.setBlockState(new BlockPos(midX + dx, platY + 1, z), blackstone, 3);
                    world.setBlockState(new BlockPos(midX + dx, platY + 2, z), lantern, 3);
                } else if (isSideWall || isBackWall || (z == deckZ0 && Math.abs(dx) >= 2)) {
                    world.setBlockState(new BlockPos(midX + dx, platY + 1, z), darkPane, 3);
                }
            }
        }
        // Subtle front viewing lip on deck center
        for (int dx = -1; dx <= 1; dx++) {
            world.setBlockState(new BlockPos(midX + dx, platY + 1, deckZ0), wall, 3);
        }
        // Support columns & side descent stairs under viewing deck
        for (int y = topY + 1; y < platY; y++) {
            world.setBlockState(new BlockPos(midX - 4, y, deckZ1), blackstoneBrick, 3);
            world.setBlockState(new BlockPos(midX + 4, y, deckZ1), blackstoneBrick, 3);
            int stepOffset = platY - y;
            world.setBlockState(new BlockPos(midX - 4 - stepOffset, y, deckZ0 + 1), quartz, 3);
            world.setBlockState(new BlockPos(midX + 4 + stepOffset, y, deckZ0 + 1), quartz, 3);
        }

        world.setSpawnPos(new BlockPos(midX, platY + 1, oz + d + 5), 180f);
        if (teleportPlayers) {
            for (ServerPlayerEntity player : world.getPlayers()) {
                player.setVelocity(0.0, 0.0, 0.0);
                player.fallDistance = 0f;
                player.teleport(world, midX + 0.5, platY + 1.1, oz + d + 5.0, 180f, 19f);
                if (!player.getInventory().contains(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM))) {
                    player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
                }
            }
        }

        arenaBuilt = true;
        ConfigManager.get().switchGameMode(GameModeType.PIT_TNT);
        persistScoreAndBuiltState();
        resetRound(world);
    }

    private static void buildMvpPodiumStructure(
        ServerWorld world, int midX, int topY, int podiumZ,
        BlockState blackstone, BlockState darkConc, BlockState lantern, BlockState froglight
    ) {
        BlockState gold = Blocks.GOLD_BLOCK.getDefaultState();
        BlockState iron = Blocks.IRON_BLOCK.getDefaultState();
        BlockState copper = Blocks.WAXED_COPPER_BLOCK.getDefaultState();
        BlockState quartz = Blocks.SMOOTH_QUARTZ.getDefaultState();
        BlockState redConc = Blocks.RED_CONCRETE.getDefaultState();
        BlockState brick = Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState();

        // Grand 17-wide stepped studio stage with quartz lip & red axis carpet
        for (int x = midX - 8; x <= midX + 7; x++) {
            for (int z = podiumZ - 2; z <= podiumZ + 2; z++) {
                boolean frontStep = z == podiumZ + 2;
                boolean axis = (x == midX - 1 || x == midX) && z >= podiumZ;
                world.setBlockState(new BlockPos(x, topY + 1, z), frontStep ? quartz : (axis ? redConc : blackstone), 3);
            }
        }

        // Flanking illuminated stage wing pillars
        for (int sx : new int[]{midX - 8, midX + 7}) {
            for (int y = topY + 2; y <= topY + 8; y++) {
                world.setBlockState(new BlockPos(sx, y, podiumZ), y >= topY + 7 ? froglight : (y % 2 == 0 ? lantern : brick), 3);
            }
        }

        // #2 Silver Left Pedestal & Full Square Backing (x: midX-6 .. midX-4, billboard 3x3 at y=topY+3 -> cabY1=topY+6.84)
        for (int x = midX - 6; x <= midX - 4; x++) {
            world.setBlockState(new BlockPos(x, topY + 2, podiumZ), iron, 3);
            world.setBlockState(new BlockPos(x, topY + 2, podiumZ - 1), brick, 3);
            for (int y = topY + 3; y <= topY + 7; y++) {
                world.setBlockState(new BlockPos(x, y, podiumZ - 1), y == topY + 7 ? iron : darkConc, 3);
            }
        }
        world.setBlockState(new BlockPos(midX - 6, topY + 3, podiumZ), ModBlocks.MVP_BILLBOARD.getDefaultState(), 3);

        // #1 MVP Gold Center Pedestal, Full Square Backing & Overhead Crown Gantry Arch (x: midX-2 .. midX+1, billboard 4x4 at y=topY+4 -> cabY1=topY+8.84)
        for (int x = midX - 2; x <= midX + 1; x++) {
            world.setBlockState(new BlockPos(x, topY + 2, podiumZ), brick, 3);
            world.setBlockState(new BlockPos(x, topY + 3, podiumZ), gold, 3);
            world.setBlockState(new BlockPos(x, topY + 2, podiumZ - 1), brick, 3);
            world.setBlockState(new BlockPos(x, topY + 3, podiumZ - 1), gold, 3);
            for (int y = topY + 4; y <= topY + 9; y++) {
                BlockState st = (y == topY + 9) ? (x == midX - 1 || x == midX ? lantern : gold) : darkConc;
                world.setBlockState(new BlockPos(x, y, podiumZ - 1), st, 3);
            }
        }
        // Overhead crown gantry framing #1 MVP + Giant 6x2 ||hype Stadium Marquee above arch
        for (int y = topY + 2; y <= topY + 13; y++) {
            world.setBlockState(new BlockPos(midX - 3, y, podiumZ - 1), y >= topY + 9 ? gold : brick, 3);
            world.setBlockState(new BlockPos(midX + 2, y, podiumZ - 1), y >= topY + 9 ? gold : brick, 3);
        }
        for (int x = midX - 3; x <= midX + 2; x++) {
            boolean centerLight = (x == midX - 1 || x == midX);
            world.setBlockState(new BlockPos(x, topY + 10, podiumZ - 1), centerLight ? froglight : gold, 3);
            world.setBlockState(new BlockPos(x, topY + 10, podiumZ), centerLight ? lantern : blackstone, 3);
            world.setBlockState(new BlockPos(x, topY + 11, podiumZ - 1), darkConc, 3);
            world.setBlockState(new BlockPos(x, topY + 12, podiumZ - 1), darkConc, 3);
            world.setBlockState(new BlockPos(x, topY + 13, podiumZ - 1), brick, 3);
        }
        world.setBlockState(new BlockPos(midX - 2, topY + 4, podiumZ), ModBlocks.MVP_BILLBOARD.getDefaultState(), 3);

        // #3 Bronze Right Pedestal & Full Square Backing (x: midX+3 .. midX+5, billboard 3x3 at y=topY+2 -> cabY1=topY+5.84)
        for (int x = midX + 3; x <= midX + 5; x++) {
            world.setBlockState(new BlockPos(x, topY + 1, podiumZ), copper, 3);
            world.setBlockState(new BlockPos(x, topY + 1, podiumZ - 1), brick, 3);
            for (int y = topY + 2; y <= topY + 6; y++) {
                world.setBlockState(new BlockPos(x, y, podiumZ - 1), y == topY + 6 ? copper : darkConc, 3);
            }
        }
        world.setBlockState(new BlockPos(midX + 3, topY + 2, podiumZ), ModBlocks.MVP_BILLBOARD.getDefaultState(), 3);
    }

    private void syncPodiumBillboards(ServerWorld world, List<DestroyerScore> list) {
        if (world == null || !arenaBuilt) return;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        if (!pit.mvpPodiumEnabled) return;
        int w = Math.max(3, Math.min(31, pit.width));
        int h = Math.max(3, Math.min(48, pit.height));
        int midX = pit.arenaOrigin.x + (w + 2) / 2;
        int topY = pit.arenaOrigin.y + h;
        int podiumZ = pit.arenaOrigin.z - 6;

        DestroyerScore first = list != null && list.size() > 0 ? list.get(0) : null;
        DestroyerScore second = list != null && list.size() > 1 ? list.get(1) : null;
        DestroyerScore third = list != null && list.size() > 2 ? list.get(2) : null;

        updateBillboardEntity(world, new BlockPos(midX - 2, topY + 4, podiumZ), 1, 4, 4, first);
        updateBillboardEntity(world, new BlockPos(midX - 6, topY + 3, podiumZ), 2, 3, 3, second);
        updateBillboardEntity(world, new BlockPos(midX + 3, topY + 2, podiumZ), 3, 3, 3, third);
    }

    public void resyncPodium(ServerWorld world) {
        syncPodiumBillboards(world, this.podiumMvp);
    }

    private static void updateBillboardEntity(ServerWorld world, BlockPos pos, int rank, int wb, int hb, DestroyerScore score) {
        if (world.getBlockEntity(pos) instanceof MvpBillboardBlockEntity be) {
            String name = score != null ? score.name() : "";
            String url = score != null ? score.avatarUrl() : "";
            int blocks = score != null ? score.blocks() : 0;
            be.setMvpData(rank, wb, hb, name, url, blocks);
        }
    }

    public void resetRound(ServerWorld world) {
        removeShieldCanopy(world);
        restoreOverdriveStadiumLights(world);
        pendingRainDrops.clear();
        pendingDrillBlasts.clear();
        activePopups.clear();
        shieldRemainingTicks = 0;
        overdriveActive = false;
        clearPit(world);
        resetRoundDestroyers();
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        totalVolume = Math.max(1, clampedWidth(pit) * clampedDepth(pit) * clampedHeight(pit));
        remainingTicks = Math.max(20, pit.roundDurationSec * 20);
        roundEnded = false;
        pendingResetTicks = -1;
        hadFillThisRound = false;
        autoFillAccumulator = 0.0;
        scanPitInterior(world, pit, false);
    }

    public void clearPit(ServerWorld world) {
        if (world == null) return;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        BlockState air = Blocks.AIR.getDefaultState();
        for (int y = 1; y <= h; y++) {
            for (int x = 1; x <= w; x++) {
                for (int z = 1; z <= d; z++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    if (!world.getBlockState(p).isAir()) {
                        world.setBlockState(p, air, 3);
                    }
                }
            }
        }
        Box pitBox = new Box(ox, oy, oz, ox + w + 2.0, oy + h + 36.0, oz + d + 2.0);
        for (TntEntity tnt : world.getEntitiesByClass(TntEntity.class, pitBox, e -> true)) {
            HypeTntTracker.consume(tnt.getUuid());
            tnt.discard();
        }
        world.getEntitiesByClass(ItemEntity.class, pitBox, e -> true).forEach(ItemEntity::discard);
        activePopups.clear();
        scanPitInterior(world, pit, false);
    }

    public void onServerStopping() {
        arenaBuilt = false;
        wins = 0;
        losses = 0;
        winStreak = 0;
        filledBlocks = 0;
        highestFilledY = 65;
        totalVolume = 1;
        fillPercent = 0.0;
        remainingTicks = 0;
        roundEnded = false;
        pendingResetTicks = -1;
        hadFillThisRound = false;
        shieldRemainingTicks = 0;
        overdriveActive = false;
        autoFillAccumulator = 0.0;
        scanTickCounter = 0;
        rainTickCounter = 0;
        arenaWorldKey = World.OVERWORLD;
        podiumMvp = List.of();
        podiumDirty = false;
        resetRoundDestroyers();
        pendingRainDrops.clear();
        pendingDrillBlasts.clear();
        activePopups.clear();
    }

    public int fillBlocks(ServerWorld world, int count, String avatarUrl, String ownerName) {
        if (world == null) return 0;
        if (!arenaBuilt) {
            ServerPlayerEntity any = world.getPlayers().isEmpty() ? null : world.getPlayers().get(0);
            buildArena(world, any != null ? any.getBlockPos() : BlockPos.ORIGIN);
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;

        String effectiveUrl = (avatarUrl == null || avatarUrl.isBlank()) && ownerName != null && !ownerName.isBlank()
            ? "sim://" + ownerName
            : (avatarUrl == null ? "" : avatarUrl);

        int placed = 0;
        for (int y = 1; y <= h && placed < count; y++) {
            for (int z = 1; z <= d && placed < count; z++) {
                for (int x = 1; x <= w && placed < count; x++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    if (world.getBlockState(p).isAir()) {
                        world.setBlockState(p, ModBlocks.AVATAR_BLOCK.getDefaultState(), 3);
                        if (world.getBlockEntity(p) instanceof AvatarBlockEntity be) {
                            be.setAvatarData(effectiveUrl, ownerName);
                        }
                        if (pit.pitSpawnParticlesEnabled && placed < 10) {
                            world.spawnParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 1.1, p.getZ() + 0.5, 1, 0.18, 0.12, 0.18, 0.02);
                        }
                        placed++;
                        hadFillThisRound = true;
                    }
                }
            }
        }
        if (placed > 0 && ownerName != null && !ownerName.isBlank()) {
            recordBlocksRescued(ownerName, effectiveUrl, placed);
        }
        scanPitInterior(world, pit, false);
        return placed;
    }

    public int removeBlocks(ServerWorld world, int count) {
        if (world == null || !arenaBuilt) return 0;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;

        int removed = 0;
        for (int y = h; y >= 1 && removed < count; y--) {
            for (int z = d; z >= 1 && removed < count; z--) {
                for (int x = w; x >= 1 && removed < count; x--) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    if (!world.getBlockState(p).isAir()) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
                        removed++;
                    }
                }
            }
        }
        scanPitInterior(world, pit, false);
        return removed;
    }

    public void spawnTnt(ServerWorld world, TntType type, int multiplier, String senderName) {
        spawnTnt(world, type, multiplier, senderName, "", "");
    }

    public void spawnTnt(ServerWorld world, TntType type, int multiplier, String senderName, String senderAvatarUrl, String giftLabel) {
        if (world == null) return;
        if (!arenaBuilt) {
            ServerPlayerEntity any = world.getPlayers().isEmpty() ? null : world.getPlayers().get(0);
            buildArena(world, any != null ? any.getBlockPos() : BlockPos.ORIGIN);
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        HypeConfig.TntProfile prof = switch (type) {
            case NORMAL -> pit.tntNormal;
            case FAST -> pit.tntFast;
            case MEGA -> pit.tntMega;
            case RAIN -> pit.tntRain;
            case CLUSTER -> pit.tntCluster;
            case DRILL -> pit.tntDrill;
            case NUKE -> pit.tntNuke;
        };

        int totalToSpawn = Math.max(1, prof.count) * Math.max(1, multiplier);
        totalToSpawn = Math.min(totalToSpawn, 64);

        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        double centerX = pit.arenaOrigin.x + 1 + w / 2.0;
        double centerZ = pit.arenaOrigin.z + 1 + d / 2.0;
        double capSpawnY = pit.arenaOrigin.y + h + Math.max(3.0, prof.spawnHeight);
        double spawnY = pit.dynamicSpawnHeight
            ? Math.min(capSpawnY, Math.max(highestFilledY, pit.arenaOrigin.y + 1) + prof.spawnHeight)
            : (pit.arenaOrigin.y + h + prof.spawnHeight);
        if (isShieldActive()) {
            spawnY = Math.max(spawnY, pit.arenaOrigin.y + h + 5.0);
        }
        double spread = Math.max(0.0, Math.min(prof.spreadRadius, Math.min(w, d) / 2.0 - 0.5));

        String effSender = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        String effAvatar = (senderAvatarUrl == null || senderAvatarUrl.isBlank()) ? ("sim://" + effSender) : senderAvatarUrl;
        int initialFuse = pit.fuseWaitsForLanding
            ? Math.max(80, prof.fuseTicks)
            : Math.max(5, prof.fuseTicks);
        int impactFuse = Math.max(4, Math.min(prof.fuseTicks, pit.impactFuseTicks));

        if (type == TntType.RAIN && totalToSpawn > 1) {
            // Stagger drops cleanly over ticks so TNTs rain sequentially instead of stacking mid-air
            for (int i = 0; i < totalToSpawn; i++) {
                pendingRainDrops.addLast(new PendingRainDrop(
                    prof, effSender, effAvatar, giftLabel,
                    centerX, centerZ, spawnY, spread,
                    initialFuse, impactFuse, pit.arenaOrigin.y + 1,
                    pit.fuseWaitsForLanding, pit.protectArena, pit.tntPlayerDamage
                ));
            }
            while (pendingRainDrops.size() > 160) {
                pendingRainDrops.pollFirst();
            }
            return;
        }

        if (type == TntType.NUKE) {
            world.playSound(null, BlockPos.ofFloored(centerX, spawnY, centerZ), SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.MASTER, 0.85f, 1.35f);
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < totalToSpawn; i++) {
            double rx = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            double rz = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            double sx = centerX + rx;
            double sy = spawnY + (i * 0.25);
            double sz = centerZ + rz;
            spawnTrackedTntEntity(
                world, sx, sy, sz, 0.0, 0.0, 0.0,
                prof, type, false, effSender, effAvatar, giftLabel,
                initialFuse, impactFuse, pit.arenaOrigin.y + 1,
                pit.fuseWaitsForLanding, pit.protectArena, pit.tntPlayerDamage
            );
        }
    }

    private static void spawnTrackedTntEntity(
        ServerWorld world,
        double sx, double sy, double sz,
        double vx, double vy, double vz,
        HypeConfig.TntProfile prof,
        TntType type,
        boolean subMunition,
        String effSender,
        String effAvatar,
        String giftLabel,
        int initialFuse,
        int impactFuse,
        int floorY,
        boolean waitsForLanding,
        boolean protectArena,
        boolean playerDamage
    ) {
        TntEntity tnt = new TntEntity(world, sx, sy, sz, null);
        if (vx != 0.0 || vy != 0.0 || vz != 0.0) {
            tnt.setVelocity(vx, vy, vz);
        }
        tnt.setFuse(initialFuse);
        if (prof.showSenderName) {
            String tpl = (prof.senderNameFormat == null || prof.senderNameFormat.isBlank()) ? "{user}" : prof.senderNameFormat;
            String label = tpl.replace("{user}", effSender);
            if (giftLabel != null && !giftLabel.isBlank() && "{user}".equals(tpl.trim())) {
                label = effSender + " • " + giftLabel;
            }
            tnt.setCustomName(Text.literal(label));
            tnt.setCustomNameVisible(true);
        }
        HypeTntTracker.trackPitTyped(
            tnt.getUuid(), prof.power, false, protectArena, playerDamage,
            effSender, effAvatar, waitsForLanding, impactFuse, floorY, type, subMunition
        );
        world.spawnEntity(tnt);
        if (ConfigManager.get().config().pit.pitSpawnParticlesEnabled) {
            world.spawnParticles(type == TntType.NUKE ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                sx, sy + 0.3, sz, 4, 0.18, 0.18, 0.18, 0.02);
        }
    }

    public void activateShield(ServerWorld world, int durationSec, String senderName) {
        if (world == null || !arenaBuilt) return;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int sec = durationSec > 0 ? durationSec : Math.max(3, pit.shieldDurationSec);
        shieldRemainingTicks = sec * 20;

        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int canopyY = oy + h + 2;

        for (int x = 1; x <= w; x++) {
            for (int z = 1; z <= d; z++) {
                BlockPos p = new BlockPos(ox + x, canopyY, oz + z);
                if (world.getBlockState(p).isAir()) {
                    BlockState glass = ((x + z) & 1) == 0
                        ? Blocks.CYAN_STAINED_GLASS.getDefaultState()
                        : Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState();
                    world.setBlockState(p, glass, 3);
                }
            }
        }
        world.playSound(null, BlockPos.ofFloored(ox + w / 2.0, canopyY, oz + d / 2.0),
            SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 1.0f, 1.25f);
        String who = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        LiveService.get().getState().pushStudioBanner(
            HypeText.tr("ENERJİ KALKANI AKTİF!", "ENERGY SHIELD ACTIVE!"),
            who + " • " + sec + "s",
            HypeText.tr("KALKAN", "SHIELD"),
            0xFF56AED4,
            2.6f
        );
    }

    private void removeShieldCanopy(ServerWorld world) {
        if (world == null) return;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int canopyY = pit.arenaOrigin.y + h + 2;
        BlockState air = Blocks.AIR.getDefaultState();
        for (int x = 1; x <= w; x++) {
            for (int z = 1; z <= d; z++) {
                BlockPos p = new BlockPos(pit.arenaOrigin.x + x, canopyY, pit.arenaOrigin.z + z);
                BlockState st = world.getBlockState(p);
                if (st.isOf(Blocks.CYAN_STAINED_GLASS) || st.isOf(Blocks.LIGHT_BLUE_STAINED_GLASS)) {
                    world.setBlockState(p, air, 3);
                }
            }
        }
    }

    public void onShieldDeflect(ServerWorld world, double x, double y, double z) {
        if (world == null) return;
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 0.5, z, 18, 0.7, 0.4, 0.7, 0.08);
        world.playSound(null, BlockPos.ofFloored(x, y, z), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.MASTER, 0.9f, 1.4f);
        pushPopup(x, y + 1.0, z, HypeText.tr("KALKAN!", "BLOCKED!"), "", 0xFF56AED4, 1400L);
    }

    public int defuseActiveTnt(ServerWorld world, String senderName) {
        if (world == null || !arenaBuilt) return 0;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        Box pitBox = new Box(ox - 2, oy, oz - 2, ox + w + 4.0, oy + h + 38.0, oz + d + 4.0);
        int defused = pendingRainDrops.size() + pendingDrillBlasts.size();
        pendingRainDrops.clear();
        pendingDrillBlasts.clear();

        List<TntEntity> list = world.getEntitiesByClass(TntEntity.class, pitBox, e -> true);
        for (TntEntity tnt : list) {
            HypeTntTracker.consume(tnt.getUuid());
            world.spawnParticles(ParticleTypes.SNOWFLAKE, tnt.getX(), tnt.getY() + 0.5, tnt.getZ(), 14, 0.4, 0.4, 0.4, 0.04);
            tnt.discard();
            defused++;
        }
        world.playSound(null, BlockPos.ofFloored(ox + w / 2.0, oy + h, oz + d / 2.0),
            SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 1.0f, 1.45f);
        String who = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        LiveService.get().getState().pushStudioBanner(
            HypeText.tr("TNT İMHA EDİLDİ!", "TNT DEFUSED!"),
            who + " • " + defused + " TNT",
            HypeText.tr("DESTEK", "SUPPORT"),
            0xFF3FA363,
            2.4f
        );
        return defused;
    }

    public void triggerPitWelcome(ServerWorld world, String senderName, String avatarUrl) {
        if (world == null || !arenaBuilt) return;
        String who = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        fillBlocks(world, 1, avatarUrl, who);
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        double cx = pit.arenaOrigin.x + 1 + clampedWidth(pit) / 2.0;
        double cy = pit.arenaOrigin.y + clampedHeight(pit) + 1.5;
        double cz = pit.arenaOrigin.z + 1 + clampedDepth(pit) / 2.0;
        world.spawnParticles(ParticleTypes.CHERRY_LEAVES, cx, cy, cz, 8, 1.2, 0.6, 1.2, 0.02);
        world.playSound(null, BlockPos.ofFloored(cx, cy, cz), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.45f, 1.45f);
        for (ServerPlayerEntity p : world.getPlayers()) {
            p.sendMessage(Text.literal(HypeText.tr("Hoş geldin " + who + " (+1 Blok)!", "Welcome " + who + " (+1 Block)!")), true);
        }
    }

    public void onTrackedTntDetonated(ServerWorld world, double x, double y, double z, HypeTntTracker.TntMeta meta, int destroyedBlocks) {
        if (world == null || meta == null) return;
        int totalDestroyed = destroyedBlocks;

        // Nuke clears the top 3 filled interior layers cleanly without touching walls
        if (meta.tntType() == TntType.NUKE && !meta.subMunition()) {
            int nukeExtra = carveTopInteriorLayers(world, 3);
            totalDestroyed += nukeExtra;
            if (nukeExtra > 0 && !meta.senderName().isBlank()) {
                recordBlocksDestroyed(world, meta.senderName(), meta.senderAvatarUrl(), nukeExtra);
            }
            world.spawnParticles(ParticleTypes.SONIC_BOOM, x, y + 0.5, z, 2, 0.2, 0.2, 0.2, 0.0);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + 0.5, z, 40, 2.8, 1.2, 2.8, 0.08);
        }

        // Cluster spawns 5 mini sub-TNTs fanning across the pit
        if (meta.tntType() == TntType.CLUSTER && !meta.subMunition()) {
            HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
            HypeConfig.TntProfile subProf = new HypeConfig.TntProfile(16, 2.2f, 1, 2.0, 1.0, false, "{user}");
            for (int k = 0; k < 5; k++) {
                double ang = (Math.PI * 2.0 * k) / 5.0;
                double vx = Math.cos(ang) * 0.26;
                double vz = Math.sin(ang) * 0.26;
                spawnTrackedTntEntity(
                    world, x + Math.cos(ang) * 0.4, y + 0.6, z + Math.sin(ang) * 0.4,
                    vx, 0.36, vz,
                    subProf, TntType.CLUSTER, true,
                    meta.senderName(), meta.senderAvatarUrl(), "",
                    16, 12, meta.pitFloorY(), false, pit.protectArena, pit.tntPlayerDamage
                );
            }
        }

        // Drill schedules 2 deeper stages directly underneath detonation
        if (meta.tntType() == TntType.DRILL && !meta.subMunition()) {
            int floorMinY = ConfigManager.get().config().pit.arenaOrigin.y + 1;
            int by = (int) Math.floor(y);
            pendingDrillBlasts.add(new PendingDrillBlast(x, z, Math.max(floorMinY, by - 3), meta.senderName(), meta.senderAvatarUrl(), 10));
            pendingDrillBlasts.add(new PendingDrillBlast(x, z, Math.max(floorMinY, by - 6), meta.senderName(), meta.senderAvatarUrl(), 20));
        }

        if (totalDestroyed > 0) {
            int col = meta.tntType() == TntType.NUKE ? 0xFFC94040
                : (meta.tntType() == TntType.MEGA || meta.tntType() == TntType.DRILL ? 0xFFD4A338 : 0xFFF29B9B);
            pushPopup(x, y + 0.9, z, "-" + totalDestroyed + " " + HypeText.tr("BLOK!", "BLK!"), meta.senderName(), col, 1800L);
        }
    }

    private int carveTopInteriorLayers(ServerWorld world, int layerCount) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int topFilled = -1;
        for (int y = h; y >= 1; y--) {
            for (int x = 1; x <= w; x++) {
                for (int z = 1; z <= d; z++) {
                    if (!world.getBlockState(new BlockPos(ox + x, oy + y, oz + z)).isAir()) {
                        topFilled = y;
                        break;
                    }
                }
                if (topFilled >= 0) break;
            }
            if (topFilled >= 0) break;
        }
        if (topFilled < 0) return 0;

        BlockState air = Blocks.AIR.getDefaultState();
        int removed = 0;
        int minLayer = Math.max(1, topFilled - layerCount + 1);
        for (int y = topFilled; y >= minLayer; y--) {
            for (int x = 1; x <= w; x++) {
                for (int z = 1; z <= d; z++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    if (!world.getBlockState(p).isAir()) {
                        world.setBlockState(p, air, 3);
                        removed++;
                    }
                }
            }
        }
        scanPitInterior(world, pit, false);
        return removed;
    }

    private void executeDrillStage(ServerWorld world, PendingDrillBlast blast) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        BlockPos center = BlockPos.ofFloored(blast.x, blast.targetY, blast.z);
        BlockState air = Blocks.AIR.getDefaultState();
        int removed = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    if (isInsidePitInterior(p) && !world.getBlockState(p).isAir()) {
                        world.setBlockState(p, air, 3);
                        removed++;
                    }
                }
            }
        }
        world.spawnParticles(ParticleTypes.EXPLOSION, blast.x, blast.targetY + 0.5, blast.z, 2, 0.4, 0.4, 0.4, 0.02);
        world.spawnParticles(ParticleTypes.LAVA, blast.x, blast.targetY + 0.5, blast.z, 12, 0.6, 0.4, 0.6, 0.05);
        world.playSound(null, center, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.MASTER, 0.85f, 1.3f);
        if (removed > 0) {
            recordBlocksDestroyed(world, blast.senderName, blast.senderAvatar, removed);
            pushPopup(blast.x, blast.targetY + 0.9, blast.z, "-" + removed + " " + HypeText.tr("BLOK!", "BLK!"), blast.senderName, 0xFFD4A338, 1600L);
            scanPitInterior(world, pit, false);
        }
    }

    private void applyOverdriveStadiumLights(ServerWorld world) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        if (!pit.stadiumThemeEnabled) return;
        int w = Math.max(3, Math.min(31, pit.width));
        int d = Math.max(3, Math.min(31, pit.depth));
        int h = Math.max(3, Math.min(48, pit.height));
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int topY = oy + h;
        int cxMin = ox - 12;
        int cxMax = ox + w + 13;
        int czMin = oz - 14;
        int czMax = oz + d + 12;
        BlockState alarmRed = Blocks.REDSTONE_BLOCK.getDefaultState();
        for (int[] corner : new int[][]{{cxMin, czMin}, {cxMax, czMin}, {cxMin, czMax}, {cxMax, czMax}}) {
            world.setBlockState(new BlockPos(corner[0], topY + 11, corner[1]), alarmRed, 3);
            world.spawnParticles(ParticleTypes.FLAME, corner[0] + 0.5, topY + 12.2, corner[1] + 0.5, 10, 0.4, 0.5, 0.4, 0.04);
        }
        world.playSound(null, BlockPos.ofFloored(ox + w / 2.0, topY + 2, oz + d / 2.0),
            SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.MASTER, 1.0f, 1.5f);
        LiveService.get().getState().pushStudioBanner(
            HypeText.tr("SON 30 SANİYE!", "FINAL 30 SECONDS!"),
            HypeText.tr("OVERDRIVE AKTİF!", "OVERDRIVE ACTIVE!"),
            "OVERDRIVE",
            0xFFC94040,
            2.8f
        );
    }

    private void restoreOverdriveStadiumLights(ServerWorld world) {
        if (world == null) return;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        if (!pit.stadiumThemeEnabled || pit.arenaOrigin == null) return;
        int w = Math.max(3, Math.min(31, pit.width));
        int d = Math.max(3, Math.min(31, pit.depth));
        int h = Math.max(3, Math.min(48, pit.height));
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;
        int topY = oy + h;
        int pylonTopY = topY + 11;
        if (pylonTopY < world.getBottomY() || pylonTopY >= world.getTopY()) return;
        int cxMin = ox - 12;
        int cxMax = ox + w + 13;
        int czMin = oz - 14;
        int czMax = oz + d + 12;
        BlockState trim = paletteForTheme(pit.stadiumTheme).trim();
        for (int[] corner : new int[][]{{cxMin, czMin}, {cxMax, czMin}, {cxMin, czMax}, {cxMax, czMax}}) {
            world.setBlockState(new BlockPos(corner[0], pylonTopY, corner[1]), trim, 3);
        }
    }

    /**
     * Pure landing-fuse calculation tested by unit tests:
     * keeps airborne TNT from exploding mid-air and triggers a crisp short fuse upon block/floor landing.
     */
    public static int computeLandingFuse(
        boolean onGround,
        double tntY,
        int pitFloorY,
        int age,
        int currentFuse,
        int impactFuseTicks,
        boolean alreadyLanded
    ) {
        if (alreadyLanded) {
            return currentFuse;
        }
        boolean landed = onGround || tntY <= pitFloorY + 1.25 || age >= 120;
        if (landed) {
            return Math.min(Math.max(1, currentFuse), Math.max(4, impactFuseTicks));
        }
        return Math.max(currentFuse, Math.max(4, impactFuseTicks) + 12);
    }

    private void tickTrackedPitTnt(ServerWorld world) {
        var it = HypeTntTracker.entries().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            HypeTntTracker.TntMeta meta = entry.getValue();
            if (!meta.waitsForLanding()) continue;
            Entity e = world.getEntity(entry.getKey());
            if (!(e instanceof TntEntity tnt) || !tnt.isAlive()) {
                it.remove();
                continue;
            }
            if (meta.landedTriggered().get()) continue;

            boolean restingOnBlock = tnt.age > 5
                && Math.abs(tnt.getVelocity().y) < 0.03
                && !world.getBlockState(tnt.getBlockPos().down()).isAir();
            boolean grounded = tnt.isOnGround() || restingOnBlock;
            boolean landedNow = grounded || tnt.getY() <= meta.pitFloorY() + 1.25 || tnt.age >= 120;
            int nextFuse = computeLandingFuse(grounded, tnt.getY(), meta.pitFloorY(), tnt.age, tnt.getFuse(), meta.impactFuseTicks(), false);
            tnt.setFuse(nextFuse);
            if (!landedNow && (tnt.age & 1) == 0) {
                world.spawnParticles(ParticleTypes.SMOKE, tnt.getX(), tnt.getY() + 0.85, tnt.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
            }
            if (landedNow) {
                meta.landedTriggered().set(true);
                if (ConfigManager.get().config().pit.pitSpawnParticlesEnabled) {
                    world.spawnParticles(ParticleTypes.FLAME, tnt.getX(), tnt.getY() + 0.18, tnt.getZ(), 10, 0.45, 0.06, 0.45, 0.03);
                    world.spawnParticles(ParticleTypes.CRIT, tnt.getX(), tnt.getY() + 0.25, tnt.getZ(), 8, 0.35, 0.12, 0.35, 0.08);
                }
            }
        }
    }

    public void tick(MinecraftServer server) {
        HypeConfig cfg = ConfigManager.get().config();
        if (cfg.system.activeGameMode != GameModeType.PIT_TNT || !arenaBuilt) {
            return;
        }
        ServerWorld world = resolveArenaWorld(server, null);
        if (world == null) return;

        tickTrackedPitTnt(world);
        HypeConfig.PitConfig pit = cfg.pit;

        // Staggered TNT rain drops (every 3 ticks)
        rainTickCounter++;
        if (!pendingRainDrops.isEmpty() && rainTickCounter % 3 == 0) {
            PendingRainDrop drop = pendingRainDrops.pollFirst();
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            double rx = drop.spread > 0 ? rng.nextDouble(-drop.spread, drop.spread) : 0.0;
            double rz = drop.spread > 0 ? rng.nextDouble(-drop.spread, drop.spread) : 0.0;
            spawnTrackedTntEntity(
                world, drop.centerX + rx, drop.spawnY, drop.centerZ + rz,
                0.0, 0.0, 0.0, drop.profile, TntType.RAIN, false,
                drop.senderName, drop.senderAvatar, drop.giftLabel,
                drop.initialFuse, drop.impactFuse, drop.floorY,
                drop.waitsForLanding, drop.protectArena, drop.tntPlayerDamage
            );
        }

        // Scheduled multi-stage drill explosions
        if (!pendingDrillBlasts.isEmpty()) {
            var it = pendingDrillBlasts.iterator();
            while (it.hasNext()) {
                PendingDrillBlast blast = it.next();
                blast.ticksRemaining--;
                if (blast.ticksRemaining <= 0) {
                    it.remove();
                    executeDrillStage(world, blast);
                }
            }
        }

        // Energy shield timer & cleanup
        if (shieldRemainingTicks > 0) {
            shieldRemainingTicks--;
            if (shieldRemainingTicks == 0) {
                removeShieldCanopy(world);
                for (ServerPlayerEntity p : world.getPlayers()) {
                    p.sendMessage(Text.literal(HypeText.tr("Enerji Kalkanı kapandı!", "Energy Shield expired!")), true);
                }
            }
        }

        if (pendingResetTicks > 0) {
            pendingResetTicks--;
            if (pendingResetTicks == 0) {
                if (pit.autoRotateThemeOnReset) {
                    HypeConfig.PitStadiumTheme nextTheme = (pit.stadiumTheme != null ? pit.stadiumTheme : HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS).next();
                    pit.stadiumTheme = nextTheme;
                    ConfigManager.get().saveConfig();
                    buildArena(world, null, false);
                    LiveService.get().getState().pushStudioBanner(
                        nextTheme.label(HypeText.isTurkish()),
                        HypeText.tr("Yeni Stadyum Turu Başladı", "New Stadium Round Started"),
                        HypeText.tr("ARENA", "ARENA"),
                        accentForTheme(nextTheme),
                        2.5f
                    );
                } else {
                    resetRound(world);
                }
                return;
            }
        }

        if (!roundEnded) {
            int maxTicks = Math.max(20, pit.roundDurationSec * 20);
            if (remainingTicks > maxTicks) {
                remainingTicks = maxTicks;
            }
            if (remainingTicks > 0) {
                remainingTicks--;
            }

            // Overdrive activation at 30 seconds remaining (600 ticks)
            if (!overdriveActive && remainingTicks > 0 && remainingTicks <= 600 && pit.roundDurationSec > 35) {
                overdriveActive = true;
                applyOverdriveStadiumLights(world);
            }

            if (pit.autoFillEnabled && pit.autoFillBlocksPerSec > 0) {
                autoFillAccumulator += pit.autoFillBlocksPerSec / 20.0;
                int toPlace = (int) autoFillAccumulator;
                if (toPlace > 0) {
                    autoFillAccumulator -= toPlace;
                    var live = LiveService.get().getState();
                    fillBlocks(world, toPlace, live.getLatestAvatarUrl(), live.getLatestAvatarUser());
                }
            }

            if (scanTickCounter % 10 == 0) {
                if (podiumDirty && pit.mvpLiveUpdate) {
                    refreshMvpPodiumFromRound(world);
                }
                scanPitInterior(world, pit, pit.autoConvertPlacedBlocks);
                if (pit.loseOnZeroPercent && hadFillThisRound && filledBlocks == 0) {
                    endRound(world, false);
                    scanTickCounter++;
                    return;
                }
            }

            if (fillPercent >= pit.winTargetPercent) {
                endRound(world, true);
            } else if (pit.loseOnTimeout && remainingTicks <= 0) {
                endRound(world, false);
            }
        }
        scanTickCounter++;
    }

    /**
     * Single-pass interior scan computing fill percentage, highest filled layer,
     * and optionally converting manually placed blocks to dynamic profile photo blocks.
     */
    private void scanPitInterior(ServerWorld world, HypeConfig.PitConfig pit, boolean convertNonAvatar) {
        if (world == null) return;
        int w = clampedWidth(pit);
        int d = clampedDepth(pit);
        int h = clampedHeight(pit);
        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;

        String url = "";
        String user = "";
        if (convertNonAvatar) {
            var live = LiveService.get().getState();
            url = live.getLatestAvatarUrl();
            user = live.getLatestAvatarUser();
            if ((url == null || url.isBlank()) && user != null && !user.isBlank()) {
                url = "sim://" + user;
            }
        }

        int vol = w * d * h;
        int count = 0;
        int topY = oy + 1;
        for (int y = 1; y <= h; y++) {
            for (int z = 1; z <= d; z++) {
                for (int x = 1; x <= w; x++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    BlockState st = world.getBlockState(p);
                    if (!st.isAir() && st.getFluidState().isEmpty()) {
                        count++;
                        topY = oy + y;
                        hadFillThisRound = true;
                        if (convertNonAvatar && !st.isOf(ModBlocks.AVATAR_BLOCK)) {
                            world.setBlockState(p, ModBlocks.AVATAR_BLOCK.getDefaultState(), 3);
                            if (world.getBlockEntity(p) instanceof AvatarBlockEntity be) {
                                be.setAvatarData(url, user);
                            }
                        }
                    }
                }
            }
        }
        totalVolume = Math.max(1, vol);
        filledBlocks = count;
        highestFilledY = topY;
        fillPercent = (count * 100.0) / totalVolume;
    }

    private void endRound(ServerWorld world, boolean win) {
        roundEnded = true;
        overdriveActive = false;
        removeShieldCanopy(world);
        shieldRemainingTicks = 0;
        pendingRainDrops.clear();
        pendingDrillBlasts.clear();
        if (win) {
            wins++;
            winStreak++;
        } else {
            losses++;
            winStreak = 0;
        }
        refreshMvpPodiumFromRound(world);
        persistScoreAndBuiltState();

        DestroyerScore mvp = podiumMvp.isEmpty() ? null : podiumMvp.get(0);
        DestroyerScore rescuer = getTopRescuer();
        boolean isTr = HypeText.isTurkish();
        String title = win
            ? (winStreak >= 2 ? (isTr ? "KAZANDIN! • SERİ x" : "WIN! • STREAK x") + winStreak : HypeText.tr("KAZANDIN!", "WIN!"))
            : HypeText.tr("KAYBETTİN!", "LOSE!");
        StringBuilder subSb = new StringBuilder();
        subSb.append("WIN ").append(wins).append(" | LOSE ").append(losses);
        if (mvp != null) {
            subSb.append(" • MVP: ").append(mvp.name()).append(" (").append(mvp.blocks()).append("b)");
        }
        if (rescuer != null) {
            subSb.append(" • ").append(isTr ? "Kurtarıcı: " : "Savior: ").append(rescuer.name()).append(" (+").append(rescuer.blocks()).append("b)");
        }
        LiveService.get().getState().pushStudioBanner(
            title,
            subSb.toString(),
            win ? HypeText.tr("ZAFER", "VICTORY") : HypeText.tr("TUR BİTTİ", "ROUND OVER"),
            win ? 0xFF3FA363 : 0xFFC94040,
            4.0f
        );
        for (ServerPlayerEntity p : world.getPlayers()) {
            world.playSound(null, p.getBlockPos(),
                win ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.ENTITY_WITHER_BREAK_BLOCK,
                SoundCategory.MASTER, 1.0f, 1.0f);
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        if (pit.pitSpawnParticlesEnabled && pit.stadiumThemeEnabled) {
            int ox = pit.arenaOrigin.x;
            int oy = pit.arenaOrigin.y;
            int oz = pit.arenaOrigin.z;
            int w = Math.max(3, Math.min(31, pit.width));
            int d = Math.max(3, Math.min(31, pit.depth));
            int h = Math.max(3, Math.min(48, pit.height));
            int topY = oy + h;
            double[] lx = {ox - 10.5, ox + w + 11.5};
            double[] lz = {oz - 12.5, oz + d + 10.5};
            for (double px : lx) {
                for (double pz : lz) {
                    if (win) {
                        world.spawnParticles(ParticleTypes.FIREWORK, px, topY + 12.2, pz, 18, 0.8, 1.4, 0.8, 0.08);
                        world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, px, topY + 11.5, pz, 10, 0.6, 0.8, 0.6, 0.03);
                    } else {
                        world.spawnParticles(ParticleTypes.LARGE_SMOKE, px, topY + 11.8, pz, 12, 0.5, 0.8, 0.5, 0.04);
                        world.spawnParticles(ParticleTypes.FLAME, px, topY + 11.2, pz, 10, 0.5, 0.5, 0.5, 0.04);
                    }
                }
            }
        }
        if (pit.autoResetOnEnd) {
            pendingResetTicks = Math.max(20, pit.resetDelaySec * 20);
        }
    }

    private static Block resolveBlock(String idStr, Block fallback) {
        try {
            if (idStr != null && !idStr.isBlank()) {
                String norm = idStr.trim().toLowerCase(Locale.ROOT);
                if (!norm.contains(":")) norm = "minecraft:" + norm;
                Identifier id = Identifier.tryParse(norm);
                if (id != null && Registries.BLOCK.containsId(id)) {
                    return Registries.BLOCK.get(id);
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }
}
