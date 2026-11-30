package com.hype.game.pit;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tracks hype-spawned TNT entities for custom power, no-block-damage mode,
 * player-damage toggle, pit protection, landing-aware fuse, and block-destroyer attribution.
 */
public final class HypeTntTracker {
    public record TntMeta(
        float power,
        boolean noBlockDamage,
        boolean pitProtected,
        boolean damagePlayers,
        String senderName,
        String senderAvatarUrl,
        boolean waitsForLanding,
        int impactFuseTicks,
        int pitFloorY,
        AtomicBoolean landedTriggered,
        long createdAtMs
    ) {}

    private static final Map<UUID, TntMeta> TRACKED = new ConcurrentHashMap<>();

    private HypeTntTracker() {}

    public static void track(UUID uuid, float power, boolean noBlockDamage, boolean pitProtected, boolean damagePlayers) {
        trackPit(uuid, power, noBlockDamage, pitProtected, damagePlayers, "", "", false, 18, 0);
    }

    public static void trackPit(
        UUID uuid,
        float power,
        boolean noBlockDamage,
        boolean pitProtected,
        boolean damagePlayers,
        String senderName,
        String senderAvatarUrl,
        boolean waitsForLanding,
        int impactFuseTicks,
        int pitFloorY
    ) {
        if (uuid == null) return;
        TRACKED.put(uuid, new TntMeta(
            power,
            noBlockDamage,
            pitProtected,
            damagePlayers,
            senderName == null ? "" : senderName,
            senderAvatarUrl == null ? "" : senderAvatarUrl,
            waitsForLanding,
            Math.max(4, impactFuseTicks),
            pitFloorY,
            new AtomicBoolean(false),
            System.currentTimeMillis()
        ));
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

    public static Set<Map.Entry<UUID, TntMeta>> entries() {
        return TRACKED.entrySet();
    }

    public static void clear() {
        TRACKED.clear();
    }
}
