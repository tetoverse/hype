package com.hype;

import com.google.gson.Gson;
import com.hype.config.*;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SkyParkourBuilder;
import com.hype.game.parkour.SkyParkourCourse;
import com.hype.game.world.HypeWorldState;
import com.hype.live.LiveEvent;
import com.hype.live.LiveService;
import com.hype.live.LiveSessionState;
import com.hype.live.QueuedAction;
import com.hype.live.RuleEngine;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class SkyParkourTest {

    @Test
    void generatorIsDeterministicAndProducesDistinctSeeds() {
        HypeConfig.Pos3 origin = new HypeConfig.Pos3(0, 96, 0);
        SkyParkourCourse.CourseData a = SkyParkourCourse.generate(424242L, origin, 60, HypeConfig.SkyDifficulty.NORMAL);
        SkyParkourCourse.CourseData b = SkyParkourCourse.generate(424242L, origin, 60, HypeConfig.SkyDifficulty.NORMAL);
        SkyParkourCourse.CourseData c = SkyParkourCourse.generate(999999L, origin, 60, HypeConfig.SkyDifficulty.NORMAL);

        assertEquals(61, a.steps().size()); // 0 (Start Temple) .. 60 (Finish Cathedral)
        assertEquals(a.steps(), b.steps());
        assertEquals(a.placements(), b.placements());
        assertEquals(a.waterfallSources().size(), b.waterfallSources().size());
        for (int i = 0; i < a.waterfallSources().size(); i++) {
            assertEquals(a.waterfallSources().get(i).x, b.waterfallSources().get(i).x);
            assertEquals(a.waterfallSources().get(i).y, b.waterfallSources().get(i).y);
            assertEquals(a.waterfallSources().get(i).z, b.waterfallSources().get(i).z);
        }
        assertNotEquals(a.steps(), c.steps());
    }

    @Test
    void visitsAllFourBiomesHasThreeCheckpointsAndWaveZeroFirst() {
        SkyParkourCourse.CourseData course = SkyParkourCourse.generate(1337L, new HypeConfig.Pos3(0, 96, 0), 60, HypeConfig.SkyDifficulty.NORMAL);

        EnumSet<SkyParkourCourse.ZoneTheme> visited = EnumSet.noneOf(SkyParkourCourse.ZoneTheme.class);
        int lastOrdinal = -1;
        for (SkyParkourCourse.StepNode s : course.steps()) {
            visited.add(s.zone());
            assertTrue(s.zone().ordinal() >= lastOrdinal, "Biomes must progress monotonically");
            lastOrdinal = s.zone().ordinal();
            // Stream-friendly wide islands: never thin 1x1 monoliths (radius >= 1)
            assertTrue(s.halfRadius() >= 1, "Step " + s.index() + " should have radius >= 1");
        }
        assertEquals(4, visited.size(), "All 4 biomes must appear in a 60-step adventure");
        assertEquals(3, course.checkpoints().size(), "Expected 3 monumental biome-transition checkpoints");

        // Wave 0 Start Temple placements must appear first
        assertFalse(course.placements().isEmpty());
        assertEquals(0, course.placements().get(0).waveOrder());
        boolean sawZero = true;
        for (SkyParkourCourse.BlockPlacement bp : course.placements()) {
            if (bp.waveOrder() > 0) sawZero = false;
            assertTrue(sawZero || bp.waveOrder() > 0, "Wave 0 Start Temple must precede later waves");
        }
    }

    @Test
    void allDifficultiesMaintainPlayableReachMechanicsSetpiecesAndHeadroom() {
        Set<String> validSpecials = new HashSet<>();
        for (HypeConfig.SkyDifficulty diff : HypeConfig.SkyDifficulty.values()) {
            for (long seed = 1L; seed <= 4L; seed++) {
                SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed * 7919L, new HypeConfig.Pos3(0, 96, 0), 60, diff);

                int minY = Integer.MAX_VALUE;
                int maxY = Integer.MIN_VALUE;
                for (SkyParkourCourse.StepNode s : course.steps()) {
                    minY = Math.min(minY, s.y());
                    maxY = Math.max(maxY, s.y());
                }
                // Horizontal-dominant adventure stays well bounded vertically
                assertTrue((maxY - minY) <= 45, "Course should stay horizontal-dominant, got span=" + (maxY - minY));

                // Validate jump reach on every transition
                for (int i = 1; i < course.steps().size(); i++) {
                    SkyParkourCourse.StepNode prev = course.steps().get(i - 1);
                    SkyParkourCourse.StepNode cur = course.steps().get(i);
                    boolean afterSlime = prev.archetype() == SkyParkourCourse.StepArchetype.SLIME_LAUNCH_PAD;
                    int checkY = cur.archetype() == SkyParkourCourse.StepArchetype.CLIMB_WALL_TOWER ? cur.climbBaseY() : cur.y();
                    double centerDist = Math.hypot(cur.x() - prev.x(), cur.z() - prev.z());
                    assertTrue(centerDist >= 1.5, "Steps must remain distinct at step " + i);
                    assertTrue(Math.abs(checkY - prev.y()) <= (afterSlime ? 3 : 1),
                            "Step " + i + " vertical delta out of survival range: " + (checkY - prev.y()));
                }

                // Collect setpieces & inspect protected headroom
                Map<Long, String> blockMap = new HashMap<>();
                for (SkyParkourCourse.BlockPlacement bp : course.placements()) {
                    validSpecials.add(bp.blockSpec());
                    assertFalse(bp.blockSpec().contains("iron_chain"), "MC 1.21.1 uses minecraft:chain");
                    if (bp.blockSpec().contains("_leaves")) {
                        assertTrue(bp.blockSpec().contains("persistent=true"), "Leaves must be persistent: " + bp.blockSpec());
                    }
                    long pk = (((long) bp.x() & 0x3FFFFFFL) << 38) | (((long) bp.z() & 0x3FFFFFFL) << 12) | ((long) bp.y() & 0xFFFL);
                    blockMap.put(pk, bp.blockSpec());
                }

                // Pro world-designer course should be rich in architectural sculpture (>= 10,000 blocks for 60 steps)
                assertTrue(course.placements().size() >= 10_000,
                        "Expected rich world-designer density >= 10,000 blocks, got " + course.placements().size());

                // Verify every plant sits cleanly on moss_block or stacked bamboo
                for (SkyParkourCourse.BlockPlacement bp : course.placements()) {
                    if ("minecraft:pink_petals".equals(bp.blockSpec())
                            || "minecraft:azalea".equals(bp.blockSpec())
                            || "minecraft:flowering_azalea".equals(bp.blockSpec())
                            || "minecraft:bamboo".equals(bp.blockSpec())) {
                        long belowKey = (((long) bp.x() & 0x3FFFFFFL) << 38) | (((long) bp.z() & 0x3FFFFFFL) << 12) | ((long) (bp.y() - 1) & 0xFFFL);
                        String below = blockMap.get(belowKey);
                        assertTrue("minecraft:moss_block".equals(below) || "minecraft:bamboo".equals(below),
                                "Invalid plant substrate beneath " + bp.blockSpec() + " at " + bp.x() + "," + bp.y() + "," + bp.z() + ": " + below);
                    }
                }

                for (SkyParkourCourse.StepNode s : course.steps()) {
                    for (int oy = 1; oy <= 4; oy++) {
                        long ck = (((long) s.x() & 0x3FFFFFFL) << 38) | (((long) s.z() & 0x3FFFFFFL) << 12) | ((long) (s.y() + oy) & 0xFFFL);
                        String atHead = blockMap.get(ck);
                        if (atHead != null) {
                            assertEquals("minecraft:light_weighted_pressure_plate", atHead,
                                    "Headroom center at step " + s.index() + " blocked by " + atHead);
                        }
                    }
                }
                assertFalse(course.waterfallSources().isEmpty(), "Expected flowing waterfalls in world-designer course");
            }
        }

        assertTrue(validSpecials.stream().anyMatch(s -> s.startsWith("minecraft:cherry_leaves")));
        assertTrue(validSpecials.stream().anyMatch(s -> s.equals("minecraft:slime_block")));
        assertTrue(validSpecials.stream().anyMatch(s -> s.equals("minecraft:blue_ice")));
        assertTrue(validSpecials.stream().anyMatch(s -> s.startsWith("minecraft:ladder[facing=")));
        assertTrue(validSpecials.stream().anyMatch(s -> s.startsWith("minecraft:amethyst_cluster")));
        assertTrue(validSpecials.stream().anyMatch(s -> s.equals("minecraft:water")));
    }

    @Test
    void skyStepExactFallDetectorProtectsFlightClimbingAndCatchesVoidDrops() {
        // Walking comfortably on step at Y=96
        assertFalse(ParkourManager.shouldCountSkyFall(97.0, 96.0, false, false, 60));
        // Jumping or descending -2 blocks onto next island does NOT trigger false fall
        assertFalse(ParkourManager.shouldCountSkyFall(94.1, 96.0, false, false, 60));
        // Creative flying or Spectator is exempt even far below steps
        assertFalse(ParkourManager.shouldCountSkyFall(40.0, 96.0, true, false, 60));
        // Actively climbing ladder wall is exempt
        assertFalse(ParkourManager.shouldCountSkyFall(91.0, 96.0, false, true, 60));
        // Falling more than 3.0 blocks below min safe step triggers instantly (even at Y=92 above world bottom!)
        assertTrue(ParkourManager.shouldCountSkyFall(92.9, 96.0, false, false, 60));
        // Absolute fallY always triggers when not flying
        assertTrue(ParkourManager.shouldCountSkyFall(59.0, 65.0, false, false, 60));
    }

    @Test
    void parkourProfileHasLockedFreeInteractionsGiftsAndZeroCommentTriggers() {
        RuleProfile profile = DefaultProfiles.createParkourChaos();
        assertTrue(profile.rules.stream().noneMatch(r -> r.triggerType == TriggerType.COMMENT_KEYWORD),
                "Comments should display in Live Feed HUD without triggering parkour commands");

        RuleEngine engine = new RuleEngine();

        // 100 Likes -> Speed + Jump Boost
        List<QueuedAction> likeRes = engine.evaluate(LiveEvent.like("Ayse", "", 100), profile, GameModeType.PARKOUR);
        assertTrue(likeRes.stream().anyMatch(a -> a.spec().type == ActionType.PARKOUR_EFFECT && "speed".equals(a.spec().stringValue)));
        assertTrue(likeRes.stream().anyMatch(a -> a.spec().type == ActionType.PARKOUR_EFFECT && "jump_boost".equals(a.spec().stringValue)));

        // Follow -> Slow Falling + Firework
        List<QueuedAction> followRes = engine.evaluate(LiveEvent.follow("Mehmet", ""), profile, GameModeType.PARKOUR);
        assertTrue(followRes.stream().anyMatch(a -> a.spec().type == ActionType.PARKOUR_EFFECT && "slow_falling".equals(a.spec().stringValue)));
        assertTrue(followRes.stream().anyMatch(a -> a.spec().type == ActionType.FIREWORK));

        // Share -> Golden Bridge (2 steps)
        List<QueuedAction> shareRes = engine.evaluate(LiveEvent.share("Zeynep", ""), profile, GameModeType.PARKOUR);
        assertTrue(shareRes.stream().anyMatch(a -> a.spec().type == ActionType.PARKOUR_GOLDEN_BRIDGE && a.spec().intValue == 2));

        // Join -> Welcome Spark
        List<QueuedAction> joinRes = engine.evaluate(LiveEvent.join("Emre", ""), profile, GameModeType.PARKOUR);
        assertTrue(joinRes.stream().anyMatch(a -> a.spec().type == ActionType.PARKOUR_WELCOME_SPARK));

        // Comments should NOT produce queued actions
        assertTrue(engine.evaluate(LiveEvent.comment("Ali", "", "!tnt !yardım"), profile, GameModeType.PARKOUR).isEmpty());
    }

    @Test
    void hypeWorldStateBackwardCompatibilityAndSkyRoundTrip() {
        Gson gson = new Gson();
        String legacyJson = "{\"mode\":\"PARKOUR\",\"initialized\":true,\"createdAtMs\":123456}";
        HypeWorldState legacy = gson.fromJson(legacyJson, HypeWorldState.class);
        assertEquals(GameModeType.PARKOUR, legacy.mode);
        assertNull(legacy.parkourMapType);
        assertEquals(0L, legacy.skySeed);

        HypeWorldState sky = new HypeWorldState(
                GameModeType.PARKOUR, true, 999L,
                HypeConfig.ParkourMapType.SKY, 77777L, 60, HypeConfig.SkyDifficulty.EASY
        );
        HypeWorldState restored = gson.fromJson(gson.toJson(sky), HypeWorldState.class);
        assertEquals(HypeConfig.ParkourMapType.SKY, restored.parkourMapType);
        assertEquals(77777L, restored.skySeed);
        assertEquals(60, restored.skySteps);
        assertEquals(HypeConfig.SkyDifficulty.EASY, restored.skyDifficulty);
    }

    @Test
    void reloadStepResyncModeSwitchAndYawTowardNextStepWorkCleanly(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);

        SkyParkourCourse.CourseData course = SkyParkourCourse.generate(314159L, new HypeConfig.Pos3(0, 96, 0), 60, HypeConfig.SkyDifficulty.NORMAL);
        ParkourManager pm = ParkourManager.get();
        pm.attachSkyCourse(course);

        // Reload / Creative step resync matches exact island index anywhere in 0..60
        SkyParkourCourse.StepNode step25 = course.stepAt(25);
        assertNotNull(step25);
        assertEquals(25, ParkourManager.findNearestStandingStep(course.steps(), step25.x() + 0.5, step25.y() + 1.0, step25.z() + 0.5));

        SkyParkourCourse.StepNode step50 = course.stepAt(50);
        assertNotNull(step50);
        assertEquals(50, ParkourManager.findNearestStandingStep(course.steps(), step50.x() + 0.5, step50.y() + 1.0, step50.z() + 0.5));

        // Out-of-bounds over open void returns -1
        assertEquals(-1, ParkourManager.findNearestStandingStep(course.steps(), step25.x() + 0.5, step25.y() - 12.0, step25.z() + 0.5));

        // Mode toggle strictly follows mapType even when activeSkyCourse is loaded
        cm.config().parkour.mapType = HypeConfig.ParkourMapType.SPIRAL;
        assertFalse(pm.isSkyMode());
        cm.config().parkour.mapType = HypeConfig.ParkourMapType.SKY;
        assertTrue(pm.isSkyMode());

        // Yaw toward next step works cleanly for both Start and Checkpoint steps
        float yawStart = SkyParkourBuilder.yawTowardNextStep(course, 0);
        float yawCp = SkyParkourBuilder.yawTowardNextStep(course, 15);
        assertFalse(Float.isNaN(yawStart));
        assertFalse(Float.isNaN(yawCp));
        assertTrue(Float.isFinite(yawStart) && Float.isFinite(yawCp));

        pm.clearSkyCourse();
    }

    @Test
    void steppingPlatformsAreCompactWithRealJumpGaps() {
        for (HypeConfig.SkyDifficulty diff : HypeConfig.SkyDifficulty.values()) {
            for (long seed = 10L; seed <= 13L; seed++) {
                SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed * 4099L, new HypeConfig.Pos3(0, 96, 0), 60, diff);
                List<SkyParkourCourse.StepNode> steps = course.steps();
                for (int i = 1; i < steps.size(); i++) {
                    SkyParkourCourse.StepNode prev = steps.get(i - 1);
                    SkyParkourCourse.StepNode cur = steps.get(i);
                    if (cur.archetype() == SkyParkourCourse.StepArchetype.GRAND_TERRACE) {
                        assertEquals(1, cur.halfRadius(), "Grand Terrace should be compact 3x3 (halfRadius=1)");
                    } else if (cur.archetype() == SkyParkourCourse.StepArchetype.SCENIC_ISLAND
                            || cur.archetype() == SkyParkourCourse.StepArchetype.SLIME_LAUNCH_PAD
                            || cur.archetype() == SkyParkourCourse.StepArchetype.SUSPENSION_BRIDGE
                            || cur.archetype() == SkyParkourCourse.StepArchetype.ICE_GLIDE_BRIDGE) {
                        assertEquals(2, cur.halfRadius(), cur.archetype() + " should be 5x5 / 5x3 (halfRadius=2)");
                    }

                    boolean afterSlime = prev.archetype() == SkyParkourCourse.StepArchetype.SLIME_LAUNCH_PAD;
                    boolean isTower = cur.archetype() == SkyParkourCourse.StepArchetype.CLIMB_WALL_TOWER;
                    if (!afterSlime && !isTower) {
                        double radGap = SkyParkourCourse.radialAirGap(prev, cur.x(), cur.z(), cur.halfRadius());
                        double boxGap = SkyParkourCourse.horizontalEdgeGap(prev, cur.x(), cur.z(), cur.halfRadius());
                        boolean bothCompact = prev.halfRadius() <= 2 && cur.halfRadius() <= 2;
                        double effectiveMinGap = bothCompact ? boxGap : radGap;
                        assertTrue(effectiveMinGap >= 1.5,
                                "Step " + i + " (" + diff + ") gap too small / walkable: minGap=" + effectiveMinGap);
                        assertTrue(radGap <= 3.85,
                                "Step " + i + " (" + diff + ") jump gap too far: radGap=" + radGap);
                    }
                }
            }
        }
    }

    @Test
    void slimeLaunchPadsAlignStraightAndBallisticsLandOnTarget() {
        for (long seed = 1L; seed <= 5L; seed++) {
            SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed * 9973L, new HypeConfig.Pos3(0, 96, 0), 60, HypeConfig.SkyDifficulty.NORMAL);
            List<SkyParkourCourse.StepNode> steps = course.steps();
            for (int i = 1; i + 1 < steps.size(); i++) {
                SkyParkourCourse.StepNode pad = steps.get(i);
                if (pad.archetype() != SkyParkourCourse.StepArchetype.SLIME_LAUNCH_PAD) continue;
                SkyParkourCourse.StepNode prev = steps.get(i - 1);
                SkyParkourCourse.StepNode target = steps.get(i + 1);

                double inDx = pad.x() - prev.x();
                double inDz = pad.z() - prev.z();
                double outDx = target.x() - pad.x();
                double outDz = target.z() - pad.z();
                double dot = (inDx * outDx + inDz * outDz) / (Math.hypot(inDx, inDz) * Math.hypot(outDx, outDz));
                assertTrue(dot >= 0.70, "Slime launch at step " + i + " should stay straight ahead, dot=" + dot);

                // Simulate Minecraft air physics (vy = (vy - 0.08) * 0.98, horiz drag = 0.91)
                double px = pad.x() + 0.5;
                double py = pad.y() + 1.0;
                double pz = pad.z() + 0.5;
                double tx = target.x() + 0.5;
                double ty = target.y() + 1.0;
                double tz = target.z() + 0.5;

                Vec3d v = ParkourManager.computeSlimeLaunchVelocity(px, py, pz, tx, ty, tz);
                double vx = v.x, vy = v.y, vz = v.z;
                double minDistAtLanding = Double.MAX_VALUE;
                for (int t = 1; t <= 45; t++) {
                    px += vx;
                    py += vy;
                    pz += vz;
                    vx *= 0.91;
                    vz *= 0.91;
                    vy = (vy - 0.08) * 0.98;
                    if (vy < 0.0 && Math.abs(py - ty) <= 1.25) {
                        minDistAtLanding = Math.min(minDistAtLanding, Math.hypot(px - tx, pz - tz));
                    }
                }
                assertTrue(minDistAtLanding <= 0.85,
                        "Ballistic slime shot must land cleanly on target center, err=" + minDistAtLanding);
            }
        }
    }

    @Test
    void biomeCheckpointBannerShowsNewBiomeNotPlainCheckpoint() {
        LiveSessionState state = LiveService.get().getState();
        state.clearStudioBanner();
        ParkourManager.pushSkyBiomeBanner(SkyParkourCourse.ZoneTheme.QUARTZ_WATERFALL, 1, 3, 15, 60);
        LiveSessionState.StudioBanner banner = state.getActiveBanner();
        assertNotNull(banner);
        assertEquals(SkyParkourCourse.ZoneTheme.QUARTZ_WATERFALL.primaryArgb, banner.accentArgb());
        assertTrue(banner.title().contains("Kuvars") || banner.title().contains("Quartz"),
                "Expected biome name in title, got: " + banner.title());
        assertTrue(banner.tag().contains("CP #1"), "Expected checkpoint tag in combined banner, got: " + banner.tag());
        assertTrue(banner.subtitle().contains("1/3"), "Expected checkpoint progress in subtitle, got: " + banner.subtitle());
        state.clearStudioBanner();
    }

    @Test
    void decorativeTreesAndPagodasAreNeverSlicedByHeadroom() {
        for (long seed = 1L; seed <= 4L; seed++) {
            SkyParkourCourse.CourseData course = SkyParkourCourse.generate(
                    seed * 7919L, new HypeConfig.Pos3(0, 96, 0), 60, HypeConfig.SkyDifficulty.NORMAL);

            assertTrue(course.placements().size() >= 10_000,
                    "Expected rich 60-step block density >= 10,000, got " + course.placements().size());

            Map<Long, String> blockMap = new HashMap<>();
            int treeTops = 0;
            int pagodaFials = 0;
            for (SkyParkourCourse.BlockPlacement bp : course.placements()) {
                long pk = (((long) bp.x() & 0x3FFFFFFL) << 38) | (((long) bp.z() & 0x3FFFFFFL) << 12) | ((long) bp.y() & 0xFFFL);
                blockMap.put(pk, bp.blockSpec());
                if ("minecraft:cherry_log".equals(bp.blockSpec()) || "minecraft:oak_log".equals(bp.blockSpec())) {
                    treeTops++;
                }
                if ("minecraft:red_nether_brick_slab[type=top]".equals(bp.blockSpec())) {
                    pagodaFials++;
                }
            }
            assertTrue(treeTops > 0, "Expected giant trees in seed " + seed);
            assertTrue(pagodaFials > 0, "Expected Japanese pagodas in seed " + seed);

            // Every decorative log, leaf canopy, and pagoda roof must stay completely clear of every step's [-2..2] x [y+1..y+5] headroom
            for (SkyParkourCourse.StepNode step : course.steps()) {
                int hr = Math.min(2, step.halfRadius());
                for (int dx = -hr; dx <= hr; dx++) {
                    for (int dz = -hr; dz <= hr; dz++) {
                        for (int oy = 1; oy <= 5; oy++) {
                            long k = (((long) (step.x() + dx) & 0x3FFFFFFL) << 38)
                                    | (((long) (step.z() + dz) & 0x3FFFFFFL) << 12)
                                    | ((long) (step.y() + oy) & 0xFFFL);
                            String spec = blockMap.get(k);
                            if (spec != null) {
                                assertFalse(spec.contains("_log") || spec.contains("_leaves") || spec.contains("nether_brick_slab"),
                                        "Headroom at step " + step.index() + " contains sliced tree/pagoda block: " + spec);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void skyTimeProgressionIsContinuousAndBoundedPerTick() {
        SkyParkourCourse.CourseData course = SkyParkourCourse.generate(12345L, new HypeConfig.Pos3(0, 96, 0), 60, HypeConfig.SkyDifficulty.NORMAL);
        List<SkyParkourCourse.StepNode> steps = course.steps();
        SkyParkourCourse.StepNode s0 = steps.get(0);
        SkyParkourCourse.StepNode s1 = steps.get(1);

        double pStart = ParkourManager.computeContinuousSkyProgress(steps, 0, s0.x() + 0.5, s0.z() + 0.5);
        double pMid = ParkourManager.computeContinuousSkyProgress(steps, 0, (s0.x() + s1.x()) * 0.5 + 0.5, (s0.z() + s1.z()) * 0.5 + 0.5);
        double pEnd = ParkourManager.computeContinuousSkyProgress(steps, 0, s1.x() + 0.5, s1.z() + 0.5);
        assertEquals(0.0, pStart, 1e-4);
        assertTrue(pMid > pStart && pMid < pEnd, "Progress must interpolate continuously mid-jump");
        assertEquals(1.0 / 60.0, pEnd, 1e-4);

        // Smooth sky time moves at most +-6.0 ticks per game tick and converges smoothly
        double t = 1000.0;
        double target = 12450.0;
        for (int tick = 0; tick < 50; tick++) {
            double next = ParkourManager.advanceSmoothSkyTime(t, target);
            double step = Math.abs(next - t);
            assertTrue(step <= 6.0001, "Sky time jump per tick must stay <= 6.0, got " + step);
            assertTrue(next >= t, "Sky time must advance monotonically toward higher target");
            t = next;
        }
        assertTrue(t > 1200.0 && t < target, "Sky should progress smoothly without snapping instantly");
    }

    @Test
    void twoPassGenerationPreventsStructureCollisionsAcrossSeeds() throws Exception {
        String courseSrc = Files.readString(Path.of("src/main/java/com/hype/game/parkour/SkyParkourCourse.java"), StandardCharsets.UTF_8);
        assertTrue(courseSrc.contains("protectedHeadroom.contains(k) || cells.containsKey(k)"),
                "tryCommitIntact must strictly reject any overlap with existing blocks");

        for (HypeConfig.SkyDifficulty diff : HypeConfig.SkyDifficulty.values()) {
            for (long seed = 101L; seed <= 103L; seed++) {
                SkyParkourCourse.CourseData course = SkyParkourCourse.generate(seed * 3571L, new HypeConfig.Pos3(0, 96, 0), 60, diff);
                assertTrue(course.placements().size() >= 10_000,
                        "Expected rich density >= 10,000 blocks for seed " + seed + " (" + diff + "), got " + course.placements().size());
                List<SkyParkourCourse.StepNode> steps = course.steps();
                for (int i = 0; i < steps.size(); i++) {
                    for (int j = i + 2; j < steps.size(); j++) {
                        SkyParkourCourse.StepNode a = steps.get(i);
                        SkyParkourCourse.StepNode b = steps.get(j);
                        double horiz = Math.hypot(a.x() - b.x(), a.z() - b.z());
                        int minClear = a.halfRadius() + b.halfRadius() + 2;
                        assertFalse(horiz < minClear && Math.abs(a.y() - b.y()) < 8,
                                "Non-adjacent steps " + i + " and " + j + " overlap in seed " + seed);
                    }
                }
            }
        }
    }
}
