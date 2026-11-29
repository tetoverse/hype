package com.hype.config;

public enum TriggerType {
    GIFT_NAME("Hediye (İsim)", "Gift (Name)"),
    GIFT_COIN_RANGE("Hediye (Coin Aralığı)", "Gift (Coin Range)"),
    LIKE_THRESHOLD("Beğeni Eşiği", "Like Threshold"),
    FOLLOW("Takip", "Follow"),
    SHARE("Paylaşım", "Share"),
    COMMENT_KEYWORD("Yorum Anahtar Kelime", "Comment Keyword"),
    JOIN("Yayına Katılım", "Stream Join"),
    VIEWER_MILESTONE("İzleyici Eşiği", "Viewer Milestone"),
    GOAL_REACHED("Hedef Dolunca", "Goal Reached");

    private final String labelTr;
    private final String labelEn;

    TriggerType(String labelTr, String labelEn) {
        this.labelTr = labelTr;
        this.labelEn = labelEn;
    }

    public String label(boolean tr) {
        return tr ? labelTr : labelEn;
    }
}
