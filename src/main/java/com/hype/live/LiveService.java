package com.hype.live;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;

import java.util.List;
import java.util.Locale;

/**
 * Central coordinator for TikTok Live connections, simulator triggers,
 * rule evaluation, auto-repeating goals, avatar tracking, and the lag-safe action queue.
 */
public final class LiveService {
    private static final LiveService INSTANCE = new LiveService();

    private final LiveSessionState state = new LiveSessionState();
    private final RuleEngine ruleEngine = new RuleEngine();
    private final ActionQueue actionQueue = new ActionQueue();
    private final DirectTikTokProvider directProvider = new DirectTikTokProvider();
    private final WebSocketLiveProvider wsProvider = new WebSocketLiveProvider();

    private volatile LiveProvider activeProvider;
    private volatile boolean goalTriggeredThisCycle = false;
    private volatile int goalCycleIndex = 1;

    private LiveService() {}

    public static LiveService get() {
        return INSTANCE;
    }

    public LiveSessionState getState() {
        return state;
    }

    public RuleEngine getRuleEngine() {
        return ruleEngine;
    }

    public ActionQueue getActionQueue() {
        return actionQueue;
    }

    public long getCurrentGoalTarget() {
        long base = Math.max(1, ConfigManager.get().config().hud.goalTarget);
        return base * Math.max(1, goalCycleIndex);
    }

