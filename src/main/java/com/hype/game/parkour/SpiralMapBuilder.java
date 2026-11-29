package com.hype.game.parkour;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Optional;

/**
 * Incrementally builds the embedded Spiral Parkour Challenge map without freezing the server.
 */
public final class SpiralMapBuilder {
    private static final SpiralMapBuilder INSTANCE = new SpiralMapBuilder();

    private SpiralMapLoader.SpiralMapData activeMap;
    private BlockState[] resolvedPalette;
    private int cursor = 0;
    private HypeConfig.Pos3 origin = new HypeConfig.Pos3(0, 0, 0);
    private volatile boolean building = false;
    private volatile float progress = 0f;

    private SpiralMapBuilder() {}

    public static SpiralMapBuilder get() {
        return INSTANCE;
    }

    public boolean isBuilding() {
        return building;
    }

    public float getProgress() {
        return progress;
    }

    public synchronized void startBuild(ServerWorld world, HypeConfig.Pos3 customOrigin) {
        try {
            SpiralMapLoader.SpiralMapData map = SpiralMapLoader.loadEmbedded();
            this.activeMap = map;
            this.origin = customOrigin != null ? customOrigin : ConfigManager.get().config().parkour.mapOrigin;
            if (this.origin == null) this.origin = new HypeConfig.Pos3(0, 0, 0);

            this.resolvedPalette = new BlockState[map.palette().size()];
            for (int i = 0; i < map.palette().size(); i++) {
                this.resolvedPalette[i] = parseBlockState(map.palette().get(i));
            }
            this.cursor = 0;
            this.progress = 0f;
            this.building = true;

            HypeConfig cfg = ConfigManager.get().config();
            HypeConfig.Pos3 o = this.origin;
            cfg.parkour.mapOrigin = o;
            cfg.parkour.startPos = map.spawn().offset(o);
            cfg.parkour.finishPos = map.finish().offset(o);
            cfg.parkour.fallY = map.fallY() + o.y;
            cfg.parkour.checkpoints = new ArrayList<>();
            for (HypeConfig.Pos3 cp : map.checkpoints()) {
                cfg.parkour.checkpoints.add(cp.offset(o));
            }
            cfg.system.activeGameMode = GameModeType.PARKOUR;
            ConfigManager.get().saveConfig();

            HypeMod.LOGGER.info("Started building Spiral Parkour ({} blocks) at ({},{},{})", map.blockCount(), o.x, o.y, o.z);
        } catch (Exception e) {
            building = false;
            HypeMod.LOGGER.error("Failed loading Spiral Parkour map", e);
        }
    }

    public synchronized void tick(MinecraftServer server) {
        if (!building || activeMap == null) return;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        int budget = Math.max(256, ConfigManager.get().config().parkour.blocksPerTickBuild);
        int total = activeMap.blockCount();
        int end = Math.min(total, cursor + budget);

        int baseX = activeMap.minX() + origin.x;
        int baseY = activeMap.minY() + origin.y;
        int baseZ = activeMap.minZ() + origin.z;

        int[] dxs = activeMap.blockDx();
        int[] dys = activeMap.blockDy();
        int[] dzs = activeMap.blockDz();
        int[] pals = activeMap.blockPaletteIdx();

        for (int i = cursor; i < end; i++) {
            BlockState st = resolvedPalette[pals[i]];
            if (st == null || st.isAir()) continue;
            BlockPos pos = new BlockPos(baseX + dxs[i], baseY + dys[i], baseZ + dzs[i]);
            world.setBlockState(pos, st, 2);
        }

        cursor = end;
        progress = total > 0 ? (float) cursor / total : 1f;

        if (cursor >= total) {
            restoreSigns(world);
            building = false;
            progress = 1f;
            ParkourManager.get().startRun(world);
            HypeConfig.Pos3 sp = ConfigManager.get().config().parkour.startPos;
            for (ServerPlayerEntity p : world.getPlayers()) {
                p.teleport(world, sp.x + 0.5, sp.y + 0.5, sp.z + 0.5, 0f, 0f);
            }
            HypeMod.LOGGER.info("Finished building Spiral Parkour ({} blocks)", total);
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
