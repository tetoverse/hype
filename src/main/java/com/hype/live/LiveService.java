package com.hype.live;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;

import java.util.List;

/**
 * Central coordinator for TikTok Live connections, simulator triggers,
 * rule evaluation, avatar tracking, and the lag-safe action queue.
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

    public synchronized void connect() {
        disconnect();
        HypeConfig cfg = ConfigManager.get().config();
        state.setActiveUsername(cfg.connection.username);
        LiveProvider provider = cfg.connection.providerType == HypeConfig.ProviderType.WEBSOCKET
            ? wsProvider
            : directProvider;
        activeProvider = provider;
        goalTriggeredThisCycle = false;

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
                state.setStatus(LiveSessionState.ConnectionStatus.DISCONNECTED, message);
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

    public void handleIncomingEvent(LiveEvent event) {
        if (event == null) return;
        HypeConfig cfg = ConfigManager.get().config();

        updateStatsAndFeed(event, cfg);
        updateLatestAvatarIfConfigured(event, cfg.pit);
        enqueueMatches(event, cfg);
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
                        event.effectiveName().toUpperCase(),
                        event.giftName() + " x" + event.count() + " (" + total + ")",
                        event.avatarUrl(),
                        cfg.hud.bigAlertDurationSec
                    );
                }
                if (cfg.system.ttsEnabled && total >= cfg.system.ttsMinCoins) {
                    com.hype.media.TtsService.get().speakForEvent(event, null, false);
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

    private void enqueueMatches(LiveEvent event, HypeConfig cfg) {
        var profile = ConfigManager.get().getActiveProfile();
        List<QueuedAction> matched = ruleEngine.evaluate(event, profile, cfg.system.activeGameMode);
        for (QueuedAction qa : matched) {
            actionQueue.enqueue(qa, cfg.system.maxQueueSize);
        }
    }

    private void evaluateGoalAndViewers(int viewers) {
        HypeConfig cfg = ConfigManager.get().config();
        if (viewers > 0) {
            enqueueMatches(LiveEvent.viewers(viewers), cfg);
        }
        long currentGoalProgress = cfg.hud.goalType == HypeConfig.GoalType.DIAMONDS
            ? state.getTotalDiamonds()
            : state.getTotalLikes();
        if (cfg.hud.goalTarget > 0 && currentGoalProgress >= cfg.hud.goalTarget && !goalTriggeredThisCycle) {
            goalTriggeredThisCycle = true;
            state.pushFeed("GOAL: " + cfg.hud.goalTarget, 2);
            enqueueMatches(LiveEvent.goalReached(), cfg);
        }
    }

    public void resetGoalCycle() {
        goalTriggeredThisCycle = false;
    }

    private static String trimText(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 2) + "..";
    }
}
