package com.hype.live;

import com.hype.HypeMod;
import com.hype.config.HypeConfig;
import io.github.jwdeveloper.tiktok.api.data.events.TikTokUnhandledSocialEvent;
import io.github.jwdeveloper.tiktok.api.data.models.Picture;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.Gift;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.GiftComboStateType;
import io.github.jwdeveloper.tiktok.api.data.models.users.User;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.api.messages.webcast.WebcastSocialMessage;
import io.github.jwdeveloper.tiktok.client.TikTokLive;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Connects directly to TikTok LIVE from inside the mod via TikTokLiveJava.
 * Uses a monotonically increasing generation counter to ignore callbacks from stale sessions
 * and an interruptible cached thread pool so disconnect never queues behind a retrying connect().
 */
public class DirectTikTokProvider implements LiveProvider {
    private final AtomicInteger threadSeq = new AtomicInteger(1);
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "hype-tiktok-" + threadSeq.getAndIncrement());
        t.setDaemon(true);
        return t;
    });

    private final AtomicLong generation = new AtomicLong(0);
    private final Object clientLock = new Object();
    private volatile LiveClient client;
    private volatile Thread connectThread;
    private volatile boolean connected;
    private final StepComboTracker stepTracker = new StepComboTracker();

    @Override
    public void connect(HypeConfig.ConnectionConfig config, Listener listener) {
        disconnect();
        long gen = generation.incrementAndGet();
        String user = sanitizeUsername(config.username);
        if (user.isEmpty()) {
            listener.onError("Username is empty");
            return;
        }
        listener.onConnecting();
        stepTracker.clear();

        executor.submit(() -> {
            if (generation.get() != gen) return;
            connectThread = Thread.currentThread();
            try {
                var builder = TikTokLive.newClient(user)
                    .configure(s -> {
                        s.setPrintToConsole(false);
                        s.setFetchGifts(false);
                        s.setRetryOnConnectionFailure(config.autoReconnect);
                        s.setRetryConnectionTimeout(Duration.ofSeconds(Math.max(1, config.reconnectDelaySec)));
                        if (config.eulerApiKey != null && !config.eulerApiKey.isBlank()) {
                            s.setApiKey(config.eulerApiKey.trim());
                        }
                        if (config.sessionId != null && !config.sessionId.isBlank()) {
                            s.setSessionId(config.sessionId.trim());
                        }
                        s.setUseEulerstreamWebsocket(config.useEulerWebsocket);
                    })
                    .onConnected((lc, ev) -> {
                        if (generation.get() != gen) return;
                        connected = true;
                        listener.onConnected("@" + user);
                    })
                    .onDisconnected((lc, ev) -> {
                        if (generation.get() != gen) return;
                        connected = false;
                        listener.onDisconnected("Disconnected");
                    })
                    .onLiveEnded((lc, ev) -> {
                        if (generation.get() != gen) return;
                        connected = false;
                        listener.onDisconnected("Stream ended");
                    })
                    .onError((lc, ev) -> {
                        if (generation.get() != gen) return;
                        String msg = ev.getException() != null ? ev.getException().getMessage() : "Unknown error";
                        HypeMod.LOGGER.warn("TikTokLive error: {}", msg);
                        listener.onError(msg == null ? "Connection error" : msg);
                    })
                    .onRoomInfo((lc, ev) -> {
                        if (generation.get() != gen) return;
                        if (ev.getRoomInfo() != null) {
                            listener.onRoomStats(ev.getRoomInfo().getViewersCount(), ev.getRoomInfo().getLikesCount());
                        }
                    })
                    .onLike((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        listener.onEvent(LiveEvent.like(userName(u), avatarUrl(u), Math.max(1, ev.getLikes())));
                    })
                    .onFollow((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        listener.onEvent(LiveEvent.follow(userName(u), avatarUrl(u)));
                    })
                    .onShare((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        listener.onEvent(LiveEvent.share(userName(u), avatarUrl(u)));
                    })
                    .onComment((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        listener.onEvent(LiveEvent.comment(userName(u), avatarUrl(u), ev.getText()));
                    })
                    .onJoin((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        listener.onEvent(LiveEvent.join(userName(u), avatarUrl(u)));
                    })
                    .onEvent(TikTokUnhandledSocialEvent.class, (lc, ev) -> {
                        if (generation.get() != gen || ev == null) return;
                        try {
                            WebcastSocialMessage msg = ev.getData();
                            if (msg == null) return;
                            User u = (msg.hasUser() && msg.getUser() != null) ? User.map(msg.getUser()) : null;
                            String key = (msg.hasCommon() && msg.getCommon() != null
                                && msg.getCommon().hasDisplayText() && msg.getCommon().getDisplayText() != null)
                                ? msg.getCommon().getDisplayText().getKey()
                                : "";
                            String lower = key == null ? "" : key.toLowerCase(Locale.ROOT);
                            if (lower.contains("follow")) {
                                listener.onEvent(LiveEvent.follow(userName(u), avatarUrl(u)));
                            } else if (lower.contains("like")) {
                                listener.onEvent(LiveEvent.like(userName(u), avatarUrl(u), 1));
                            } else if (lower.contains("share")) {
                                listener.onEvent(LiveEvent.share(userName(u), avatarUrl(u)));
                            } else if (lower.contains("join")) {
                                listener.onEvent(LiveEvent.join(userName(u), avatarUrl(u)));
                            }
                        } catch (Exception e) {
                            HypeMod.LOGGER.debug("Ignoring malformed TikTokUnhandledSocialEvent: {}", e.getMessage());
                        }
                    });

                if (config.giftComboMode == HypeConfig.GiftComboMode.ON_STEP) {
                    builder.onGiftCombo((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        Gift g = ev.getGift();
                        if (g == null) return;
                        String key = userName(u) + ":" + g.getId();
                        int delta = stepTracker.onComboEvent(key, ev.getCombo(), ev.getComboState());
                        if (delta > 0) {
                            listener.onEvent(LiveEvent.gift(userName(u), avatarUrl(u), g.getName(), delta, Math.max(0, g.getDiamondCost())));
                        }
                    });
                    builder.onGift((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        Gift g = ev.getGift();
                        if (g == null) return;
                        String key = userName(u) + ":" + g.getId();
                        int delta = stepTracker.onGiftEvent(key, ev.getCombo());
                        if (delta > 0) {
                            listener.onEvent(LiveEvent.gift(userName(u), avatarUrl(u), g.getName(), delta, Math.max(0, g.getDiamondCost())));
                        }
                    });
                } else {
                    builder.onGift((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        Gift g = ev.getGift();
                        if (g != null) {
                            int count = Math.max(1, ev.getCombo());
                            listener.onEvent(LiveEvent.gift(userName(u), avatarUrl(u), g.getName(), count, Math.max(0, g.getDiamondCost())));
                        }
                    });
                }

                LiveClient built = builder.build();
                synchronized (clientLock) {
                    if (generation.get() != gen) {
                        return;
                    }
                    this.client = built;
                }
                built.connect();
            } catch (Exception e) {
                if (generation.get() != gen) return;
                connected = false;
                HypeMod.LOGGER.error("Failed connecting TikTokLive for {}", user, e);
                listener.onError(e.getMessage() == null ? "Failed to connect" : e.getMessage());
            } finally {
                if (connectThread == Thread.currentThread()) {
                    connectThread = null;
                }
            }
        });
    }

    @Override
    public void disconnect() {
        LiveClient current;
        Thread ct;
        synchronized (clientLock) {
            generation.incrementAndGet();
            connected = false;
            ct = this.connectThread;
            this.connectThread = null;
            current = this.client;
            this.client = null;
        }
        if (ct != null) {
            ct.interrupt();
        }
        if (current != null) {
            executor.submit(() -> {
                try {
                    current.disconnect();
                } catch (Exception ignored) {
                }
            });
        }
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    private static String sanitizeUsername(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("@")) s = s.substring(1);
        return s.trim();
    }

    private static String userName(User u) {
        if (u == null) return "Viewer";
        if (u.getProfileName() != null && !u.getProfileName().isBlank()) return u.getProfileName();
        if (u.getName() != null && !u.getName().isBlank()) return u.getName();
        return "Viewer";
    }

    private static String avatarUrl(User u) {
        if (u == null) return "";
        Picture pic = u.getPicture();
        return pic != null && pic.getLink() != null ? pic.getLink() : "";
    }

    /**
     * Tracks combo increments for ON_STEP mode across TikTokGiftEventHandler's three emission patterns
     * (single-send streakable, multi-step streakable, and non-streakable) without drops or double counts.
     */
    public static final class StepComboTracker {
        private static final int MAX_ENTRIES = 1024;
        private final Map<String, Integer> comboProgress = new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                return size() > MAX_ENTRIES;
            }
        };
        private final Set<String> comboFinishedPendingGift = Collections.newSetFromMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > MAX_ENTRIES;
                }
            }
        );

        public synchronized int onComboEvent(String key, int comboCount, GiftComboStateType state) {
            if (key == null) return 0;
            int combo = Math.max(1, comboCount);
            if (state == GiftComboStateType.Finished) {
                int prev = comboProgress.getOrDefault(key, 0);
                comboProgress.remove(key);
                comboFinishedPendingGift.add(key);
                return Math.max(0, combo - prev);
            }
            int prev = comboProgress.getOrDefault(key, 0);
            comboProgress.put(key, combo);
            return Math.max(1, combo - prev);
        }

        public synchronized int onGiftEvent(String key, int comboCount) {
            if (key == null) return Math.max(1, comboCount);
            if (comboFinishedPendingGift.remove(key)) {
                return 0;
            }
            return Math.max(1, comboCount);
        }

        public synchronized void clear() {
            comboProgress.clear();
            comboFinishedPendingGift.clear();
        }
    }
}
