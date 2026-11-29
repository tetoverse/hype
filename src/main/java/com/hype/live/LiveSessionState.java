package com.hype.live;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe snapshot of live stream metrics, feed entries, leaderboard, and latest avatar.
 */
public class LiveSessionState {
    public enum ConnectionStatus {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    public record FeedEntry(String text, long timestampMs, int accentType) {}

    public record GifterScore(String name, String avatarUrl, long coins) {}

    public record BigAlert(String title, String subtitle, String avatarUrl, long expiresAtMs) {}

    private volatile ConnectionStatus status = ConnectionStatus.DISCONNECTED;
    private volatile String statusDetail = "";
    private volatile String activeUsername = "";
    private volatile int viewers = 0;
    private volatile long totalLikes = 0;
    private volatile long totalDiamonds = 0;

    private volatile String latestAvatarUser = "";
    private volatile String latestAvatarUrl = "";
    private volatile BigAlert activeBigAlert = null;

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

    public BigAlert getActiveBigAlert() {
        BigAlert alert = this.activeBigAlert;
        if (alert != null && System.currentTimeMillis() > alert.expiresAtMs()) {
            this.activeBigAlert = null;
            return null;
        }
        return alert;
    }

    public void triggerBigAlert(String title, String subtitle, String avatarUrl, float durationSec) {
        long ms = Math.max(1000L, (long) (durationSec * 1000f));
        this.activeBigAlert = new BigAlert(title, subtitle, avatarUrl == null ? "" : avatarUrl, System.currentTimeMillis() + ms);
    }

    public synchronized void pushFeed(String text, int accentType) {
        feed.addFirst(new FeedEntry(text, System.currentTimeMillis(), accentType));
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
        activeBigAlert = null;
    }
}
