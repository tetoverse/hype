package com.hype.live;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hype.HypeMod;
import com.hype.config.HypeConfig;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Backup WebSocket / TikFinity JSON provider with generation-guarded reconnects and combo mode support.
 */
public class WebSocketLiveProvider implements LiveProvider {
    private static final Gson GSON = new Gson();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "hype-ws-live");
        t.setDaemon(true);
        return t;
    });

    private final AtomicLong generation = new AtomicLong(0);
    private final Map<String, Integer> comboProgress = new ConcurrentHashMap<>();
    private volatile WebSocketClient wsClient;
    private volatile boolean connected;
    private volatile boolean manualStop;

    @Override
    public void connect(HypeConfig.ConnectionConfig config, Listener listener) {
        disconnect();
        long gen = generation.incrementAndGet();
        manualStop = false;
        comboProgress.clear();
        String url = config.websocketUrl == null ? "ws://localhost:21213/" : config.websocketUrl.trim();
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception e) {
            listener.onError("Invalid WebSocket URL");
            return;
        }
        listener.onConnecting();
        openSocket(uri, config, listener, gen);
    }

    private void openSocket(URI uri, HypeConfig.ConnectionConfig config, Listener listener, long gen) {
        if (generation.get() != gen) return;
        WebSocketClient client = new WebSocketClient(uri) {
            @Override
            public void onOpen(ServerHandshake handshake) {
                if (generation.get() != gen) return;
                connected = true;
                listener.onConnected(uri.toString());
            }

            @Override
            public void onMessage(String message) {
                if (generation.get() != gen) return;
                try {
                    parseMessage(message, config.giftComboMode, comboProgress, listener);
                } catch (Exception e) {
                    HypeMod.LOGGER.debug("Ignoring malformed WS message: {}", e.getMessage());
                }
            }

            @Override
            public void onClose(int code, String reason, boolean remote) {
                if (generation.get() != gen) return;
                connected = false;
                listener.onDisconnected(reason == null || reason.isBlank() ? "Closed" : reason);
                if (!manualStop && config.autoReconnect) {
                    scheduler.schedule(() -> {
                        if (!manualStop && generation.get() == gen) {
                            listener.onConnecting();
                            openSocket(uri, config, listener, gen);
                        }
                    }, Math.max(1, config.reconnectDelaySec), TimeUnit.SECONDS);
                }
            }

            @Override
            public void onError(Exception ex) {
                if (generation.get() != gen) return;
                listener.onError(ex == null ? "WebSocket error" : ex.getMessage());
            }
        };
        this.wsClient = client;
        client.connect();
    }

    public static void parseMessage(
        String raw,
        HypeConfig.GiftComboMode comboMode,
        Map<String, Integer> comboProgress,
        Listener listener
    ) {
        if (raw == null || raw.isBlank() || listener == null) return;
        JsonObject root;
        try {
            root = GSON.fromJson(raw, JsonObject.class);
        } catch (Exception ignored) {
            return;
        }
        if (root == null) return;
        String event = str(root, "event");
        if (event.isEmpty()) event = str(root, "type");
        JsonObject data = root.has("data") && root.get("data") != null && root.get("data").isJsonObject()
            ? root.getAsJsonObject("data")
            : root;

        String user = firstNonEmpty(str(data, "nickname"), str(data, "uniqueId"), str(data, "username"), "Viewer");
        String avatar = firstNonEmpty(str(data, "profilePictureUrl"), str(data, "avatarUrl"), "");

        switch (event.toLowerCase(Locale.ROOT)) {
            case "gift" -> {
                String giftName = firstNonEmpty(str(data, "giftName"), str(data, "name"), "Rose");
                int repeat = Math.max(1, num(data, "repeatCount", num(data, "count", 1)));
                int coins = Math.max(0, num(data, "diamondCount", num(data, "coins", GiftCatalog.lookupCoins(giftName))));
                boolean repeatEnd = bool(data, "repeatEnd", true);

                if (comboMode == HypeConfig.GiftComboMode.ON_STEP) {
                    String key = user + ":" + giftName;
                    int prev = comboProgress != null ? comboProgress.getOrDefault(key, 0) : 0;
                    int delta;
                    if (repeatEnd) {
                        if (comboProgress != null) comboProgress.remove(key);
                        delta = Math.max(0, repeat - prev);
                    } else {
                        delta = Math.max(1, repeat - prev);
                        if (comboProgress != null) comboProgress.put(key, repeat);
                    }
                    if (delta > 0) {
                        listener.onEvent(LiveEvent.gift(user, avatar, giftName, delta, coins));
                    }
                } else if (repeatEnd) {
                    listener.onEvent(LiveEvent.gift(user, avatar, giftName, repeat, coins));
                }
            }
            case "like" -> {
                int likes = Math.max(1, num(data, "likeCount", num(data, "count", 1)));
                listener.onEvent(LiveEvent.like(user, avatar, likes));
            }
            case "follow" -> listener.onEvent(LiveEvent.follow(user, avatar));
            case "share" -> listener.onEvent(LiveEvent.share(user, avatar));
            case "chat", "comment" -> {
                String text = firstNonEmpty(str(data, "comment"), str(data, "text"), "");
                listener.onEvent(LiveEvent.comment(user, avatar, text));
            }
            case "member", "join" -> listener.onEvent(LiveEvent.join(user, avatar));
            case "roomuser", "roomstats" -> {
                int viewers = num(data, "viewerCount", num(data, "viewers", 0));
                int totalLikes = num(data, "totalLikeCount", num(data, "likes", 0));
                listener.onRoomStats(viewers, totalLikes);
            }
            default -> {
            }
        }
    }

    @Override
    public void disconnect() {
        generation.incrementAndGet();
        manualStop = true;
        connected = false;
        WebSocketClient c = this.wsClient;
        this.wsClient = null;
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key)) return "";
        JsonElement el = o.get(key);
        if (el != null && el.isJsonPrimitive()) {
            try {
                return el.getAsString();
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    private static int num(JsonObject o, String key, int def) {
        if (o == null || !o.has(key)) return def;
        JsonElement el = o.get(key);
        if (el != null && el.isJsonPrimitive()) {
            try {
                return el.getAsInt();
            } catch (Exception ignored) {
            }
        }
        return def;
    }

    private static boolean bool(JsonObject o, String key, boolean def) {
        if (o == null || !o.has(key)) return def;
        JsonElement el = o.get(key);
        if (el != null && el.isJsonPrimitive()) {
            try {
                return el.getAsBoolean();
            } catch (Exception ignored) {
            }
        }
        return def;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return "";
    }
}
