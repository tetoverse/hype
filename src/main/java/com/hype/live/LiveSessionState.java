package com.hype.live;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
        long expiresAtMs,
        int comboCount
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

    public record StudioBanner(
        String title,
        String subtitle,
        String tag,
        int accentArgb,
        long createdAtMs,
        long expiresAtMs
    ) {}

    private volatile ConnectionStatus status = ConnectionStatus.DISCONNECTED;
    private volatile String statusDetail = "";
    private volatile String activeUsername = "";
    private volatile int viewers = 0;
    private volatile long totalLikes = 0;
    private volatile long totalDiamonds = 0;

    private volatile String latestAvatarUser = "";
    private volatile String latestAvatarUrl = "";
    private volatile long lastLikeBumpMs = 0L;
    private volatile long lastDiamondBumpMs = 0L;
    private volatile long lastFeedBumpMs = 0L;
    private volatile int lastLikeDelta = 0;
    private volatile int lastDiamondDelta = 0;

    private final Deque<Long> recentEventTimestamps = new ArrayDeque<>();
    private final Deque<BigAlert> activeAlerts = new ArrayDeque<>();
    private final Deque<FeedEntry> feed = new ArrayDeque<>();
    private final Map<String, GifterScore> gifters = new LinkedHashMap<>();
    private volatile StudioBanner activeBanner = null;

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
        if (delta > 0) {
            this.totalLikes += delta;
            this.lastLikeDelta = delta;
            this.lastLikeBumpMs = System.currentTimeMillis();
            markActivity(this.lastLikeBumpMs);
        }
    }

    public synchronized void syncRoomLikes(int roomTotalLikes) {
        if (roomTotalLikes > this.totalLikes) {
            this.lastLikeDelta = (int) Math.min(99999L, roomTotalLikes - this.totalLikes);
            this.totalLikes = roomTotalLikes;
            this.lastLikeBumpMs = System.currentTimeMillis();
        }
    }

    public long getTotalDiamonds() {
        return totalDiamonds;
    }

    public synchronized void addDiamonds(int delta) {
        if (delta > 0) {
            this.totalDiamonds += delta;
            this.lastDiamondDelta = delta;
            this.lastDiamondBumpMs = System.currentTimeMillis();
            markActivity(this.lastDiamondBumpMs);
        }
    }

    public long getLastLikeBumpMs() {
        return lastLikeBumpMs;
    }

    public int getLastLikeDelta() {
        return lastLikeDelta;
    }

    public long getLastDiamondBumpMs() {
        return lastDiamondBumpMs;
    }

    public int getLastDiamondDelta() {
        return lastDiamondDelta;
    }

    public long getLastFeedBumpMs() {
        return lastFeedBumpMs;
    }

    private void markActivity(long now) {
        recentEventTimestamps.addLast(now);
        while (!recentEventTimestamps.isEmpty() && now - recentEventTimestamps.peekFirst() > 8000L) {
            recentEventTimestamps.removeFirst();
        }
    }

    public synchronized int getRecentActivityCount() {
        long now = System.currentTimeMillis();
        while (!recentEventTimestamps.isEmpty() && now - recentEventTimestamps.peekFirst() > 8000L) {
            recentEventTimestamps.removeFirst();
        }
        return recentEventTimestamps.size();
    }

    public double getEventsPerSecond() {
        return getRecentActivityCount() / 8.0;
    }

    /**
     * Returns an array of event counts across the most recent `buckets` x 500ms windows (oldest -> newest).
     */
    public synchronized int[] getActivitySparkline(int buckets) {
        int n = Math.max(2, buckets);
        int[] out = new int[n];
        long now = System.currentTimeMillis();
        while (!recentEventTimestamps.isEmpty() && now - recentEventTimestamps.peekFirst() > 8000L) {
            recentEventTimestamps.removeFirst();
        }
        long winMs = n * 500L;
        for (long ts : recentEventTimestamps) {
            long age = now - ts;
            if (age < 0L || age >= winMs) continue;
            int idxFromEnd = (int) (age / 500L);
            int idx = (n - 1) - idxFromEnd;
            if (idx >= 0 && idx < n) {
                out[idx]++;
            }
        }
        return out;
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
        pushGiftAlert(viewerName, giftLabel, actionSummary, coins, avatarUrl, spotlight, durationSec, maxRetained, 6000);
    }

    public synchronized void pushGiftAlert(
        String viewerName,
        String giftLabel,
        String actionSummary,
        int coins,
        String avatarUrl,
        boolean spotlight,
        float durationSec,
        int maxRetained,
        int comboWindowMs
    ) {
        long now = System.currentTimeMillis();
        long durMs = Math.max(1000L, (long) (durationSec * 1000f));
        String safeViewer = viewerName == null ? "Viewer" : viewerName;
        String safeGift = giftLabel == null ? "Gift" : giftLabel;
        String safeAction = actionSummary == null ? "" : actionSummary;
        String safeAvatar = avatarUrl == null ? "" : avatarUrl;
        int safeCoins = Math.max(0, coins);

        activeAlerts.removeIf(a -> a == null || now > a.expiresAtMs());

        if (comboWindowMs > 0) {
            List<BigAlert> rebuilt = new ArrayList<>(activeAlerts.size());
            BigAlert merged = null;
            String vKey = safeViewer.toLowerCase(Locale.ROOT).trim();
            String gKey = baseGiftKey(safeGift);
            for (BigAlert existing : activeAlerts) {
                boolean sameSender = existing.viewerName().toLowerCase(Locale.ROOT).trim().equals(vKey);
                boolean sameGift = baseGiftKey(existing.giftLabel()).equals(gKey);
                if (merged == null && sameSender && sameGift && (now - existing.createdAtMs()) <= comboWindowMs) {
                    merged = new BigAlert(
                        safeViewer,
                        safeGift,
                        safeAction.isBlank() ? existing.actionSummary() : safeAction,
                        existing.coins() + safeCoins,
                        safeAvatar.isBlank() ? existing.avatarUrl() : safeAvatar,
                        existing.spotlight() || spotlight,
                        now,
                        now + durMs,
                        existing.comboCount() + 1
                    );
                } else {
                    rebuilt.add(existing);
                }
            }
            if (merged != null) {
                activeAlerts.clear();
                activeAlerts.add(merged);
                activeAlerts.addAll(rebuilt);
                return;
            }
        }

        activeAlerts.addFirst(new BigAlert(
            safeViewer,
            safeGift,
            safeAction,
            safeCoins,
            safeAvatar,
            spotlight,
            now,
            now + durMs,
            1
        ));
        int cap = Math.max(1, Math.min(8, maxRetained));
        while (activeAlerts.size() > cap) {
            activeAlerts.removeLast();
        }
    }

    private static String baseGiftKey(String label) {
        if (label == null) return "";
        String lower = label.toLowerCase(Locale.ROOT).trim();
        int mulIdx = lower.lastIndexOf(" x");
        if (mulIdx > 0) {
            return lower.substring(0, mulIdx).trim();
        }
        return lower;
    }

    public synchronized void pushFeed(String text, int accentType) {
        pushFeed(text, "", accentType);
    }

    public synchronized void pushFeed(String text, String avatarUrl, int accentType) {
        long now = System.currentTimeMillis();
        this.lastFeedBumpMs = now;
        markActivity(now);
        feed.addFirst(new FeedEntry(
            text == null ? "" : text,
            avatarUrl == null ? "" : avatarUrl,
            now,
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

    public void pushStudioBanner(String title, String subtitle, String tag, int accentArgb, float durationSec) {
        if (title == null || title.isBlank()) return;
        long now = System.currentTimeMillis();
        long durMs = Math.max(1200L, (long) (Math.max(1.2f, durationSec) * 1000f));
        this.activeBanner = new StudioBanner(
            title,
            subtitle == null ? "" : subtitle,
            tag == null ? "" : tag,
            accentArgb,
            now,
            now + durMs
        );
    }

    public StudioBanner getActiveBanner() {
        StudioBanner b = this.activeBanner;
        if (b == null) return null;
        if (System.currentTimeMillis() >= b.expiresAtMs()) {
            this.activeBanner = null;
            return null;
        }
        return b;
    }

    public void clearStudioBanner() {
        this.activeBanner = null;
    }

    public synchronized void resetSessionStats() {
        viewers = 0;
        totalLikes = 0;
        totalDiamonds = 0;
        feed.clear();
        gifters.clear();
        activeAlerts.clear();
        recentEventTimestamps.clear();
        activeBanner = null;
        lastLikeBumpMs = 0L;
        lastDiamondBumpMs = 0L;
        lastFeedBumpMs = 0L;
    }
}
