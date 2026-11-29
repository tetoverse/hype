package com.hype.live;

import com.hype.HypeMod;
import com.hype.config.HypeConfig;
import io.github.jwdeveloper.tiktok.api.data.models.Picture;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.Gift;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.GiftComboStateType;
import io.github.jwdeveloper.tiktok.api.data.models.users.User;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
    private volatile LiveClient client;
    private volatile Thread connectThread;
    private volatile boolean connected;
    private final Map<String, Integer> comboProgress = new ConcurrentHashMap<>();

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
        comboProgress.clear();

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
                    });

                if (config.giftComboMode == HypeConfig.GiftComboMode.ON_STEP) {
                    builder.onGiftCombo((lc, ev) -> {
                        if (generation.get() != gen) return;
                        User u = ev.getUser();
                        Gift g = ev.getGift();
                        String key = userName(u) + ":" + (g != null ? g.getId() : 0);
                        int combo = Math.max(1, ev.getCombo());
                        int delta;
                        if (ev.getComboState() == GiftComboStateType.Finished) {
                            int prev = comboProgress.getOrDefault(key, 0);
                            comboProgress.remove(key);
                            delta = Math.max(0, combo - prev);
                        } else {
                            int prev = comboProgress.getOrDefault(key, 0);
                            delta = Math.max(1, combo - prev);
                            comboProgress.put(key, combo);
                        }
                        if (delta > 0 && g != null) {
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
                if (generation.get() != gen) {
                    return;
                }
                this.client = built;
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
        generation.incrementAndGet();
        connected = false;
        Thread ct = this.connectThread;
        this.connectThread = null;
        if (ct != null) {
            ct.interrupt();
        }
        LiveClient current = this.client;
        this.client = null;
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
}
