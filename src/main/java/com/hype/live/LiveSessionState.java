package com.hype.live;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe snapshot of live stream metrics, feed entries (with avatars),
 * leaderboard, and multi-card stacked gift alerts.
 */
public class LiveSessionState {
    public enum ConnectionStatus {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    public record FeedEntry(String text, String avatarUrl, long timestampMs, int accentType) {}

    public record GifterScore(String name, String avatarUrl, long coins) {}

    public record BigAlert(
        String viewerName,
        String giftLabel,
        String actionSummary,
        int coins,
        String avatarUrl,
        boolean spotlight,
        long createdAtMs,
        long expiresAtMs
    ) {
        public String title() {
            return viewerName;
        }

        public String subtitle() {
            return actionSummary == null || actionSummary.isBlank()
                ? giftLabel
                : (giftLabel + " -> " + actionSummary);
        }
    }

    private volatile ConnectionStatus status = ConnectionStatus.DISCONNECTED;
    private volatile String statusDetail = "";
    private volatile String activeUsername = "";
    private volatile int viewers = 0;
    private volatile long totalLikes = 0;
    private volatile long totalDiamonds = 0;

    private volatile String latestAvatarUser = "";
    private volatile String latestAvatarUrl = "";

    private final Deque<BigAlert> activeAlerts = new ArrayDeque<>();
    private final Deque<FeedEntry> feed = new ArrayDeque<>();
    private final Map<String, GifterScore> gifters = new LinkedHashMap<>();

    public ConnectionStatus getStatus() {
        return status;
    }

    public void setStatus(ConnectionStatus status, String detail) {
        this.status = status;
        this.statusDetail = detail == null ? "" : detail;
    }

    public String getStatusDetail() {
        return statusDetail;
    }

    public String getActiveUsername() {
        return activeUsername;
    }

    public void setActiveUsername(String activeUsername) {
        this.activeUsername = activeUsername == null ? "" : activeUsername;
    }

    public int getViewers() {
        return viewers;
    }

    public void setViewers(int viewers) {
        this.viewers = Math.max(0, viewers);
    }

    public long getTotalLikes() {
        return totalLikes;
    }

    public synchronized void addLikes(int delta) {
        this.totalLikes += Math.max(0, delta);
    }

    public synchronized void syncRoomLikes(int roomTotalLikes) {
        if (roomTotalLikes > this.totalLikes) {
            this.totalLikes = roomTotalLikes;
        }
    }

    public long getTotalDiamonds() {
        return totalDiamonds;
    }

    public synchronized void addDiamonds(int delta) {
        this.totalDiamonds += Math.max(0, delta);
    }

    public String getLatestAvatarUser() {
        return latestAvatarUser;
    }

    public String getLatestAvatarUrl() {
        return latestAvatarUrl;
    }

    public void setLatestAvatar(String user, String url) {
        this.latestAvatarUser = user == null ? "" : user;
        this.latestAvatarUrl = url == null ? "" : url;
    }

    public synchronized BigAlert getActiveBigAlert() {
        List<BigAlert> list = getActiveAlerts(1);
        return list.isEmpty() ? null : list.get(0);
    }

    public synchronized List<BigAlert> getActiveAlerts(int maxCards) {
        long now = System.currentTimeMillis();
        activeAlerts.removeIf(a -> a == null || now > a.expiresAtMs());
        List<BigAlert> out = new ArrayList<>(Math.max(1, maxCards));
        for (BigAlert a : activeAlerts) {
            out.add(a);
            if (out.size() >= Math.max(1, maxCards)) {
                break;
            }
        }
        return out;
    }

    public void triggerBigAlert(String title, String subtitle, String avatarUrl, float durationSec) {
        pushGiftAlert(title, subtitle, "", 0, avatarUrl, true, durationSec, 5);
    }

    public synchronized void pushGiftAlert(
        String viewerName,
        String giftLabel,
        String actionSummary,
        int coins,
        String avatarUrl,
        boolean spotlight,
        float durationSec,
        int maxRetained
    ) {
        long now = System.currentTimeMillis();
        long durMs = Math.max(1000L, (long) (durationSec * 1000f));
        activeAlerts.removeIf(a -> a == null || now > a.expiresAtMs());
        activeAlerts.addFirst(new BigAlert(
            viewerName == null ? "Viewer" : viewerName,
            giftLabel == null ? "Gift" : giftLabel,
            actionSummary == null ? "" : actionSummary,
            Math.max(0, coins),
            avatarUrl == null ? "" : avatarUrl,
            spotlight,
            now,
            now + durMs
        ));
        int cap = Math.max(1, Math.min(8, maxRetained));
        while (activeAlerts.size() > cap) {
            activeAlerts.removeLast();
        }
    }

    public synchronized void pushFeed(String text, int accentType) {
        pushFeed(text, "", accentType);
    }

    public synchronized void pushFeed(String text, String avatarUrl, int accentType) {
        feed.addFirst(new FeedEntry(
            text == null ? "" : text,
            avatarUrl == null ? "" : avatarUrl,
            System.currentTimeMillis(),
            accentType
        ));
        while (feed.size() > 30) {
            feed.removeLast();
        }
    }

    public synchronized List<FeedEntry> getFeedSnapshot(int maxRows) {
        List<FeedEntry> out = new ArrayList<>(Math.max(1, maxRows));
        for (FeedEntry e : feed) {
            out.add(e);
            if (out.size() >= maxRows) break;
        }
        return out;
    }

    public synchronized void recordGifter(String name, String avatarUrl, int coins) {
        if (name == null || name.isBlank() || coins <= 0) return;
        GifterScore prev = gifters.get(name);
        long total = (prev == null ? 0 : prev.coins()) + coins;
        String url = (avatarUrl != null && !avatarUrl.isBlank()) ? avatarUrl : (prev == null ? "" : prev.avatarUrl());
        gifters.put(name, new GifterScore(name, url, total));
    }

    public synchronized List<GifterScore> getTopGifters(int maxRows) {
        return gifters.values().stream()
            .sorted(Comparator.comparingLong(GifterScore::coins).reversed())
            .limit(Math.max(1, maxRows))
            .toList();
    }

    public synchronized void resetSessionStats() {
        viewers = 0;
        totalLikes = 0;
        totalDiamonds = 0;
        feed.clear();
        gifters.clear();
        activeAlerts.clear();
    }
}
