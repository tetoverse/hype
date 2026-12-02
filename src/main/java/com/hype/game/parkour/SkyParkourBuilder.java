package com.hype.game.parkour;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.game.world.HypeWorldManager;
import com.hype.i18n.HypeText;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Orchestrates wave-animated building, clean teardown, and deterministic seed re-attachment
 * of procedural Sky Parkour courses.
 */
public final class SkyParkourBuilder {
    public enum BuildPhase {
        IDLE,
        CLEARING,
        PLACING
    }

    private static final SkyParkourBuilder INSTANCE = new SkyParkourBuilder();
    private static final int CLEAR_BATCH = 4096;

    private BuildPhase phase = BuildPhase.IDLE;
    private float progress = 0f;
    private SkyParkourCourse.CourseData buildingCourse = null;
    private int placeCursor = 0;
    private int clearCursor = 0;
    private int blocksPerWaveTick = 650;
    private ServerWorld activeWorld = null;

    private final List<BlockPos> placedBlocks = new ArrayList<>();
    private final List<BlockPos> placedWaterfalls = new ArrayList<>();
    private List<BlockPos> pendingClear = List.of();

    private SkyParkourBuilder() {}

    public static SkyParkourBuilder get() {
        return INSTANCE;
    }

    public synchronized boolean isBuilding() {
        return phase != BuildPhase.IDLE;
    }

    public synchronized float getProgress() {
        return progress;
    }

    public synchronized String getBuildPhaseLabel() {
        return switch (phase) {
            case CLEARING -> HypeText.tr("Eski Gökyüzü Temizleniyor", "Clearing Previous Sky");
            case PLACING -> HypeText.tr("Sky Parkur İnşa Ediliyor", "Building Sky Parkour");
            case IDLE -> HypeText.tr("Hazır", "Ready");
        };
    }

    public synchronized void startBuild(
            ServerWorld world,
            long seed,
            int requestedSteps,
            HypeConfig.SkyDifficulty difficulty,
            HypeConfig.Pos3 originInput
    ) {
        if (world == null) return;
        SpiralMapBuilder.get().cancel();
        TemporaryBlockManager.get().restoreAll(world);
        ParkourManager.get().stopRun();

        HypeConfig cfg = ConfigManager.get().config();
        HypeConfig.ParkourConfig pk = cfg.parkour;
        int steps = Math.max(24, Math.min(160, requestedSteps <= 0 ? pk.skySteps : requestedSteps));
        HypeConfig.SkyDifficulty diff = difficulty != null ? difficulty : pk.skyDifficulty;
        HypeConfig.Pos3 rawOrigin = originInput != null ? originInput : pk.skyOrigin;
        if (rawOrigin == null) {
            rawOrigin = new HypeConfig.Pos3(0, 96, 0);
        }
        int minOriginY = world.getBottomY() + 24;
        int maxOriginY = Math.max(minOriginY, world.getTopY() - 40);
        int clampedY = Math.max(minOriginY, Math.min(maxOriginY, rawOrigin.y));
        HypeConfig.Pos3 origin = new HypeConfig.Pos3(rawOrigin.x, clampedY, rawOrigin.z);

        drainPlacedWaterfalls(world);

        SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed, origin, steps, diff);
        applyCourseToConfig(course);

        this.activeWorld = world;
        this.buildingCourse = course;
        this.placeCursor = 0;
        this.clearCursor = 0;
        this.blocksPerWaveTick = Math.max(450, Math.min(1800, course.placements().size() / 55));

