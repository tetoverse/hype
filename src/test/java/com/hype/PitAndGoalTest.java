package com.hype;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.game.pit.PitArenaManager;
import com.hype.live.LiveService;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PitAndGoalTest {

    @Test
    void pitBoundsAndAutoRepeatingGoalsWorkCorrectly(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);
        HypeConfig cfg = cm.config();

        // Pit bounds check
        cfg.pit.arenaOrigin = new HypeConfig.Pos3(10, 60, 10);
        cfg.pit.width = 5;
        cfg.pit.depth = 5;
        cfg.pit.height = 8;
        cfg.pit.arenaBuilt = true;
        PitArenaManager pit = PitArenaManager.get();
        pit.loadFromConfig(null);

        // Interior is [11..15, 61..68, 11..15]; walls at 10 and 16
        assertTrue(pit.isInsidePitInterior(new BlockPos(11, 61, 11)));
        assertTrue(pit.isInsidePitInterior(new BlockPos(15, 68, 15)));
        assertFalse(pit.isInsidePitInterior(new BlockPos(10, 61, 11))); // wall
        assertFalse(pit.isInsidePitInterior(new BlockPos(11, 60, 11))); // floor
        assertTrue(pit.isNearArena(20, 65, 20, 24.0));
        assertFalse(pit.isNearArena(500, 65, 500, 24.0));

        // Goal auto-repeat check
        cfg.hud.goalType = HypeConfig.GoalType.LIKES;
        cfg.hud.goalTarget = 1000;
        cfg.hud.goalAutoRepeat = true;
        LiveService live = LiveService.get();
        live.getState().resetSessionStats();
        live.resetGoalCycle();

        assertEquals(1000L, live.getCurrentGoalTarget());
        live.simulateLike("Tester", 1000);
        assertEquals(2000L, live.getCurrentGoalTarget());
        live.simulateLike("Tester", 1000);
        assertEquals(3000L, live.getCurrentGoalTarget());
    }
}
