package com.hype.live;

import com.hype.config.ActionSpec;
import com.hype.config.HypeConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Lag-safe rate-limited queue draining actions on server ticks without freezing the game.
 */
public class ActionQueue {
    private final ConcurrentLinkedDeque<QueuedAction> queue = new ConcurrentLinkedDeque<>();
    private double actionBudget = 0.0;
    private double tntBudget = 0.0;

    public void enqueue(QueuedAction action, int maxQueueSize) {
        if (action == null || action.spec() == null) return;
        int cap = Math.max(10, maxQueueSize);
        while (queue.size() >= cap) {
            queue.pollFirst();
        }
        queue.addLast(action);
    }

    public List<QueuedAction> drainTick(HypeConfig.SystemConfig sysConfig, double dtSeconds) {
        List<QueuedAction> out = new ArrayList<>();
        if (queue.isEmpty()) {
            actionBudget = Math.min(sysConfig.maxActionsPerSecond, actionBudget + sysConfig.maxActionsPerSecond * dtSeconds);
            tntBudget = Math.min(sysConfig.maxTntPerSecond, tntBudget + sysConfig.maxTntPerSecond * dtSeconds);
            return out;
        }

        double maxAct = Math.max(1, sysConfig.maxActionsPerSecond);
        double maxTnt = Math.max(1, sysConfig.maxTntPerSecond);
        actionBudget = Math.min(maxAct, actionBudget + maxAct * dtSeconds);
        tntBudget = Math.min(maxTnt, tntBudget + maxTnt * dtSeconds);

        List<QueuedAction> deferredTnt = new ArrayList<>();
        QueuedAction remainderToRequeue = null;
        while (actionBudget >= 1.0 && !queue.isEmpty()) {
            QueuedAction next = queue.pollFirst();
            if (next == null) break;
            if (next.spec().type.isTntAction()) {
                if (tntBudget >= 1.0) {
                    int total = Math.max(1, next.spec().intValue);
                    int toEmit = Math.max(1, Math.min(total, (int) Math.floor(tntBudget)));
                    tntBudget -= toEmit;
                    actionBudget -= 1.0;
                    if (toEmit < total) {
                        ActionSpec emitSpec = next.spec().copy();
                        emitSpec.intValue = toEmit;
                        out.add(new QueuedAction(emitSpec, next.sourceEvent(), next.enqueuedAtMs()));

                        ActionSpec remSpec = next.spec().copy();
                        remSpec.intValue = total - toEmit;
                        remainderToRequeue = new QueuedAction(remSpec, next.sourceEvent(), next.enqueuedAtMs());
                        break;
                    } else {
                        out.add(next);
                    }
                } else {
                    deferredTnt.add(next);
                    if (deferredTnt.size() > 8) {
                        break;
                    }
                }
            } else {
                actionBudget -= 1.0;
                out.add(next);
            }
        }
        if (remainderToRequeue != null) {
            queue.addFirst(remainderToRequeue);
        }
        for (int i = deferredTnt.size() - 1; i >= 0; i--) {
            queue.addFirst(deferredTnt.get(i));
        }
        return out;
    }

    public int getPendingCount() {
        return queue.size();
    }

    public int getPendingTntCount() {
        int count = 0;
        for (QueuedAction qa : queue) {
            if (qa.spec().type.isTntAction()) {
                count += Math.max(1, qa.spec().intValue);
            }
        }
        return count;
    }

    public void clear() {
        queue.clear();
    }
}
