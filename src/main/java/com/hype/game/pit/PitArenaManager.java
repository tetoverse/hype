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
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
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

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
        RAIN
    }

    public record DestroyerScore(String name, String avatarUrl, int blocks) {}

    private volatile boolean arenaBuilt = false;
    private volatile int wins = 0;
    private volatile int losses = 0;
    private volatile int filledBlocks = 0;
    private volatile int highestFilledY = 65;
    private volatile int totalVolume = 1;
    private volatile double fillPercent = 0.0;
    private volatile int remainingTicks = 0;
    private volatile boolean roundEnded = false;
    private volatile int pendingResetTicks = -1;
    private volatile boolean hadFillThisRound = false;
    private double autoFillAccumulator = 0.0;
    private int scanTickCounter = 0;
    private volatile RegistryKey<World> arenaWorldKey = World.OVERWORLD;

    private final Map<String, DestroyerScore> roundDestroyers = new LinkedHashMap<>();
    private volatile List<DestroyerScore> podiumMvp = List.of();

    private PitArenaManager() {}

    public static PitArenaManager get() {
        return INSTANCE;
    }

    public void loadFromConfig(ServerWorld world) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        this.arenaBuilt = pit.arenaBuilt;
        this.wins = Math.max(0, pit.savedWins);
        this.losses = Math.max(0, pit.savedLosses);
        this.totalVolume = Math.max(1, Math.max(3, pit.width) * Math.max(3, pit.depth) * Math.max(3, pit.height));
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
        persistScoreAndBuiltState();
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
            this.podiumMvp = computeTopDestroyersLocked(3);
            syncPodiumBillboards(world, this.podiumMvp);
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

    public synchronized void resetRoundDestroyers() {
        roundDestroyers.clear();
    }

    public synchronized void refreshMvpPodiumFromRound(ServerWorld world) {
        this.podiumMvp = computeTopDestroyersLocked(3);
        if (world != null && arenaBuilt) {
            syncPodiumBillboards(world, this.podiumMvp);
        }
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
        int maxX = pit.arenaOrigin.x + Math.max(3, pit.width);
        int minY = pit.arenaOrigin.y + 1;
        int maxY = pit.arenaOrigin.y + Math.max(3, pit.height);
        int minZ = pit.arenaOrigin.z + 1;
        int maxZ = pit.arenaOrigin.z + Math.max(3, pit.depth);
        return pos.getX() >= minX && pos.getX() <= maxX
            && pos.getY() >= minY && pos.getY() <= maxY
            && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }

    public boolean isArenaWorld(World world) {
        return world != null && world.getRegistryKey().equals(arenaWorldKey);
    }

    public boolean isNearArena(double x, double y, double z, double margin) {
        if (!arenaBuilt) return false;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        double minX = pit.arenaOrigin.x - margin;
        double maxX = pit.arenaOrigin.x + Math.max(3, pit.width) + 1 + margin;
        double minY = pit.arenaOrigin.y - margin;
        double maxY = pit.arenaOrigin.y + Math.max(3, pit.height) + pit.platformOffsetY + margin;
        double minZ = pit.arenaOrigin.z - margin;
        double maxZ = pit.arenaOrigin.z + Math.max(3, pit.depth) + 1 + margin;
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
        if (world != null) {
            this.arenaWorldKey = world.getRegistryKey();
        }
        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.PitConfig pit = cfg.pit;
        int w = Math.max(3, Math.min(31, pit.width));
        int d = Math.max(3, Math.min(31, pit.depth));
        int h = Math.max(3, Math.min(48, pit.height));

        if (centerAroundPlayer != null) {
            int oyClamped = centerAroundPlayer.getY() - h - Math.max(2, pit.platformOffsetY);
            if (world != null) {
                int minAllowedY = world.getBottomY() + 2;
                int maxAllowedY = world.getTopY() - h - Math.max(2, pit.platformOffsetY) - 10;
                oyClamped = Math.max(minAllowedY, Math.min(maxAllowedY, oyClamped));
            }
            pit.arenaOrigin = new HypeConfig.Pos3(
                centerAroundPlayer.getX() - (w + 2) / 2,
                oyClamped,
                centerAroundPlayer.getZ() - (d + 2) / 2
            );
        }

        Block wallBlock = resolveBlock(pit.wallBlockId, Blocks.GLASS);
        Block floorBlock = resolveBlock(pit.floorBlockId, Blocks.BEDROCK);
        BlockState wall = wallBlock.getDefaultState();
        BlockState floor = floorBlock.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();
        BlockState deepTile = Blocks.DEEPSLATE_TILES.getDefaultState();
        BlockState blackstone = Blocks.POLISHED_BLACKSTONE.getDefaultState();
        BlockState blackstoneBrick = Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState();
        BlockState grayConc = Blocks.GRAY_CONCRETE.getDefaultState();
        BlockState darkConc = Blocks.BLACK_CONCRETE.getDefaultState();
        BlockState redConc = Blocks.RED_CONCRETE.getDefaultState();
        BlockState orangeConc = Blocks.ORANGE_CONCRETE.getDefaultState();
        BlockState limeConc = Blocks.LIME_CONCRETE.getDefaultState();
        BlockState goldBlock = Blocks.GOLD_BLOCK.getDefaultState();
        BlockState quartz = Blocks.SMOOTH_QUARTZ.getDefaultState();
        BlockState grayGlass = Blocks.GRAY_STAINED_GLASS.getDefaultState();
        BlockState darkPane = Blocks.BLACK_STAINED_GLASS_PANE.getDefaultState();
        BlockState ironBars = Blocks.IRON_BARS.getDefaultState();
        BlockState lantern = Blocks.SEA_LANTERN.getDefaultState();
        BlockState froglight = Blocks.OCHRE_FROGLIGHT.getDefaultState();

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
            int maxClearY = topY + 26;
            for (int y = oy - 1; y <= maxClearY; y++) {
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

                    // 2-tier stepped acoustic walls with crimson broadcast stripe & recessed light band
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

            // 4 cantilevered corner studio truss lighting gantries
            int[][] pylons = {
                {cxMin, czMin, 1, 1},
                {cxMax, czMin, -1, 1},
                {cxMin, czMax, 1, -1},
                {cxMax, czMax, -1, -1}
            };
            for (int[] py : pylons) {
                int px = py[0], pz = py[1], sx = py[2], sz = py[3];
                for (int dy = 1; dy <= 11; dy++) {
                    BlockState ps = dy >= 10 ? blackstone : (dy % 2 == 0 ? ironBars : blackstone);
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

        for (ServerPlayerEntity player : world.getPlayers()) {
            player.teleport(world, midX + 0.5, platY + 1.1, oz + d + 5.0, 180f, 19f);
            if (!player.getInventory().contains(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM))) {
                player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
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
        world.setBlockState(new BlockPos(midX - 3, topY + 11, podiumZ), ModBlocks.MVP_BILLBOARD.getDefaultState(), 3);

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

        updateBillboardEntity(world, new BlockPos(midX - 3, topY + 11, podiumZ), 0, 6, 2, null);
        updateBillboardEntity(world, new BlockPos(midX - 2, topY + 4, podiumZ), 1, 4, 4, first);
        updateBillboardEntity(world, new BlockPos(midX - 6, topY + 3, podiumZ), 2, 3, 3, second);
        updateBillboardEntity(world, new BlockPos(midX + 3, topY + 2, podiumZ), 3, 3, 3, third);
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
        clearPit(world);
        resetRoundDestroyers();
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        totalVolume = Math.max(1, Math.max(3, pit.width) * Math.max(3, pit.depth) * Math.max(3, pit.height));
        remainingTicks = Math.max(20, pit.roundDurationSec * 20);
        roundEnded = false;
        pendingResetTicks = -1;
        hadFillThisRound = false;
        autoFillAccumulator = 0.0;
        scanPitInterior(world, pit, false);
    }

    public void clearPit(ServerWorld world) {
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = Math.max(3, pit.width);
        int d = Math.max(3, pit.depth);
        int h = Math.max(3, pit.height);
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
        world.getEntitiesByClass(TntEntity.class, pitBox, e -> true).forEach(TntEntity::discard);
        world.getEntitiesByClass(ItemEntity.class, pitBox, e -> true).forEach(ItemEntity::discard);
        scanPitInterior(world, pit, false);
    }

    public int fillBlocks(ServerWorld world, int count, String avatarUrl, String ownerName) {
        if (!arenaBuilt) {
            ServerPlayerEntity any = world.getPlayers().isEmpty() ? null : world.getPlayers().get(0);
            buildArena(world, any != null ? any.getBlockPos() : BlockPos.ORIGIN);
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = Math.max(3, pit.width);
        int d = Math.max(3, pit.depth);
        int h = Math.max(3, pit.height);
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
                        if (placed < 5) {
                            world.spawnParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 1.1, p.getZ() + 0.5, 1, 0.15, 0.1, 0.15, 0.01);
                        }
                        placed++;
                        hadFillThisRound = true;
                    }
                }
            }
        }
        scanPitInterior(world, pit, false);
        return placed;
    }

    public int removeBlocks(ServerWorld world, int count) {
        if (!arenaBuilt) return 0;
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
        int w = Math.max(3, pit.width);
        int d = Math.max(3, pit.depth);
        int h = Math.max(3, pit.height);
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
        };

        int totalToSpawn = Math.max(1, prof.count) * Math.max(1, multiplier);
        totalToSpawn = Math.min(totalToSpawn, 64);

        int w = Math.max(3, pit.width);
        int d = Math.max(3, pit.depth);
        int h = Math.max(3, pit.height);
        double centerX = pit.arenaOrigin.x + 1 + w / 2.0;
        double centerZ = pit.arenaOrigin.z + 1 + d / 2.0;
        double capSpawnY = pit.arenaOrigin.y + h + Math.max(3.0, prof.spawnHeight);
        double spawnY = pit.dynamicSpawnHeight
            ? Math.min(capSpawnY, Math.max(highestFilledY, pit.arenaOrigin.y + 1) + prof.spawnHeight)
            : (pit.arenaOrigin.y + h + prof.spawnHeight);
        double spread = Math.max(0.0, Math.min(prof.spreadRadius, Math.min(w, d) / 2.0 - 0.5));

        String effSender = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        String effAvatar = (senderAvatarUrl == null || senderAvatarUrl.isBlank()) ? ("sim://" + effSender) : senderAvatarUrl;
        int initialFuse = pit.fuseWaitsForLanding
            ? Math.max(80, prof.fuseTicks)
            : Math.max(5, prof.fuseTicks);
        int impactFuse = Math.max(4, Math.min(prof.fuseTicks, pit.impactFuseTicks));

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < totalToSpawn; i++) {
            double rx = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            double rz = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            double sx = centerX + rx;
            double sy = spawnY + (i * 0.25);
            double sz = centerZ + rz;
            TntEntity tnt = new TntEntity(world, sx, sy, sz, null);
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
            HypeTntTracker.trackPit(
                tnt.getUuid(), prof.power, false, pit.protectArena, pit.tntPlayerDamage,
                effSender, effAvatar, pit.fuseWaitsForLanding, impactFuse, pit.arenaOrigin.y + 1
            );
            world.spawnEntity(tnt);
            if (i < 6) {
                world.spawnParticles(ParticleTypes.FLAME, sx, sy + 0.3, sz, 4, 0.18, 0.18, 0.18, 0.02);
            }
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
            }
        }
    }

    public void tick(MinecraftServer server) {
        HypeConfig cfg = ConfigManager.get().config();
        if (cfg.system.activeGameMode != GameModeType.PIT_TNT || !arenaBuilt) {
            return;
        }
        ServerWorld world = server.getWorld(arenaWorldKey);
        if (world == null) world = server.getOverworld();
        if (world == null) return;

        tickTrackedPitTnt(world);
        HypeConfig.PitConfig pit = cfg.pit;

        if (pendingResetTicks > 0) {
            pendingResetTicks--;
            if (pendingResetTicks == 0) {
                resetRound(world);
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
                scanPitInterior(world, pit, pit.autoConvertPlacedBlocks);
            }

            if (fillPercent >= pit.winTargetPercent) {
                endRound(world, true);
            } else if (pit.loseOnTimeout && remainingTicks <= 0) {
                endRound(world, false);
            } else if (pit.loseOnZeroPercent && hadFillThisRound && filledBlocks == 0) {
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
        int w = Math.max(3, pit.width);
        int d = Math.max(3, pit.depth);
        int h = Math.max(3, pit.height);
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
        if (win) {
            wins++;
        } else {
            losses++;
        }
        refreshMvpPodiumFromRound(world);
        persistScoreAndBuiltState();

        DestroyerScore mvp = podiumMvp.isEmpty() ? null : podiumMvp.get(0);
        String title = win ? HypeText.tr("KAZANDIN!", "WIN!") : HypeText.tr("KAYBETTİN!", "LOSE!");
        String sub = mvp != null
            ? String.format("WIN %d | LOSE %d | MVP: %s (%d)", wins, losses, mvp.name(), mvp.blocks())
            : String.format("WIN %d | LOSE %d", wins, losses);
        for (ServerPlayerEntity p : world.getPlayers()) {
            p.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 45, 10));
            p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(title)));
            p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(sub)));
            world.playSound(null, p.getBlockPos(),
                win ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.ENTITY_WITHER_BREAK_BLOCK,
                SoundCategory.MASTER, 1.0f, 1.0f);
        }
        HypeConfig.PitConfig pit = ConfigManager.get().config().pit;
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
