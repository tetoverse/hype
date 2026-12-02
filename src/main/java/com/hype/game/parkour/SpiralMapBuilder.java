package com.hype.game.parkour;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.i18n.HypeText;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Incrementally builds the embedded Spiral Parkour Challenge map without freezing the server.
 * Supports optional Phase-1 bounding-box terrain clearing before Phase-2 block placement,
 * plus attach-only coordinate binding for existing Spiral Parkour saves.
 */
public final class SpiralMapBuilder {
    private static final SpiralMapBuilder INSTANCE = new SpiralMapBuilder();

    private enum BuildPhase {
        IDLE,
        CLEARING,
        PLACING
    }

    private SpiralMapLoader.SpiralMapData activeMap;
    private BlockState[] resolvedPalette;
    private int clearCursor = 0;
    private int clearTotal = 0;
    private int placeCursor = 0;
    private HypeConfig.Pos3 origin = new HypeConfig.Pos3(0, 0, 0);
    private RegistryKey<World> targetWorldKey = World.OVERWORLD;
    private volatile BuildPhase phase = BuildPhase.IDLE;
    private volatile float progress = 0f;

    private SpiralMapBuilder() {}

    public static SpiralMapBuilder get() {
        return INSTANCE;
    }

    public synchronized void cancel() {
        phase = BuildPhase.IDLE;
        progress = 0f;
        activeMap = null;
        resolvedPalette = null;
    }

    public boolean isBuilding() {
        return phase != BuildPhase.IDLE;
    }

    public float getProgress() {
        return progress;
    }

    public String getBuildPhaseLabel() {
        return switch (phase) {
            case CLEARING -> HypeText.tr("Alan Temizleniyor", "Clearing Area");
            case PLACING -> HypeText.tr("Spiral Kuruluyor", "Building Spiral");
            case IDLE -> "";
        };
    }

    public synchronized void attachEmbeddedCoordinatesOnly(HypeConfig.Pos3 customOrigin) {
        try {
            SpiralMapLoader.SpiralMapData map = SpiralMapLoader.loadEmbedded();
            HypeConfig.Pos3 o = customOrigin != null ? customOrigin : ConfigManager.get().config().parkour.mapOrigin;
            if (o == null) o = new HypeConfig.Pos3(0, 0, 0);
            applyMapMetadata(map, o);
            HypeMod.LOGGER.info("Attached Spiral Parkour coordinates at ({},{},{})", o.x, o.y, o.z);
        } catch (Exception e) {
            HypeMod.LOGGER.error("Failed attaching Spiral Parkour coordinates", e);
        }
    }

    public synchronized void startBuild(ServerWorld world, HypeConfig.Pos3 customOrigin) {
        startBuild(world, customOrigin, false);
    }

    public synchronized void startBuild(ServerWorld world, HypeConfig.Pos3 customOrigin, boolean skipClear) {
        try {
            SpiralMapLoader.SpiralMapData map = SpiralMapLoader.loadEmbedded();
            this.activeMap = map;
            HypeConfig.Pos3 req = customOrigin != null ? customOrigin : ConfigManager.get().config().parkour.mapOrigin;
            if (req == null) req = new HypeConfig.Pos3(0, 0, 0);
            int clampedY = req.y;
            if (world != null) {
                this.targetWorldKey = world.getRegistryKey();
                int minOy = world.getBottomY() - map.minY();
                int maxOy = world.getTopY() - (map.minY() + map.sizeY());
                if (minOy <= maxOy) {
                    clampedY = Math.max(minOy, Math.min(maxOy, clampedY));
                }
            }
            this.origin = new HypeConfig.Pos3(req.x, clampedY, req.z);

            this.resolvedPalette = new BlockState[map.palette().size()];
            for (int i = 0; i < map.palette().size(); i++) {
                this.resolvedPalette[i] = parseBlockState(map.palette().get(i));
            }

            this.placeCursor = 0;
            this.clearCursor = 0;
            this.clearTotal = Math.max(1, map.sizeX() * map.sizeY() * map.sizeZ());
            this.progress = 0f;
            boolean shouldClear = !skipClear && ConfigManager.get().config().parkour.clearAreaBeforeBuild;
            this.phase = shouldClear ? BuildPhase.CLEARING : BuildPhase.PLACING;

            applyMapMetadata(map, this.origin);
            HypeMod.LOGGER.info("Started building Spiral Parkour ({} blocks, clear={}) at ({},{},{})",
                map.blockCount(), shouldClear, origin.x, origin.y, origin.z);
        } catch (Exception e) {
            phase = BuildPhase.IDLE;
            HypeMod.LOGGER.error("Failed loading Spiral Parkour map", e);
        }
    }

