package com.hype.game.parkour;

import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.game.pit.HypeTntTracker;
import com.hype.i18n.HypeText;
import com.hype.live.LiveService;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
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
import java.util.concurrent.CopyOnWriteArrayList;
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
    private float prevFallDistance = 0.0f;

    // Sky Parkour runtime telemetry & step-exact tracker
    private volatile SkyParkourCourse.CourseData activeSkyCourse = null;
    private volatile int activeStepIndex = 0;
    private volatile int stepCombo = 0;
    private volatile SkyParkourCourse.ZoneTheme lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
    private volatile int pendingAutoRegenTicks = 0;
    private int slimeLaunchCooldownTicks = 0;
    private double smoothedSkyTime = 1000.0;
    private long lastAppliedSkyTime = Long.MIN_VALUE;
    private volatile long lastBiomeBannerMs = 0L;

    private ParkourManager() {}

    public static ParkourManager get() {
        return INSTANCE;
    }

    public boolean isSkyMode() {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        return pk.mapType == HypeConfig.ParkourMapType.SKY;
    }

    public SkyParkourCourse.CourseData getActiveSkyCourse() {
        return activeSkyCourse;
    }

    public int getActiveStepIndex() {
        return activeStepIndex;
    }

    public int getTotalSkySteps() {
        if (activeSkyCourse != null) return activeSkyCourse.stepCount();
        return Math.max(1, ConfigManager.get().config().parkour.skySteps);
    }

    public int getStepCombo() {
        return stepCombo;
    }

    public SkyParkourCourse.ZoneTheme getCurrentZone() {
        return lastZone != null ? lastZone : SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
    }

    public int getPendingAutoRegenSeconds() {
        return (pendingAutoRegenTicks + 19) / 20;
    }

    public void attachSkyCourse(SkyParkourCourse.CourseData course) {
        this.activeSkyCourse = course;
        this.activeStepIndex = 0;
        this.stepCombo = 0;
        this.pendingAutoRegenTicks = 0;
        this.lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
        this.smoothedSkyTime = SkyParkourCourse.ZoneTheme.SAKURA_ISLES.targetTimeOfDay;
        this.lastAppliedSkyTime = Long.MIN_VALUE;
        this.lastBiomeBannerMs = 0L;
    }

    public void clearSkyCourse() {
        this.activeSkyCourse = null;
        this.activeStepIndex = 0;
        this.stepCombo = 0;
        this.pendingAutoRegenTicks = 0;
        this.lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
        this.lastBiomeBannerMs = 0L;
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
        List<HypeConfig.Pos3> cps = ConfigManager.get().config().parkour.checkpoints;
        return cps != null ? cps.size() : 0;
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
        activeStepIndex = 0;
        stepCombo = 0;
        pendingAutoRegenTicks = 0;
        slimeLaunchCooldownTicks = 0;
        lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
        smoothedSkyTime = SkyParkourCourse.ZoneTheme.SAKURA_ISLES.targetTimeOfDay;
        lastAppliedSkyTime = Long.MIN_VALUE;
        lastBiomeBannerMs = 0L;
        peakYThisLeg = ConfigManager.get().config().parkour.startPos != null
            ? ConfigManager.get().config().parkour.startPos.y
            : -11.0;
        prevFallDistance = 0.0f;
        teleportToCurrentRespawn(world);
    }

    public void resetRun(ServerWorld world) {
        startRun(world);
    }

    public void stopRun() {
        running = false;
        elapsedTicks = 0;
        currentCheckpoint = 0;
        falls = 0;
        progressPercent = 0.0;
        activeEffectsSummary = "";
        peakYThisLeg = Double.NEGATIVE_INFINITY;
        lastPlayerY = 0;
        prevFallDistance = 0.0f;
        activeStepIndex = 0;
        stepCombo = 0;
        pendingAutoRegenTicks = 0;
        slimeLaunchCooldownTicks = 0;
        lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
        smoothedSkyTime = SkyParkourCourse.ZoneTheme.SAKURA_ISLES.targetTimeOfDay;
        lastAppliedSkyTime = Long.MIN_VALUE;
        lastBiomeBannerMs = 0L;
    }

    public void onServerStopping() {
        stopRun();
        clearSkyCourse();
        completions = 0;
    }

    /**
     * Enables checkpoint/fall tracking when entering or resuming an already-built Parkour world.
     */
    public void ensureRunning(ServerWorld world) {
        if (!running) {
            running = true;
            activeEffectsSummary = "";
            prevFallDistance = 0.0f;
            HypeConfig.Pos3 respawn = getRespawnPos();
            double baseY = respawn != null ? respawn.y : -11.0;
            peakYThisLeg = baseY;
            lastPlayerY = (int) Math.round(baseY);
            if (world != null && !world.getPlayers().isEmpty()) {
                double py = world.getPlayers().get(0).getY();
                peakYThisLeg = Math.max(baseY, py);
                lastPlayerY = (int) Math.round(py);
            }
        }
    }

    public void teleportToCurrentRespawn(ServerWorld world) {
        if (world == null) return;
        HypeConfig.Pos3 target = getRespawnPos();
        peakYThisLeg = target.y;
        lastPlayerY = target.y;
        prevFallDistance = 0.0f;
        syncActiveStepToCheckpoint();
        float targetYaw = (isSkyMode() && activeSkyCourse != null)
            ? SkyParkourBuilder.yawTowardNextStep(activeSkyCourse, activeStepIndex)
            : Float.NaN;
        for (ServerPlayerEntity p : world.getPlayers()) {
            p.setVelocity(Vec3d.ZERO);
            p.velocityModified = true;
            p.fallDistance = 0f;
            float yaw = Float.isNaN(targetYaw) ? p.getYaw() : targetYaw;
            float pitch = Float.isNaN(targetYaw) ? p.getPitch() : 4.0f;
            p.teleport(world, target.x + 0.5, target.y + 0.25, target.z + 0.5, yaw, pitch);
        }
    }

    private void syncActiveStepToCheckpoint() {
        if (activeSkyCourse == null) return;
        if (currentCheckpoint <= 0) {
            activeStepIndex = 0;
            lastZone = SkyParkourCourse.ZoneTheme.SAKURA_ISLES;
            return;
        }
        int cpSeen = 0;
        for (SkyParkourCourse.StepNode s : activeSkyCourse.steps()) {
            if (s.checkpoint()) {
                cpSeen++;
                if (cpSeen == currentCheckpoint) {
                    activeStepIndex = s.index();
                    lastZone = s.zone();
                    return;
                }
            }
        }
    }

    public HypeConfig.Pos3 getRespawnPos() {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        List<HypeConfig.Pos3> cps = pk.checkpoints;
        if (cps != null && currentCheckpoint > 0 && currentCheckpoint <= cps.size()) {
            return cps.get(currentCheckpoint - 1);
        }
        return pk.startPos;
    }

    /**
     * Physics-based fall detector tuned for spiral/vertical parkour:
     * - Catches tower bottom red-wool kill floor and Void fallY unconditionally.
     * - Allows intentional 1-4 block drops, ladders, slime/honey landings, and water drops.
     * - Catches real falls (>= fallDropThreshold continuous blocks) either mid-air (when no water/slime is below)
     *   or upon impact on a lower solid ledge.
     */
    public static boolean shouldCountFall(
        double playerY,
        boolean onGround,
        boolean safeLandingMitigator,
        boolean hasSafeColumnBelow,
        boolean redWoolKillFloor,
        float currentFallDistance,
        float prevFallDistance,
        double velocityY,
        int fallY,
        int fallDropThreshold
    ) {
        if (playerY < fallY || redWoolKillFloor) {
            return true;
        }
        if (safeLandingMitigator) {
            return false;
        }
        float thresh = Math.max(4.0f, fallDropThreshold > 0 ? fallDropThreshold : 7.0f);
        float impactFall = Math.max(currentFallDistance, prevFallDistance);
        if (onGround && impactFall >= thresh) {
            return true;
        }
        if (!onGround && currentFallDistance >= thresh && velocityY < -0.25 && !hasSafeColumnBelow) {
            return true;
        }
        return false;
    }

    /**
     * Step-exact Sky Parkour fall detector: triggers cleanly 3 blocks below the runner's
     * current/upcoming safe step elevation without false triggers during Creative flight,
     * Spectator mode, or ladder climbing.
     */
    public static boolean shouldCountSkyFall(
        double playerY,
        double minSafeStepY,
        boolean flyingOrSpectator,
        boolean onLadderOrClimbable,
        int absoluteFallY
    ) {
        if (flyingOrSpectator) {
            return false;
        }
        if (playerY < absoluteFallY) {
            return true;
        }
        if (onLadderOrClimbable) {
            return false;
        }
        return playerY < (minSafeStepY - 3.0);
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

        if (elapsedTicks % 5 == 0) {
            activeEffectsSummary = buildEffectsSummary(player);
        }

        if (isSkyMode() && activeSkyCourse != null) {
            tickSkyParkour(server, world, player, pk);
            return;
        }

        if (player.getY() > peakYThisLeg) {
            peakYThisLeg = player.getY();
        }

        // Subtle next-target particle halo every 10 ticks
        if (pk.worldBeaconsEnabled && elapsedTicks % 10 == 0) {
            HypeConfig.Pos3 nextTarget = (currentCheckpoint < pk.checkpoints.size())
                ? pk.checkpoints.get(currentCheckpoint)
                : pk.finishPos;
            if (nextTarget != null) {
                world.spawnParticles(
                    currentCheckpoint < pk.checkpoints.size() ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.END_ROD,
                    nextTarget.x + 0.5, nextTarget.y + 1.1, nextTarget.z + 0.5,
                    4, 0.45, 0.35, 0.45, 0.01
                );
            }
        }

        // Physics + tower floor fall check (skip when flying in Creative / Spectator)
        double startY = pk.startPos != null ? pk.startPos.y : -11.0;
        boolean flyingOrSpec = player.getAbilities().flying || player.isSpectator();
        float curFallDist = player.fallDistance;
        if (!flyingOrSpec && pk.autoRespawnOnFall) {
            boolean safeMitigator = isSafeFallMitigator(world, player);
            boolean safeBelow = !player.isOnGround() && !safeMitigator && curFallDist >= Math.max(4.0f, pk.fallDropThreshold)
                && hasSafeLandingColumnBelow(world, player.getBlockPos(), 14);
            boolean redWoolFloor = isOnRedWoolKillFloor(world, player, pk);

            if (shouldCountFall(
                player.getY(), player.isOnGround(), safeMitigator, safeBelow, redWoolFloor,
                curFallDist, prevFallDistance, player.getVelocity().y,
                pk.fallY, pk.fallDropThreshold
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
        }
        prevFallDistance = player.isOnGround() ? 0.0f : curFallDist;

        // Smart checkpoint detection: cylindrical pad volume OR stepping on checkpoint gold/pressure plate
        List<HypeConfig.Pos3> cps = pk.checkpoints;
        for (int i = cps.size() - 1; i >= currentCheckpoint; i--) {
            if (isAtParkourTarget(world, player, cps.get(i), 3.0)) {
                currentCheckpoint = i + 1;
                peakYThisLeg = Math.max(cps.get(i).y, player.getY());
                LiveService.get().getState().pushStudioBanner(
                    "CHECKPOINT " + currentCheckpoint + "/" + cps.size(),
                    HypeText.tr("Spiral Parkur", "Spiral Parkour"),
                    "CP #" + currentCheckpoint,
                    0xFF3FA363,
                    2.2f
                );
                world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 1.0f, 1.2f);
                world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, cps.get(i).x + 0.5, cps.get(i).y + 1.0, cps.get(i).z + 0.5, 16, 0.6, 0.5, 0.6, 0.04);
                break;
            }
        }

        // Finish check
        if (pk.finishPos != null && isAtParkourTarget(world, player, pk.finishPos, 3.0)) {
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
            LiveService.get().getState().pushStudioBanner(
                title, sub, HypeText.tr("BİTİŞ", "FINISH"), newBest ? 0xFFD4A338 : 0xFF3FA363, 3.6f
            );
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
        List<HypeConfig.Pos3> next = pk.checkpoints != null
            ? new CopyOnWriteArrayList<>(pk.checkpoints)
            : new CopyOnWriteArrayList<>();
        next.add(new HypeConfig.Pos3(p.getX(), p.getY(), p.getZ()));
        pk.checkpoints = next;
        ConfigManager.get().saveConfig();
    }

    public void clearCheckpoints() {
        HypeConfig.ParkourConfig pk = ConfigManager.get().config().parkour;
        pk.useEmbeddedSpiralDefaults = false;
        pk.checkpoints = new CopyOnWriteArrayList<>();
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
                    world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 2, 0.2, 0.2, 0.2, 0.01);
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
        BlockState state = world.getBlockState(under);
        if (!isProtectedOrNonSolidBlock(world, under, state)) {
            world.spawnParticles(ParticleTypes.CRIT, under.getX() + 0.5, under.getY() + 0.9, under.getZ() + 0.5, 14, 0.35, 0.2, 0.35, 0.05);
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
                BlockState state = world.getBlockState(p);
                if (!isProtectedOrNonSolidBlock(world, p, state)) {
                    TemporaryBlockManager.get().setTemporaryBlock(world, p, Blocks.BLUE_ICE.getDefaultState(), durTicks);
                }
            }
        }
        world.spawnParticles(ParticleTypes.SNOWFLAKE, center.getX() + 0.5, center.getY() + 1.15, center.getZ() + 0.5, 18, r * 0.45, 0.15, r * 0.45, 0.02);
    }

    private static boolean isProtectedOrNonSolidBlock(ServerWorld world, BlockPos pos, BlockState state) {
        if (state.isAir() || world.getBlockEntity(pos) != null) return true;
        if (!state.getFluidState().isEmpty()) return true;
        if (state.isOf(Blocks.LADDER)
            || state.isOf(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
            || state.isOf(Blocks.SLIME_BLOCK)) {
            return true;
        }
        return state.getCollisionShape(world, pos).isEmpty();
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
        syncActiveStepToCheckpoint();
        teleportToCurrentRespawn(world);
    }

    public void buildGoldenBridge(ServerWorld world, ServerPlayerEntity player, int stepsAhead, int durationSec, String senderName) {
        if (world == null || player == null) return;
        int durTicks = Math.max(60, (durationSec > 0 ? durationSec : 12) * 20);
        int spanSteps = Math.max(1, Math.min(4, stepsAhead));

        if (isSkyMode() && activeSkyCourse != null && !activeSkyCourse.steps().isEmpty()) {
            List<SkyParkourCourse.StepNode> steps = activeSkyCourse.steps();
            int startIdx = Math.max(0, Math.min(steps.size() - 2, activeStepIndex));
            int endIdx = Math.min(steps.size() - 1, startIdx + spanSteps);
            for (int i = startIdx; i < endIdx; i++) {
                SkyParkourCourse.StepNode a = steps.get(i);
                SkyParkourCourse.StepNode b = steps.get(i + 1);
                int samples = Math.max(6, (int) Math.ceil(Math.hypot(b.x() - a.x(), b.z() - a.z()) * 1.4));
                for (int s = 0; s <= samples; s++) {
                    double t = (double) s / samples;
                    int bx = (int) Math.round(a.x() + (b.x() - a.x()) * t);
                    int by = (int) Math.round(a.y() + (b.y() - a.y()) * t);
                    int bz = (int) Math.round(a.z() + (b.z() - a.z()) * t);
                    placeTempGoldenBridgeSegment(world, bx, by, bz, durTicks);
                }
            }
        } else {
            Vec3d look = player.getRotationVec(1.0f);
            double hLen = Math.hypot(look.x, look.z);
            double fx = hLen > 0.01 ? look.x / hLen : 0.0;
            double fz = hLen > 0.01 ? look.z / hLen : 1.0;
            int baseY = player.getBlockY() - 1;
            for (int d = 1; d <= spanSteps * 4; d++) {
                int bx = (int) Math.floor(player.getX() + fx * d);
                int bz = (int) Math.floor(player.getZ() + fz * d);
                placeTempGoldenBridgeSegment(world, bx, baseY, bz, durTicks);
            }
        }

        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.9f, 1.25f);
        String who = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        player.sendMessage(Text.literal(who + " -> " + HypeText.tr("Altın Köprü kurdu!", "built a Golden Bridge!")), true);
    }

    private static void placeTempGoldenBridgeSegment(ServerWorld world, int cx, int y, int cz, int durTicks) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                if (Math.abs(ox) == 1 && Math.abs(oz) == 1) continue;
                BlockPos p = new BlockPos(cx + ox, y, cz + oz);
                if (world.getBlockState(p).isAir()) {
                    var state = (ox == 0 && oz == 0) ? Blocks.GOLD_BLOCK.getDefaultState() : Blocks.SMOOTH_QUARTZ.getDefaultState();
                    TemporaryBlockManager.get().setTemporaryBlock(world, p, state, durTicks);
                    if (ox == 0 && oz == 0) {
                        world.spawnParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 1.15, p.getZ() + 0.5, 1, 0.15, 0.05, 0.15, 0.01);
                    }
                }
            }
        }
    }

    public void triggerWelcomeSpark(ServerWorld world, ServerPlayerEntity player, String senderName) {
        if (world == null || player == null) return;
        world.spawnParticles(ParticleTypes.CHERRY_LEAVES, player.getX(), player.getY() + 1.6, player.getZ(), 10, 0.7, 0.4, 0.7, 0.02);
        world.spawnParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.2, player.getZ(), 6, 0.45, 0.3, 0.45, 0.02);
        world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.45f, 1.45f);
        String who = (senderName == null || senderName.isBlank()) ? "Viewer" : senderName;
        player.sendMessage(Text.literal(HypeText.tr("Hoş geldin " + who + "!", "Welcome " + who + "!")), true);
    }

    /**
     * Locates the highest-index Sky step whose footprint matches the player's current position,
     * used to seamlessly resync progress after world reloads or Creative flight landings.
     */
    public static int findNearestStandingStep(List<SkyParkourCourse.StepNode> steps, double px, double py, double pz) {
        if (steps == null || steps.isEmpty()) return -1;
        for (int i = steps.size() - 1; i >= 0; i--) {
            SkyParkourCourse.StepNode s = steps.get(i);
            double horizSq = Math.pow(px - (s.x() + 0.5), 2) + Math.pow(pz - (s.z() + 0.5), 2);
            double rad = s.halfRadius() + 1.8;
            if (horizSq <= rad * rad && py >= s.climbBaseY() - 0.8 && py <= s.y() + 4.5) {
                return i;
            }
        }
        return -1;
    }

    public static int findSlimePadStep(List<SkyParkourCourse.StepNode> steps, double px, double py, double pz) {
        if (steps == null || steps.isEmpty()) return -1;
        for (int i = 0; i < steps.size(); i++) {
            SkyParkourCourse.StepNode s = steps.get(i);
            if (s.archetype() != SkyParkourCourse.StepArchetype.SLIME_LAUNCH_PAD) continue;
            double horizSq = Math.pow(px - (s.x() + 0.5), 2) + Math.pow(pz - (s.z() + 0.5), 2);
            double rad = s.halfRadius() + 1.4;
            if (horizSq <= rad * rad && py >= s.y() - 0.5 && py <= s.y() + 2.2) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Computes exact Minecraft air-physics velocity (0.91 horizontal drag per tick,
     * gravity vy = (vy - 0.08) * 0.98) so slime launch pads land cleanly on the target island center.
     */
    public static Vec3d computeSlimeLaunchVelocity(
        double fromX, double fromY, double fromZ,
        double targetX, double targetY, double targetZ
    ) {
        double dx = targetX - fromX;
        double dz = targetZ - fromZ;
        double dist = Math.hypot(dx, dz);
        double dyTarget = targetY - fromY;

        double vy0 = Math.max(0.76, Math.min(1.12, 0.76 + Math.max(0.0, dyTarget) * 0.085));
        double y = 0.0;
        double vy = vy0;
        int flightTicks = 0;
        for (int t = 1; t <= 60; t++) {
            y += vy;
            vy = (vy - 0.08) * 0.98;
            if (vy < 0.0 && y <= dyTarget + 0.15) {
                flightTicks = t;
                break;
            }
        }
        if (flightTicks <= 0) {
            flightTicks = 18;
        }

        double dragSum = (1.0 - Math.pow(0.91, flightTicks)) / 0.09;
        double speedH = dist > 0.01 ? Math.max(0.35, Math.min(1.45, dist / dragSum)) : 0.0;
        double vx = dist > 0.01 ? (dx / dist) * speedH : 0.0;
        double vz = dist > 0.01 ? (dz / dist) * speedH : 0.0;
        return new Vec3d(vx, vy0, vz);
    }

    public static void pushSkyBiomeBanner(
        SkyParkourCourse.ZoneTheme zone,
        int checkpointNum,
        int totalCheckpoints,
        int stepIdx,
        int totalSteps
    ) {
        if (zone == null) return;
        boolean tr = HypeText.isTurkish();
        String title = (tr ? "BÖLGE " : "ZONE ") + zone.zoneNumber() + " • " + zone.label(tr);
        String sub = checkpointNum > 0
            ? HypeText.tr(
                "Checkpoint " + checkpointNum + "/" + totalCheckpoints + " Kaydedildi • Adım " + stepIdx + "/" + totalSteps,
                "Checkpoint " + checkpointNum + "/" + totalCheckpoints + " Saved • Step " + stepIdx + "/" + totalSteps)
            : HypeText.tr("Adım " + stepIdx + "/" + totalSteps, "Step " + stepIdx + "/" + totalSteps);
        String tag = checkpointNum > 0
            ? HypeText.tr("YENİ BİYOM • CP #" + checkpointNum, "NEW BIOME • CP #" + checkpointNum)
            : HypeText.tr("YENİ BİYOM", "NEW BIOME");
        LiveService.get().getState().pushStudioBanner(title, sub, tag, zone.primaryArgb, 3.2f);
    }

    private void tickSkyParkour(MinecraftServer server, ServerWorld world, ServerPlayerEntity player, HypeConfig.ParkourConfig pk) {
        SkyParkourCourse.CourseData course = activeSkyCourse;
        List<SkyParkourCourse.StepNode> steps = course.steps();
        if (steps.isEmpty()) return;

        if (slimeLaunchCooldownTicks > 0) {
            slimeLaunchCooldownTicks--;
        }

        // 1. Victory -> Auto-Regen 5s countdown
        if (pendingAutoRegenTicks > 0) {
            pendingAutoRegenTicks--;
            if (pendingAutoRegenTicks == 90 || pendingAutoRegenTicks == 70 || pendingAutoRegenTicks == 50) {
                spawnCelebrationFireworks(world, player, 2);
            }
            if (pendingAutoRegenTicks % 20 == 0 && pendingAutoRegenTicks > 0) {
                int secLeft = pendingAutoRegenTicks / 20;
                player.sendMessage(Text.literal(HypeText.tr("Yeni Sky Parkur: " + secLeft + "sn...", "New Sky Parkour in " + secLeft + "s...")), true);
            }
            if (pendingAutoRegenTicks == 0) {
                long nextSeed = ThreadLocalRandom.current().nextLong();
                SkyParkourBuilder.get().startBuild(world, nextSeed, pk.skySteps, pk.skyDifficulty, pk.skyOrigin);
            }
            return;
        }

        // 2. Step Tracking, Reload/Creative Full-Course Resync, Landing Ring FX, Combo & Unified Biome Banner
        boolean biomeBannerShownThisTick = false;
        int searchFrom = Math.max(0, activeStepIndex - 2);
        int searchTo = Math.min(steps.size() - 1, activeStepIndex + 6);
        int detectedStep = -1;
        for (int i = searchTo; i >= searchFrom; i--) {
            SkyParkourCourse.StepNode s = steps.get(i);
            double horizSq = Math.pow(player.getX() - (s.x() + 0.5), 2) + Math.pow(player.getZ() - (s.z() + 0.5), 2);
            double rad = s.halfRadius() + 1.8;
            if (horizSq <= rad * rad && player.getY() >= s.climbBaseY() - 0.8 && player.getY() <= s.y() + 4.5) {
                detectedStep = i;
                break;
            }
        }

        if (detectedStep < 0) {
            int snapped = findNearestStandingStep(steps, player.getX(), player.getY(), player.getZ());
            if (snapped >= 0 && snapped != activeStepIndex) {
                activeStepIndex = snapped;
                SkyParkourCourse.StepNode snappedNode = steps.get(snapped);
                lastZone = snappedNode.zone();
                int passedCps = 0;
                for (int i = 0; i <= snapped; i++) {
                    if (steps.get(i).checkpoint()) passedCps++;
                }
                if (passedCps > currentCheckpoint) {
                    currentCheckpoint = passedCps;
                }
                detectedStep = snapped;
            }
        } else if (detectedStep > activeStepIndex) {
            activeStepIndex = detectedStep;
            stepCombo++;
            SkyParkourCourse.StepNode landed = steps.get(activeStepIndex);
            spawnStepLandingRing(world, player);
            float pitch = Math.min(2.0f, 0.85f + stepCombo * 0.045f);
            world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.7f, pitch);

            if (landed.zone() != lastZone) {
                lastZone = landed.zone();
                int landedCpNum = 0;
                if (landed.checkpoint()) {
                    for (int idx = 0; idx <= activeStepIndex; idx++) {
                        if (steps.get(idx).checkpoint()) landedCpNum++;
                    }
                    if (landedCpNum > currentCheckpoint) {
                        currentCheckpoint = landedCpNum;
                        world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, landed.x() + 0.5, landed.y() + 1.2, landed.z() + 0.5, 22, 0.9, 0.6, 0.9, 0.05);
                        spawnCelebrationFireworks(world, player, 1);
                    }
                }
                pushSkyBiomeBanner(lastZone, landedCpNum, pk.checkpoints.size(), activeStepIndex, course.stepCount());
                biomeBannerShownThisTick = true;
                lastBiomeBannerMs = System.currentTimeMillis();
                world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.85f, 1.15f);
            }
        }

        // 3. Slime Launch Pad calibrated ballistic launch straight onto next island center
        if (slimeLaunchCooldownTicks <= 0 && player.getVelocity().y <= 0.25) {
            BlockPos stepPos = player.getSteppingPos();
            if (world.getBlockState(stepPos).isOf(Blocks.SLIME_BLOCK) || world.getBlockState(player.getBlockPos().down()).isOf(Blocks.SLIME_BLOCK)) {
                int launchIdx = findSlimePadStep(steps, player.getX(), player.getY(), player.getZ());
                if (launchIdx >= 0 && launchIdx + 1 < steps.size()) {
                    SkyParkourCourse.StepNode target = steps.get(launchIdx + 1);
                    Vec3d launchVel = computeSlimeLaunchVelocity(
                        player.getX(), player.getY(), player.getZ(),
                        target.x() + 0.5, target.y() + 1.0, target.z() + 0.5
                    );
                    player.setOnGround(false);
                    player.setVelocity(launchVel);
                    player.velocityModified = true;
                    player.fallDistance = 0f;
                    activeStepIndex = Math.max(activeStepIndex, launchIdx);
                    slimeLaunchCooldownTicks = 16;
                    world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_SLIME_JUMP, SoundCategory.MASTER, 1.0f, 1.1f);
                    world.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 14, 0.5, 0.1, 0.5, 0.04);
                }
            }
        }

        // 4. Biome Ambient Particles every 4 ticks
        if (elapsedTicks % 4 == 0) {
            spawnBiomeAmbientParticles(world, player, getCurrentZone());
        }

        // 5. Silky-smooth continuous Sky Atmosphere progression (Morning -> Noon -> Sunset -> Starry Night)
        if (pk.skyDynamicTimeEnabled) {
            double prog = computeContinuousSkyProgress(steps, activeStepIndex, player.getX(), player.getZ());
            long[] stops = {1000L, 5800L, 12450L, 18000L};
            double scaled = Math.max(0.0, Math.min(3.0, prog * 3.0));
            int i0 = (int) Math.floor(scaled);
            int i1 = Math.min(3, i0 + 1);
            double frac = scaled - i0;
            double targetTime = stops[i0] + (stops[i1] - stops[i0]) * frac;
            smoothedSkyTime = advanceSmoothSkyTime(smoothedSkyTime, targetTime);
            long rounded = Math.round(smoothedSkyTime);
            if (rounded != lastAppliedSkyTime) {
                lastAppliedSkyTime = rounded;
                world.setTimeOfDay(rounded);
            }
        }

        // 6. Step-Exact Fall Detection (3 blocks below min safe step Y)
        boolean flyingOrSpec = player.getAbilities().flying || player.isSpectator();
        if (!flyingOrSpec && pk.autoRespawnOnFall) {
            double minSafeY = getRespawnPos().y;
            int winFrom = Math.max(0, activeStepIndex - 1);
            int winTo = Math.min(steps.size() - 1, activeStepIndex + 2);
            for (int i = winFrom; i <= winTo; i++) {
                minSafeY = Math.min(minSafeY, steps.get(i).climbBaseY());
            }
            if (shouldCountSkyFall(player.getY(), minSafeY, flyingOrSpec, player.isClimbing(), pk.fallY)) {
                falls++;
                stepCombo = 0;
                teleportToCurrentRespawn(world);
                player.sendMessage(Text.literal(
                    currentCheckpoint > 0
                        ? HypeText.tr("Düştün! Checkpoint #", "Fell! Checkpoint #") + currentCheckpoint
                        : HypeText.tr("Düştün! Başlangıca dönüldü", "Fell! Back to Start")
                ), true);
                world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 0.8f, 0.8f);
                return;
            }
        }

        // 7. Checkpoint Sanctuary Detection (9x9 plaza; unified Biome+CP banner wins over plain CP banner)
        List<HypeConfig.Pos3> cps = pk.checkpoints;
        for (int i = cps.size() - 1; i >= currentCheckpoint; i--) {
            if (isAtParkourTarget(world, player, cps.get(i), 4.6)) {
                currentCheckpoint = i + 1;
                SkyParkourCourse.StepNode cpNode = null;
                int seenCps = 0;
                for (SkyParkourCourse.StepNode s : steps) {
                    if (s.checkpoint()) {
                        seenCps++;
                        if (seenCps == currentCheckpoint) {
                            cpNode = s;
                            break;
                        }
                    }
                }
                if (cpNode != null && cpNode.zone() != lastZone) {
                    lastZone = cpNode.zone();
                    activeStepIndex = Math.max(activeStepIndex, cpNode.index());
                    pushSkyBiomeBanner(lastZone, currentCheckpoint, cps.size(), activeStepIndex, course.stepCount());
                    biomeBannerShownThisTick = true;
                    lastBiomeBannerMs = System.currentTimeMillis();
                } else if (!biomeBannerShownThisTick && (System.currentTimeMillis() - lastBiomeBannerMs) > 2800L) {
                    LiveService.get().getState().pushStudioBanner(
                        "CHECKPOINT " + currentCheckpoint + "/" + cps.size(),
                        getCurrentZone().label(HypeText.isTurkish()),
                        "CP #" + currentCheckpoint,
                        0xFF3FA363,
                        2.4f
                    );
                }
                world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 1.0f, 1.2f);
                world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, cps.get(i).x + 0.5, cps.get(i).y + 1.0, cps.get(i).z + 0.5, 22, 0.9, 0.6, 0.9, 0.05);
                spawnCelebrationFireworks(world, player, 1);
                break;
            }
        }

        // 8. Finish Cathedral Detection (15x15 citadel)
        if (pk.finishPos != null && isAtParkourTarget(world, player, pk.finishPos, 5.8)) {
            completions++;
            activeStepIndex = steps.size() - 1;
            progressPercent = 100.0;
            int timeSec = Math.max(1, getElapsedSeconds());
            boolean newBest = pk.bestTimeSec <= 0 || timeSec < pk.bestTimeSec;
            if (newBest) {
                pk.bestTimeSec = timeSec;
                ConfigManager.get().saveConfig();
            }
            String title = newBest
                ? HypeText.tr("YENİ REKOR!", "NEW RECORD!")
                : HypeText.tr("SKY PARKUR TAMAMLANDI!", "SKY PARKOUR COMPLETE!");
            String sub = String.format("%ds | %s: %d", timeSec, HypeText.tr("Düşme", "Falls"), falls);
            LiveService.get().getState().pushStudioBanner(
                title, sub, HypeText.tr("BİTİŞ", "FINISH"), newBest ? 0xFFD4A338 : 0xFF3FA363, 4.0f
            );
            world.playSound(null, player.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 1.0f, 1.0f);
            spawnCelebrationFireworks(world, player, 4);

            if (pk.skyAutoRegenOnFinish) {
                pendingAutoRegenTicks = 100; // 5s celebration -> automatic fresh Sky Parkour seed
            } else {
                startRun(world);
            }
            return;
        }

        // 9. Progress calculation by steps completed
        progressPercent = Math.max(0.0, Math.min(99.9, ((double) activeStepIndex / Math.max(1, steps.size() - 1)) * 100.0));
    }

    private static void spawnStepLandingRing(ServerWorld world, ServerPlayerEntity player) {
        double py = player.getY() + 0.08;
        for (int k = 0; k < 8; k++) {
            double ang = (Math.PI * 2.0 * k) / 8.0;
            world.spawnParticles(ParticleTypes.END_ROD,
                    player.getX() + Math.cos(ang) * 0.65, py, player.getZ() + Math.sin(ang) * 0.65,
                    1, 0.02, 0.02, 0.02, 0.01);
        }
    }

    private static void spawnBiomeAmbientParticles(ServerWorld world, ServerPlayerEntity player, SkyParkourCourse.ZoneTheme zone) {
        var rnd = ThreadLocalRandom.current();
        double px = player.getX() + (rnd.nextDouble() - 0.5) * 14.0;
        double py = player.getY() + 2.0 + rnd.nextDouble() * 4.0;
        double pz = player.getZ() + (rnd.nextDouble() - 0.5) * 14.0;
        switch (zone) {
            case SAKURA_ISLES -> world.spawnParticles(ParticleTypes.CHERRY_LEAVES, px, py, pz, 2, 1.2, 0.6, 1.2, 0.01);
            case QUARTZ_WATERFALL -> world.spawnParticles(ParticleTypes.END_ROD, px, py, pz, 2, 1.0, 0.8, 1.0, 0.01);
            case EMERALD_CANOPY -> world.spawnParticles(ParticleTypes.SPORE_BLOSSOM_AIR, px, py, pz, 3, 1.5, 0.8, 1.5, 0.01);
            case CELESTIAL_CITADEL -> world.spawnParticles(ParticleTypes.PORTAL, px, py, pz, 4, 1.2, 0.8, 1.2, 0.08);
        }
    }

    private static void spawnCelebrationFireworks(ServerWorld world, ServerPlayerEntity player, int count) {
        if (world == null || player == null) return;
        FireworksComponent fireworks = new FireworksComponent(
            1,
            List.of(new FireworkExplosionComponent(
                FireworkExplosionComponent.Type.BURST,
                IntList.of(0xF49AC2, 0x56AED4, 0x3FA363, 0xD4A338),
                IntList.of(0xF0F0F2),
                true,
                true
            ))
        );
        for (int i = 0; i < count; i++) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(DataComponentTypes.FIREWORKS, fireworks);
            double ox = (i - (count - 1) / 2.0) * 1.1;
            FireworkRocketEntity fw = new FireworkRocketEntity(world, player.getX() + ox, player.getY() + 2.2, player.getZ(), rocket);
            world.spawnEntity(fw);
        }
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

    private static boolean isSafeFallMitigator(ServerWorld world, ServerPlayerEntity player) {
        if (player.isTouchingWater() || player.isClimbing() || player.hasStatusEffect(StatusEffects.SLOW_FALLING)) {
            return true;
        }
        BlockPos feet = player.getBlockPos();
        BlockPos step = player.getSteppingPos();
        return isSafeBlock(world.getBlockState(feet).getBlock())
            || isSafeBlock(world.getBlockState(step).getBlock())
            || isSafeBlock(world.getBlockState(feet.down()).getBlock());
    }

    private static boolean isSafeBlock(net.minecraft.block.Block b) {
        return b == Blocks.WATER
            || b == Blocks.SLIME_BLOCK
            || b == Blocks.HONEY_BLOCK
            || b == Blocks.HAY_BLOCK
            || b == Blocks.COBWEB
            || b == Blocks.POWDER_SNOW;
    }

    private static boolean hasSafeLandingColumnBelow(ServerWorld world, BlockPos from, int maxDepth) {
        int minY = Math.max(world.getBottomY(), from.getY() - maxDepth);
        BlockPos.Mutable m = new BlockPos.Mutable(from.getX(), from.getY(), from.getZ());
        for (int y = from.getY() - 1; y >= minY; y--) {
            m.setY(y);
            var st = world.getBlockState(m);
            if (isSafeBlock(st.getBlock())) {
                return true;
            }
            if (!st.isAir() && !st.getCollisionShape(world, m).isEmpty()) {
                return false;
            }
        }
        return false;
    }

    private static boolean isOnRedWoolKillFloor(ServerWorld world, ServerPlayerEntity player, HypeConfig.ParkourConfig pk) {
        if (!pk.fallOnGroundEnabled || !player.isOnGround()) return false;
        int originY = pk.mapOrigin != null ? pk.mapOrigin.y : 0;
        // Spiral Parkour's 54x55 bottom safety/kill layer sits at Y=-25..-24; decorative wool higher up is ignored
        if (player.getY() > originY - 20.0) return false;
        BlockPos step = player.getSteppingPos();
        return world.getBlockState(step).isOf(Blocks.RED_WOOL)
            || world.getBlockState(player.getBlockPos().down()).isOf(Blocks.RED_WOOL);
    }

    private static boolean isAtParkourTarget(ServerWorld world, ServerPlayerEntity player, HypeConfig.Pos3 pos, double horizRadius) {
        double dx = player.getX() - (pos.x + 0.5);
        double dz = player.getZ() - (pos.z + 0.5);
        double dy = player.getY() - pos.y;
        boolean inCylinder = (dx * dx + dz * dz) <= (horizRadius * horizRadius) && dy >= -2.0 && dy <= 4.0;
        if (inCylinder) return true;

        BlockPos bp = player.getBlockPos();
        boolean nearPlate = Math.abs(player.getX() - (pos.x + 0.5)) <= 3.5
            && Math.abs(player.getZ() - (pos.z + 0.5)) <= 3.5
            && Math.abs(dy) <= 2.5;
        if (!nearPlate) return false;
        return world.getBlockState(bp).isOf(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE)
            || world.getBlockState(player.getSteppingPos()).isOf(Blocks.GOLD_BLOCK);
    }

    /**
     * Smoothly interpolates course progress along the player's actual XZ position between
     * the current step and next step so dynamic sky time never snaps on discrete landings.
     */
    public static double computeContinuousSkyProgress(
        List<SkyParkourCourse.StepNode> steps,
        int activeStepIdx,
        double playerX,
        double playerZ
    ) {
        if (steps == null || steps.size() <= 1) return 0.0;
        int lastIdx = steps.size() - 1;
        int clamped = Math.max(0, Math.min(lastIdx, activeStepIdx));
        double segFrac = 0.0;
        if (clamped < lastIdx) {
            SkyParkourCourse.StepNode cur = steps.get(clamped);
            SkyParkourCourse.StepNode next = steps.get(clamped + 1);
            double vx = (next.x() - cur.x());
            double vz = (next.z() - cur.z());
            double lenSq = vx * vx + vz * vz;
            if (lenSq > 0.25) {
                double proj = ((playerX - (cur.x() + 0.5)) * vx + (playerZ - (cur.z() + 0.5)) * vz) / lenSq;
                segFrac = Math.max(0.0, Math.min(1.0, proj));
            }
        }
        return Math.max(0.0, Math.min(1.0, (clamped + segFrac) / (double) lastIdx));
    }

    /**
     * Gently eases sky time-of-day toward targetTime (max +-6.0 ticks per game tick)
     * so sunrise/sunset/night transitions glide smoothly instead of jumping abruptly.
     */
    public static double advanceSmoothSkyTime(double currentTime, double targetTime) {
        double diff = targetTime - currentTime;
        if (Math.abs(diff) < 0.25) return targetTime;
        return currentTime + Math.max(-6.0, Math.min(6.0, diff * 0.025));
    }
}