        // Clear any previously tracked Sky course cleanly
        if (!placedBlocks.isEmpty()) {
            if (placedBlocks.size() <= 4500) {
                BlockState air = Blocks.AIR.getDefaultState();
                for (BlockPos p : placedBlocks) {
                    world.setBlockState(p, air, 2);
                }
                placedBlocks.clear();
                beginPlacementPhase(world, course);
            } else {
                // Keep a 3x3 quartz refuge pad intact while clearing massive 20K+ block courses across ticks
                java.util.Set<BlockPos> refuge = new java.util.HashSet<>();
                BlockState quartz = Blocks.SMOOTH_QUARTZ.getDefaultState();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos rp = new BlockPos(origin.x + dx, origin.y, origin.z + dz);
                        refuge.add(rp);
                        world.setBlockState(rp, quartz, 3);
                    }
                }
                List<BlockPos> filteredClear = new ArrayList<>(placedBlocks.size());
                for (BlockPos p : placedBlocks) {
                    if (!refuge.contains(p)) {
                        filteredClear.add(p);
                    }
                }
                for (ServerPlayerEntity p : world.getPlayers()) {
                    p.setVelocity(Vec3d.ZERO);
                    p.velocityModified = true;
                    p.fallDistance = 0f;
                    p.teleport(world, origin.x + 0.5, origin.y + 1.3, origin.z + 0.5, yawTowardStepOne(course), 4f);
                }
                this.pendingClear = filteredClear;
                placedBlocks.clear();
                placedBlocks.addAll(refuge);
                this.phase = BuildPhase.CLEARING;
                this.progress = 0f;
            }
        } else {
            beginPlacementPhase(world, course);
        }

        HypeMod.LOGGER.info("Starting Sky Parkour build (seed={}, steps={}, diff={}, blocks={})",
                seed, course.stepCount(), course.difficulty(), course.placements().size());
    }

    /**
     * Reconstructs SkyParkourCourse metadata cleanly for an already-built world without altering blocks.
     */
    public synchronized void attachFromSeed(
            ServerWorld world,
            long seed,
            int steps,
            HypeConfig.SkyDifficulty difficulty,
            HypeConfig.Pos3 origin
    ) {
        cancel();
        SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed, origin, steps, difficulty);
        applyCourseToConfig(course);

        placedBlocks.clear();
        for (SkyParkourCourse.BlockPlacement bp : course.placements()) {
            placedBlocks.add(new BlockPos(bp.x(), bp.y(), bp.z()));
        }
        placedWaterfalls.clear();
        for (HypeConfig.Pos3 wf : course.waterfallSources()) {
            placedWaterfalls.add(new BlockPos(wf.x, wf.y, wf.z));
        }

        ParkourManager.get().attachSkyCourse(course);
        if (world != null) {
            BlockPos sp = new BlockPos(course.startPos().x, course.startPos().y, course.startPos().z);
            world.setSpawnPos(sp, yawTowardStepOne(course));
        }
    }

    public synchronized void cancel() {
        phase = BuildPhase.IDLE;
        progress = 0f;
        buildingCourse = null;
        pendingClear = List.of();
        activeWorld = null;
    }

    public synchronized void resetForServerStop() {
        cancel();
        placedBlocks.clear();
        placedWaterfalls.clear();
    }

    public synchronized void tick(MinecraftServer server) {
        if (phase == BuildPhase.IDLE || buildingCourse == null) return;
        ServerWorld world = activeWorld != null ? activeWorld : server.getOverworld();
        if (world == null) return;

        if (phase == BuildPhase.CLEARING) {
            BlockState air = Blocks.AIR.getDefaultState();
            int end = Math.min(pendingClear.size(), clearCursor + CLEAR_BATCH);
            for (int i = clearCursor; i < end; i++) {
                world.setBlockState(pendingClear.get(i), air, 2);
            }
            clearCursor = end;
            progress = pendingClear.isEmpty() ? 0.25f : 0.25f * ((float) clearCursor / pendingClear.size());
            if (clearCursor >= pendingClear.size()) {
                pendingClear = List.of();
                beginPlacementPhase(world, buildingCourse);
            }
            return;
        }

        if (phase == BuildPhase.PLACING) {
            List<SkyParkourCourse.BlockPlacement> list = buildingCourse.placements();
            int total = list.size();
            int end = Math.min(total, placeCursor + blocksPerWaveTick);
            SkyParkourCourse.BlockPlacement latest = null;
            for (int i = placeCursor; i < end; i++) {
                SkyParkourCourse.BlockPlacement bp = list.get(i);
                placeBlock(world, bp);
                latest = bp;
            }
            placeCursor = end;

            if (latest != null && (server.getTicks() & 1) == 0) {
                world.spawnParticles(ParticleTypes.END_ROD,
                        latest.x() + 0.5, latest.y() + 1.2, latest.z() + 0.5,
                        4, 0.8, 0.6, 0.8, 0.02);
            }

            float placeFrac = total > 0 ? (float) placeCursor / total : 1f;
            progress = 0.15f + 0.85f * placeFrac;

            if (placeCursor >= total) {
                phase = BuildPhase.IDLE;
                progress = 1f;
                buildingCourse = null;
                activeWorld = null;
                HypeMod.LOGGER.info("Finished cinematic wave build for Sky Parkour ({} blocks)", total);
            }
        }
    }

    private void beginPlacementPhase(ServerWorld world, SkyParkourCourse.CourseData course) {
        List<SkyParkourCourse.BlockPlacement> list = course.placements();
        int idx = 0;
        // Place Start Temple (waveOrder == 0) immediately on Tick 0 so players never spawn over void
        while (idx < list.size() && list.get(idx).waveOrder() == 0) {
            placeBlock(world, list.get(idx));
            idx++;
        }

        BlockPos sp = new BlockPos(course.startPos().x, course.startPos().y, course.startPos().z);
        world.setSpawnPos(sp, yawTowardStepOne(course));

        ParkourManager.get().attachSkyCourse(course);
        ParkourManager.get().startRun(world);

        this.placeCursor = idx;
        if (idx >= list.size()) {
            this.phase = BuildPhase.IDLE;
            this.progress = 1f;
            this.buildingCourse = null;
        } else {
            this.phase = BuildPhase.PLACING;
            this.progress = 0.15f;
        }
    }

    private void placeBlock(ServerWorld world, SkyParkourCourse.BlockPlacement bp) {
        BlockPos pos = new BlockPos(bp.x(), bp.y(), bp.z());
        BlockState state = SpiralMapBuilder.parseBlockState(bp.blockSpec());
        boolean isWater = "minecraft:water".equals(bp.blockSpec());
        world.setBlockState(pos, state, isWater ? 3 : 2);
        placedBlocks.add(pos);
        if (isWater) {
            placedWaterfalls.add(pos);
        }
    }

    private void drainPlacedWaterfalls(ServerWorld world) {
        if (placedWaterfalls.isEmpty()) return;
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable m = new BlockPos.Mutable();
        int bottomY = world.getBottomY();
        int topY = world.getTopY() - 1;
        for (BlockPos src : placedWaterfalls) {
            int minY = Math.max(bottomY, src.getY() - 96);
            int maxY = Math.min(topY, src.getY() + 1);
            for (int ox = -6; ox <= 6; ox++) {
                for (int oz = -6; oz <= 6; oz++) {
                    for (int y = maxY; y >= minY; y--) {
                        m.set(src.getX() + ox, y, src.getZ() + oz);
                        if (world.getBlockState(m).isOf(Blocks.WATER) || !world.getFluidState(m).isEmpty()) {
                            world.setBlockState(m, air, 2);
                        }
                    }
                }
            }
        }
        placedWaterfalls.clear();
    }

    private static void applyCourseToConfig(SkyParkourCourse.CourseData course) {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.mapType = HypeConfig.ParkourMapType.SKY;
        pk.skySeed = course.seed();
        pk.skySteps = course.stepCount();
        pk.skyDifficulty = course.difficulty();
        pk.useEmbeddedSpiralDefaults = false;
        pk.startPos = course.startPos();
        pk.finishPos = course.finishPos();
        pk.checkpoints = new CopyOnWriteArrayList<>(course.checkpoints());
        pk.fallY = course.minY() - 8;
        ConfigManager.get().saveConfig();
        HypeWorldManager.get().updateSkyWorldMeta(course.seed(), course.stepCount(), course.difficulty());
    }

    public static float yawTowardStepOne(SkyParkourCourse.CourseData course) {
        return yawTowardNextStep(course, 0);
    }

    public static float yawTowardNextStep(SkyParkourCourse.CourseData course, int stepIndex) {
        if (course == null || course.steps().size() < 2) return 0f;
        int idx = Math.max(0, Math.min(course.steps().size() - 2, stepIndex));
        SkyParkourCourse.StepNode from = course.steps().get(idx);
        SkyParkourCourse.StepNode to = course.steps().get(idx + 1);
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        // Minecraft yaw: 0 = +Z, -90 = +X, 90 = -X, 180 = -Z
        return (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
    }
}
