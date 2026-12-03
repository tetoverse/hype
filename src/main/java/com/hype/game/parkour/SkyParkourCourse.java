package com.hype.game.parkour;

import com.hype.config.HypeConfig;

import java.util.*;

/**
 * Pure deterministic procedural generator for showcase-grade world-designer Sky Parkour adventures.
 * Generates a horizontal-dominant 4-biome journey (Japanese Sakura -> Quartz Waterfall ->
 * Emerald Canopy -> Celestial Citadel) with jagged asymmetrical floating cliffs, double-tier
 * Torii gates, curved giant multi-tier trees, cascading dual-spout waterfalls, Japanese pagodas,
 * ruined marble colonnades, ancient world-trees, crystal geode needles, overhead sky hoops,
 * drifting multi-layered clouds, suspension cable bridges, slime launch pads, glacial speedways,
 * watchtower climbs, and massive flanking background islands.
 */
public final class SkyParkourCourse {

    public enum ZoneTheme {
        SAKURA_ISLES("Japon Sakura", "Sakura Isles", 0xFFF49AC2, 0xFFE85D88, 1000L),
        QUARTZ_WATERFALL("Kuvars Tapınağı", "Quartz Temple", 0xFFF0E6D2, 0xFF56AED4, 5800L),
        EMERALD_CANOPY("Zümrüt Orman", "Emerald Canopy", 0xFF3FA363, 0xFFD4A338, 12450L),
        CELESTIAL_CITADEL("Göksel Hisar", "Celestial Citadel", 0xFFA86BF0, 0xFF56AED4, 18000L);

        private final String tr;
        private final String en;
        public final int primaryArgb;
        public final int accentArgb;
        public final long targetTimeOfDay;

        ZoneTheme(String tr, String en, int primaryArgb, int accentArgb, long targetTimeOfDay) {
            this.tr = tr;
            this.en = en;
            this.primaryArgb = primaryArgb;
            this.accentArgb = accentArgb;
            this.targetTimeOfDay = targetTimeOfDay;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }

        public int zoneNumber() {
            return ordinal() + 1;
        }

        public static ZoneTheme forProgress(double progress01) {
            if (progress01 < 0.25) return SAKURA_ISLES;
            if (progress01 < 0.50) return QUARTZ_WATERFALL;
            if (progress01 < 0.75) return EMERALD_CANOPY;
            return CELESTIAL_CITADEL;
        }
    }

    public enum StepArchetype {
        START_TEMPLE,
        SCENIC_ISLAND,
        GRAND_TERRACE,
        SUSPENSION_BRIDGE,
        SLIME_LAUNCH_PAD,
        ICE_GLIDE_BRIDGE,
        CLIMB_WALL_TOWER,
        CHECKPOINT_SANCTUARY,
        FINISH_CATHEDRAL
    }

    public record StepNode(
            int index,
            int x,
            int y,
            int z,
            int climbBaseY,
            int halfRadius,
            int dirDx,
            int dirDz,
            StepArchetype archetype,
            ZoneTheme zone,
            boolean checkpoint,
            boolean finish
    ) {
        public HypeConfig.Pos3 playerPos() {
            return new HypeConfig.Pos3(x, y + 1, z);
        }
    }

    public record BlockPlacement(
            int x,
            int y,
            int z,
            String blockSpec,
            int waveOrder
    ) {}

    public record CourseData(
            long seed,
            HypeConfig.Pos3 origin,
            int stepCount,
            HypeConfig.SkyDifficulty difficulty,
            HypeConfig.Pos3 startPos,
            HypeConfig.Pos3 finishPos,
            List<HypeConfig.Pos3> checkpoints,
            List<StepNode> steps,
            List<BlockPlacement> placements,
            List<HypeConfig.Pos3> waterfallSources,
            int minY
    ) {
        public StepNode stepAt(int index) {
            if (index < 0 || index >= steps.size()) return null;
            return steps.get(index);
        }
    }

    private record ZonePalette(
            String deckPrimary,
            String deckAccent,
            String deckSlabTop,
            String collarTrim,
            String hullSubSoil,
            String hullRockA,
            String hullRockB,
            String hullDeep,
            String hullWall,
            String pillar,
            String lightBlock,
            String hangingFixture,
            String ornamentTop,
            String bridgePlank
    ) {}

    private record CellValue(String spec, int waveOrder, int priority) {}

    private static final EnumMap<ZoneTheme, ZonePalette> PALETTES = new EnumMap<>(ZoneTheme.class);

    static {
        PALETTES.put(ZoneTheme.SAKURA_ISLES, new ZonePalette(
                "minecraft:moss_block",
                "minecraft:cherry_planks",
                "minecraft:cherry_slab[type=top]",
                "minecraft:polished_deepslate",
                "minecraft:rooted_dirt",
                "minecraft:stone",
                "minecraft:andesite",
                "minecraft:cobbled_deepslate",
                "minecraft:cobblestone_wall",
                "minecraft:red_nether_bricks",
                "minecraft:ochre_froglight",
                "minecraft:lantern[hanging=true]",
                "minecraft:gold_block",
                "minecraft:cherry_planks"
        ));
        PALETTES.put(ZoneTheme.QUARTZ_WATERFALL, new ZonePalette(
                "minecraft:quartz_bricks",
                "minecraft:calcite",
                "minecraft:smooth_quartz_slab[type=top]",
                "minecraft:polished_deepslate",
                "minecraft:stone_bricks",
                "minecraft:mossy_stone_bricks",
                "minecraft:andesite",
                "minecraft:deepslate_bricks",
                "minecraft:deepslate_brick_wall",
                "minecraft:quartz_pillar",
                "minecraft:sea_lantern",
                "minecraft:lantern[hanging=true]",
                "minecraft:gold_block",
                "minecraft:smooth_quartz"
        ));
        PALETTES.put(ZoneTheme.EMERALD_CANOPY, new ZonePalette(
                "minecraft:moss_block",
                "minecraft:prismarine_bricks",
                "minecraft:dark_prismarine_slab[type=top]",
                "minecraft:oxidized_cut_copper",
                "minecraft:mangrove_roots",
                "minecraft:mossy_cobblestone",
                "minecraft:tuff",
                "minecraft:deepslate",
                "minecraft:prismarine_wall",
                "minecraft:oak_log",
                "minecraft:verdant_froglight",
                "minecraft:lantern[hanging=true]",
                "minecraft:emerald_block",
                "minecraft:spruce_planks"
        ));
        PALETTES.put(ZoneTheme.CELESTIAL_CITADEL, new ZonePalette(
                "minecraft:purpur_block",
                "minecraft:end_stone_bricks",
                "minecraft:purpur_slab[type=top]",
                "minecraft:amethyst_block",
                "minecraft:crying_obsidian",
                "minecraft:deepslate_tiles",
                "minecraft:polished_blackstone",
                "minecraft:obsidian",
                "minecraft:end_stone_brick_wall",
                "minecraft:purpur_pillar",
                "minecraft:pearlescent_froglight",
                "minecraft:amethyst_cluster[facing=down]",
                "minecraft:diamond_block",
                "minecraft:end_stone_bricks"
        ));
    }

    private SkyParkourCourse() {}

    public static CourseData generate(
            long seed,
            HypeConfig.Pos3 originInput,
            int requestedSteps,
            HypeConfig.SkyDifficulty difficultyInput
    ) {
        HypeConfig.Pos3 origin = originInput == null
                ? new HypeConfig.Pos3(0, 96, 0)
                : new HypeConfig.Pos3(originInput.x, originInput.y, originInput.z);
        int totalSteps = Math.max(24, Math.min(160, requestedSteps <= 0 ? 60 : requestedSteps));
        HypeConfig.SkyDifficulty difficulty = difficultyInput == null
                ? HypeConfig.SkyDifficulty.NORMAL
                : difficultyInput;

        Random rng = new Random(seed ^ 0x5EED_79A2_11C9L);

        int cp1 = Math.max(4, Math.round(totalSteps * 0.25f));
        int cp2 = Math.max(cp1 + 4, Math.round(totalSteps * 0.50f));
        int cp3 = Math.max(cp2 + 4, Math.round(totalSteps * 0.75f));
        if (cp3 >= totalSteps - 2) cp3 = totalSteps - 3;
        Set<Integer> checkpointIndices = new HashSet<>(List.of(cp1, cp2, cp3));

        List<StepNode> steps = generatePath(rng, origin, totalSteps, difficulty, checkpointIndices);
        Set<Long> protectedHeadroom = computeProtectedHeadroom(steps);

        Map<Long, CellValue> cells = new LinkedHashMap<>();
        List<HypeConfig.Pos3> waterfallSources = new ArrayList<>();
        int minY = origin.y - 12;

        // PASS 1: Paint 100% of core playable islands, bridges, ladders & cliff hulls first
        for (int i = 0; i < steps.size(); i++) {
            StepNode node = steps.get(i);
            ZonePalette pal = PALETTES.get(node.zone());
            int wave = i;

            boolean isSlimeLanding = i > 0 && steps.get(i - 1).archetype() == StepArchetype.SLIME_LAUNCH_PAD;
            StepNode nextNode = (i + 1 < steps.size()) ? steps.get(i + 1) : null;

            switch (node.archetype()) {
                case START_TEMPLE -> paintStartTemple(cells, protectedHeadroom, node, nextNode, pal, seed);
                case FINISH_CATHEDRAL -> paintFinishCathedral(cells, protectedHeadroom, node, pal, seed);
                case CHECKPOINT_SANCTUARY -> paintCheckpointSanctuary(cells, protectedHeadroom, waterfallSources, node, pal, wave, seed, rng);
                case SCENIC_ISLAND -> paintScenicIsland(cells, protectedHeadroom, waterfallSources, node, pal, wave, seed, rng, isSlimeLanding);
                case GRAND_TERRACE -> paintGrandTerrace(cells, protectedHeadroom, node, pal, wave, seed);
                case SUSPENSION_BRIDGE -> paintSuspensionBridge(cells, protectedHeadroom, node, pal, wave);
                case SLIME_LAUNCH_PAD -> paintSlimeLaunchPad(cells, protectedHeadroom, node, nextNode, pal, wave, seed);
                case ICE_GLIDE_BRIDGE -> paintIceGlideBridge(cells, protectedHeadroom, node, pal, wave);
                case CLIMB_WALL_TOWER -> paintClimbWallTower(cells, protectedHeadroom, node, pal, wave, seed);
            }
        }

        // PASS 2: Stage all decorative outcrops, overhead sky hoops & background monuments with strict zero-overlap
        List<int[]> decorFootprints = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            StepNode node = steps.get(i);
            ZonePalette pal = PALETTES.get(node.zone());
            int wave = i;
            boolean isSlimeLanding = i > 0 && steps.get(i - 1).archetype() == StepArchetype.SLIME_LAUNCH_PAD;

            // Flanking sculpted floating tree outcrops beside Scenic Islands
            if (node.archetype() == StepArchetype.SCENIC_ISLAND && !isSlimeLanding && node.index() % 2 == 0
                    && (node.zone() == ZoneTheme.SAKURA_ISLES || node.zone() == ZoneTheme.EMERALD_CANOPY)) {
                int[] card = snapCardinal(node.dirDx(), node.dirDz());
                int perpX = -card[1];
                int perpZ = card[0];
                int side = (node.index() & 1) == 0 ? 1 : -1;
                paintFloatingTreeOutcrop(
                        cells, protectedHeadroom, steps, decorFootprints,
                        node.x() + perpX * side * 9, node.y(), node.z() + perpZ * side * 9,
                        perpX * side, perpZ * side, 5, node.zone(), pal, wave, seed + wave
                );
            }

            // Periodic colossal overhead sky hoops arching cleanly above the jump route
            if (i >= 8 && i <= steps.size() - 6 && !node.checkpoint()
                    && node.archetype() != StepArchetype.CLIMB_WALL_TOWER
                    && i % 12 == 9) {
                paintOverheadSkyHoop(cells, protectedHeadroom, node, pal, wave);
            }

            // Dramatic background sky mountains, pagodas, temples, world-trees, crystals & cloud shelves
            if (i >= 2 && i <= steps.size() - 2 && i % 2 == 0) {
                int side = ((i / 2) % 2 == 0) ? 1 : -1;
                paintBackgroundPanorama(cells, protectedHeadroom, waterfallSources, steps, decorFootprints, node, pal, side, wave, seed, rng);
            }
        }

