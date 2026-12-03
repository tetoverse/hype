package com.hype.game.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SkyParkourBuilder;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.pit.PitArenaManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Coordinates per-world hype studio metadata, void world initialization (TNT Stadium / Spiral Parkour / Empty Studio),
 * and automatic mode/profile synchronization when worlds are created or loaded.
 */
public final class HypeWorldManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final HypeWorldManager INSTANCE = new HypeWorldManager();

    private volatile GameModeType pendingWorldMode = null;
    private volatile HypeConfig.ParkourMapType pendingParkourMapType = null;
    private volatile boolean pendingInitialTeleport = false;
    private volatile GameModeType currentWorldMode = null;
    private volatile HypeWorldState currentWorldState = null;
    private volatile Path currentMetaPath = null;

    private HypeWorldManager() {}

    public static HypeWorldManager get() {
        return INSTANCE;
    }

    public void setPendingWorldMode(GameModeType mode) {
        this.pendingWorldMode = mode;
    }

    public void setPendingParkourMapType(HypeConfig.ParkourMapType type) {
        this.pendingParkourMapType = type;
    }

    public GameModeType getPendingWorldMode() {
        return pendingWorldMode;
    }

    public void updateSkyWorldMeta(long seed, int steps, HypeConfig.SkyDifficulty difficulty) {
        Path meta = this.currentMetaPath;
        if (meta == null || this.currentWorldMode != GameModeType.PARKOUR) return;
        HypeWorldState updated = new HypeWorldState(
                GameModeType.PARKOUR,
                true,
                currentWorldState != null && currentWorldState.createdAtMs > 0 ? currentWorldState.createdAtMs : System.currentTimeMillis(),
                HypeConfig.ParkourMapType.SKY,
                seed,
                steps,
                difficulty
        );
        if (currentWorldState != null) {
            updated.pinned = currentWorldState.pinned;
            updated.parkourBestTimeSec = currentWorldState.parkourBestTimeSec;
            updated.parkourCompletions = currentWorldState.parkourCompletions;
        }
        this.currentWorldState = updated;
        saveState(meta, updated);
    }

    public void syncLiveTelemetryToWorldMeta() {
        Path meta = this.currentMetaPath;
        HypeWorldState st = this.currentWorldState;
        if (meta == null || st == null) return;
        if (this.currentWorldMode == GameModeType.PIT_TNT) {
            PitArenaManager pit = PitArenaManager.get();
            st.pitWins = Math.max(0, pit.getWins());
            st.pitLosses = Math.max(0, pit.getLosses());
            st.pitBestStreak = Math.max(st.pitBestStreak, pit.getWinStreak());
            st.pitTheme = ConfigManager.get().config().pit.stadiumTheme;
        } else if (this.currentWorldMode == GameModeType.PARKOUR) {
            ParkourManager pk = ParkourManager.get();
            st.parkourBestTimeSec = Math.max(0, pk.getBestTimeSec());
            st.parkourCompletions = Math.max(st.parkourCompletions, pk.getCompletions());
        }
        saveState(meta, st);
    }

    public void onServerStarted(MinecraftServer server) {
        if (server == null) return;
        ServerWorld overworld = server.getOverworld();
        Path metaPath = server.getSavePath(WorldSavePath.ROOT).resolve("hype_world.json");
        this.currentMetaPath = metaPath;

        HypeWorldState state = null;
        if (Files.exists(metaPath)) {
            try {
                state = GSON.fromJson(Files.readString(metaPath, StandardCharsets.UTF_8), HypeWorldState.class);
            } catch (Exception e) {
                HypeMod.LOGGER.warn("Failed reading hype_world.json at {}", metaPath, e);
            }
        } else if (pendingWorldMode != null) {
            HypeConfig.ParkourMapType pkType = pendingWorldMode == GameModeType.PARKOUR
                    ? (pendingParkourMapType != null ? pendingParkourMapType : HypeConfig.ParkourMapType.SKY)
                    : null;
            HypeConfig pkCfg = ConfigManager.get().config();
            state = new HypeWorldState(
                    pendingWorldMode,
                    false,
                    System.currentTimeMillis(),
                    pkType,
                    0L,
                    pkType == HypeConfig.ParkourMapType.SKY ? pkCfg.parkour.skySteps : 0,
                    pkType == HypeConfig.ParkourMapType.SKY ? pkCfg.parkour.skyDifficulty : null
            );
            pendingWorldMode = null;
            pendingParkourMapType = null;
            saveState(metaPath, state);
        }

        if (state == null) {
            // Existing non-hype save: preserve user's terrain & config, just load pit if built
            this.pendingInitialTeleport = false;
            this.currentWorldMode = null;
            this.currentWorldState = null;
            PitArenaManager.get().loadFromConfig(overworld);
            return;
        }

        if (state.mode == null || state.mode == GameModeType.ALL) {
            state.mode = GameModeType.PIT_TNT;
        }
        this.currentWorldMode = state.mode;
        this.currentWorldState = state;

        ConfigManager.get().switchGameMode(state.mode);
        applyStudioWorldRules(server, overworld);

        if (!state.initialized && overworld != null) {
            // Pre-build platform/arena & set world spawn BEFORE PlayerManager connects the first player
            initializeStudioWorld(overworld, state);
            state.initialized = true;
            this.currentWorldState = state;
            saveState(metaPath, state);
            this.pendingInitialTeleport = true;
            return;
        }

        this.pendingInitialTeleport = false;
        if (state.mode == GameModeType.PIT_TNT) {
            PitArenaManager.get().loadFromConfig(overworld);
        } else if (state.mode == GameModeType.PARKOUR) {
            if (state.parkourMapType == HypeConfig.ParkourMapType.SKY && state.skySeed != 0L) {
                HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
                SkyParkourBuilder.get().attachFromSeed(
                        overworld,
                        state.skySeed,
                        state.skySteps > 0 ? state.skySteps : pk.skySteps,
                        state.skyDifficulty != null ? state.skyDifficulty : pk.skyDifficulty,
                        pk.skyOrigin
                );
            } else {
                SpiralMapBuilder.get().attachEmbeddedCoordinatesOnly(ConfigManager.get().config().parkour.mapOrigin);
            }
            ParkourManager.get().ensureRunning(overworld);
        }
    }

    private void initializeStudioWorld(ServerWorld world, HypeWorldState state) {
        clearVanillaVoidStarterSlab(world);
        HypeConfig cfg = ConfigManager.get().config();

        switch (state.mode) {
            case PIT_TNT -> {
                cfg.pit.arenaOrigin = new HypeConfig.Pos3(-6, -12, -6);
                ConfigManager.get().saveConfig();
                PitArenaManager.get().buildArena(world, null);
                int w = Math.max(3, Math.min(31, cfg.pit.width));
                int d = Math.max(3, Math.min(31, cfg.pit.depth));
                int h = Math.max(3, Math.min(48, cfg.pit.height));
                int midX = cfg.pit.arenaOrigin.x + (w + 2) / 2;
                int platY = cfg.pit.arenaOrigin.y + h + Math.max(2, cfg.pit.platformOffsetY);
                int spawnZ = cfg.pit.arenaOrigin.z + d + 5;
                world.setSpawnPos(new BlockPos(midX, platY + 1, spawnZ), 180f);
            }
            case PARKOUR -> {
                if (state.parkourMapType == HypeConfig.ParkourMapType.SKY) {
                    long seed = state.skySeed != 0L ? state.skySeed : java.util.concurrent.ThreadLocalRandom.current().nextLong();
                    int steps = state.skySteps > 0 ? state.skySteps : cfg.parkour.skySteps;
                    HypeConfig.SkyDifficulty diff = state.skyDifficulty != null ? state.skyDifficulty : cfg.parkour.skyDifficulty;
                    state.skySeed = seed;
                    state.skySteps = steps;
                    state.skyDifficulty = diff;
                    SkyParkourBuilder.get().startBuild(world, seed, steps, diff, cfg.parkour.skyOrigin);
                } else {
                    buildSafetyPad(world, 0, -12, 0);
                    world.setSpawnPos(new BlockPos(0, -11, 0), 0f);
                    SpiralMapBuilder.get().startBuild(world, new HypeConfig.Pos3(0, 0, 0), true);
                }
            }
            case NONE, ALL -> {
                buildEmptyStudioPlatform(world);
                world.setSpawnPos(new BlockPos(0, 4, 0), 180f);
            }
        }
    }

    public void onPlayerJoin(MinecraftServer server, ServerPlayerEntity player) {
        if (server == null || player == null || currentWorldMode == null) {
            return;
        }
        if (currentWorldMode == GameModeType.PARKOUR) {
            ParkourManager.get().ensureRunning(server.getOverworld());
        }
        if (!pendingInitialTeleport) {
            return;
        }
        pendingInitialTeleport = false;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        HypeConfig cfg = ConfigManager.get().config();
        double sx;
        double sy;
        double sz;
        float yaw;
        float pitch;

        switch (currentWorldMode) {
            case PIT_TNT -> {
                int w = Math.max(3, Math.min(31, cfg.pit.width));
                int d = Math.max(3, Math.min(31, cfg.pit.depth));
                int h = Math.max(3, Math.min(48, cfg.pit.height));
                int midX = cfg.pit.arenaOrigin.x + (w + 2) / 2;
                int platY = cfg.pit.arenaOrigin.y + h + Math.max(2, cfg.pit.platformOffsetY);
                int spawnZ = cfg.pit.arenaOrigin.z + d + 5;
                sx = midX + 0.5;
                sy = platY + 1.1;
                sz = spawnZ;
                yaw = 180f;
                pitch = 19f;
            }
            case PARKOUR -> {
                if (ParkourManager.get().isSkyMode() && cfg.parkour.startPos != null) {
                    sx = cfg.parkour.startPos.x + 0.5;
                    sy = cfg.parkour.startPos.y + 0.3;
                    sz = cfg.parkour.startPos.z + 0.5;
                    yaw = SkyParkourBuilder.yawTowardStepOne(ParkourManager.get().getActiveSkyCourse());
                    pitch = 4f;
                } else {
                    buildSafetyPad(world, 0, -12, 0);
                    sx = 0.5;
                    sy = -10.8;
                    sz = 0.5;
                    yaw = 0f;
                    pitch = 0f;
                }
            }
            default -> {
                buildEmptyStudioPlatform(world);
                sx = 0.5;
                sy = 4.1;
                sz = 0.5;
                yaw = 180f;
                pitch = 0f;
            }
        }

        // Teleport immediately AND on the next server tick after PlayerManager.onPlayerConnect finishes
        teleportSafe(world, player, sx, sy, sz, yaw, pitch);
        server.execute(() -> {
            if (!player.isDisconnected()) {
                teleportSafe(world, player, sx, sy, sz, yaw, pitch);
                if (currentWorldMode == GameModeType.PIT_TNT) {
                    PitArenaManager.get().resyncPodium(world);
                }
            }
        });
    }

    private static void teleportSafe(ServerWorld world, ServerPlayerEntity player, double x, double y, double z, float yaw, float pitch) {
        player.setVelocity(0.0, 0.0, 0.0);
        player.fallDistance = 0f;
        player.teleport(world, x, y, z, yaw, pitch);
    }

    public void onServerStopping() {
        syncLiveTelemetryToWorldMeta();
        this.pendingInitialTeleport = false;
        this.currentWorldMode = null;
        this.currentWorldState = null;
        this.currentMetaPath = null;
    }

    private static void applyStudioWorldRules(MinecraftServer server, ServerWorld world) {
        GameRules rules = server.getGameRules();
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, server);
        rules.get(GameRules.DO_MOB_SPAWNING).set(false, server);
        rules.get(GameRules.KEEP_INVENTORY).set(true, server);
        rules.get(GameRules.DO_PATROL_SPAWNING).set(false, server);
        rules.get(GameRules.DO_TRADER_SPAWNING).set(false, server);
        rules.get(GameRules.FALL_DAMAGE).set(false, server);
        if (world != null) {
            world.setTimeOfDay(ConfigManager.get().config().system.studioSkyMood.timeOfDay());
            world.setWeather(1_000_000, 0, false, false);
        }
    }

    private static void buildSafetyPad(ServerWorld world, int cx, int y, int cz) {
        BlockState quartz = Blocks.SMOOTH_QUARTZ.getDefaultState();
        BlockState border = Blocks.POLISHED_BLACKSTONE.getDefaultState();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                world.setBlockState(new BlockPos(cx + dx, y, cz + dz), edge ? border : quartz, 3);
            }
        }
    }

    private static void clearVanillaVoidStarterSlab(ServerWorld world) {
        if (world == null) return;
        BlockState air = Blocks.AIR.getDefaultState();
        // Vanilla VoidStartPlatformFeature generates a cobblestone/stone disc at (8, -61, 8) or (8, 3, 8)
        int[] baseYs = {world.getBottomY() + 3, 3};
        for (int by : baseYs) {
            for (int x = -10; x <= 26; x++) {
                for (int z = -10; z <= 26; z++) {
                    for (int y = by - 1; y <= by + 2; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState st = world.getBlockState(p);
                        if (st.isOf(Blocks.STONE) || st.isOf(Blocks.COBBLESTONE)) {
                            world.setBlockState(p, air, 2);
                        }
                    }
                }
            }
        }
    }

    private static void buildEmptyStudioPlatform(ServerWorld world) {
        BlockState tile = Blocks.DEEPSLATE_TILES.getDefaultState();
        BlockState trim = Blocks.POLISHED_BLACKSTONE.getDefaultState();
        BlockState lamp = Blocks.SEA_LANTERN.getDefaultState();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 5;
                boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 5;
                BlockState st = corner ? lamp : (edge ? trim : tile);
                world.setBlockState(new BlockPos(dx, 3, dz), st, 3);
            }
        }
    }

    private static void saveState(Path path, HypeWorldState state) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(state), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HypeMod.LOGGER.error("Failed writing hype_world.json at {}", path, e);
        }
    }
}
