package com.hype.game.world;

import com.hype.config.GameModeType;

/**
 * Per-world metadata stored at <saveRoot>/hype_world.json.
 */
public class HypeWorldState {
    public GameModeType mode = GameModeType.PIT_TNT;
    public boolean initialized = false;
    public long createdAtMs = 0L;

    public HypeWorldState() {}

    public HypeWorldState(GameModeType mode, boolean initialized, long createdAtMs) {
        this.mode = mode == null ? GameModeType.PIT_TNT : mode;
        this.initialized = initialized;
        this.createdAtMs = createdAtMs;
    }
}
