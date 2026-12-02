package com.hype.live;

import com.hype.config.ActionSpec;
import com.hype.config.GameModeType;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluates incoming LiveEvents against the active RuleProfile.
 * Tracks per-rule like accumulators, cooldowns, and viewer milestones.
 */
public class RuleEngine {
    private final Map<String, Integer> likeCounters = new HashMap<>();
    private final Map<String, Long> lastTriggeredMs = new HashMap<>();
    private final Map<String, Integer> highestViewerTriggered = new HashMap<>();

    public synchronized void resetState() {
        likeCounters.clear();
        lastTriggeredMs.clear();
        highestViewerTriggered.clear();
    }

    public synchronized List<QueuedAction> evaluate(LiveEvent event, RuleProfile profile, GameModeType activeMode) {
        List<QueuedAction> result = new ArrayList<>();
        if (event == null || profile == null || profile.rules == null) {
            return result;
        }
        long now = event.timestampMs() > 0 ? event.timestampMs() : System.currentTimeMillis();

        for (HypeRule rule : profile.rules) {
            if (rule == null || !rule.enabled || rule.triggerType == null || rule.actions == null || rule.actions.isEmpty()) {
                continue;
            }
            if (rule.gameModeFilter != null
                && rule.gameModeFilter != GameModeType.ALL
                && activeMode != null
                && activeMode != GameModeType.ALL
                && rule.gameModeFilter != activeMode) {
                continue;
            }

            boolean onCooldown = false;
            if (rule.cooldownSec > 0) {
                long prev = lastTriggeredMs.getOrDefault(rule.id, 0L);
                onCooldown = (now - prev) < (long) (rule.cooldownSec * 1000.0);
            }

            int multiplier;
            if (rule.triggerType == TriggerType.LIKE_THRESHOLD) {
                if (event.type() != LiveEventType.LIKE) {
                    continue;
                }
                int threshold = Math.max(1, rule.likeThreshold);
                int acc = likeCounters.getOrDefault(rule.id, 0) + Math.max(1, event.count());
                if (onCooldown) {
                    likeCounters.put(rule.id, acc);
                    continue;
                }
                multiplier = acc / threshold;
                likeCounters.put(rule.id, acc % threshold);
            } else {
                if (onCooldown) {
                    continue;
                }
                multiplier = matchMultiplier(rule, event);
            }

            if (multiplier <= 0) {
                continue;
            }

            lastTriggeredMs.put(rule.id, now);
            for (ActionSpec spec : rule.actions) {
                if (spec == null || spec.type == null) continue;
                ActionSpec scaled = scaleAction(spec, multiplier);
                result.add(new QueuedAction(scaled, event, now));
            }
        }
        return result;
    }

    private int matchMultiplier(HypeRule rule, LiveEvent event) {
        return switch (rule.triggerType) {
            case GIFT_NAME -> {
                if (event.type() != LiveEventType.GIFT) yield 0;
                String target = rule.giftName == null ? "" : rule.giftName.trim();
                if (target.isEmpty()) {
                    yield Math.max(1, event.count());
                }
                boolean matched = false;
                for (String token : target.split(",")) {
                    String clean = token.trim();
                    if (clean.isEmpty()) continue;
                    if (clean.equals("*") || clean.equalsIgnoreCase(event.giftName())) {
                        matched = true;
                        break;
                    }
                }
                yield matched ? Math.max(1, event.count()) : 0;
            }
            case GIFT_COIN_RANGE -> {
                if (event.type() != LiveEventType.GIFT) yield 0;
                int total = event.totalCoins();
                int min = Math.min(rule.minCoins, rule.maxCoins);
                int max = Math.max(rule.minCoins, rule.maxCoins);
                yield (total >= min && total <= max) ? 1 : 0;
            }
            case LIKE_THRESHOLD -> 0;
            case FOLLOW -> event.type() == LiveEventType.FOLLOW ? 1 : 0;
            case SHARE -> event.type() == LiveEventType.SHARE ? 1 : 0;
            case JOIN -> event.type() == LiveEventType.JOIN ? 1 : 0;
            case GOAL_REACHED -> event.type() == LiveEventType.GOAL_REACHED ? 1 : 0;
            case COMMENT_KEYWORD -> {
                if (event.type() != LiveEventType.COMMENT) yield 0;
                String rawKw = rule.commentKeyword == null ? "" : rule.commentKeyword.trim();
                if (rawKw.isEmpty()) {
                    yield 1;
                }
                String txt = event.commentText() == null ? "" : event.commentText().toLowerCase(Locale.ROOT);
                boolean matched = false;
                boolean hasToken = false;
                for (String token : rawKw.split(",")) {
                    String kw = token.trim().toLowerCase(Locale.ROOT);
                    if (kw.isEmpty()) continue;
                    hasToken = true;
                    if (txt.contains(kw)) {
                        matched = true;
                        break;
                    }
                }
                yield (!hasToken || matched) ? 1 : 0;
            }
            case VIEWER_MILESTONE -> {
                if (event.type() != LiveEventType.VIEWER_MILESTONE) yield 0;
                int prev = highestViewerTriggered.getOrDefault(rule.id, 0);
                if (event.viewers() >= rule.viewerThreshold && prev < rule.viewerThreshold) {
                    highestViewerTriggered.put(rule.id, event.viewers());
                    yield 1;
                }
                yield 0;
            }
        };
    }

    private static ActionSpec scaleAction(ActionSpec spec, int multiplier) {
        if (multiplier <= 1) {
            return spec.copy();
        }
        ActionSpec copy = spec.copy();
        switch (spec.type) {
            case SPAWN_TNT_NORMAL, SPAWN_TNT_FAST, SPAWN_TNT_MEGA, SPAWN_TNT_RAIN,
                 SPAWN_TNT_CLUSTER, SPAWN_TNT_DRILL, SPAWN_TNT_NUKE,
                 PIT_FILL_BLOCKS, PIT_REMOVE_BLOCKS, PARKOUR_SAFE_TNT ->
                copy.intValue = Math.max(1, spec.intValue) * multiplier;
            default -> {
                // Non-stackable announcements/sounds/effects fire once per batch
            }
        }
        return copy;
    }

    public synchronized int getLikeProgress(String ruleId) {
        return likeCounters.getOrDefault(ruleId, 0);
    }
}
