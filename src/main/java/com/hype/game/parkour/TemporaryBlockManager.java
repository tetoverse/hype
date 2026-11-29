package com.hype.game.parkour;

import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Snapshots original blocks before applying temporary parkour trolls
 * and restores them cleanly on expiry, round reset, or server shutdown.
 */
public final class TemporaryBlockManager {
    private static final TemporaryBlockManager INSTANCE = new TemporaryBlockManager();

    private record TempEntry(BlockState originalState, long restoreAtTick) {}

    private final Map<BlockPos, TempEntry> active = new LinkedHashMap<>();
    private long serverTick = 0;

    private TemporaryBlockManager() {}

    public static TemporaryBlockManager get() {
        return INSTANCE;
    }

    public synchronized void setTemporaryBlock(ServerWorld world, BlockPos pos, BlockState tempState, int durationTicks) {
        if (world == null || pos == null || tempState == null) return;
        BlockPos immutable = pos.toImmutable();
        long restoreAt = serverTick + Math.max(20, durationTicks);
        // Preserve the true original state if this block is already temporarily modified
        BlockState orig = active.containsKey(immutable)
            ? active.get(immutable).originalState()
            : world.getBlockState(immutable);
        active.put(immutable, new TempEntry(orig, restoreAt));
        world.setBlockState(immutable, tempState, 3);
    }

    public synchronized void tick(ServerWorld world) {
        serverTick++;
        if (world == null || active.isEmpty()) return;
        Iterator<Map.Entry<BlockPos, TempEntry>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, TempEntry> entry = it.next();
            if (serverTick >= entry.getValue().restoreAtTick()) {
                world.setBlockState(entry.getKey(), entry.getValue().originalState(), 3);
                it.remove();
            }
        }
    }

    public synchronized void restoreAll(ServerWorld world) {
        if (world == null || active.isEmpty()) {
            active.clear();
            return;
        }
        for (Map.Entry<BlockPos, TempEntry> entry : active.entrySet()) {
            world.setBlockState(entry.getKey(), entry.getValue().originalState(), 3);
        }
        active.clear();
    }
}
