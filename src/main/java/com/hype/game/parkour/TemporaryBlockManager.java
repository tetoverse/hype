package com.hype.game.parkour;

import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Snapshots original blocks before applying temporary parkour trolls
 * and restores them cleanly on expiry, round reset, or server shutdown.
 */
public final class TemporaryBlockManager {
    private static final TemporaryBlockManager INSTANCE = new TemporaryBlockManager();

    private record BlockKey(RegistryKey<World> worldKey, BlockPos pos) {}

    private record TempEntry(BlockState originalState, long restoreAtTick) {}

    private final Map<BlockKey, TempEntry> active = new LinkedHashMap<>();
    private long serverTick = 0;

    private TemporaryBlockManager() {}

    public static TemporaryBlockManager get() {
        return INSTANCE;
    }

    public synchronized void setTemporaryBlock(ServerWorld world, BlockPos pos, BlockState tempState, int durationTicks) {
        if (world == null || pos == null || tempState == null) return;
        BlockKey key = new BlockKey(world.getRegistryKey(), pos.toImmutable());
        long restoreAt = serverTick + Math.max(20, durationTicks);
        // Preserve the true original state if this block is already temporarily modified
        BlockState orig = active.containsKey(key)
            ? active.get(key).originalState()
            : world.getBlockState(key.pos());
        active.put(key, new TempEntry(orig, restoreAt));
        world.setBlockState(key.pos(), tempState, 3);
    }

    public synchronized void tick(MinecraftServer server) {
        serverTick++;
        if (server == null || active.isEmpty()) return;
        Iterator<Map.Entry<BlockKey, TempEntry>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockKey, TempEntry> entry = it.next();
            if (serverTick >= entry.getValue().restoreAtTick()) {
                ServerWorld targetWorld = server.getWorld(entry.getKey().worldKey());
                if (targetWorld != null) {
                    targetWorld.setBlockState(entry.getKey().pos(), entry.getValue().originalState(), 3);
                }
                it.remove();
            }
        }
    }

    public synchronized void restoreAll(MinecraftServer server) {
        if (server == null || active.isEmpty()) {
            active.clear();
            return;
        }
        for (Map.Entry<BlockKey, TempEntry> entry : active.entrySet()) {
            ServerWorld targetWorld = server.getWorld(entry.getKey().worldKey());
            if (targetWorld != null) {
                targetWorld.setBlockState(entry.getKey().pos(), entry.getValue().originalState(), 3);
            }
        }
        active.clear();
    }

    public synchronized void restoreAll(ServerWorld world) {
        if (world == null || active.isEmpty()) {
            return;
        }
        RegistryKey<World> wk = world.getRegistryKey();
        Iterator<Map.Entry<BlockKey, TempEntry>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockKey, TempEntry> entry = it.next();
            if (entry.getKey().worldKey().equals(wk)) {
                world.setBlockState(entry.getKey().pos(), entry.getValue().originalState(), 3);
                it.remove();
            }
        }
    }
}
