package com.hype.live;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;
import com.hype.i18n.HypeText;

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

    public static boolean shouldAutoConnectOnJoin(HypeConfig.ConnectionConfig conn, LiveSessionState sessionState) {
        if (conn == null || !conn.autoConnectOnJoin) {
            return false;
        }
        if (sessionState != null) {
            LiveSessionState.ConnectionStatus st = sessionState.getStatus();
            if (st == LiveSessionState.ConnectionStatus.CONNECTED || st == LiveSessionState.ConnectionStatus.CONNECTING) {
                return false;
            }
        }
        if (conn.providerType == HypeConfig.ProviderType.WEBSOCKET) {
            return conn.websocketUrl != null && !conn.websocketUrl.isBlank();
        }
        return conn.username != null && !conn.username.isBlank();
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

    public void simulateJoin(String user) {
        String u = (user == null || user.isBlank()) ? "SimViewer" : user;
        handleIncomingEvent(LiveEvent.join(u, "sim://" + u));
    }

    public void testRule(HypeRule rule) {
        if (rule == null || rule.triggerType == null || rule.actions == null) return;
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

    public record LikeRuleProgress(int currentLikes, int threshold, String actionLabel) {}

    public LikeRuleProgress getActiveLikeRuleProgress() {
        RuleProfile profile = ConfigManager.get().getActiveProfile();
        if (profile == null || profile.rules == null) return null;
        GameModeType mode = ConfigManager.get().config().system.activeGameMode;
        for (HypeRule r : profile.rules) {
            if (r == null || !r.enabled || r.triggerType != TriggerType.LIKE_THRESHOLD) continue;
            if (r.gameModeFilter != null && r.gameModeFilter != GameModeType.ALL
                && mode != null && mode != GameModeType.ALL && r.gameModeFilter != mode) {
                continue;
            }
            int threshold = Math.max(1, r.likeThreshold);
            int cur = Math.min(threshold, Math.max(0, ruleEngine.getLikeProgress(r.id)));
            String act = summarizeActions(r.actions);
            return new LikeRuleProgress(cur, threshold, act);
        }
        return null;
    }

    public void handleIncomingEvent(LiveEvent event) {
        if (event == null) return;
        HypeConfig cfg = ConfigManager.get().config();

        updateLatestAvatarIfConfigured(event, cfg.pit);
        recordPodiumSupporter(event, cfg);
        List<QueuedAction> matched = enqueueMatches(event, cfg);
        updateStatsAndFeed(event, matched, cfg);
        if (event.type() == LiveEventType.GIFT
            && cfg.system.ttsEnabled
            && event.totalCoins() >= cfg.system.ttsMinCoins
            && matched.stream().noneMatch(q -> q.spec().type == ActionType.TTS_SPEAK)) {
            com.hype.media.TtsService.get().speakForEvent(event, null, false);
        }
        evaluateGoalAndViewers(state.getViewers());
    }

    private void updateStatsAndFeed(LiveEvent event, List<QueuedAction> matched, HypeConfig cfg) {
        String av = (event.avatarUrl() != null && !event.avatarUrl().isBlank())
            ? event.avatarUrl()
            : ("sim://" + event.effectiveName());
        switch (event.type()) {
            case GIFT -> {
                int total = event.totalCoins();
                state.addDiamonds(total);
                state.recordGifter(event.effectiveName(), av, total);
                String actionSummary = summarizeQueuedActions(matched);
                String giftDesc = event.giftName() + (event.count() > 1 ? " x" + event.count() : "");
                state.pushFeed(
                    event.effectiveName() + " -> " + giftDesc + (actionSummary.isBlank() ? "" : " (" + actionSummary + ")"),
                    av, 2
                );
                boolean isSpotlight = total >= cfg.hud.bigAlertMinCoins;
                if (isSpotlight || (cfg.hud.giftToastEnabled && total >= cfg.hud.giftToastMinCoins)) {
                    float dur = isSpotlight ? cfg.hud.bigAlertDurationSec : Math.min(3.0f, cfg.hud.bigAlertDurationSec);
                    state.pushGiftAlert(
                        event.effectiveName(),
                        giftDesc,
                        actionSummary,
                        total,
                        av,
                        isSpotlight,
                        dur,
                        Math.max(1, cfg.hud.giftAlertMaxCards),
                        cfg.hud.giftComboWindowMs
                    );
                }
            }
            case LIKE -> {
                state.addLikes(event.count());
                String msg = "+" + event.count() + HypeText.tr(" beğeni", " like");
                state.pushFeed(event.effectiveName() + " " + msg, av, 1);
                String actionSummary = summarizeQueuedActions(matched);
                state.pushGiftAlert(event.effectiveName(), msg, actionSummary, 0, av, false, 2.0f, Math.max(1, cfg.hud.giftAlertMaxCards), 0);
            }
            case FOLLOW -> {
                String msg = HypeText.tr("Takip Etti!", "Followed!");
                state.pushFeed(event.effectiveName() + HypeText.tr(" +takip", " +follow"), av, 1);
                String actionSummary = summarizeQueuedActions(matched);
                state.pushGiftAlert(event.effectiveName(), msg, actionSummary, 0, av, false, 2.2f, Math.max(1, cfg.hud.giftAlertMaxCards), 0);
            }
            case SHARE -> {
                String msg = HypeText.tr("Yayını Paylaştı!", "Shared Stream!");
                state.pushFeed(event.effectiveName() + HypeText.tr(" +paylaşım", " +share"), av, 1);
                String actionSummary = summarizeQueuedActions(matched);
                state.pushGiftAlert(event.effectiveName(), msg, actionSummary, 0, av, false, 2.0f, Math.max(1, cfg.hud.giftAlertMaxCards), 0);
            }
            case COMMENT -> {
                String txt = trimText(event.commentText(), 28);
                state.pushFeed(event.effectiveName() + ": " + trimText(event.commentText(), 24), av, 0);
                String actionSummary = summarizeQueuedActions(matched);
                state.pushGiftAlert(event.effectiveName(), txt, actionSummary, 0, av, false, 2.2f, Math.max(1, cfg.hud.giftAlertMaxCards), 0);
            }
            case JOIN -> state.pushFeed(event.effectiveName() + HypeText.tr(" katıldı", " joined"), av, 0);
            default -> {
            }
        }
    }

    private static String summarizeQueuedActions(List<QueuedAction> matched) {
        if (matched == null || matched.isEmpty()) return "";
        List<ActionSpec> specs = matched.stream().map(QueuedAction::spec).toList();
        return summarizeActions(specs);
    }

    public static String summarizeActions(List<ActionSpec> specs) {
        if (specs == null || specs.isEmpty()) return "";
        boolean tr = HypeText.isTurkish();
        for (ActionSpec spec : specs) {
            if (spec == null || spec.type == null) continue;
            if (spec.type == ActionType.PLAY_SOUND || spec.type == ActionType.TTS_SPEAK || spec.type == ActionType.TITLE_ANNOUNCE) {
                continue;
            }
            int cnt = Math.max(1, spec.intValue);
            return switch (spec.type) {
                case SPAWN_TNT_NORMAL -> cnt + "x TNT";
                case SPAWN_TNT_FAST -> cnt + "x " + (tr ? "Hızlı TNT" : "Fast TNT");
                case SPAWN_TNT_MEGA -> (cnt > 1 ? cnt + "x " : "") + "MEGA TNT";
                case SPAWN_TNT_RAIN -> (cnt > 1 ? cnt + "x " : "") + (tr ? "TNT Yağmuru" : "TNT Rain");
                case SPAWN_TNT_CLUSTER -> (cnt > 1 ? cnt + "x " : "") + (tr ? "Küme TNT" : "Cluster TNT");
                case SPAWN_TNT_DRILL -> (cnt > 1 ? cnt + "x " : "") + (tr ? "Matkap TNT" : "Drill TNT");
                case SPAWN_TNT_NUKE -> (cnt > 1 ? cnt + "x " : "") + (tr ? "Nükleer TNT" : "Nuke TNT");
                case PIT_FILL_BLOCKS -> "+" + cnt + " " + (tr ? "Blok" : "Blocks");
                case PIT_REMOVE_BLOCKS -> "-" + cnt + " " + (tr ? "Blok" : "Blocks");
                case PIT_SHIELD -> tr ? "Enerji Kalkanı" : "Energy Shield";
                case PIT_DEFUSE_TNT -> tr ? "TNT İmha" : "Defuse TNT";
                case PIT_WELCOME_SPARK -> tr ? "Hoş Geldin" : "Welcome";
                case PARKOUR_KNOCKBACK -> tr ? "İtme" : "Knockback";
                case PARKOUR_GLASS_WALL -> tr ? "Cam Duvar" : "Glass Wall";
                case PARKOUR_VANISH_UNDER -> tr ? "Blok Sil" : "Vanish";
                case PARKOUR_ICE_FLOOR -> tr ? "Buz Zemin" : "Ice Floor";
                case PARKOUR_EFFECT -> (spec.stringValue == null || spec.stringValue.isBlank()) ? "Efekt" : spec.stringValue.toUpperCase(Locale.ROOT);
                case PARKOUR_SAFE_TNT -> cnt + "x Safe TNT";
                case PARKOUR_GOLDEN_BRIDGE -> tr ? "Altın Köprü" : "Gold Bridge";
                case PARKOUR_WELCOME_SPARK -> tr ? "Hoş Geldin" : "Welcome";
                case FIREWORK -> tr ? "Havai Fişek" : "Firework";
                default -> spec.type.label(tr);
            };
        }
        return "";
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

    private static void recordPodiumSupporter(LiveEvent event, HypeConfig cfg) {
        if (cfg.system.activeGameMode != GameModeType.PIT_TNT) return;
        int weight = switch (event.type()) {
            case GIFT -> Math.max(1, event.totalCoins());
            case LIKE -> Math.max(1, event.count());
            case FOLLOW -> 5;
            case SHARE -> 3;
            case COMMENT -> 1;
            default -> 0;
        };
        if (weight > 0) {
            String av = (event.avatarUrl() != null && !event.avatarUrl().isBlank())
                ? event.avatarUrl()
                : ("sim://" + event.effectiveName());
            com.hype.game.pit.PitArenaManager.get().recordLiveSupporter(event.effectiveName(), av, weight);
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
                long step = Math.max(1L, cfg.hud.goalTarget);
                long cycles = Math.max(0L, currentGoalProgress / step);
                goalCycleIndex = cycles >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) (cycles + 1L);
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
