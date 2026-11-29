package com.hype.game.pit;

import com.hype.block.AvatarBlockEntity;
import com.hype.block.ModBlocks;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import com.hype.live.LiveService;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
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

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages the TNT / Pit Fill minigame: arena generation, persistence,
 * single-pass interior scanning, Win/Lose loop, avatar block filling, and 4 TNT profiles.
 */
public final class PitArenaManager {
    private static final PitArenaManager INSTANCE = new PitArenaManager();

    public enum TntType {
        NORMAL,
        FAST,
        MEGA,
        RAIN
    }

    private volatile boolean arenaBuilt = false;
    private volatile int wins = 0;
    private volatile int losses = 0;
    private volatile int filledBlocks = 0;
    private volatile int totalVolume = 1;
    private volatile double fillPercent = 0.0;
    private volatile int remainingTicks = 0;
    private volatile boolean roundEnded = false;
    private volatile int pendingResetTicks = -1;
    private volatile boolean hadFillThisRound = false;
    private double autoFillAccumulator = 0.0;
    private int scanTickCounter = 0;
    private volatile RegistryKey<World> arenaWorldKey = World.OVERWORLD;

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
        if (this.remainingTicks <= 0) {
            this.remainingTicks = Math.max(20, pit.roundDurationSec * 20);
        }
        if (this.arenaBuilt && world != null) {
            scanPitInterior(world, pit, false);
            this.hadFillThisRound = this.filledBlocks > 0;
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

    public int getTotalVolume() {
        return totalVolume;
    }

    public double getFillPercent() {
        return fillPercent;
    }

    public int getRemainingSeconds() {
        return Math.max(0, remainingTicks / 20);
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
        cfg.system.activeGameMode = GameModeType.PIT_TNT;
        ConfigManager.get().saveConfig();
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
                int minAllowedY = world.getBottomY() + 1;
                int maxAllowedY = world.getTopY() - h - Math.max(1, pit.platformOffsetY) - 4;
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

        int ox = pit.arenaOrigin.x;
        int oy = pit.arenaOrigin.y;
        int oz = pit.arenaOrigin.z;

        for (int y = 0; y <= h + pit.platformOffsetY + 3; y++) {
            for (int x = 0; x <= w + 1; x++) {
                for (int z = 0; z <= d + 1; z++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    boolean isEdge = (x == 0 || x == w + 1 || z == 0 || z == d + 1);
                    if (y == 0) {
                        world.setBlockState(p, floor, 3);
                    } else if (y <= h) {
                        world.setBlockState(p, isEdge ? wall : air, 3);
                    } else {
                        world.setBlockState(p, air, 3);
                    }
                }
            }
        }

        int platY = oy + h + Math.max(1, pit.platformOffsetY);
        int midX = ox + (w + 2) / 2;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = 0; dz <= 2; dz++) {
                world.setBlockState(new BlockPos(midX + dx, platY, oz + d + 2 + dz), wall, 3);
            }
        }

        for (ServerPlayerEntity player : world.getPlayers()) {
            player.teleport(world, midX + 0.5, platY + 1.1, oz + d + 3.5, 180f, 35f);
            if (!player.getInventory().contains(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM))) {
                player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
            }
        }

        arenaBuilt = true;
        cfg.system.activeGameMode = GameModeType.PIT_TNT;
        persistScoreAndBuiltState();
        resetRound(world);
    }

    public void resetRound(ServerWorld world) {
        clearPit(world);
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

        double centerX = pit.arenaOrigin.x + 1 + Math.max(3, pit.width) / 2.0;
        double centerZ = pit.arenaOrigin.z + 1 + Math.max(3, pit.depth) / 2.0;
        double spawnY = pit.arenaOrigin.y + Math.max(3, pit.height) + prof.spawnHeight;
        double spread = Math.max(0.0, Math.min(prof.spreadRadius, Math.min(pit.width, pit.depth) / 2.0 - 0.5));

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < totalToSpawn; i++) {
            double rx = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            double rz = spread > 0 ? rng.nextDouble(-spread, spread) : 0.0;
            TntEntity tnt = new TntEntity(world, centerX + rx, spawnY + (i * 0.25), centerZ + rz, null);
            tnt.setFuse(Math.max(5, prof.fuseTicks));
            if (prof.showSenderName && senderName != null && !senderName.isBlank()) {
                String label = (prof.senderNameFormat == null || prof.senderNameFormat.isBlank() ? "{user}" : prof.senderNameFormat)
                    .replace("{user}", senderName);
                tnt.setCustomName(Text.literal(label));
                tnt.setCustomNameVisible(true);
            }
            HypeTntTracker.track(tnt.getUuid(), prof.power, false, pit.protectArena, pit.tntPlayerDamage);
            world.spawnEntity(tnt);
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
     * Single-pass interior scan that computes fill percentage and optionally
     * converts manually placed non-avatar blocks to dynamic profile photo blocks.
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
        for (int y = 1; y <= h; y++) {
            for (int z = 1; z <= d; z++) {
                for (int x = 1; x <= w; x++) {
                    BlockPos p = new BlockPos(ox + x, oy + y, oz + z);
                    BlockState st = world.getBlockState(p);
                    if (!st.isAir() && st.getFluidState().isEmpty()) {
                        count++;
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
        fillPercent = (count * 100.0) / totalVolume;
    }

    private void endRound(ServerWorld world, boolean win) {
        roundEnded = true;
        if (win) {
            wins++;
        } else {
            losses++;
        }
        persistScoreAndBuiltState();
        String title = win ? HypeText.tr("KAZANDIN!", "WIN!") : HypeText.tr("KAYBETTİN!", "LOSE!");
        String sub = String.format("WIN %d | LOSE %d", wins, losses);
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
