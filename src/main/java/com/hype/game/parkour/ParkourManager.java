package com.hype.game.parkour;

import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.pit.HypeTntTracker;
import com.hype.i18n.HypeText;
import net.minecraft.block.Blocks;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages Parkour runs (Spiral Parkour Challenge & custom maps), smart checkpoints,
 * progress & best-time tracking, fall recovery, and self-healing troll/help actions.
 */
public final class ParkourManager {
    private static final ParkourManager INSTANCE = new ParkourManager();

    private volatile boolean running = false;
    private volatile int elapsedTicks = 0;
    private volatile int currentCheckpoint = 0;
    private volatile int falls = 0;
    private volatile double progressPercent = 0.0;
    private volatile int completions = 0;
    private volatile String activeEffectsSummary = "";
    private volatile double peakYThisLeg = Double.NEGATIVE_INFINITY;
    private volatile int lastPlayerY = 0;

    private ParkourManager() {}

    public static ParkourManager get() {
        return INSTANCE;
    }

    public int getPlayerAltitude() {
        return lastPlayerY;
    }

    public boolean isRunning() {
        return running;
    }

    public int getElapsedSeconds() {
        return elapsedTicks / 20;
    }

    public int getCurrentCheckpoint() {
        return currentCheckpoint;
    }

    public int getTotalCheckpoints() {
        return ConfigManager.get().config().parkour.checkpoints.size();
    }

    public int getFalls() {
        return falls;
    }

    public double getProgressPercent() {
        return progressPercent;
    }

    public int getCompletions() {
        return completions;
    }

    public int getBestTimeSec() {
        return ConfigManager.get().config().parkour.bestTimeSec;
    }

    public void resetBestTime() {
        ConfigManager.get().config().parkour.bestTimeSec = 0;
        ConfigManager.get().saveConfig();
    }

    public String getActiveEffectsSummary() {
        return activeEffectsSummary;
    }

    public void startRun(ServerWorld world) {
        TemporaryBlockManager.get().restoreAll(world);
        running = true;
        elapsedTicks = 0;
        currentCheckpoint = 0;
        falls = 0;
        progressPercent = 0.0;
        activeEffectsSummary = "";
        peakYThisLeg = ConfigManager.get().config().parkour.startPos != null
            ? ConfigManager.get().config().parkour.startPos.y
            : -11.0;
        teleportToCurrentRespawn(world);
    }

    public void resetRun(ServerWorld world) {
        startRun(world);
    }

    public void stopRun() {
        running = false;
        activeEffectsSummary = "";
        peakYThisLeg = Double.NEGATIVE_INFINITY;
    }

    public void teleportToCurrentRespawn(ServerWorld world) {
        if (world == null) return;
        HypeConfig.Pos3 target = getRespawnPos();
        peakYThisLeg = target.y;
        lastPlayerY = target.y;
        for (ServerPlayerEntity p : world.getPlayers()) {
            p.setVelocity(Vec3d.ZERO);
            p.velocityModified = true;
            p.fallDistance = 0f;
            p.teleport(world, target.x + 0.5, target.y + 0.25, target.z + 0.5, p.getYaw(), p.getPitch());
        }
    }

    public HypeConfig.Pos3 getRespawnPos() {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        if (currentCheckpoint > 0 && currentCheckpoint <= pk.checkpoints.size()) {
            return pk.checkpoints.get(currentCheckpoint - 1);
        }
        return pk.startPos;
    }

    /**
     * Pure fall detector handling void fallY, Spiral Parkour's solid base floor, and multi-block drops.
     */
    public static boolean shouldCountFall(
        double playerY,
        boolean onGroundOrWater,
        int currentCheckpoint,
        double startY,
        double respawnY,
        double peakYThisLeg,
        int fallY,
        int fallDropThreshold,
        boolean fallOnGroundEnabled
    ) {
        if (playerY < fallY) {
            return true;
        }
        if (fallOnGroundEnabled && onGroundOrWater) {
            if (currentCheckpoint > 0 && playerY <= startY + 1.0) {
                return true;
            }
            if (currentCheckpoint == 0 && fallDropThreshold > 0
                && peakYThisLeg >= startY + fallDropThreshold
                && playerY <= startY + 0.5) {
                return true;
            }
        }
        if (fallDropThreshold > 0 && currentCheckpoint > 0) {
            if (onGroundOrWater && playerY <= respawnY - fallDropThreshold) {
                return true;
            }
            if (playerY <= respawnY - (fallDropThreshold + 6.0)) {
                return true;
            }
        }
        return false;
    }

