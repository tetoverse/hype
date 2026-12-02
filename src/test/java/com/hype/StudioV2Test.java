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
    void spiralParkourFallDetectorHandlesVoidRedWoolFreefallAndWaterExceptions() {
        // Walking on start pad does not false-trigger
        assertFalse(ParkourManager.shouldCountFall(-11.0, true, false, false, false, 0f, 0f, 0.0, -28, 7));

        // Minor intentional step-down (3.5 blocks) onto a solid platform stays allowed
        assertFalse(ParkourManager.shouldCountFall(42.0, true, false, false, false, 0f, 3.5f, 0.0, -28, 7));

        // Landing hard (8.2 blocks dropped) onto a lower solid spiral platform counts as a fall
        assertTrue(ParkourManager.shouldCountFall(55.0, true, false, false, false, 0f, 8.2f, 0.0, -28, 7));

        // Mid-air freefall >= threshold with NO water pool underneath triggers quick rescue without waiting 80 blocks
        assertTrue(ParkourManager.shouldCountFall(62.0, false, false, false, false, 7.5f, 7.2f, -0.8, -28, 7));

        // Mid-air drop aiming into an intentional water drop pool below waits cleanly (no false rescue)
        assertFalse(ParkourManager.shouldCountFall(54.0, false, false, true, false, 8.0f, 7.5f, -0.9, -28, 7));

        // Touching water / ladder / slime block is a safe mitigator
        assertFalse(ParkourManager.shouldCountFall(47.0, false, true, false, false, 10.0f, 9.5f, -0.1, -28, 7));

        // Bottom red-wool kill floor (even if Slow Falling cleared fallDistance) always counts
        assertTrue(ParkourManager.shouldCountFall(-23.0, true, false, false, true, 0f, 0f, 0.0, -28, 7));

        // Classic Void Y < fallY always counts
        assertTrue(ParkourManager.shouldCountFall(-29.0, false, false, false, false, 2.0f, 1.8f, -0.6, -28, 7));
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
