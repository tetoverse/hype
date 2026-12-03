package com.hype.game.world;

import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;

/**
 * Per-world metadata stored at <saveRoot>/hype_world.json.
 */
public class HypeWorldState {
    public GameModeType mode = GameModeType.PIT_TNT;
    public boolean initialized = false;
    public long createdAtMs = 0L;

    // Sky Parkour per-world metadata (null/0 on legacy saves -> treated safely)
    public HypeConfig.ParkourMapType parkourMapType = null;
    public long skySeed = 0L;
    public int skySteps = 0;
    public HypeConfig.SkyDifficulty skyDifficulty = null;

    // Live per-world telemetry & studio pin status (null/0 on legacy saves)
    public boolean pinned = false;
    public int pitWins = 0;
    public int pitLosses = 0;
    public int pitBestStreak = 0;
    public HypeConfig.PitStadiumTheme pitTheme = null;
    public int parkourBestTimeSec = 0;
    public int parkourCompletions = 0;

    public HypeWorldState() {}

    public HypeWorldState(GameModeType mode, boolean initialized, long createdAtMs) {
        this.mode = mode == null ? GameModeType.PIT_TNT : mode;
        this.initialized = initialized;
        this.createdAtMs = createdAtMs;
    }

    public HypeWorldState(
            GameModeType mode,
            boolean initialized,
            long createdAtMs,
            HypeConfig.ParkourMapType parkourMapType,
            long skySeed,
            int skySteps,
            HypeConfig.SkyDifficulty skyDifficulty) {
        this(mode, initialized, createdAtMs);
        this.parkourMapType = parkourMapType;
        this.skySeed = skySeed;
        this.skySteps = skySteps;
        this.skyDifficulty = skyDifficulty;
    }
}
