package com.hype;

import com.hype.client.hud.HypeHudRenderer;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.pit.PitArenaManager;
import com.hype.live.LiveSessionState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StudioV2Test {

    @Test
    void switchGameModeAutomaticallySyncsMatchingRuleProfile(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);

        cm.switchGameMode(GameModeType.PARKOUR);
        assertEquals(GameModeType.PARKOUR, cm.config().system.activeGameMode);
        assertEquals("parkur_kaos", cm.config().system.activeProfileId);

        cm.switchGameMode(GameModeType.PIT_TNT);
        assertEquals(GameModeType.PIT_TNT, cm.config().system.activeGameMode);
        assertEquals("tnt_cukur_klasik", cm.config().system.activeProfileId);
    }

    @Test
    void spiralParkourFallDetectorHandlesFloorTouchDropsAndVoid() {
        double startY = -11.0;

        // Spawn pad at CP 0 does not false-trigger a fall
        assertFalse(ParkourManager.shouldCountFall(-11.0, true, 0, startY, startY, -11.0, -28, 6, true));

        // Climbing at CP 0 and touching the floor far below triggers fall
        assertTrue(ParkourManager.shouldCountFall(-10.8, true, 0, startY, startY, -3.0, -28, 6, true));

        // At CP 2 (Y=15), landing back on the Spiral solid bottom floor (Y=-11) counts as a fall!
        assertTrue(ParkourManager.shouldCountFall(-11.0, true, 2, startY, 15.0, 20.0, -28, 6, true));

        // At CP 2 (Y=15), dropping >= 6 blocks onto a lower platform triggers fall
        assertTrue(ParkourManager.shouldCountFall(8.5, true, 2, startY, 15.0, 16.0, -28, 6, true));

        // Minor 2-block hop below CP while mid-air does NOT prematurely trigger fall
        assertFalse(ParkourManager.shouldCountFall(12.5, false, 2, startY, 15.0, 15.5, -28, 6, true));

        // Classic void threshold always counts
        assertTrue(ParkourManager.shouldCountFall(-29.0, false, 0, startY, startY, -11.0, -28, 6, false));
    }

    @Test
    void pitMvpDestroyerRankingAccumulatesRefreshesPodiumAndResetsRound(@TempDir Path tempDir) {
        ConfigManager.get().initCustomDir(tempDir);
        PitArenaManager pit = PitArenaManager.get();
        pit.resetRoundDestroyers();

        pit.recordBlocksDestroyed(null, "Kerem", "sim://Kerem", 35);
        pit.recordBlocksDestroyed(null, "Ahmet", "sim://Ahmet", 40);
        pit.recordBlocksDestroyed(null, "Selin", "", 18);
        pit.recordBlocksDestroyed(null, "Ahmet", "", 25); // 65 total

        List<PitArenaManager.DestroyerScore> roundTop = pit.getRoundTopDestroyers(3);
        assertEquals(3, roundTop.size());
        assertEquals("Ahmet", roundTop.get(0).name());
        assertEquals(65, roundTop.get(0).blocks());
        assertEquals("sim://Ahmet", roundTop.get(0).avatarUrl());
        assertEquals("Kerem", roundTop.get(1).name());
        assertEquals("Selin", roundTop.get(2).name());

        pit.refreshMvpPodiumFromRound(null);
        assertEquals(3, pit.getPodiumMvp().size());
        assertEquals("Ahmet", pit.getPodiumMvp().get(0).name());

        pit.resetRoundDestroyers();
        assertTrue(pit.getRoundTopDestroyers(3).isEmpty());
        // Podium snapshot stays visible through the next round until updated!
        assertEquals("Ahmet", pit.getPodiumMvp().get(0).name());
    }

    @Test
    void pitImpactAwareTntHoldsFuseInMidAirAndDetonatesOnLanding() {
        // Still airborne at tick 19 with short initial fuse 10 -> extended past impactFuseTicks
        int airFuse = PitArenaManager.computeLandingFuse(false, 78.0, 45, 19, 10, 18, false);
        assertTrue(airFuse > 18);

        // Lands on blocks with 45 ticks remaining -> shortened to impactFuseTicks (18)
        int landFuse = PitArenaManager.computeLandingFuse(true, 56.0, 45, 24, 45, 18, false);
        assertEquals(18, landFuse);

        // Once landing already triggered, countdown proceeds untouched
        int postLandFuse = PitArenaManager.computeLandingFuse(true, 56.0, 45, 28, 14, 18, true);
        assertEquals(14, postLandFuse);

        // Safety cap at age >= 120 forces fuse release even if entity never touched ground
        int capFuse = PitArenaManager.computeLandingFuse(false, 70.0, 45, 120, 60, 18, false);
        assertEquals(18, capFuse);
    }

    @Test
    void multiCardGiftAlertsStackAndFeedRetainsAvatars() {
        LiveSessionState state = new LiveSessionState();
        state.resetSessionStats();

        state.pushGiftAlert("Ali", "Rose", "1x TNT", 1, "sim://Ali", false, 5.0f, 3);
        state.pushGiftAlert("Veli", "Doughnut", "MEGA TNT", 30, "sim://Veli", false, 5.0f, 3);
        state.pushGiftAlert("Zeynep", "Galaxy", "TNT Yağmuru", 1000, "sim://Zeynep", true, 5.0f, 3);

        List<LiveSessionState.BigAlert> cards = state.getActiveAlerts(3);
        assertEquals(3, cards.size());
        assertEquals("Zeynep", cards.get(0).viewerName());
        assertTrue(cards.get(0).spotlight());
        assertEquals("Ali", cards.get(2).viewerName());

        state.pushFeed("Zeynep -> Galaxy", "sim://Zeynep", 2);
        var feed = state.getFeedSnapshot(5);
        assertEquals(1, feed.size());
        assertEquals("sim://Zeynep", feed.get(0).avatarUrl());
    }

    @Test
    void sharpAvatarDefaultResolutionAndGuideLabelSplitWork() {
        assertEquals(128, new com.hype.config.HypeConfig().pit.avatarResolution);

        String[] split = HypeHudRenderer.splitCustomGuideLabel("50+ Coin -> Buz + TNT", "50+ Coin", "Fallback");
        assertEquals("50+ Coin", split[0]);
        assertEquals("Buz + TNT", split[1]);

        String[] fallback = HypeHudRenderer.splitCustomGuideLabel("", "Rose", "1x TNT");
        assertEquals("Rose", fallback[0]);
        assertEquals("1x TNT", fallback[1]);
    }
}