    private void applyMapMetadata(SpiralMapLoader.SpiralMapData map, HypeConfig.Pos3 o) {
        SkyParkourBuilder.get().cancel();
        ParkourManager.get().clearSkyCourse();
        HypeConfig cfg = ConfigManager.get().config();
        cfg.parkour.mapType = HypeConfig.ParkourMapType.SPIRAL;
        cfg.parkour.mapOrigin = o;
        cfg.parkour.useEmbeddedSpiralDefaults = true;
        cfg.parkour.startPos = map.spawn().offset(o);
        cfg.parkour.finishPos = map.finish().offset(o);
        cfg.parkour.fallY = map.fallY() + o.y;
        List<HypeConfig.Pos3> nextCheckpoints = new ArrayList<>(map.checkpoints().size());
        for (HypeConfig.Pos3 cp : map.checkpoints()) {
            nextCheckpoints.add(cp.offset(o));
        }
        cfg.parkour.checkpoints = new CopyOnWriteArrayList<>(nextCheckpoints);
        ConfigManager.get().switchGameMode(GameModeType.PARKOUR);
    }

    public synchronized void tick(MinecraftServer server) {
        if (phase == BuildPhase.IDLE || activeMap == null) return;
        ServerWorld world = server.getWorld(targetWorldKey);
        if (world == null) world = server.getOverworld();
        if (world == null) return;

        boolean hasClear = ConfigManager.get().config().parkour.clearAreaBeforeBuild;
        int baseX = activeMap.minX() + origin.x;
        int baseY = activeMap.minY() + origin.y;
        int baseZ = activeMap.minZ() + origin.z;

        if (phase == BuildPhase.CLEARING) {
            int clearBudget = Math.max(512, ConfigManager.get().config().parkour.blocksPerTickBuild * 2);
            int end = Math.min(clearTotal, clearCursor + clearBudget);
            int sx = activeMap.sizeX();
            int sz = activeMap.sizeZ();
            int layer = sx * sz;
            BlockState air = Blocks.AIR.getDefaultState();

            for (int i = clearCursor; i < end; i++) {
                int dy = i / layer;
                int rem = i % layer;
                int dz = rem / sx;
                int dx = rem % sx;
                BlockPos pos = new BlockPos(baseX + dx, baseY + dy, baseZ + dz);
                if (!world.getBlockState(pos).isAir()) {
                    world.setBlockState(pos, air, 2);
                }
            }
            clearCursor = end;
            progress = 0.35f * ((float) clearCursor / clearTotal);
            if (clearCursor >= clearTotal) {
                phase = BuildPhase.PLACING;
            }
            return;
        }

        int budget = Math.max(256, ConfigManager.get().config().parkour.blocksPerTickBuild);
        int total = activeMap.blockCount();
        int end = Math.min(total, placeCursor + budget);

        int[] dxs = activeMap.blockDx();
        int[] dys = activeMap.blockDy();
        int[] dzs = activeMap.blockDz();
        int[] pals = activeMap.blockPaletteIdx();

        for (int i = placeCursor; i < end; i++) {
            BlockState st = resolvedPalette[pals[i]];
            if (st == null || st.isAir()) continue;
            BlockPos pos = new BlockPos(baseX + dxs[i], baseY + dys[i], baseZ + dzs[i]);
            world.setBlockState(pos, st, 2);
        }

        placeCursor = end;
        float placeRatio = total > 0 ? (float) placeCursor / total : 1f;
        progress = hasClear ? (0.35f + 0.65f * placeRatio) : placeRatio;

        if (placeCursor >= total) {
            restoreSigns(world);
            decorateStartAndFinishGates(world);
            phase = BuildPhase.IDLE;
            progress = 1f;
            activeMap = null;
            resolvedPalette = null;
            ParkourManager.get().startRun(world);
            HypeMod.LOGGER.info("Finished building Spiral Parkour ({} blocks)", total);
        }
    }

