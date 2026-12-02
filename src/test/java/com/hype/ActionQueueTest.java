package com.hype;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.HypeConfig;
import com.hype.live.ActionQueue;
import com.hype.live.LiveEvent;
import com.hype.live.QueuedAction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ActionQueueTest {

    @Test
    void enforcesMaxQueueAndPerSecondRateLimits() {
        ActionQueue queue = new ActionQueue();
        LiveEvent ev = LiveEvent.follow("User", "");
        for (int i = 0; i < 25; i++) {
            queue.enqueue(new QueuedAction(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1), ev, 1000L), 20);
        }
        assertEquals(20, queue.getPendingCount());
        assertEquals(20, queue.getPendingTntCount());

        HypeConfig.SystemConfig sys = new HypeConfig.SystemConfig();
        sys.maxActionsPerSecond = 10;
        sys.maxTntPerSecond = 4;

        // 1 second of budget -> max 4 TNT drained despite 10 action budget
        List<QueuedAction> drained = queue.drainTick(sys, 1.0);
        assertEquals(4, drained.size());
        assertEquals(16, queue.getPendingCount());
    }

    @Test
    void splitsLargeTntBatchAcrossTicks() {
        ActionQueue queue = new ActionQueue();
        LiveEvent ev = LiveEvent.gift("Donor", "", "Rose", 15, 1);
        queue.enqueue(new QueuedAction(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 15), ev, 1000L), 50);

        HypeConfig.SystemConfig sys = new HypeConfig.SystemConfig();
        sys.maxActionsPerSecond = 10;
        sys.maxTntPerSecond = 4;

        List<QueuedAction> tick1 = queue.drainTick(sys, 1.0);
        assertEquals(1, tick1.size());
        assertEquals(4, tick1.get(0).spec().intValue);
        assertEquals(1, queue.getPendingCount());
        assertEquals(11, queue.getPendingTntCount());

        List<QueuedAction> tick2 = queue.drainTick(sys, 1.0);
        assertEquals(1, tick2.size());
        assertEquals(4, tick2.get(0).spec().intValue);
        assertEquals(7, queue.getPendingTntCount());
    }

    @Test
    void ignoresNullActionTypeWithoutNpe() {
        ActionQueue queue = new ActionQueue();
        LiveEvent ev = LiveEvent.follow("User", "");
        ActionSpec broken = new ActionSpec();
        broken.type = null;
        queue.enqueue(new QueuedAction(broken, ev, 1000L), 20);
        queue.enqueue(new QueuedAction(ActionSpec.simple(ActionType.FIREWORK, 1), ev, 1000L), 20);

        HypeConfig.SystemConfig sys = new HypeConfig.SystemConfig();
        sys.maxActionsPerSecond = 10;
        sys.maxTntPerSecond = 10;

        List<QueuedAction> drained = queue.drainTick(sys, 1.0);
        assertEquals(1, drained.size());
        assertEquals(ActionType.FIREWORK, drained.get(0).spec().type);
    }
}