    public synchronized void connect() {
        disconnect();
        HypeConfig cfg = ConfigManager.get().config();
        state.setActiveUsername(cfg.connection.username);
        LiveProvider provider = cfg.connection.providerType == HypeConfig.ProviderType.WEBSOCKET
            ? wsProvider
            : directProvider;
        activeProvider = provider;
        resetGoalCycle();

        provider.connect(cfg.connection, new LiveProvider.Listener() {
            @Override
            public void onConnecting() {
                state.setStatus(LiveSessionState.ConnectionStatus.CONNECTING, "");
            }

            @Override
            public void onConnected(String roomInfo) {
                state.setStatus(LiveSessionState.ConnectionStatus.CONNECTED, roomInfo);
                state.pushFeed("LIVE: " + roomInfo, 1);
            }

            @Override
            public void onDisconnected(String reason) {
                state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, reason);
                state.pushFeed("Offline: " + reason, 0);
            }

            @Override
            public void onError(String message) {
                if (!provider.isConnected()) {
                    state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, message);
                }
                state.pushFeed("Err: " + message, 2);
            }

            @Override
            public void onEvent(LiveEvent event) {
                handleIncomingEvent(event);
            }

            @Override
            public void onRoomStats(int viewers, int totalLikes) {
                state.setViewers(viewers);
                state.syncRoomLikes(totalLikes);
                evaluateGoalAndViewers(viewers);
            }
        });
    }

    public synchronized void disconnect() {
        if (activeProvider != null) {
            activeProvider.disconnect();
            activeProvider = null;
        }
        state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, "");
    }

    public void simulateGift(String user, String giftName, int count) {
        String u = (user == null || user.isBlank()) ? "SimViewer" : user;
        int coins = GiftCatalog.lookupCoins(giftName);
        handleIncomingEvent(LiveEvent.gift(u, "sim://" + u, giftName, count, coins));
    }

    public void simulateLike(String user, int count) {
        String u = (user == null || user.isBlank()) ? "SimLiker" : user;
        handleIncomingEvent(LiveEvent.like(u, "sim://" + u, count));
    }

    public void simulateFollow(String user) {
        String u = (user == null || user.isBlank()) ? "SimFollower" : user;
        handleIncomingEvent(LiveEvent.follow(u, "sim://" + u));
    }

    public void simulateShare(String user) {
        String u = (user == null || user.isBlank()) ? "SimSharer" : user;
        handleIncomingEvent(LiveEvent.share(u, "sim://" + u));
    }

    public void simulateComment(String user, String text) {
        String u = (user == null || user.isBlank()) ? "SimChatter" : user;
        handleIncomingEvent(LiveEvent.comment(u, "sim://" + u, text));
    }

    public void testRule(HypeRule rule) {
        if (rule == null || rule.actions == null) return;
        HypeConfig cfg = ConfigManager.get().config();
        LiveEvent ev = switch (rule.triggerType) {
            case GIFT_NAME -> LiveEvent.gift("TestViewer", "sim://TestViewer",
                (rule.giftName == null || rule.giftName.isBlank() || "*".equals(rule.giftName)) ? "Rose" : rule.giftName,
                1, GiftCatalog.lookupCoins(rule.giftName));
            case GIFT_COIN_RANGE -> LiveEvent.gift("TestVIP", "sim://TestVIP", "Gift", 1, Math.max(1, rule.minCoins));
            case LIKE_THRESHOLD -> LiveEvent.like("TestLiker", "sim://TestLiker", Math.max(1, rule.likeThreshold));
            case FOLLOW -> LiveEvent.follow("TestFollower", "sim://TestFollower");
            case SHARE -> LiveEvent.share("TestSharer", "sim://TestSharer");
            case COMMENT_KEYWORD -> LiveEvent.comment("TestChat", "sim://TestChat",
                rule.commentKeyword == null || rule.commentKeyword.isBlank() ? "!tnt" : rule.commentKeyword);
            case JOIN -> LiveEvent.join("TestJoin", "sim://TestJoin");
            case VIEWER_MILESTONE -> LiveEvent.viewers(Math.max(1, rule.viewerThreshold));
            case GOAL_REACHED -> LiveEvent.goalReached();
        };
        state.setLatestAvatar(ev.effectiveName(), ev.avatarUrl());
        state.pushFeed("TEST: " + rule.name, 2);
        for (ActionSpec spec : rule.actions) {
            if (spec != null && spec.type != null) {
                actionQueue.enqueue(new QueuedAction(spec.copy(), ev, System.currentTimeMillis()), cfg.system.maxQueueSize);
            }
        }
    }

    public void handleIncomingEvent(LiveEvent event) {
        if (event == null) return;
        HypeConfig cfg = ConfigManager.get().config();

        updateStatsAndFeed(event, cfg);
        updateLatestAvatarIfConfigured(event, cfg.pit);
        List<QueuedAction> matched = enqueueMatches(event, cfg);
        if (event.type() == LiveEventType.GIFT
            && cfg.system.ttsEnabled
            && event.totalCoins() >= cfg.system.ttsMinCoins
            && matched.stream().noneMatch(q -> q.spec().type == ActionType.TTS_SPEAK)) {
            com.hype.media.TtsService.get().speakForEvent(event, null, false);
        }
        evaluateGoalAndViewers(state.getViewers());
    }

    private void updateStatsAndFeed(LiveEvent event, HypeConfig cfg) {
        switch (event.type()) {
            case GIFT -> {
                int total = event.totalCoins();
                state.addDiamonds(total);
                state.recordGifter(event.effectiveName(), event.avatarUrl(), total);
                state.pushFeed(event.effectiveName() + " -> " + event.giftName() + " x" + event.count(), 2);
                if (total >= cfg.hud.bigAlertMinCoins) {
                    state.triggerBigAlert(
                        event.effectiveName().toUpperCase(Locale.ROOT),
                        event.giftName() + " x" + event.count() + " (" + total + ")",
                        event.avatarUrl(),
                        cfg.hud.bigAlertDurationSec
                    );
                }
            }
            case LIKE -> {
                state.addLikes(event.count());
                state.pushFeed(event.effectiveName() + " +" + event.count() + " like", 1);
            }
            case FOLLOW -> state.pushFeed(event.effectiveName() + " +follow", 1);
            case SHARE -> state.pushFeed(event.effectiveName() + " +share", 1);
            case COMMENT -> state.pushFeed(event.effectiveName() + ": " + trimText(event.commentText(), 28), 0);
            case JOIN -> state.pushFeed(event.effectiveName() + " joined", 0);
            default -> {
            }
        }
    }

    private void updateLatestAvatarIfConfigured(LiveEvent event, HypeConfig.PitConfig pit) {
        boolean shouldUpdate = switch (event.type()) {
            case GIFT -> pit.avatarTriggerGift;
            case LIKE -> pit.avatarTriggerLike;
            case FOLLOW -> pit.avatarTriggerFollow;
            case SHARE -> pit.avatarTriggerShare;
            case COMMENT -> pit.avatarTriggerComment;
            default -> false;
        };
        if (shouldUpdate && event.avatarUrl() != null && !event.avatarUrl().isBlank()) {
            state.setLatestAvatar(event.effectiveName(), event.avatarUrl());
        } else if (shouldUpdate && state.getLatestAvatarUrl().isBlank()) {
            state.setLatestAvatar(event.effectiveName(), "sim://" + event.effectiveName());
        }
    }

    private List<QueuedAction> enqueueMatches(LiveEvent event, HypeConfig cfg) {
        var profile = ConfigManager.get().getActiveProfile();
        List<QueuedAction> matched = ruleEngine.evaluate(event, profile, cfg.system.activeGameMode);
        for (QueuedAction qa : matched) {
            actionQueue.enqueue(qa, cfg.system.maxQueueSize);
        }
        return matched;
    }

    private synchronized void evaluateGoalAndViewers(int viewers) {
        HypeConfig cfg = ConfigManager.get().config();
        if (viewers > 0) {
            enqueueMatches(LiveEvent.viewers(viewers), cfg);
        }
        long currentGoalProgress = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS
            ? state.getTotalDiamonds()
            : state.getTotalLikes();
        long currentTarget = getCurrentGoalTarget();
        if (cfg.hud.goalTarget > 0 && currentGoalProgress >= currentTarget) {
            if (cfg.hud.goalAutoRepeat) {
                state.pushFeed("GOAL: " + currentTarget, 2);
                enqueueMatches(LiveEvent.goalReached(), cfg);
                long step = Math.max(1, cfg.hud.goalTarget);
                goalCycleIndex = (int) (currentGoalProgress / step) + 1;
            } else if (!goalTriggeredThisCycle) {
                goalTriggeredThisCycle = true;
                state.pushFeed("GOAL: " + currentTarget, 2);
                enqueueMatches(LiveEvent.goalReached(), cfg);
            }
        }
    }

    public synchronized void resetGoalCycle() {
        goalTriggeredThisCycle = false;
        goalCycleIndex = 1;
    }

    private static String trimText(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 2) + "..";
    }
}
