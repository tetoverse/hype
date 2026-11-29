package com.hype.config;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class HypeRule {
    public String id = UUID.randomUUID().toString().substring(0, 8);
    public String name = "Yeni Kural";
    public boolean enabled = true;
    public GameModeType gameModeFilter = GameModeType.ALL;
    public TriggerType triggerType = TriggerType.GIFT_NAME;

    public String giftName = "Rose";
    public int minCoins = 1;
    public int maxCoins = 999999;
    public int likeThreshold = 300;
    public String commentKeyword = "!tnt";
    public int viewerThreshold = 50;
    public double cooldownSec = 0.0;

    public boolean showInGuide = true;
    public String guideLabel = "";

    public List<ActionSpec> actions = new ArrayList<>();

    public HypeRule copy() {
        HypeRule r = new HypeRule();
        r.id = UUID.randomUUID().toString().substring(0, 8);
        r.name = this.name;
        r.enabled = this.enabled;
        r.gameModeFilter = this.gameModeFilter;
        r.triggerType = this.triggerType;
        r.giftName = this.giftName;
        r.minCoins = this.minCoins;
        r.maxCoins = this.maxCoins;
        r.likeThreshold = this.likeThreshold;
        r.commentKeyword = this.commentKeyword;
        r.viewerThreshold = this.viewerThreshold;
        r.cooldownSec = this.cooldownSec;
        r.showInGuide = this.showInGuide;
        r.guideLabel = this.guideLabel;
        r.actions = new ArrayList<>();
        if (this.actions != null) {
            for (ActionSpec a : this.actions) {
                r.actions.add(a.copy());
            }
        }
        return r;
    }

    public String triggerSummary(boolean tr) {
        return switch (triggerType) {
            case GIFT_NAME -> (giftName == null || giftName.isBlank() ? "*" : giftName);
            case GIFT_COIN_RANGE -> minCoins + "-" + maxCoins + " coin";
            case LIKE_THRESHOLD -> likeThreshold + (tr ? " beğeni" : " likes");
            case FOLLOW -> tr ? "Takip" : "Follow";
            case SHARE -> tr ? "Paylaşım" : "Share";
            case COMMENT_KEYWORD -> "\"" + commentKeyword + "\"";
            case JOIN -> tr ? "Katılım" : "Join";
            case VIEWER_MILESTONE -> viewerThreshold + (tr ? " izleyici" : " viewers");
            case GOAL_REACHED -> tr ? "Hedef Dolunca" : "Goal Reached";
        };
    }
}
