package com.hype;

import com.hype.config.ActionType;
import com.hype.config.DefaultProfiles;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.RuleProfile;
import com.hype.game.pit.PitArenaManager;
import com.hype.live.LiveEvent;
import com.hype.live.LiveEventType;
import com.hype.live.LiveSessionState;
import com.hype.live.QueuedAction;
import com.hype.live.RuleEngine;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PitOverhaulTest {

    @Test
    void pitClassicLockedRulesAndGuideCount() {
        RuleProfile profile = DefaultProfiles.createPitClassic();
        assertEquals(14, profile.rules.size());
        long shownInGuide = profile.rules.stream().filter(r -> r.enabled && r.showInGuide).count();
        assertEquals(6, shownInGuide, "Exactly 6 Pit rules should display in the HUD gift guide");

        RuleEngine engine = new RuleEngine();
        long t0 = 5_000_000L;

        // Free interactions
        List<QueuedAction> likes = engine.evaluate(
            new LiveEvent(LiveEventType.LIKE, "Liker", "Liker", "", "", 300, 0, "", 0, t0),
            profile, GameModeType.PIT_TNT);
        assertTrue(likes.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NORMAL && q.spec().intValue == 2));

        List<QueuedAction> follow = engine.evaluate(
            new LiveEvent(LiveEventType.FOLLOW, "Follower", "Follower", "", "", 1, 0, "", 0, t0 + 100),
            profile, GameModeType.PIT_TNT);
        assertTrue(follow.stream().anyMatch(q -> q.spec().type == ActionType.PIT_FILL_BLOCKS && q.spec().intValue == 8));

        List<QueuedAction> share = engine.evaluate(
            new LiveEvent(LiveEventType.SHARE, "Sharer", "Sharer", "", "", 1, 0, "", 0, t0 + 200),
            profile, GameModeType.PIT_TNT);
        assertTrue(share.stream().anyMatch(q -> q.spec().type == ActionType.PIT_DEFUSE_TNT));

        List<QueuedAction> join = engine.evaluate(
            new LiveEvent(LiveEventType.JOIN, "Joiner", "Joiner", "", "", 1, 0, "", 0, t0 + 300),
            profile, GameModeType.PIT_TNT);
        assertTrue(join.stream().anyMatch(q -> q.spec().type == ActionType.PIT_WELCOME_SPARK));

        List<QueuedAction> comment = engine.evaluate(
            new LiveEvent(LiveEventType.COMMENT, "Chatter", "Chatter", "", "", 1, 0, "!tnt pls", 0, t0 + 400),
            profile, GameModeType.PIT_TNT);
        assertTrue(comment.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NORMAL));

        // Gift tiers
        List<QueuedAction> rose = engine.evaluate(LiveEvent.gift("G1", "", "Rose", 1, 1), profile, GameModeType.PIT_TNT);
        assertTrue(rose.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NORMAL));

        List<QueuedAction> gg = engine.evaluate(LiveEvent.gift("G2", "", "GG", 1, 1), profile, GameModeType.PIT_TNT);
        assertTrue(gg.stream().anyMatch(q -> q.spec().type == ActionType.PIT_SHIELD && q.spec().durationSec == 8));

        List<QueuedAction> heart = engine.evaluate(LiveEvent.gift("G3", "", "Finger Heart", 1, 5), profile, GameModeType.PIT_TNT);
        assertTrue(heart.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_FAST && q.spec().intValue == 3));

        List<QueuedAction> donut = engine.evaluate(LiveEvent.gift("G4", "", "Doughnut", 1, 30), profile, GameModeType.PIT_TNT);
        assertTrue(donut.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_MEGA));

        List<QueuedAction> cluster = engine.evaluate(LiveEvent.gift("G5", "", "Hat", 1, 75), profile, GameModeType.PIT_TNT);
        assertTrue(cluster.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_CLUSTER));

        List<QueuedAction> rain = engine.evaluate(LiveEvent.gift("G6", "", "Confetti", 1, 150), profile, GameModeType.PIT_TNT);
        assertTrue(rain.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_RAIN));

        List<QueuedAction> drill = engine.evaluate(LiveEvent.gift("G7", "", "Crown", 1, 300), profile, GameModeType.PIT_TNT);
        assertTrue(drill.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_DRILL));

        List<QueuedAction> nuke = engine.evaluate(LiveEvent.gift("G8", "", "Galaxy", 1, 1000), profile, GameModeType.PIT_TNT);
        assertTrue(nuke.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NUKE));
    }

    @Test
    void stadiumThemeCycleAndDefaults() {
        assertEquals(HypeConfig.PitStadiumTheme.SAKURA_ARENA, HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS.next());
        assertEquals(HypeConfig.PitStadiumTheme.VOLCANIC_CRATER, HypeConfig.PitStadiumTheme.SAKURA_ARENA.next());
        assertEquals(HypeConfig.PitStadiumTheme.CELESTIAL_AMETHYST, HypeConfig.PitStadiumTheme.VOLCANIC_CRATER.next());
        assertEquals(HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS, HypeConfig.PitStadiumTheme.CELESTIAL_AMETHYST.next());

        HypeConfig.PitConfig pit = new HypeConfig.PitConfig();
        pit.stadiumTheme = null;
        pit.tntCluster = null;
        pit.tntDrill = null;
        pit.tntNuke = null;
        pit.shieldDurationSec = 999;
        pit.ensureDefaults();

        assertEquals(HypeConfig.PitStadiumTheme.OBSIDIAN_ESPORTS, pit.stadiumTheme);
        assertNotNull(pit.tntCluster);
        assertNotNull(pit.tntDrill);
        assertNotNull(pit.tntNuke);
        assertEquals(30, pit.shieldDurationSec);

        pit.shieldDurationSec = 1;
        pit.ensureDefaults();
        assertEquals(8, pit.shieldDurationSec);
    }

    @Test
    void studioBannerLifecycle() {
        LiveSessionState state = new LiveSessionState();
        assertNull(state.getActiveBanner());

        state.pushStudioBanner("KAZANDIN!", "WIN 1 | LOSE 0", "ZAFER", 0xFF3FA363, 3.0f);
        LiveSessionState.StudioBanner banner = state.getActiveBanner();
        assertNotNull(banner);
        assertEquals("KAZANDIN!", banner.title());
        assertEquals("ZAFER", banner.tag());

        state.clearStudioBanner();
        assertNull(state.getActiveBanner());

        state.pushStudioBanner("OVERDRIVE", "SON 30 SN", "OVERDRIVE", 0xFFC94040, 2.5f);
        assertNotNull(state.getActiveBanner());
        state.resetSessionStats();
        assertNull(state.getActiveBanner());
    }

    @Test
    void floatingPopupsAndTopRescuer() {
        PitArenaManager pit = PitArenaManager.get();
        pit.clearPopups();
        pit.resetRoundDestroyers();

        pit.pushPopup(0.5, 70.0, 0.5, "-24 BLOK!", "Ahmet", 0xFFD4A338, 1800L);
        List<PitArenaManager.FloatingPopup> popups = pit.getActivePopups();
        assertEquals(1, popups.size());
        assertEquals("-24 BLOK!", popups.get(0).mainText());
        assertEquals("Ahmet", popups.get(0).subText());

        pit.clearPopups();
        assertTrue(pit.getActivePopups().isEmpty());

        pit.recordBlocksRescued("Selin", "sim://Selin", 8);
        pit.recordBlocksRescued("Kerem", "sim://Kerem", 16);
        PitArenaManager.DestroyerScore top = pit.getTopRescuer();
        assertNotNull(top);
        assertEquals("Kerem", top.name());
        assertEquals(16, top.blocks());

        pit.resetRoundDestroyers();
        assertNull(pit.getTopRescuer());
    }

    @Test
    void noVanillaTitlePacketsInGameManagers() throws Exception {
        for (String rel : List.of(
            "src/main/java/com/hype/game/pit/PitArenaManager.java",
            "src/main/java/com/hype/game/parkour/ParkourManager.java",
            "src/main/java/com/hype/game/ActionExecutor.java"
        )) {
            Path p = Path.of(rel);
            assertTrue(Files.exists(p), "Expected source file: " + rel);
            String src = Files.readString(p);
            assertFalse(src.contains("TitleS2CPacket"), rel + " must not use vanilla TitleS2CPacket");
            assertFalse(src.contains("SubtitleS2CPacket"), rel + " must not use vanilla SubtitleS2CPacket");
            assertFalse(src.contains("TitleFadeS2CPacket"), rel + " must not use vanilla TitleFadeS2CPacket");
        }
    }

    @Test
    void clampedPitDimensionsMatchBuiltArena() {
        HypeConfig.PitConfig pit = new HypeConfig.PitConfig();
        pit.width = 99;
        pit.depth = 1;
        pit.height = 100;
        assertEquals(31, PitArenaManager.clampedWidth(pit));
        assertEquals(3, PitArenaManager.clampedDepth(pit));
        assertEquals(48, PitArenaManager.clampedHeight(pit));
    }
}