        // Enforce unbreakable valid plant substrate invariant
        sanitizePlants(cells);

        List<BlockPlacement> placements = new ArrayList<>(cells.size());
        for (Map.Entry<Long, CellValue> e : cells.entrySet()) {
            long k = e.getKey();
            int bx = unpackX(k);
            int by = unpackY(k);
            int bz = unpackZ(k);
            if (by < minY) minY = by;
            CellValue v = e.getValue();
            placements.add(new BlockPlacement(bx, by, bz, v.spec(), v.waveOrder()));
        }

        placements.sort(Comparator.comparingInt(BlockPlacement::waveOrder)
                .thenComparingInt(BlockPlacement::y)
                .thenComparingInt(BlockPlacement::x)
                .thenComparingInt(BlockPlacement::z));

        StepNode startNode = steps.get(0);
        StepNode finishNode = steps.get(steps.size() - 1);
        List<HypeConfig.Pos3> cpPositions = new ArrayList<>();
        for (StepNode s : steps) {
            if (s.checkpoint()) {
                cpPositions.add(s.playerPos());
            }
        }

        return new CourseData(
                seed,
                origin,
                totalSteps,
                difficulty,
                startNode.playerPos(),
                finishNode.playerPos(),
                Collections.unmodifiableList(cpPositions),
                Collections.unmodifiableList(steps),
                Collections.unmodifiableList(placements),
                Collections.unmodifiableList(waterfallSources),
                minY
        );
    }

    private static List<StepNode> generatePath(
            Random rng,
            HypeConfig.Pos3 origin,
            int totalSteps,
            HypeConfig.SkyDifficulty difficulty,
            Set<Integer> checkpointIndices
    ) {
        List<StepNode> nodes = new ArrayList<>(totalSteps + 2);
        StepNode start = new StepNode(
                0, origin.x, origin.y, origin.z, origin.y, 7,
                0, 1, StepArchetype.START_TEMPLE, ZoneTheme.SAKURA_ISLES,
                false, false
        );
        nodes.add(start);

        double baseHeading = rng.nextDouble() * Math.PI * 2.0;

        for (int i = 1; i <= totalSteps; i++) {
            StepNode prev = nodes.get(i - 1);
            boolean isFinish = (i == totalSteps);
            boolean isCp = !isFinish && checkpointIndices.contains(i);

            double progress = (double) i / (double) totalSteps;
            ZoneTheme zone = ZoneTheme.forProgress(progress);
            StepArchetype archetype = pickArchetype(i, prev, isCp, isFinish, checkpointIndices, rng);
            int radius = radiusFor(archetype);

            double sCurve = Math.sin(i * 0.23) * 0.55 + Math.cos(i * 0.11) * 0.22;
            boolean afterSlime = prev.archetype() == StepArchetype.SLIME_LAUNCH_PAD;
            double incomingYaw = Math.atan2(prev.dirDz(), prev.dirDx());
            double yaw = afterSlime
                    ? (incomingYaw + (rng.nextDouble() - 0.5) * 0.10)
                    : (baseHeading + sCurve + (rng.nextDouble() - 0.5) * 0.16);

            int dy = (archetype == StepArchetype.CLIMB_WALL_TOWER)
                    ? 0
                    : pickHorizontalAdventureDy(prev, origin.y, afterSlime, isCp, isFinish, rng);

            double edgeMin = edgeMinFor(difficulty, afterSlime, isFinish);
            double edgeMax = edgeMaxFor(difficulty, dy, afterSlime, isCp, isFinish);

            int bestX = prev.x();
            int bestZ = prev.z();
            boolean placed = false;

            double yawStep = afterSlime ? 0.07 : 0.16;
            for (int attempt = 0; attempt < 24; attempt++) {
                double candidateYaw = yaw + ((attempt / 2) * yawStep * (attempt % 2 == 0 ? 1 : -1));
                int effPrevRadius = prev.halfRadius();
                int effNextRadius = (archetype == StepArchetype.CLIMB_WALL_TOWER) ? 1 : radius;

                double targetGap = edgeMin + rng.nextDouble() * Math.max(0.2, edgeMax - edgeMin);
                double targetCenterDist = effPrevRadius + effNextRadius + 1.0 + targetGap;

                if (archetype == StepArchetype.CLIMB_WALL_TOWER) {
                    targetCenterDist = effPrevRadius + 1 + 1.0 + Math.min(2.6, targetGap) + 2.0;
                }

                int cx = (int) Math.round(prev.x() + Math.cos(candidateYaw) * targetCenterDist);
                int cz = (int) Math.round(prev.z() + Math.sin(candidateYaw) * targetCenterDist);
                int landingY = prev.y() + dy;

                if (archetype == StepArchetype.CLIMB_WALL_TOWER) {
                    int[] cardinal = snapCardinal(cx - prev.x(), cz - prev.z());
                    int entryX = cx - cardinal[0] * 2;
                    int entryZ = cz - cardinal[1] * 2;
                    if (!withinPlayableReach(prev, entryX, landingY, entryZ, 1, false, difficulty)) {
                        continue;
                    }
                    if (Math.hypot(entryX - prev.x(), entryZ - prev.z()) < prev.halfRadius() + 2.5) {
                        continue;
                    }
                    if (collidesWithEarlierNodes(nodes, cx, landingY, cz, 2)
                            || collidesWithEarlierNodes(nodes, entryX, landingY, entryZ, 2, nodes.size() - 1)) {
                        continue;
                    }
                } else {
                    if (!withinPlayableReach(prev, cx, landingY, cz, radius, afterSlime, difficulty)) {
                        continue;
                    }
                    if (collidesWithEarlierNodes(nodes, cx, landingY, cz, radius)) {
                        continue;
                    }
                }
                bestX = cx;
                bestZ = cz;
                placed = true;
                break;
            }

            if (!placed) {
                dy = afterSlime ? 2 : 0;
                double safeGap = afterSlime ? 4.6 : Math.max(2.0, (edgeMin + edgeMax) * 0.5);
                double safeDist = prev.halfRadius() + radius + 1.0 + safeGap;
                if (archetype == StepArchetype.CLIMB_WALL_TOWER) {
                    safeDist = prev.halfRadius() + 1 + 1.0 + 2.2 + 2.0;
                }
                double fallbackYaw = afterSlime ? incomingYaw : baseHeading;
                double[] offsets = {0.0, 0.28, -0.28, 0.56, -0.56};
                int chosenX = (int) Math.round(prev.x() + Math.cos(fallbackYaw) * safeDist);
                int chosenZ = (int) Math.round(prev.z() + Math.sin(fallbackYaw) * safeDist);
                for (double off : offsets) {
                    int fx = (int) Math.round(prev.x() + Math.cos(fallbackYaw + off) * safeDist);
                    int fz = (int) Math.round(prev.z() + Math.sin(fallbackYaw + off) * safeDist);
                    if (!collidesWithEarlierNodes(nodes, fx, prev.y() + dy, fz, Math.max(2, radius))) {
                        chosenX = fx;
                        chosenZ = fz;
                        break;
                    }
                }
                bestX = chosenX;
                bestZ = chosenZ;
            }

            int dirDx = Integer.compare(bestX, prev.x());
            int dirDz = Integer.compare(bestZ, prev.z());
            if (dirDx == 0 && dirDz == 0) dirDz = 1;

            int entryY = prev.y() + dy;
            int topY = (archetype == StepArchetype.CLIMB_WALL_TOWER) ? (entryY + 3) : entryY;

            nodes.add(new StepNode(
                    i,
                    bestX,
                    topY,
                    bestZ,
                    entryY,
                    radius,
                    dirDx,
                    dirDz,
                    archetype,
                    zone,
                    isCp,
                    isFinish
            ));
        }

        return nodes;
    }

    private static StepArchetype pickArchetype(
            int index,
            StepNode prev,
            boolean isCp,
            boolean isFinish,
            Set<Integer> checkpointIndices,
            Random rng
    ) {
        if (isFinish) return StepArchetype.FINISH_CATHEDRAL;
        if (isCp) return StepArchetype.CHECKPOINT_SANCTUARY;
        if (index == 1) return StepArchetype.GRAND_TERRACE;

        boolean nextIsLandmark = checkpointIndices.contains(index + 1);
        if (prev.archetype() == StepArchetype.SLIME_LAUNCH_PAD) {
            return StepArchetype.SCENIC_ISLAND;
        }
        if (prev.archetype() == StepArchetype.ICE_GLIDE_BRIDGE || prev.archetype() == StepArchetype.CLIMB_WALL_TOWER) {
            return StepArchetype.GRAND_TERRACE;
        }

        if (!nextIsLandmark && index >= 5) {
            if (index % 11 == 5) return StepArchetype.SLIME_LAUNCH_PAD;
            if (index % 13 == 8) return StepArchetype.ICE_GLIDE_BRIDGE;
            if (index % 17 == 10) return StepArchetype.CLIMB_WALL_TOWER;
        }

        int roll = rng.nextInt(100);
        if (roll < 22 && prev.archetype() != StepArchetype.SCENIC_ISLAND) return StepArchetype.SCENIC_ISLAND;
        if (roll < 42 && prev.archetype() != StepArchetype.SUSPENSION_BRIDGE) return StepArchetype.SUSPENSION_BRIDGE;
        return StepArchetype.GRAND_TERRACE;
    }

    private static int radiusFor(StepArchetype archetype) {
        return switch (archetype) {
            case START_TEMPLE, FINISH_CATHEDRAL -> 7;
            case CHECKPOINT_SANCTUARY -> 4;
            case SCENIC_ISLAND, SLIME_LAUNCH_PAD, SUSPENSION_BRIDGE, ICE_GLIDE_BRIDGE -> 2;
            case GRAND_TERRACE, CLIMB_WALL_TOWER -> 1;
        };
    }

    private static int pickHorizontalAdventureDy(
            StepNode prev,
            int baseY,
            boolean afterSlime,
            boolean isCp,
            boolean isFinish,
            Random rng
    ) {
        if (afterSlime) return 2;
        int rel = prev.y() - baseY;
        if (isFinish) return rel < 4 ? 1 : 0;
        if (isCp) return rel < 2 ? 1 : 0;
        if (rel >= 16) return -1;
        if (rel <= -4) return 1;

        int roll = rng.nextInt(100);
        if (roll < 56) return 0;
        if (roll < 82) return 1;
        return -1;
    }

    private static double edgeMinFor(HypeConfig.SkyDifficulty difficulty, boolean afterSlime, boolean isFinish) {
        if (afterSlime) return 4.0;
        if (isFinish) return 1.8;
        return switch (difficulty) {
            case EASY -> 1.8;
            case NORMAL -> 2.1;
            case HARD -> 2.6;
        };
    }

    private static double edgeMaxFor(
            HypeConfig.SkyDifficulty difficulty,
            int dy,
            boolean afterSlime,
            boolean isCp,
            boolean isFinish
    ) {
        if (afterSlime) return 5.6;
        double base = switch (difficulty) {
            case EASY -> 2.55;
            case NORMAL -> 3.15;
            case HARD -> 3.65;
        };
        if (dy > 0) {
            double upCap = switch (difficulty) {
                case EASY -> 2.25;
                case NORMAL -> 2.65;
                case HARD -> 2.95;
            };
            base = Math.min(base, upCap);
        }
        if (isCp || isFinish) base = Math.min(base, 2.75);
        return base;
    }

    public static double horizontalEdgeGap(StepNode a, int bx, int bz, int bRadius) {
        double reachSum = a.halfRadius() + bRadius + 1.0;
        double dx = Math.max(0.0, Math.abs(bx - a.x()) - reachSum);
        double dz = Math.max(0.0, Math.abs(bz - a.z()) - reachSum);
        return Math.hypot(dx, dz);
    }

    public static double radialAirGap(StepNode a, int bx, int bz, int bRadius) {
        return Math.hypot(bx - a.x(), bz - a.z()) - (a.halfRadius() + bRadius + 1.0);
    }

    public static boolean withinPlayableReach(
            StepNode prev,
            int nx,
            int ny,
            int nz,
            int nRadius,
            boolean afterSlime,
            HypeConfig.SkyDifficulty difficulty
    ) {
        int dy = ny - prev.y();
        double boxGap = horizontalEdgeGap(prev, nx, nz, nRadius);
        double radGap = radialAirGap(prev, nx, nz, nRadius);
        if (afterSlime) {
            if (dy < 1 || dy > 3) return false;
            return radGap >= 3.6 && radGap <= 6.2 && boxGap >= 3.0;
        }
        if (dy > 1 || dy < -1) return false;
        double minGap = edgeMinFor(difficulty, false, false) - 0.15;
        boolean bothCompact = prev.halfRadius() <= 2 && nRadius <= 2;
        if (bothCompact ? boxGap < minGap : radGap < minGap) {
            return false;
        }
        double maxGap = switch (difficulty) {
            case EASY -> 2.75;
            case NORMAL -> 3.30;
            case HARD -> 3.80;
        };
        if (dy == 1) maxGap = Math.min(maxGap, 2.90);
        return radGap <= maxGap;
    }

    private static boolean collidesWithEarlierNodes(List<StepNode> nodes, int cx, int cy, int cz, int radius) {
        return collidesWithEarlierNodes(nodes, cx, cy, cz, radius, nodes.size());
    }

    private static boolean collidesWithEarlierNodes(List<StepNode> nodes, int cx, int cy, int cz, int radius, int limitExclusive) {
        int limit = Math.min(nodes.size(), limitExclusive);
        for (int j = 0; j < limit; j++) {
            StepNode other = nodes.get(j);
            double horiz = Math.hypot(cx - other.x(), cz - other.z());
            boolean immediatePrev = (j == nodes.size() - 1);
            int minHoriz = radius + other.halfRadius() + (immediatePrev ? 2 : 8);
            int minVert = immediatePrev ? 9 : 13;
            if (horiz < minHoriz && Math.abs(cy - other.y()) < minVert) {
                return true;
            }
        }
        return false;
    }

    private static Set<Long> computeProtectedHeadroom(List<StepNode> steps) {
        Set<Long> air = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            StepNode s = steps.get(i);
            int clearHr = Math.min(2, s.halfRadius());
            for (int dx = -clearHr; dx <= clearHr; dx++) {
                for (int dz = -clearHr; dz <= clearHr; dz++) {
                    for (int oy = 1; oy <= 5; oy++) {
                        air.add(packPos(s.x() + dx, s.y() + oy, s.z() + dz));
                    }
                }
            }
            if (s.archetype() == StepArchetype.CLIMB_WALL_TOWER) {
                int[] card = snapCardinal(s.dirDx(), s.dirDz());
                int ex = s.x() - card[0] * 2;
                int ez = s.z() - card[1] * 2;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int oy = 1; oy <= 5; oy++) {
                            air.add(packPos(ex + dx, s.climbBaseY() + oy, ez + dz));
                        }
                    }
                }
            }
            if (i + 1 < steps.size()) {
                StepNode next = steps.get(i + 1);
                int samples = 7;
                int minY = Math.min(s.y(), next.climbBaseY()) + 1;
                int maxY = Math.max(s.y(), next.y()) + (s.archetype() == StepArchetype.SLIME_LAUNCH_PAD ? 7 : 5);
                for (int k = 1; k < samples; k++) {
                    double t = (double) k / (double) samples;
                    int mx = (int) Math.round(s.x() + (next.x() - s.x()) * t);
                    int mz = (int) Math.round(s.z() + (next.z() - s.z()) * t);
                    for (int ox = -1; ox <= 1; ox++) {
                        for (int oz = -1; oz <= 1; oz++) {
                            for (int y = minY; y <= maxY; y++) {
                                air.add(packPos(mx + ox, y, mz + oz));
                            }
                        }
                    }
                }
            }
        }
        return air;
    }

    // =========================================================================
    //  WORLD-DESIGNER ARCHITECTURAL PAINTERS
    // =========================================================================

    private static void paintStartTemple(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            StepNode nextStep,
            ZonePalette pal,
            long seed
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        // 15x15 terraced circular/octagonal Japanese Sakura courtyard
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -7; dz <= 7; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 7.35) continue;
                String top;
                if (dx == 0 && dz == 0) {
                    top = "minecraft:gold_block";
                } else if (r <= 1.8) {
                    top = "minecraft:smooth_quartz";
                } else if (r <= 3.6) {
                    top = ((dx + dz) & 1) == 0 ? "minecraft:calcite" : "minecraft:cherry_planks";
                } else if (r <= 5.2) {
                    top = "minecraft:cherry_planks";
                } else {
                    top = (coordHash(cx + dx, cy, cz + dz, seed) & 3) == 0
                            ? "minecraft:polished_deepslate"
                            : "minecraft:moss_block";
                }
                putForce(cells, cx + dx, cy, cz + dz, top, 0, 100);
            }
        }

        // Deep jagged cliff underside (11 deep tapering down to dramatic spires + chains + lanterns)
        paintOrganicCliffHull(cells, cx, cy, cz, 7, 11, ZoneTheme.SAKURA_ISLES, pal, 0, seed);

        // Grand Double-Tiered Japanese Torii Gate aligned orthogonal to Step 1 so player runs directly through it
        boolean toriiAlongX = nextStep == null || Math.abs(nextStep.z() - cz) >= Math.abs(nextStep.x() - cx);
        paintDoubleToriiGate(cells, protectedHeadroom, cx, cy, cz, toriiAlongX, 0);

        // Twin curved giant multi-tier Sakura blossom trees flanking the rear corners
        paintSculptedGiantTree(cells, protectedHeadroom, cx - 5, cy + 1, cz - 5, -1, -1, 8, ZoneTheme.SAKURA_ISLES, 0, seed);
        paintSculptedGiantTree(cells, protectedHeadroom, cx + 5, cy + 1, cz + 5, 1, 1, 7, ZoneTheme.SAKURA_ISLES, 0, seed + 17);

        // Japanese Zen outer-rim bamboo clusters, flowering azaleas, pink petals & stone lantern posts
        int[][] gardenSpots = {{-6, 2}, {6, -2}, {-6, -2}, {6, 2}, {-2, -6}, {2, -6}, {-2, 6}, {2, 6}};
        for (int g = 0; g < gardenSpots.length; g++) {
            int gx = cx + gardenSpots[g][0];
            int gz = cz + gardenSpots[g][1];
            if (g % 4 == 0) {
                putSafe(cells, protectedHeadroom, gx, cy + 1, gz, "minecraft:stone_brick_wall", 0, 60);
                putSafe(cells, protectedHeadroom, gx, cy + 2, gz, "minecraft:ochre_froglight", 0, 60);
                putSafe(cells, protectedHeadroom, gx, cy + 3, gz, "minecraft:cherry_slab[type=top]", 0, 60);
            } else if (g % 2 == 1) {
                placeBambooStalk(cells, protectedHeadroom, gx, cy + 1, gz, 3 + (g & 1), 0);
            } else {
                placeGroundPlant(cells, protectedHeadroom, gx, cy + 1, gz, "minecraft:pink_petals", 0);
            }
        }
    }

    private static void paintFinishCathedral(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            long seed
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        int wave = node.index();
        // 15x15 Star-Mosaic Celestial Triumph Citadel
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -7; dz <= 7; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 7.35) continue;
                int cheb = Math.max(Math.abs(dx), Math.abs(dz));
                String top;
                if (cheb <= 1) {
                    top = (dx == 0 && dz == 0) ? "minecraft:gold_block" : "minecraft:diamond_block";
                } else if (Math.abs(dx) == Math.abs(dz) && r <= 6.2) {
                    top = "minecraft:pearlescent_froglight";
                } else if (r > 6.0) {
                    top = "minecraft:amethyst_block";
                } else if (((dx + dz) & 1) == 0) {
                    top = "minecraft:purpur_block";
                } else {
                    top = "minecraft:end_stone_bricks";
                }
                putForce(cells, cx + dx, cy, cz + dz, top, wave, 100);
            }
        }
        putForce(cells, cx, cy + 1, cz, "minecraft:light_weighted_pressure_plate", wave, 125);
        paintOrganicCliffHull(cells, cx, cy, cz, 7, 12, ZoneTheme.CELESTIAL_CITADEL, pal, wave, seed);

        // 4 Towering 12-block corner crystal spires + soaring cathedral ribs + overhead golden halo ring
        for (int[] c : new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
            int px = cx + c[0];
            int pz = cz + c[1];
            putSafe(cells, protectedHeadroom, px, cy + 1, pz, "minecraft:crying_obsidian", wave, 66);
            putSafe(cells, protectedHeadroom, px, cy + 2, pz, "minecraft:amethyst_block", wave, 66);
            for (int h = 3; h <= 7; h++) {
                putSafe(cells, protectedHeadroom, px, cy + h, pz, (h % 2 == 0) ? "minecraft:purpur_pillar" : "minecraft:amethyst_block", wave, 66);
            }
            putSafe(cells, protectedHeadroom, px, cy + 8, pz, "minecraft:pearlescent_froglight", wave, 66);
            putSafe(cells, protectedHeadroom, px, cy + 9, pz, "minecraft:diamond_block", wave, 66);
            putSafe(cells, protectedHeadroom, px, cy + 10, pz, "minecraft:purple_stained_glass", wave, 66);
            putSafe(cells, protectedHeadroom, px, cy + 11, pz, "minecraft:amethyst_cluster[facing=up]", wave, 66);
            putSafe(cells, protectedHeadroom, px, cy + 12, pz, "minecraft:end_rod[facing=up]", wave, 66);
        }

        // Vaulted soaring ribs converging toward center crown at Y+10..12
        for (int t = 1; t <= 4; t++) {
            int r = 5 - t;
            int ry = cy + 6 + t;
            for (int[] dir : new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) {
                putSafe(cells, protectedHeadroom, cx + dir[0] * r, ry, cz + dir[1] * r,
                        (t & 1) == 0 ? "minecraft:amethyst_block" : "minecraft:purple_stained_glass", wave, 64);
            }
        }
        // Overhead Floating Golden Triumph Halo at Y+12..14
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int m = Math.abs(dx) + Math.abs(dz);
                if (m == 2 || m == 3) {
                    putSafe(cells, protectedHeadroom, cx + dx, cy + 11, cz + dz,
                            (dx == 0 || dz == 0) ? "minecraft:gold_block" : "minecraft:pearlescent_froglight", wave, 68);
                }
            }
        }
        putSafe(cells, protectedHeadroom, cx, cy + 12, cz, "minecraft:diamond_block", wave, 70);
        putSafe(cells, protectedHeadroom, cx, cy + 13, cz, "minecraft:amethyst_cluster[facing=up]", wave, 70);
        putSafe(cells, protectedHeadroom, cx, cy + 14, cz, "minecraft:end_rod[facing=up]", wave, 70);
    }

    private static void paintCheckpointSanctuary(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            List<HypeConfig.Pos3> waterfallSources,
            StepNode node,
            ZonePalette pal,
            int wave,
            long seed,
            Random rng
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        // 9x9 octagonal monument plaza (halfRadius = 4)
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 4.4) continue;
                String top;
                if (dx == 0 && dz == 0) {
                    top = pal.lightBlock();
                } else if (r <= 1.5) {
                    top = pal.ornamentTop();
                } else if (r > 3.3) {
                    top = pal.collarTrim();
                } else if (((dx + dz) & 1) == 0) {
                    top = pal.deckPrimary();
                } else {
                    top = pal.deckAccent();
                }
                putForce(cells, cx + dx, cy, cz + dz, top, wave, 100);
            }
        }
        putForce(cells, cx, cy + 1, cz, "minecraft:light_weighted_pressure_plate", wave, 125);
        paintOrganicCliffHull(cells, cx, cy, cz, 4, 9, node.zone(), pal, wave, seed);

        boolean archAlongX = Math.abs(node.dirDz()) >= Math.abs(node.dirDx());
        switch (node.zone()) {
            case QUARTZ_WATERFALL -> {
                // Tiered Marble Aqueduct Colonnade + Twin Cascading Waterfalls
                paintAqueductArchway(cells, protectedHeadroom, cx, cy, cz, archAlongX, wave, pal);
                paintEdgeWaterfall(cells, protectedHeadroom, waterfallSources, cx, cy, cz, archAlongX ? 4 : 0, archAlongX ? 0 : 4, pal, wave);
                paintEdgeWaterfall(cells, protectedHeadroom, waterfallSources, cx, cy, cz, archAlongX ? -4 : 0, archAlongX ? 0 : -4, pal, wave);
            }
            case EMERALD_CANOPY -> {
                // Twin Giant Living Emerald Canopy Trees leaning outward + cascading spring waterfall
                paintSculptedGiantTree(cells, protectedHeadroom, cx - 4, cy + 1, cz - 4, -1, -1, 7, ZoneTheme.EMERALD_CANOPY, wave, seed + wave);
                paintSculptedGiantTree(cells, protectedHeadroom, cx + 4, cy + 1, cz + 4, 1, 1, 7, ZoneTheme.EMERALD_CANOPY, wave, seed + wave + 31);
                paintEdgeWaterfall(cells, protectedHeadroom, waterfallSources, cx, cy, cz, archAlongX ? 4 : 0, archAlongX ? 0 : 4, pal, wave);
            }
            case CELESTIAL_CITADEL -> {
                // Monumental Cosmic Amethyst Portal Ring soaring over Y+6..11
                paintCosmicPortalRing(cells, protectedHeadroom, cx, cy, cz, archAlongX, wave);
            }
            case SAKURA_ISLES -> {
                paintDoubleToriiGate(cells, protectedHeadroom, cx, cy, cz, archAlongX, wave);
                paintSculptedGiantTree(cells, protectedHeadroom, cx - 4, cy + 1, cz - 4, -1, -1, 6, ZoneTheme.SAKURA_ISLES, wave, seed + wave);
            }
        }
    }

    private static void paintScenicIsland(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            List<HypeConfig.Pos3> waterfallSources,
            StepNode node,
            ZonePalette pal,
            int wave,
            long seed,
            Random rng,
            boolean isSlimeLanding
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        // 5x5 rounded sculpted biome floating island (halfRadius = 2)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > 2.55) continue;
                int h = coordHash(cx + dx, cy, cz + dz, seed);
                String top;
                if (dx == 0 && dz == 0) {
                    top = pal.lightBlock();
                } else if (r > 2.0) {
                    top = pal.collarTrim();
                } else if ((h & 3) == 0) {
                    top = pal.deckAccent();
                } else {
                    top = pal.deckPrimary();
                }
                putForce(cells, cx + dx, cy, cz + dz, top, wave, 98);
            }
        }
        paintOrganicCliffHull(cells, cx, cy, cz, 2, 7, node.zone(), pal, wave, seed);

        // Keep slime landing pads 100% obstacle-free on top; otherwise place outer side accent perpendicular to travel
        int[] card = snapCardinal(node.dirDx(), node.dirDz());
        int perpX = -card[1];
        int perpZ = card[0];
        if (!isSlimeLanding) {
            int side = (node.index() & 1) == 0 ? 1 : -1;
            int rx = cx + perpX * side * 2;
            int rz = cz + perpZ * side * 2;
            int ox = cx - perpX * side * 2;
            int oz = cz - perpZ * side * 2;
            switch (node.zone()) {
                case SAKURA_ISLES -> {
                    if (node.index() % 2 != 0) {
                        placeGroundPlant(cells, protectedHeadroom, rx, cy + 1, rz, "minecraft:pink_petals", wave);
                        placeBambooStalk(cells, protectedHeadroom, ox, cy + 1, oz, 3, wave);
                    }
                }
                case QUARTZ_WATERFALL -> {
                    if (node.index() % 2 == 0) {
                        paintEdgeWaterfall(cells, protectedHeadroom, waterfallSources, cx, cy, cz, perpX * side * 2, perpZ * side * 2, pal, wave);
                    }
                    putSafe(cells, protectedHeadroom, ox, cy + 1, oz, "minecraft:quartz_pillar", wave, 58);
                    putSafe(cells, protectedHeadroom, ox, cy + 2, oz, "minecraft:quartz_pillar", wave, 58);
                    putSafe(cells, protectedHeadroom, ox, cy + 3, oz, "minecraft:sea_lantern", wave, 58);
                    putSafe(cells, protectedHeadroom, ox, cy + 4, oz, "minecraft:smooth_quartz_slab[type=top]", wave, 58);
                }
                case EMERALD_CANOPY -> {
                    if (node.index() % 2 != 0) {
                        placeGroundPlant(cells, protectedHeadroom, rx, cy + 1, rz, "minecraft:flowering_azalea", wave);
                    }
                    putSafe(cells, protectedHeadroom, ox, cy - 1, oz, "minecraft:moss_block", wave, 52);
                    putSafe(cells, protectedHeadroom, ox, cy - 2, oz, "minecraft:azalea_leaves[persistent=true]", wave, 52);
                    putSafe(cells, protectedHeadroom, ox, cy - 3, oz, "minecraft:lantern[hanging=true]", wave, 52);
                }
                case CELESTIAL_CITADEL -> {
                    putSafe(cells, protectedHeadroom, rx, cy + 1, rz, "minecraft:amethyst_block", wave, 60);
                    putSafe(cells, protectedHeadroom, rx, cy + 2, rz, "minecraft:purple_stained_glass", wave, 60);
                    putSafe(cells, protectedHeadroom, rx, cy + 3, rz, "minecraft:pearlescent_froglight", wave, 60);
                    putSafe(cells, protectedHeadroom, rx, cy + 4, rz, "minecraft:amethyst_cluster[facing=up]", wave, 60);
                }
            }
        }
    }

    private static void paintGrandTerrace(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            int wave,
            long seed
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        // Crisp 3x3 chamfered parkour pedestal (halfRadius = 1) + dramatic tapered cliff spire underneath
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean center = (dx == 0 && dz == 0);
                boolean corner = (Math.abs(dx) == 1 && Math.abs(dz) == 1);
                String top = center ? pal.lightBlock() : (corner ? pal.collarTrim() : pal.deckPrimary());
                putForce(cells, cx + dx, cy, cz + dz, top, wave, 96);
            }
        }
        paintOrganicCliffHull(cells, cx, cy, cz, 1, 6, node.zone(), pal, wave, seed);
    }

    private static void paintSuspensionBridge(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            int wave
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        int[] card = snapCardinal(node.dirDx(), node.dirDz());
        boolean alongX = Math.abs(card[0]) >= Math.abs(card[1]);

        // 5-long x 3-wide suspension skybridge with tall exterior pylons & overhead chain catenary
        for (int along = -2; along <= 2; along++) {
            for (int side = -1; side <= 1; side++) {
                int bx = cx + (alongX ? along : side);
                int bz = cz + (alongX ? side : along);
                String spec = (side == 0 && Math.abs(along) % 2 == 0) ? pal.deckAccent()
                        : (Math.abs(along) == 2 ? pal.collarTrim() : pal.bridgePlank());
                putForce(cells, bx, cy, bz, spec, wave, 96);
            }
            for (int s : new int[]{-2, 2}) {
                int sx = cx + (alongX ? along : s);
                int sz = cz + (alongX ? s : along);
                if (Math.abs(along) == 2) {
                    int hTop = 5;
                    for (int dy = 0; dy <= hTop; dy++) {
                        putSafe(cells, protectedHeadroom, sx, cy + dy, sz,
                                (dy == hTop) ? pal.lightBlock() : (dy == 0 ? pal.collarTrim() : pal.hullWall()), wave, 58);
                    }
                    putSafe(cells, protectedHeadroom, sx, cy - 1, sz, "minecraft:chain", wave, 58);
                    putSafe(cells, protectedHeadroom, sx, cy - 2, sz, pal.hangingFixture(), wave, 58);
                } else {
                    int cableY = cy + 4 + (Math.abs(along) == 1 ? 1 : 0);
                    putSafe(cells, protectedHeadroom, sx, cableY, sz, "minecraft:chain", wave, 56);
                }
            }
        }
        // Overhead truss beam at center (Y+6 clear of player)
        for (int s = -2; s <= 2; s++) {
            int tx = cx + (alongX ? 0 : s);
            int tz = cz + (alongX ? s : 0);
            putSafe(cells, protectedHeadroom, tx, cy + 6, tz, pal.deckSlabTop(), wave, 58);
        }
        putForce(cells, cx, cy - 1, cz, pal.hullRockA(), wave, 75);
        putForce(cells, cx, cy - 2, cz, pal.hullWall(), wave, 75);
        putForce(cells, cx, cy - 3, cz, pal.hangingFixture(), wave, 75);
    }

    private static void paintSlimeLaunchPad(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            StepNode nextNode,
            ZonePalette pal,
            int wave,
            long seed
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        // 5x5 Alchemical Launch Pad: centered 3x3 slime_block + flush emerald/gold frame (zero above-deck pillars to obstruct launch!)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean inner = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                String top = inner ? "minecraft:slime_block"
                        : (corner ? "minecraft:gold_block" : "minecraft:emerald_block");
                putForce(cells, cx + dx, cy, cz + dz, top, wave, 105);
            }
        }
        // Flush directional beacon pointing straight toward the next landing pad
        if (nextNode != null) {
            int[] aim = snapCardinal(nextNode.x() - cx, nextNode.z() - cz);
            putForce(cells, cx + aim[0] * 2, cy, cz + aim[1] * 2, "minecraft:verdant_froglight", wave, 108);
        }
        paintOrganicCliffHull(cells, cx, cy, cz, 2, 6, node.zone(), pal, wave, seed);
    }

    private static void paintIceGlideBridge(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            int wave
    ) {
        int cx = node.x(), cy = node.y(), cz = node.z();
        int[] card = snapCardinal(node.dirDx(), node.dirDz());
        boolean alongX = Math.abs(card[0]) >= Math.abs(card[1]);

        // 5-long x 3-wide glacial ice speedway flanked by sculpted frost arches
        for (int along = -2; along <= 2; along++) {
            for (int side = -1; side <= 1; side++) {
                int bx = cx + (alongX ? along : side);
                int bz = cz + (alongX ? side : along);
                String ice = (side == 0) ? "minecraft:blue_ice" : "minecraft:packed_ice";
                putForce(cells, bx, cy, bz, ice, wave, 102);
            }
            if (Math.abs(along) == 2) {
                for (int s : new int[]{-2, 2}) {
                    int ax = cx + (alongX ? along : s);
                    int az = cz + (alongX ? s : along);
                    putSafe(cells, protectedHeadroom, ax, cy + 1, az, "minecraft:packed_ice", wave, 60);
                    putSafe(cells, protectedHeadroom, ax, cy + 2, az, "minecraft:light_blue_stained_glass", wave, 60);
                    putSafe(cells, protectedHeadroom, ax, cy + 3, az, "minecraft:sea_lantern", wave, 60);
                    putSafe(cells, protectedHeadroom, ax, cy + 4, az, "minecraft:packed_ice", wave, 60);
                    putSafe(cells, protectedHeadroom, ax, cy + 5, az, "minecraft:snow_block", wave, 60);
                }
                for (int s = -1; s <= 1; s++) {
                    int rx = cx + (alongX ? along : s);
                    int rz = cz + (alongX ? s : along);
                    putSafe(cells, protectedHeadroom, rx, cy + 6, rz,
                            s == 0 ? "minecraft:sea_lantern" : "minecraft:light_blue_stained_glass", wave, 60);
                }
            }
        }
        // Icicle stalactite under-hull
        for (int along = -2; along <= 2; along += 2) {
            int ix = cx + (alongX ? along : 0);
            int iz = cz + (alongX ? 0 : along);
            putForce(cells, ix, cy - 1, iz, "minecraft:packed_ice", wave, 76);
            putForce(cells, ix, cy - 2, iz, "minecraft:light_blue_stained_glass", wave, 76);
            putForce(cells, ix, cy - 3, iz, "minecraft:end_rod[facing=down]", wave, 76);
        }
    }

    private static void paintClimbWallTower(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            int wave,
            long seed
    ) {
        int cx = node.x(), topY = node.y(), cz = node.z();
        int baseY = node.climbBaseY();
        int[] card = snapCardinal(node.dirDx(), node.dirDz());
        int stepDx = card[0];
        int stepDz = card[1];

        // Full ornate 3x3 top watchtower landing terrace & masonry body down to baseY
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                String topSpec = (dx == 0 && dz == 0) ? pal.lightBlock() : pal.deckPrimary();
                putForce(cells, cx + dx, topY, cz + dz, topSpec, wave, 102);
                for (int y = baseY - 1; y < topY; y++) {
                    boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                    String wallSpec = corner ? pal.pillar()
                            : (y == baseY + 1 ? pal.lightBlock() : pal.hullRockA());
                    putForce(cells, cx + dx, y, cz + dz, wallSpec, wave, 95);
                }
            }
        }
        paintOrganicCliffHull(cells, cx, baseY - 1, cz, 2, 5, node.zone(), pal, wave, seed);

        // Incoming 3x3 sculpted lower entry terrace centered 2 blocks ahead of ladder wall
        int entryCx = cx - stepDx * 2;
        int entryCz = cz - stepDz * 2;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                putForce(cells, entryCx + dx, baseY, entryCz + dz, pal.deckAccent(), wave, 100);
            }
        }
        paintOrganicCliffHull(cells, entryCx, baseY, entryCz, 1, 4, node.zone(), pal, wave, seed + 5);

        int wallX = cx - stepDx;
        int wallZ = cz - stepDz;
        int ladderX = wallX - stepDx;
        int ladderZ = wallZ - stepDz;
        String ladderSpec = "minecraft:ladder[facing=" + ladderFacingForTravelDir(stepDx, stepDz) + "]";

        for (int y = baseY; y <= topY; y++) {
            putForce(cells, wallX, y, wallZ, y == topY ? pal.ornamentTop() : pal.pillar(), wave, 110);
            if (y > baseY) {
                putForce(cells, ladderX, y, ladderZ, ladderSpec, wave, 118);
            }
        }
        // Far outer parapet beacons on top corners outside headroom
        int sideX = stepDz != 0 ? 2 : 0;
        int sideZ = stepDx != 0 ? 2 : 0;
        for (int s : new int[]{-1, 1}) {
            putSafe(cells, protectedHeadroom, cx + s * sideX, topY, cz + s * sideZ, pal.collarTrim(), wave, 60);
            putSafe(cells, protectedHeadroom, cx + s * sideX, topY + 1, cz + s * sideZ, pal.hullWall(), wave, 60);
            putSafe(cells, protectedHeadroom, cx + s * sideX, topY + 2, cz + s * sideZ, "minecraft:end_rod[facing=up]", wave, 60);
        }
    }

    private static String ladderFacingForTravelDir(int stepDx, int stepDz) {
        if (stepDx > 0) return "west";
        if (stepDx < 0) return "east";
        if (stepDz > 0) return "north";
        return "south";
    }

    // =========================================================================
    //  ORGANIC CLIFFS, GIANT TREES, TEMPLES, PAGODAS, PORTALS & SKY PANORAMA
    // =========================================================================

    private static void paintOrganicCliffHull(
            Map<Long, CellValue> cells,
            int cx,
            int cy,
            int cz,
            int radius,
            int maxDepth,
            ZoneTheme zone,
            ZonePalette pal,
            int wave,
            long seed
    ) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double dist = Math.hypot(dx, dz);
                if (dist > radius + 0.55) continue;

                int noise = Math.abs(coordHash(cx + dx, cy, cz + dz, seed)) % 4;
                double norm = 1.0 - (dist / Math.max(1.0, radius + 0.55));
                int colDepth = Math.max(1, (int) Math.round(maxDepth * Math.pow(norm, 0.78)) - (noise % 2));
                if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    colDepth = Math.max(colDepth, maxDepth - 1);
                }

                for (int layer = 1; layer <= colDepth; layer++) {
                    int y = cy - layer;
                    String block;
                    if (zone == ZoneTheme.QUARTZ_WATERFALL && layer <= 2 && ((Math.abs(dx) == radius && dz == 0) || (Math.abs(dz) == radius && dx == 0))) {
                        block = "minecraft:quartz_pillar";
                    } else if (zone == ZoneTheme.CELESTIAL_CITADEL && layer >= colDepth - 1 && (noise & 1) == 0) {
                        block = (layer == colDepth) ? "minecraft:amethyst_cluster[facing=down]" : "minecraft:amethyst_block";
                    } else if (layer == 1) {
                        block = pal.hullSubSoil();
                    } else if (layer <= maxDepth / 2) {
                        block = ((coordHash(cx + dx, y, cz + dz, seed) & 1) == 0) ? pal.hullRockA() : pal.hullRockB();
                    } else {
                        block = pal.hullDeep();
                    }
                    putForce(cells, cx + dx, y, cz + dz, block, wave, 70);
                }

                // Hanging underside stalactites, glowing lanterns, roots & crystal spikes
                if (dist <= radius * 0.65 && (coordHash(dx, cy, dz, seed ^ 0x55AA) % 5 == 0)) {
                    int tipY = cy - colDepth;
                    putForce(cells, cx + dx, tipY - 1, cz + dz, pal.hullWall(), wave, 68);
                    putForce(cells, cx + dx, tipY - 2, cz + dz, "minecraft:chain", wave, 68);
                    putForce(cells, cx + dx, tipY - 3, cz + dz, pal.hangingFixture(), wave, 68);
                }
            }
        }
        // Central deep spire tip
        int spireBase = cy - maxDepth;
        putForce(cells, cx, spireBase, cz, pal.hullDeep(), wave, 72);
        putForce(cells, cx, spireBase - 1, cz, pal.lightBlock(), wave, 72);
        putForce(cells, cx, spireBase - 2, cz, "minecraft:chain", wave, 72);
        putForce(cells, cx, spireBase - 3, cz, pal.hangingFixture(), wave, 72);
    }

    private static void paintFloatingTreeOutcrop(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            List<StepNode> steps,
            List<int[]> decorFootprints,
            int tx,
            int deckY,
            int tz,
            int leanX,
            int leanZ,
            int height,
            ZoneTheme zone,
            ZonePalette pal,
            int wave,
            long seed
    ) {
        int rad = 4;
        for (StepNode s : steps) {
            if (Math.hypot(tx - s.x(), tz - s.z()) < s.halfRadius() + rad + 2.5 && Math.abs(deckY - s.y()) < 10) {
                return;
            }
        }
        for (int[] f : decorFootprints) {
            if (Math.hypot(tx - f[0], tz - f[2]) < rad + f[3] + 3 && Math.abs(deckY - f[1]) < 14) {
                return;
            }
        }
        Map<Long, CellValue> staging = new LinkedHashMap<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                putForce(staging, tx + dx, deckY, tz + dz, "minecraft:moss_block", wave, 58);
            }
        }
        paintOrganicCliffHull(staging, tx, deckY, tz, 1, 4, zone, pal, wave, seed);
        stageSculptedGiantTree(staging, tx, deckY + 1, tz, leanX, leanZ, height, zone, wave, seed);
        if (tryCommitIntact(cells, protectedHeadroom, staging)) {
            decorFootprints.add(new int[]{tx, deckY, tz, rad});
        }
    }

    private static void paintSculptedGiantTree(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int tx,
            int baseY,
            int tz,
            int leanX,
            int leanZ,
            int height,
            ZoneTheme zone,
            int wave,
            long seed
    ) {
        Map<Long, CellValue> staging = new LinkedHashMap<>();
        stageSculptedGiantTree(staging, tx, baseY, tz, leanX, leanZ, height, zone, wave, seed);
        tryCommitIntact(cells, protectedHeadroom, staging);
    }

    private static void stageSculptedGiantTree(
            Map<Long, CellValue> staging,
            int tx,
            int baseY,
            int tz,
            int leanX,
            int leanZ,
            int height,
            ZoneTheme zone,
            int wave,
            long seed
    ) {
        String log = zone == ZoneTheme.SAKURA_ISLES ? "minecraft:cherry_log" : "minecraft:oak_log";
        String bark = zone == ZoneTheme.SAKURA_ISLES ? "minecraft:stripped_cherry_log" : "minecraft:oak_log";
        String leafA = zone == ZoneTheme.SAKURA_ISLES
                ? "minecraft:cherry_leaves[persistent=true]"
                : "minecraft:azalea_leaves[persistent=true]";
        String leafB = zone == ZoneTheme.SAKURA_ISLES
                ? "minecraft:pink_stained_glass"
                : "minecraft:flowering_azalea_leaves[persistent=true]";

        // Ground root mound
        putKey(staging, packPos(tx, baseY - 1, tz), "minecraft:moss_block", wave, 58);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            putKey(staging, packPos(tx + d[0], baseY, tz + d[1]), bark, wave, 52);
        }

        // Curved ascending trunk
        int curX = tx;
        int curZ = tz;
        for (int dy = 0; dy < height; dy++) {
            if (dy == height / 2) {
                curX += Integer.signum(leanX);
            }
            if (dy == (height * 3) / 4) {
                curZ += Integer.signum(leanZ);
            }
            putKey(staging, packPos(curX, baseY + dy, curZ), dy % 3 == 0 ? bark : log, wave, 54);
        }

        // Primary billowing crown + offset secondary branch canopy for natural asymmetry
        int crownY = baseY + height - 1;
        stageTreeCanopyCluster(staging, curX, crownY, curZ, 3, leafA, leafB, wave, seed);
        stageTreeCanopyCluster(staging, curX - leanX * 2, crownY - 1, curZ - leanZ * 2, 2, leafA, leafB, wave, seed + 9);

        // Glowing warm lantern hanging delicately beneath canopy
        putKey(staging, packPos(curX + 1, crownY - 2, curZ), "minecraft:chain", wave, 44);
        putKey(staging, packPos(curX + 1, crownY - 3, curZ), "minecraft:lantern[hanging=true]", wave, 44);
    }

    private static void stageTreeCanopyCluster(
            Map<Long, CellValue> staging,
            int cx,
            int cy,
            int cz,
            int maxR,
            String leafPrimary,
            String leafAccent,
            int wave,
            long seed
    ) {
        for (int dy = -1; dy <= 2; dy++) {
            int rad = dy == 2 ? Math.max(1, maxR - 2) : (dy == -1 ? maxR - 1 : maxR);
            for (int dx = -rad; dx <= rad; dx++) {
                for (int dz = -rad; dz <= rad; dz++) {
                    double d = Math.hypot(dx, dz);
                    if (d > rad + 0.35) continue;
                    int h = coordHash(cx + dx, cy + dy, cz + dz, seed);
                    if (d > rad - 0.3 && (h & 3) == 0) continue;
                    String mat = ((h & 7) == 0) ? leafAccent : leafPrimary;
                    putKey(staging, packPos(cx + dx, cy + dy, cz + dz), mat, wave, 46);
                }
            }
        }
        // Soft inner glow inside big canopy
        if (maxR >= 3) {
            putKey(staging, packPos(cx, cy, cz), "minecraft:shroomlight", wave, 48);
        }
    }

    private static void paintDoubleToriiGate(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int cx,
            int cy,
            int cz,
            boolean alongX,
            int wave
    ) {
        // Two monumental crimson columns outside central path, soaring 8 high with sweeping eaves
        for (int s : new int[]{-4, 4}) {
            int px = alongX ? cx + s : cx;
            int pz = alongX ? cz : cz + s;
            putSafe(cells, protectedHeadroom, px, cy + 1, pz, "minecraft:polished_deepslate", wave, 64);
            for (int dy = 2; dy <= 7; dy++) {
                putSafe(cells, protectedHeadroom, px, cy + dy, pz, "minecraft:red_nether_bricks", wave, 64);
            }
            putSafe(cells, protectedHeadroom, px, cy + 8, pz, "minecraft:polished_blackstone", wave, 64);
        }
        // Lower lintel beam at Y+6, upper sweeping roof beam at Y+8..9
        for (int t = -5; t <= 5; t++) {
            int lx = alongX ? cx + t : cx;
            int lz = alongX ? cz : cz + t;
            if (Math.abs(t) <= 4) {
                putSafe(cells, protectedHeadroom, lx, cy + 6, lz, "minecraft:crimson_planks", wave, 63);
            }
            int roofY = Math.abs(t) == 5 ? cy + 9 : cy + 8;
            putSafe(cells, protectedHeadroom, lx, roofY, lz,
                    Math.abs(t) == 5 ? "minecraft:polished_blackstone_slab[type=bottom]" : "minecraft:polished_blackstone", wave, 64);
        }
        putSafe(cells, protectedHeadroom, cx, cy + 7, cz, "minecraft:gold_block", wave, 66);
        putSafe(cells, protectedHeadroom, cx, cy + 9, cz, "minecraft:ochre_froglight", wave, 66);
        for (int s : new int[]{-2, 2}) {
            int lx = alongX ? cx + s : cx;
            int lz = alongX ? cz : cz + s;
            putSafe(cells, protectedHeadroom, lx, cy + 5, lz, "minecraft:lantern[hanging=true]", wave, 62);
        }
    }

    private static void paintAqueductArchway(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int cx,
            int cy,
            int cz,
            boolean alongX,
            int wave,
            ZonePalette pal
    ) {
        for (int s : new int[]{-4, 4}) {
            int px = alongX ? cx + s : cx;
            int pz = alongX ? cz : cz + s;
            putSafe(cells, protectedHeadroom, px, cy + 1, pz, "minecraft:polished_deepslate", wave, 64);
            for (int dy = 2; dy <= 6; dy++) {
                putSafe(cells, protectedHeadroom, px, cy + dy, pz, "minecraft:quartz_pillar", wave, 64);
            }
            putSafe(cells, protectedHeadroom, px, cy + 7, pz, "minecraft:gold_block", wave, 64);
        }
        for (int t = -4; t <= 4; t++) {
            int archY = cy + 6 + (Math.abs(t) <= 1 ? 1 : 0);
            int ax = alongX ? cx + t : cx;
            int az = alongX ? cz : cz + t;
            putSafe(cells, protectedHeadroom, ax, archY, az, pal.deckPrimary(), wave, 63);
            putSafe(cells, protectedHeadroom, ax, archY + 1, az, "minecraft:smooth_quartz_slab[type=top]", wave, 63);
        }
        putSafe(cells, protectedHeadroom, cx, cy + 8, cz, "minecraft:sea_lantern", wave, 65);
    }

    private static void paintCosmicPortalRing(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int cx,
            int cy,
            int cz,
            boolean alongX,
            int wave
    ) {
        // Vertical 10-block circular portal ring soaring high above Y+6..11
        int centerRingY = cy + 6;
        for (int u = -5; u <= 5; u++) {
            for (int v = 0; v <= 5; v++) {
                double d = Math.hypot(u, v);
                if (d < 4.2 || d > 5.3) continue;
                int rx = alongX ? cx + u : cx;
                int rz = alongX ? cz : cz + u;
                int ry = centerRingY + v;
                String mat = ((u + v) & 1) == 0 ? "minecraft:amethyst_block" : "minecraft:crying_obsidian";
                if (Math.abs(u) <= 1 && v >= 4) mat = "minecraft:pearlescent_froglight";
                putSafe(cells, protectedHeadroom, rx, ry, rz, mat, wave, 64);
            }
        }
        for (int s : new int[]{-4, 4}) {
            int px = alongX ? cx + s : cx;
            int pz = alongX ? cz : cz + s;
            for (int dy = 1; dy <= 5; dy++) {
                putSafe(cells, protectedHeadroom, px, cy + dy, pz,
                        dy == 3 ? "minecraft:purple_stained_glass" : "minecraft:crying_obsidian", wave, 64);
            }
        }
        putSafe(cells, protectedHeadroom, cx, centerRingY + 6, cz, "minecraft:amethyst_cluster[facing=up]", wave, 66);
    }

    private static void paintOverheadSkyHoop(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            StepNode node,
            ZonePalette pal,
            int wave
    ) {
        Map<Long, CellValue> staging = new LinkedHashMap<>();
        int cx = node.x(), cy = node.y(), cz = node.z();
        boolean alongX = Math.abs(node.dirDz()) >= Math.abs(node.dirDx());
        int arcBase = cy + 6;
        for (int u = -5; u <= 5; u++) {
            for (int v = 0; v <= 5; v++) {
                double d = Math.hypot(u, v);
                if (d < 4.3 || d > 5.25) continue;
                int rx = alongX ? cx + u : cx;
                int rz = alongX ? cz : cz + u;
                int ry = arcBase + v;
                String spec = switch (node.zone()) {
                    case SAKURA_ISLES -> v >= 4 ? "minecraft:red_nether_bricks" : "minecraft:cherry_planks";
                    case QUARTZ_WATERFALL -> v >= 4 ? "minecraft:gold_block" : "minecraft:quartz_pillar";
                    case EMERALD_CANOPY -> v >= 4 ? "minecraft:flowering_azalea_leaves[persistent=true]" : "minecraft:azalea_leaves[persistent=true]";
                    case CELESTIAL_CITADEL -> ((u + v) & 1) == 0 ? "minecraft:amethyst_block" : "minecraft:magenta_stained_glass";
                };
                putKey(staging, packPos(rx, ry, rz), spec, wave, 56);
            }
        }
        putKey(staging, packPos(cx, arcBase + 6, cz), pal.lightBlock(), wave, 58);
        tryCommitIntact(cells, protectedHeadroom, staging);
    }

    private static void paintEdgeWaterfall(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            List<HypeConfig.Pos3> waterfallSources,
            int cx,
            int cy,
            int cz,
            int offX,
            int offZ,
            ZonePalette pal,
            int wave
    ) {
        int bx = cx + offX;
        int bz = cz + offZ;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                putSafe(cells, protectedHeadroom, bx + ox, cy, bz + oz, pal.hullRockA(), wave, 56);
            }
        }
        putSafe(cells, protectedHeadroom, bx, cy, bz, "minecraft:sea_lantern", wave, 57);
        int waterX = bx + Integer.signum(offX);
        int waterZ = bz + Integer.signum(offZ);
        if (protectedHeadroom.contains(packPos(waterX, cy, waterZ))) return;
        putKey(cells, packPos(waterX, cy, waterZ), "minecraft:water", wave, 59);
        waterfallSources.add(new HypeConfig.Pos3(waterX, cy, waterZ));
    }

    private static void paintBackgroundPanorama(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            List<HypeConfig.Pos3> waterfallSources,
            List<StepNode> steps,
            List<int[]> decorFootprints,
            StepNode node,
            ZonePalette pal,
            int sideSign,
            int wave,
            long seed,
            Random rng
    ) {
        double len = Math.hypot(node.dirDx(), node.dirDz());
        if (len < 0.1) len = 1.0;
        double px = -node.dirDz() / len;
        double pz = node.dirDx() / len;
        int baseDist = 18 + rng.nextInt(10);
        int by = node.y() + 1 + rng.nextInt(8);
        int rad = 4 + (node.index() % 2); // 9x9 to 11x11 giant floating mountain terrace

        int bx = 0;
        int bz = 0;
        boolean foundClearSpot = false;
        for (int distOff : new int[]{0, 7}) {
            int candX = (int) Math.round(node.x() + px * (baseDist + distOff) * sideSign);
            int candZ = (int) Math.round(node.z() + pz * (baseDist + distOff) * sideSign);
            boolean clear = true;
            for (int k = 0; k < steps.size(); k++) {
                StepNode other = steps.get(k);
                if (Math.hypot(candX - other.x(), candZ - other.z()) < other.halfRadius() + rad + 6.5
                        && Math.abs(by - other.y()) < 14) {
                    clear = false;
                    break;
                }
                if (k + 1 < steps.size()) {
                    StepNode next = steps.get(k + 1);
                    double mx = (other.x() + next.x()) * 0.5;
                    double mz = (other.z() + next.z()) * 0.5;
                    double my = (other.y() + next.y()) * 0.5;
                    if (Math.hypot(candX - mx, candZ - mz) < rad + 7.5 && Math.abs(by - my) < 14) {
                        clear = false;
                        break;
                    }
                }
            }
            if (clear) {
                for (int[] f : decorFootprints) {
                    if (Math.hypot(candX - f[0], candZ - f[2]) < rad + f[3] + 4 && Math.abs(by - f[1]) < 16) {
                        clear = false;
                        break;
                    }
                }
            }
            if (clear) {
                bx = candX;
                bz = candZ;
                foundClearSpot = true;
                break;
            }
        }
        if (!foundClearSpot) {
            return;
        }

        // Stage entire background island + monument all-or-nothing so headroom never slices pagodas, temples, trees, or crystals
        Map<Long, CellValue> staging = new LinkedHashMap<>();
        List<HypeConfig.Pos3> stagedWaterfalls = new ArrayList<>();

        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > rad + 0.45) continue;
                int h = coordHash(bx + dx, by, bz + dz, seed);
                String top = (r > rad - 0.8) ? pal.collarTrim()
                        : ((h & 3) == 0 ? pal.deckAccent() : pal.deckPrimary());
                putKey(staging, packPos(bx + dx, by, bz + dz), top, wave, 36);
            }
        }
        paintOrganicCliffHull(staging, bx, by, bz, rad, 8 + (rad - 4) * 2, node.zone(), pal, wave, seed + bx);

        switch (node.zone()) {
            case SAKURA_ISLES -> {
                if ((node.index() & 1) == 0) {
                    stageMiniJapanesePagoda(staging, bx, by + 1, bz, wave);
                } else {
                    stageSculptedGiantTree(staging, bx, by + 1, bz, sideSign, 1, 7, ZoneTheme.SAKURA_ISLES, wave, seed + bx);
                }
                stageCloudShelf(staging, bx + sideSign * 3, by - 6, bz, "minecraft:pink_stained_glass", wave);
            }
            case QUARTZ_WATERFALL -> {
                stageMiniTempleRuins(staging, bx, by + 1, bz, pal, wave);
                paintEdgeWaterfall(staging, protectedHeadroom, stagedWaterfalls, bx, by, bz, -sideSign * rad, 0, pal, wave);
                stageCloudShelf(staging, bx - sideSign * 2, by - 7, bz, "minecraft:white_stained_glass", wave);
            }
            case EMERALD_CANOPY -> {
                stageSculptedGiantTree(staging, bx, by + 1, bz, -sideSign, 1, 9, ZoneTheme.EMERALD_CANOPY, wave, seed + bx);
                paintEdgeWaterfall(staging, protectedHeadroom, stagedWaterfalls, bx, by, bz, -sideSign * rad, 0, pal, wave);
                stageCloudShelf(staging, bx + sideSign * 2, by - 6, bz, "minecraft:white_stained_glass", wave);
            }
            case CELESTIAL_CITADEL -> {
                stageCrystalNeedleCluster(staging, bx, by + 1, bz, wave);
                stageCloudShelf(staging, bx + sideSign * 3, by - 5, bz, "minecraft:purple_stained_glass", wave);
            }
        }

        if (tryCommitIntact(cells, protectedHeadroom, staging)) {
            decorFootprints.add(new int[]{bx, by, bz, rad});
            waterfallSources.addAll(stagedWaterfalls);
        }
    }

    private static void stageMiniJapanesePagoda(
            Map<Long, CellValue> staging,
            int cx,
            int baseY,
            int cz,
            int wave
    ) {
        // Tier 1 walls + sweeping roof
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                if (wall) {
                    putKey(staging, packPos(cx + dx, baseY, cz + dz),
                            corner ? "minecraft:red_nether_bricks" : "minecraft:cherry_planks", wave, 38);
                    putKey(staging, packPos(cx + dx, baseY + 1, cz + dz),
                            corner ? "minecraft:red_nether_bricks" : "minecraft:ochre_froglight", wave, 38);
                }
            }
        }
        // Sweeping eave tier 1 (7x7 slab overhang)
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                boolean outer = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                putKey(staging, packPos(cx + dx, baseY + 2, cz + dz),
                        outer ? "minecraft:red_nether_brick_slab[type=top]" : "minecraft:polished_blackstone", wave, 39);
            }
        }
        // Tier 2 smaller shrine + spire finial
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                putKey(staging, packPos(cx + dx, baseY + 3, cz + dz),
                        (Math.abs(dx) == 1 && Math.abs(dz) == 1) ? "minecraft:red_nether_bricks" : "minecraft:ochre_froglight", wave, 39);
                putKey(staging, packPos(cx + dx, baseY + 4, cz + dz), "minecraft:polished_blackstone", wave, 39);
            }
        }
        for (int d = -2; d <= 2; d++) {
            putKey(staging, packPos(cx + d, baseY + 4, cz - 2), "minecraft:polished_blackstone_slab[type=top]", wave, 39);
            putKey(staging, packPos(cx + d, baseY + 4, cz + 2), "minecraft:polished_blackstone_slab[type=top]", wave, 39);
        }
        putKey(staging, packPos(cx, baseY + 5, cz), "minecraft:gold_block", wave, 40);
        putKey(staging, packPos(cx, baseY + 6, cz), "minecraft:end_rod[facing=up]", wave, 40);
    }

    private static void stageMiniTempleRuins(
            Map<Long, CellValue> staging,
            int cx,
            int baseY,
            int cz,
            ZonePalette pal,
            int wave
    ) {
        for (int[] p : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
            int h = (p[0] > 0 && p[1] > 0) ? 3 : 5;
            for (int dy = 0; dy < h; dy++) {
                putKey(staging, packPos(cx + p[0], baseY + dy, cz + p[1]), "minecraft:quartz_pillar", wave, 38);
            }
            if (h == 5) {
                putKey(staging, packPos(cx + p[0], baseY + h, cz + p[1]), "minecraft:sea_lantern", wave, 38);
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            putKey(staging, packPos(cx + dx, baseY + 5, cz - 2), pal.deckSlabTop(), wave, 39);
        }
        putKey(staging, packPos(cx, baseY + 1, cz), "minecraft:gold_block", wave, 39);
    }

    private static void stageCrystalNeedleCluster(
            Map<Long, CellValue> staging,
            int cx,
            int baseY,
            int cz,
            int wave
    ) {
        // Central soaring crystalline spire + 2 tilted glowing shard ribs
        for (int dy = 0; dy < 9; dy++) {
            String mat = (dy < 3) ? "minecraft:crying_obsidian"
                    : (dy < 6 ? "minecraft:amethyst_block"
                    : (dy < 8 ? "minecraft:magenta_stained_glass" : "minecraft:pearlescent_froglight"));
            putKey(staging, packPos(cx, baseY + dy, cz), mat, wave, 40);
            if (dy < 5) {
                putKey(staging, packPos(cx + 1, baseY + dy, cz), "minecraft:amethyst_block", wave, 39);
                putKey(staging, packPos(cx - 1, baseY + dy, cz), "minecraft:purple_stained_glass", wave, 39);
            }
        }
        putKey(staging, packPos(cx, baseY + 9, cz), "minecraft:amethyst_cluster[facing=up]", wave, 41);
        for (int[] off : new int[][]{{2, 1}, {-2, -1}}) {
            for (int dy = 0; dy < 5; dy++) {
                putKey(staging, packPos(cx + off[0] + (dy / 2) * Integer.signum(off[0]), baseY + dy, cz + off[1]),
                        dy == 4 ? "minecraft:amethyst_cluster[facing=up]" : "minecraft:amethyst_block", wave, 39);
            }
        }
    }

    private static void stageCloudShelf(
            Map<Long, CellValue> staging,
            int cx,
            int cy,
            int cz,
            String tintGlass,
            int wave
    ) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 3 && Math.abs(dz) >= 1) continue;
                int dy = (Math.abs(dx) <= 1 && dz == 0) ? 1 : 0;
                putKey(staging, packPos(cx + dx, cy + dy, cz + dz),
                        ((dx + dz) & 1) == 0 ? tintGlass : "minecraft:snow_block", wave, 26);
                if (dy == 1) {
                    putKey(staging, packPos(cx + dx, cy, cz + dz), "minecraft:snow_block", wave, 26);
                }
            }
        }
    }

    private static boolean tryCommitIntact(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            Map<Long, CellValue> staging
    ) {
        for (long k : staging.keySet()) {
            if (protectedHeadroom.contains(k) || cells.containsKey(k)) {
                return false;
            }
        }
        for (Map.Entry<Long, CellValue> e : staging.entrySet()) {
            CellValue v = e.getValue();
            putKey(cells, e.getKey(), v.spec(), v.waveOrder(), v.priority());
        }
        return true;
    }

    // =========================================================================
    //  PLANT & COORDINATE HELPERS
    // =========================================================================

    private static void placeGroundPlant(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int x,
            int y,
            int z,
            String plantSpec,
            int wave
    ) {
        if (protectedHeadroom.contains(packPos(x, y, z))) return;
        if (protectedHeadroom.contains(packPos(x, y - 1, z))) return;
        putKey(cells, packPos(x, y - 1, z), "minecraft:moss_block", wave, 112);
        putKey(cells, packPos(x, y, z), plantSpec, wave, 48);
    }

    private static void placeBambooStalk(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int x,
            int baseY,
            int z,
            int height,
            int wave
    ) {
        if (protectedHeadroom.contains(packPos(x, baseY - 1, z))) return;
        putKey(cells, packPos(x, baseY - 1, z), "minecraft:moss_block", wave, 112);
        for (int dy = 0; dy < height; dy++) {
            long k = packPos(x, baseY + dy, z);
            if (protectedHeadroom.contains(k) || cells.containsKey(k)) break;
            putKey(cells, k, "minecraft:bamboo", wave, 48);
        }
    }

    private static void sanitizePlants(Map<Long, CellValue> cells) {
        Iterator<Map.Entry<Long, CellValue>> it = cells.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, CellValue> e = it.next();
            String spec = e.getValue().spec();
            if ("minecraft:pink_petals".equals(spec)
                    || "minecraft:azalea".equals(spec)
                    || "minecraft:flowering_azalea".equals(spec)
                    || "minecraft:bamboo".equals(spec)) {
                long k = e.getKey();
                int x = unpackX(k);
                int y = unpackY(k);
                int z = unpackZ(k);
                CellValue below = cells.get(packPos(x, y - 1, z));
                if (below == null || (!"minecraft:moss_block".equals(below.spec()) && !"minecraft:bamboo".equals(below.spec()))) {
                    it.remove();
                }
            }
        }
    }

    private static int coordHash(int x, int y, int z, long seed) {
        long h = seed ^ (x * 341873128712L) ^ (y * 132897987541L) ^ (z * 42317861L);
        h ^= (h >>> 30);
        h *= 0xbf58476d1ce4e5b9L;
        h ^= (h >>> 27);
        return (int) h;
    }

    private static int[] snapCardinal(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) {
            return new int[]{dx >= 0 ? 1 : -1, 0};
        }
        return new int[]{0, dz >= 0 ? 1 : -1};
    }

    private static void putSafe(
            Map<Long, CellValue> cells,
            Set<Long> protectedHeadroom,
            int x,
            int y,
            int z,
            String spec,
            int wave,
            int priority
    ) {
        long k = packPos(x, y, z);
        if (protectedHeadroom.contains(k)) return;
        putKey(cells, k, spec, wave, priority);
    }

    private static void putForce(
            Map<Long, CellValue> cells,
            int x,
            int y,
            int z,
            String spec,
            int wave,
            int priority
    ) {
        putKey(cells, packPos(x, y, z), spec, wave, priority);
    }

    private static void putKey(Map<Long, CellValue> cells, long key, String spec, int wave, int priority) {
        CellValue existing = cells.get(key);
        if (existing == null || priority >= existing.priority()) {
            cells.put(key, new CellValue(spec, wave, priority));
        }
    }

    private static long packPos(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    private static int unpackX(long packed) {
        return (int) (packed >> 38);
    }

    private static int unpackY(long packed) {
        return (int) ((packed << 52) >> 52);
    }

    private static int unpackZ(long packed) {
        return (int) ((packed << 26) >> 38);
    }
}
