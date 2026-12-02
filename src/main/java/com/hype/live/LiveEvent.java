package com.hype.live;

public record LiveEvent(
    LiveEventType type,
    String username,
    String displayName,
    String avatarUrl,
    String giftName,
    int count,
    int coins,
    String commentText,
    int viewers,
    long timestampMs
) {
    public String effectiveName() {
        if (displayName != null && !displayName.isBlank()) return displayName;
        if (username != null && !username.isBlank()) return username;
        return "Viewer";
    }

    public int totalCoins() {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, coins) * Math.max(1, count));
    }

    public static LiveEvent gift(String user, String avatarUrl, String giftName, int count, int coinsEach) {
        return new LiveEvent(LiveEventType.GIFT, user, user, safe(avatarUrl), safe(giftName), Math.max(1, count), Math.max(0, coinsEach), "", 0, System.currentTimeMillis());
    }

    public static LiveEvent like(String user, String avatarUrl, int count) {
        return new LiveEvent(LiveEventType.LIKE, user, user, safe(avatarUrl), "", Math.max(1, count), 0, "", 0, System.currentTimeMillis());
    }

    public static LiveEvent follow(String user, String avatarUrl) {
        return new LiveEvent(LiveEventType.FOLLOW, user, user, safe(avatarUrl), "", 1, 0, "", 0, System.currentTimeMillis());
    }

    public static LiveEvent share(String user, String avatarUrl) {
        return new LiveEvent(LiveEventType.SHARE, user, user, safe(avatarUrl), "", 1, 0, "", 0, System.currentTimeMillis());
    }

    public static LiveEvent comment(String user, String avatarUrl, String text) {
        return new LiveEvent(LiveEventType.COMMENT, user, user, safe(avatarUrl), "", 1, 0, text == null ? "" : text, 0, System.currentTimeMillis());
    }

    public static LiveEvent join(String user, String avatarUrl) {
        return new LiveEvent(LiveEventType.JOIN, user, user, safe(avatarUrl), "", 1, 0, "", 0, System.currentTimeMillis());
    }

    public static LiveEvent viewers(int viewers) {
        return new LiveEvent(LiveEventType.VIEWER_MILESTONE, "System", "System", "", "", 1, 0, "", viewers, System.currentTimeMillis());
    }

    public static LiveEvent goalReached() {
        return new LiveEvent(LiveEventType.GOAL_REACHED, "System", "System", "", "", 1, 0, "", 0, System.currentTimeMillis());
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