    public void tick(MinecraftServer server) {
        HypeConfig cfg = ConfigManager.get().config();
        TemporaryBlockManager.get().tick(server);

        if (cfg.system.activeGameMode != GameModeType.PARKOUR || !running) {
            activeEffectsSummary = "";
            return;
        }
        elapsedTicks++;

        var players = server.getPlayerManager().getPlayerList();
        if (players.isEmpty()) return;
        ServerPlayerEntity player = players.get(0);
        ServerWorld world = player.getServerWorld();
        HypeConfig.ParkourConfig pk = cfg.parkour;
        lastPlayerY = player.getBlockY();

        if (player.getY() > peakYThisLeg) {
            peakYThisLeg = player.getY();
        }

        if (elapsedTicks % 5 == 0) {
            activeEffectsSummary = buildEffectsSummary(player);
        }

        // Fall check (void, solid base floor touch, or steep drop below checkpoint)
        double startY = pk.startPos != null ? pk.startPos.y : -11.0;
        HypeConfig.Pos3 respawn = getRespawnPos();
        double respawnY = respawn != null ? respawn.y : startY;
        boolean grounded = player.isOnGround() || player.isTouchingWater();
        if (pk.autoRespawnOnFall && shouldCountFall(
            player.getY(), grounded, currentCheckpoint, startY, respawnY,
            peakYThisLeg, pk.fallY, pk.fallDropThreshold, pk.fallOnGroundEnabled
        )) {
            falls++;
            teleportToCurrentRespawn(world);
            player.sendMessage(Text.literal(
                currentCheckpoint > 0
                    ? HypeText.tr("Düştün! Checkpoint #", "Fell! Checkpoint #") + currentCheckpoint
                    : HypeText.tr("Düştün! Başlangıca dönüldü", "Fell! Back to Start")
            ), true);
            world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 0.8f, 0.8f);
            return;
        }