    private static void decorateStartAndFinishGates(ServerWorld world) {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        BlockState blackstone = Blocks.POLISHED_BLACKSTONE.getDefaultState();
        BlockState gold = Blocks.GOLD_BLOCK.getDefaultState();
        BlockState lantern = Blocks.SEA_LANTERN.getDefaultState();

        if (pk.finishPos != null) {
            BlockPos f = new BlockPos(pk.finishPos.x, pk.finishPos.y, pk.finishPos.z);
            for (int dy = 0; dy <= 3; dy++) {
                setIfAir(world, f.add(-2, dy, 0), dy == 3 ? lantern : blackstone);
                setIfAir(world, f.add(2, dy, 0), dy == 3 ? lantern : blackstone);
            }
            for (int dx = -1; dx <= 1; dx++) {
                setIfAir(world, f.add(dx, 3, 0), dx == 0 ? gold : blackstone);
            }
        }
    }

    private static void setIfAir(ServerWorld world, BlockPos p, BlockState state) {
        if (world.getBlockState(p).isAir()) {
            world.setBlockState(p, state, 3);
        }
    }

    private void restoreSigns(ServerWorld world) {
        for (SpiralMapLoader.SignData sign : activeMap.signs()) {
            BlockPos pos = new BlockPos(sign.x() + origin.x, sign.y() + origin.y, sign.z() + origin.z);
            if (world.getBlockEntity(pos) instanceof SignBlockEntity sbe) {
                SignText text = sbe.getFrontText();
                for (int i = 0; i < Math.min(4, sign.lines().size()); i++) {
                    text = text.withMessage(i, Text.literal(sign.lines().get(i)));
                }
                sbe.setText(text, true);
                sbe.markDirty();
            }
        }
    }

    public static BlockState parseBlockState(String spec) {
        if (spec == null || spec.isBlank()) return Blocks.AIR.getDefaultState();
        String name = spec;
        String propsStr = "";
        int bracket = spec.indexOf('[');
        if (bracket >= 0 && spec.endsWith("]")) {
            name = spec.substring(0, bracket);
            propsStr = spec.substring(bracket + 1, spec.length() - 1);
        }
        Identifier id = Identifier.tryParse(name);
        if (id == null || !Registries.BLOCK.containsId(id)) {
            return Blocks.STONE.getDefaultState();
        }
        Block block = Registries.BLOCK.get(id);
        BlockState state = block.getDefaultState();
        if (!propsStr.isEmpty()) {
            String[] pairs = propsStr.split(",");
            for (String pair : pairs) {
                int eq = pair.indexOf('=');
                if (eq <= 0) continue;
                String k = pair.substring(0, eq);
                String v = pair.substring(eq + 1);
                Property<?> prop = block.getStateManager().getProperty(k);
                if (prop != null) {
                    state = applyProperty(state, prop, v);
                }
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState applyProperty(BlockState state, Property<T> prop, String val) {
        Optional<T> parsed = prop.parse(val);
        return parsed.map(t -> state.with(prop, t)).orElse(state);
    }
}
