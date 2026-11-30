package com.hype.game.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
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
    private volatile boolean pendingFirstJoinBuild = false;
    private volatile GameModeType currentWorldMode = null;
    private volatile Path currentMetaPath = null;

    private HypeWorldManager() {}

    public static HypeWorldManager get() {
        return INSTANCE;
    }

    public void setPendingWorldMode(GameModeType mode) {
        this.pendingWorldMode = mode;
    }

    public GameModeType getPendingWorldMode() {
        return pendingWorldMode;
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
            state = new HypeWorldState(pendingWorldMode, false, System.currentTimeMillis());
            pendingWorldMode = null;
            saveState(metaPath, state);
        }

        if (state == null) {
            // Existing non-hype save: preserve user's terrain & config, just load pit if built
            this.pendingFirstJoinBuild = false;
            this.currentWorldMode = null;
            PitArenaManager.get().loadFromConfig(overworld);
            return;
        }

        if (state.mode == null || state.mode == GameModeType.ALL) {
            state.mode = GameModeType.PIT_TNT;
        }
        this.currentWorldMode = state.mode;
        this.pendingFirstJoinBuild = !state.initialized;

        ConfigManager.get().switchGameMode(state.mode);
        applyStudioWorldRules(server, overworld);

        if (state.initialized) {
            if (state.mode == GameModeType.PIT_TNT) {
                PitArenaManager.get().loadFromConfig(overworld);
            } else if (state.mode == GameModeType.PARKOUR) {
                SpiralMapBuilder.get().attachEmbeddedCoordinatesOnly(ConfigManager.get().config().parkour.mapOrigin);
            }
        } else {
            PitArenaManager.get().loadFromConfig(overworld);
        }
    }

    public void onPlayerJoin(MinecraftServer server, ServerPlayerEntity player) {
        if (server == null || !pendingFirstJoinBuild || currentWorldMode == null) {
            return;
        }
        pendingFirstJoinBuild = false;
        ServerWorld world = player != null ? player.getServerWorld() : server.getOverworld();
        if (world == null) world = server.getOverworld();
        if (world == null) return;

        applyStudioWorldRules(server, world);

        switch (currentWorldMode) {
            case PIT_TNT -> {
                HypeConfig cfg = ConfigManager.get().config();
                cfg.pit.arenaOrigin = new HypeConfig.Pos3(-6, 44, -6);
                ConfigManager.get().saveConfig();
                PitArenaManager.get().buildArena(world, null);
            }
            case PARKOUR -> {
                buildSafetyPad(world, 0, -12, 0);
                if (player != null) {
                    player.teleport(world, 0.5, -10.8, 0.5, 0f, 0f);
                }
                SpiralMapBuilder.get().startBuild(world, new HypeConfig.Pos3(0, 0, 0), true);
            }
            case NONE, ALL -> {
                buildEmptyStudioPlatform(world);
                if (player != null) {
                    player.teleport(world, 0.5, 64.1, 0.5, 180f, 0f);
                }
            }
        }

        if (currentMetaPath != null) {
            saveState(currentMetaPath, new HypeWorldState(currentWorldMode, true, System.currentTimeMillis()));
        }
    }

    public void onServerStopping() {
        this.pendingFirstJoinBuild = false;
        this.currentWorldMode = null;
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
            world.setTimeOfDay(6000L);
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

    private static void buildEmptyStudioPlatform(ServerWorld world) {
        BlockState tile = Blocks.DEEPSLATE_TILES.getDefaultState();
        BlockState trim = Blocks.POLISHED_BLACKSTONE.getDefaultState();
        BlockState lamp = Blocks.SEA_LANTERN.getDefaultState();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                boolean corner = Math.abs(dx) == 5 && Math.abs(dz) == 5;
                boolean edge = Math.abs(dx) == 5 || Math.abs(dz) == 5;
                BlockState st = corner ? lamp : (edge ? trim : tile);
                world.setBlockState(new BlockPos(dx, 63, dz), st, 3);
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
