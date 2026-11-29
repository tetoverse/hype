package com.hype.live;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.hype.HypeMod;
import com.hype.config.HypeConfig;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Backup WebSocket / TikFinity JSON provider.
 */
public class WebSocketLiveProvider implements LiveProvider {
    private static final Gson GSON = new Gson();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "hype-ws-live");
        t.setDaemon(true);
        return t;
    });

    private volatile WebSocketClient wsClient;
    private volatile boolean connected;
    private volatile boolean manualStop;

    @Override
    public void connect(HypeConfig.ConnectionConfig config, Listener listener) {
        disconnect();
        manualStop = false;
        String url = config.websocketUrl == null ? "ws://localhost:21213/" : config.websocketUrl.trim();
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception e) {
            listener.onError("Invalid WebSocket URL");
            return;
        }
        listener.onConnecting();
        openSocket(uri, config, listener);
    }

    private void openSocket(URI uri, HypeConfig.ConnectionConfig config, Listener listener) {
        WebSocketClient client = new WebSocketClient(uri) {
            @Override
            public void onOpen(ServerHandshake handshake) {
                connected = true;
                listener.onConnected(uri.toString());
            }

            @Override
            public void onMessage(String message) {
                try {
                    parseMessage(message, listener);
                } catch (Exception e) {
                    HypeMod.LOGGER.debug("Ignoring malformed WS message: {}", e.getMessage());
                }
            }

            @Override
            public void onClose(int code, String reason, boolean remote) {
                connected = false;
                listener.onDisconnected(reason == null || reason.isBlank() ? "Closed" : reason);
                if (!manualStop && config.autoReconnect) {
                    scheduler.schedule(() -> {
                        if (!manualStop) {
                            openSocket(uri, config, listener);
                        }
                    }, Math.max(1, config.reconnectDelaySec), TimeUnit.SECONDS);
                }
            }

            @Override
            public void onError(Exception ex) {
                listener.onError(ex == null ? "WebSocket error" : ex.getMessage());
            }
        };
        this.wsClient = client;
        client.connect();
    }

    private static void parseMessage(String raw, Listener listener) {
        JsonObject root = GSON.fromJson(raw, JsonObject.class);
        if (root == null) return;
        String event = str(root, "event");
        if (event.isEmpty()) event = str(root, "type");
        JsonObject data = root.has("data") && root.get("data").isJsonObject()
            ? root.getAsJsonObject("data")
            : root;

        String user = firstNonEmpty(str(data, "nickname"), str(data, "uniqueId"), str(data, "username"), "Viewer");
        String avatar = firstNonEmpty(str(data, "profilePictureUrl"), str(data, "avatarUrl"), "");

        switch (event.toLowerCase()) {
            case "gift" -> {
                String giftName = firstNonEmpty(str(data, "giftName"), str(data, "name"), "Rose");
                int repeat = Math.max(1, num(data, "repeatCount", num(data, "count", 1)));
                int coins = Math.max(0, num(data, "diamondCount", num(data, "coins", GiftCatalog.lookupCoins(giftName))));
                boolean repeatEnd = !data.has("repeatEnd") || data.get("repeatEnd").getAsBoolean();
                if (repeatEnd) {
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
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static int num(JsonObject o, String key, int def) {
        if (o.has(key) && o.get(key).isJsonPrimitive()) {
            try {
                return o.get(key).getAsInt();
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