        // Smart checkpoint detection: advances even if a player skipped an earlier checkpoint
        List<HypeConfig.Pos3> cps = pk.checkpoints;
        for (int i = cps.size() - 1; i >= currentCheckpoint; i--) {
            if (distSq(player, cps.get(i)) <= 5.5) {
                currentCheckpoint = i + 1;
                peakYThisLeg = cps.get(i).y;
                player.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 35, 10));
                player.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("Checkpoint " + currentCheckpoint + "/" + cps.size())));
                player.networkHandler.sendPacket(new SubtitleS2CPacket(Text.empty()));
                world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 1.0f, 1.2f);
                break;
            }
        }

        // Finish check
        if (pk.finishPos != null && distSq(player, pk.finishPos) <= 6.25) {
            completions++;
            progressPercent = 100.0;
            int timeSec = Math.max(1, getElapsedSeconds());
            boolean newBest = pk.bestTimeSec <= 0 || timeSec < pk.bestTimeSec;
            if (newBest) {
                pk.bestTimeSec = timeSec;
                ConfigManager.get().saveConfig();
            }
            String title = newBest
                ? HypeText.tr("YENİ REKOR!", "NEW RECORD!")
                : HypeText.tr("PARKUR TAMAMLANDI!", "PARKOUR COMPLETE!");
            String sub = String.format("%ds | %s: %d", timeSec, HypeText.tr("Düşme", "Falls"), falls);
            player.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 50, 15));
            player.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(title)));
            player.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(sub)));
            world.playSound(null, player.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 1.0f, 1.0f);
            startRun(world);
            return;
        }

        // Progress calculation (Y-height weighted with checkpoint index)
        double finishY = pk.finishPos != null ? pk.finishPos.y : 149.0;
        double spanY = Math.max(1.0, finishY - startY);
        double yRatio = Math.max(0.0, Math.min(1.0, (player.getY() - startY) / spanY));
        double cpRatio = cps.isEmpty() ? yRatio : (double) currentCheckpoint / cps.size();
        progressPercent = Math.max(0.0, Math.min(99.9, (yRatio * 0.65 + cpRatio * 0.35) * 100.0));
    }

    private static String buildEffectsSummary(ServerPlayerEntity player) {
        StringBuilder sb = new StringBuilder();
        appendEffect(sb, player, StatusEffects.SPEED, HypeText.tr("Hız", "Spd"));
        appendEffect(sb, player, StatusEffects.JUMP_BOOST, HypeText.tr("Zıpl", "Jump"));
        appendEffect(sb, player, StatusEffects.SLOW_FALLING, HypeText.tr("Tüy", "Fall"));
        appendEffect(sb, player, StatusEffects.BLINDNESS, HypeText.tr("Kör", "Blind"));
        appendEffect(sb, player, StatusEffects.SLOWNESS, HypeText.tr("Yavaş", "Slow"));
        appendEffect(sb, player, StatusEffects.NAUSEA, HypeText.tr("Bulantı", "Naus"));
        return sb.toString();
    }

    private static void appendEffect(StringBuilder sb, ServerPlayerEntity player, RegistryEntry<StatusEffect> effect, String label) {
        StatusEffectInstance inst = player.getStatusEffect(effect);
        if (inst != null && inst.getDuration() > 0) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(label).append(" ").append((inst.getDuration() + 19) / 20).append("s");
        }
    }

    // --- Manual Map Marking ---
    public void markStartHere(ServerPlayerEntity player) {
        if (player == null) return;
        BlockPos p = player.getBlockPos();
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.useEmbeddedSpiralDefaults = false;
        pk.startPos = new HypeConfig.Pos3(p.getX(), p.getY(), p.getZ());
        ConfigManager.get().saveConfig();
    }

    public void addCheckpointHere(ServerPlayerEntity player) {
        if (player == null) return;
        BlockPos p = player.getBlockPos();
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.useEmbeddedSpiralDefaults = false;
        pk.checkpoints.add(new HypeConfig.Pos3(p.getX(), p.getY(), p.getZ()));
        ConfigManager.get().saveConfig();
    }

    public void clearCheckpoints() {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.useEmbeddedSpiralDefaults = false;
        pk.checkpoints.clear();
        currentCheckpoint = 0;
        ConfigManager.get().saveConfig();
    }

    public void markFinishHere(ServerPlayerEntity player) {
        if (player == null) return;
        BlockPos p = player.getBlockPos();
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.useEmbeddedSpiralDefaults = false;
        pk.finishPos = new HypeConfig.Pos3(p.getX(), p.getY(), p.getZ());
        ConfigManager.get().saveConfig();
    }

    public void setFallYHere(ServerPlayerEntity player) {
        if (player == null) return;
        ConfigManager.get().config().parkour.fallY = player.getBlockY();
        ConfigManager.get().saveConfig();
    }

    // --- Troll & Help Actions ---
    public void applyKnockback(ServerPlayerEntity player, double customStrength) {
        if (player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        double str = customStrength > 0 ? customStrength : pk.knockbackStrength;
        double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
        player.addVelocity(Math.cos(angle) * str, pk.knockbackUpward, Math.sin(angle) * str);
        player.velocityModified = true;
    }

    public void placeTempGlassWall(ServerWorld world, ServerPlayerEntity player) {
        if (world == null || player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        int dist = Math.max(1, pk.glassWallDistance);
        int durTicks = Math.max(20, pk.glassWallDurationSec * 20);
        Vec3d look = player.getRotationVec(1.0f);
        double horizLen = Math.hypot(look.x, look.z);
        double fx = horizLen > 0.01 ? look.x / horizLen : 0.0;
        double fz = horizLen > 0.01 ? look.z / horizLen : 1.0;

        BlockPos center = BlockPos.ofFloored(player.getX() + fx * dist, player.getY(), player.getZ() + fz * dist);
        boolean alongX = Math.abs(fx) < Math.abs(fz);
        for (int dy = 0; dy <= 2; dy++) {
            for (int w = -1; w <= 1; w++) {
                BlockPos target = alongX ? center.add(w, dy, 0) : center.add(0, dy, w);
                if (world.getBlockState(target).isAir()) {
                    TemporaryBlockManager.get().setTemporaryBlock(world, target, Blocks.GLASS.getDefaultState(), durTicks);
                }
            }
        }
    }

    public void vanishBlockUnder(ServerWorld world, ServerPlayerEntity player) {
        if (world == null || player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        int durTicks = Math.max(20, pk.vanishBlockDurationSec * 20);
        BlockPos step = player.getSteppingPos();
        BlockPos under = !world.getBlockState(step).isAir() ? step : player.getBlockPos().down();
        if (!world.getBlockState(under).isAir() && world.getBlockEntity(under) == null) {
            TemporaryBlockManager.get().setTemporaryBlock(world, under, Blocks.AIR.getDefaultState(), durTicks);
        }
    }

    public void placeTempIceFloor(ServerWorld world, ServerPlayerEntity player) {
        if (world == null || player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        int r = Math.max(1, Math.min(5, pk.iceRadius));
        int durTicks = Math.max(20, pk.iceDurationSec * 20);
        BlockPos center = player.getBlockPos().down();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockPos p = center.add(dx, 0, dz);
                if (!world.getBlockState(p).isAir() && world.getBlockEntity(p) == null) {
                    TemporaryBlockManager.get().setTemporaryBlock(world, p, Blocks.BLUE_ICE.getDefaultState(), durTicks);
                }
            }
        }
    }

    public void applyNamedEffect(ServerPlayerEntity player, String effectName, int durationSecOverride) {
        if (player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        String key = effectName == null ? "speed" : effectName.trim().toLowerCase(Locale.ROOT);
        RegistryEntry<StatusEffect> effect;
        int sec;
        int amp;
        switch (key) {
            case "blindness" -> {
                effect = StatusEffects.BLINDNESS;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.blindnessSec;
                amp = 0;
            }
            case "nausea", "confusion" -> {
                effect = StatusEffects.NAUSEA;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.nauseaSec;
                amp = 0;
            }
            case "slowness", "slow" -> {
                effect = StatusEffects.SLOWNESS;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.slownessSec;
                amp = pk.slownessAmp;
            }
            case "jump", "jump_boost" -> {
                effect = StatusEffects.JUMP_BOOST;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.jumpBoostSec;
                amp = pk.jumpBoostAmp;
            }
            case "slow_falling", "feather" -> {
                effect = StatusEffects.SLOW_FALLING;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.slowFallingSec;
                amp = 0;
            }
            default -> {
                effect = StatusEffects.SPEED;
                sec = durationSecOverride > 0 ? durationSecOverride : pk.speedSec;
                amp = pk.speedAmp;
            }
        }
        player.addStatusEffect(new StatusEffectInstance(effect, Math.max(20, sec * 20), Math.max(0, amp)));
    }

    public void shiftCheckpoint(ServerWorld world, int delta) {
        int max = ConfigManager.get().config().parkour.checkpoints.size();
        currentCheckpoint = Math.max(0, Math.min(max, currentCheckpoint + delta));
        teleportToCurrentRespawn(world);
    }

    public void spawnSafeTnt(ServerWorld world, ServerPlayerEntity player, String senderName) {
        if (world == null || player == null) return;
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        TntEntity tnt = new TntEntity(world, player.getX(), player.getY() + 1.8, player.getZ(), null);
        tnt.setFuse(Math.max(10, pk.tntFuseTicks));
        if (senderName != null && !senderName.isBlank()) {
            tnt.setCustomName(Text.literal(senderName));
            tnt.setCustomNameVisible(true);
        }
        HypeTntTracker.track(tnt.getUuid(), pk.tntPower, true, false, pk.safeTntPlayerDamage);
        world.spawnEntity(tnt);
    }

    private static double distSq(ServerPlayerEntity player, HypeConfig.Pos3 pos) {
        double dx = player.getX() - (pos.x + 0.5);
        double dy = player.getY() - pos.y;
        double dz = player.getZ() - (pos.z + 0.5);
        return dx * dx + dy * dy + dz * dz;
    }
}
