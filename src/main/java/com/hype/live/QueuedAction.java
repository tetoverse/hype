package com.hype.live;

import com.hype.config.ActionSpec;

public record QueuedAction(
    ActionSpec spec,
    LiveEvent sourceEvent,
    long enqueuedAtMs
) {}
