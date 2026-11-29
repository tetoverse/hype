package com.hype.game.pit;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks hype-spawned TNT entities for custom power, no-block-damage mode,
 * player-damage toggle, and pit protection.
 */
public final class HypeTntTracker {
    public record TntMeta(float power, boolean noBlockDamage, boolean pitProtected, boolean damagePlayers, long createdAtMs) {}

    private static final Map<UUID, TntMeta> TRACKED = new ConcurrentHashMap<>();

    private HypeTntTracker() {}

    public static void track(UUID uuid, float power, boolean noBlockDamage, boolean pitProtected, boolean damagePlayers) {
        if (uuid == null) return;
        TRACKED.put(uuid, new TntMeta(power, noBlockDamage, pitProtected, damagePlayers, System.currentTimeMillis()));
        if (TRACKED.size() > 1000) {
            long cutoff = System.currentTimeMillis() - 120_000L;
            TRACKED.entrySet().removeIf(e -> e.getValue().createdAtMs() < cutoff);
        }
    }

    public static TntMeta get(UUID uuid) {
        return uuid == null ? null : TRACKED.get(uuid);
    }

    public static TntMeta consume(UUID uuid) {
        return uuid == null ? null : TRACKED.remove(uuid);
    }

    public static void clear() {
        TRACKED.clear();
    }
}
