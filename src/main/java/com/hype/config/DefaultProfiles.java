package com.hype.config;

import java.util.ArrayList;
import java.util.List;

public final class DefaultProfiles {
    private DefaultProfiles() {}

    public static List<RuleProfile> createAll() {
        return List.of(createPitClassic(), createParkourChaos());
    }

    public static RuleProfile createPitClassic() {
        RuleProfile profile = new RuleProfile();
        profile.id = "tnt_cukur_klasik";
        profile.name = "TNT Çukur Klasik";
        profile.gameMode = GameModeType.PIT_TNT;

        // 300 Likes -> 2x Normal TNT (explicitly requested default)
        HypeRule likes = new HypeRule();
        likes.id = "pit_likes_300";
        likes.name = "300 Beğeni -> 2x TNT";
        likes.gameModeFilter = GameModeType.PIT_TNT;
        likes.triggerType = TriggerType.LIKE_THRESHOLD;
        likes.likeThreshold = 300;
        likes.showInGuide = true;
        likes.guideLabel = "300 Beğeni -> 2x TNT";
        likes.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 2),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.tnt.primed", "", 1)
        ));
        profile.rules.add(likes);

        HypeRule rose = new HypeRule();
        rose.id = "pit_rose";
        rose.name = "Rose -> 1x TNT";
        rose.gameModeFilter = GameModeType.PIT_TNT;
        rose.triggerType = TriggerType.GIFT_NAME;
        rose.giftName = "Rose";
        rose.showInGuide = true;
        rose.guideLabel = "Rose -> 1x TNT";
        rose.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1)
        ));
        profile.rules.add(rose);

        HypeRule heart = new HypeRule();
        heart.id = "pit_finger_heart";
        heart.name = "Finger Heart -> 3x Hızlı TNT";
        heart.gameModeFilter = GameModeType.PIT_TNT;
        heart.triggerType = TriggerType.GIFT_NAME;
        heart.giftName = "Finger Heart";
        heart.showInGuide = true;
        heart.guideLabel = "Finger Heart -> 3x Hızlı TNT";
        heart.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_FAST, 3)
        ));
        profile.rules.add(heart);

        HypeRule donut = new HypeRule();
        donut.id = "pit_doughnut";
        donut.name = "Doughnut -> Mega TNT";
        donut.gameModeFilter = GameModeType.PIT_TNT;
        donut.triggerType = TriggerType.GIFT_NAME;
        donut.giftName = "Doughnut";
        donut.showInGuide = true;
        donut.guideLabel = "Doughnut -> Mega TNT";
        donut.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_MEGA, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} MEGA TNT!"),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.wither.spawn", "", 1)
        ));
        profile.rules.add(donut);

        HypeRule bigGift = new HypeRule();
        bigGift.id = "pit_big_gift";
        bigGift.name = "100+ Coin -> TNT Yağmuru";
        bigGift.gameModeFilter = GameModeType.PIT_TNT;
        bigGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        bigGift.minCoins = 100;
        bigGift.maxCoins = 999999;
        bigGift.showInGuide = true;
        bigGift.guideLabel = "100+ Coin -> TNT Yağmuru";
        bigGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_RAIN, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} TNT YAĞMURU!"),
            ActionSpec.simple(ActionType.FIREWORK, 2),
            ActionSpec.text(ActionType.TTS_SPEAK, "{user} {count} {gift} gönderdi")
        ));
        profile.rules.add(bigGift);

        HypeRule follow = new HypeRule();
        follow.id = "pit_follow";
        follow.name = "Takip -> +5 Blok";
        follow.gameModeFilter = GameModeType.PIT_TNT;
        follow.triggerType = TriggerType.FOLLOW;
        follow.showInGuide = true;
        follow.guideLabel = "Takip -> +5 Blok";
        follow.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PIT_FILL_BLOCKS, 5),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.experience_orb.pickup", "", 1)
        ));
        profile.rules.add(follow);

        HypeRule comment = new HypeRule();
        comment.id = "pit_comment_tnt";
        comment.name = "Yorum !tnt -> 1x TNT";
        comment.gameModeFilter = GameModeType.PIT_TNT;
        comment.triggerType = TriggerType.COMMENT_KEYWORD;
        comment.commentKeyword = "!tnt";
        comment.cooldownSec = 10.0;
        comment.showInGuide = false;
        comment.guideLabel = "!tnt -> 1x TNT";
        comment.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1)
        ));
        profile.rules.add(comment);

        HypeRule goal = new HypeRule();
        goal.id = "pit_goal_reset";
        goal.name = "Hedef Dolunca -> Sıfırla";
        goal.gameModeFilter = GameModeType.PIT_TNT;
        goal.triggerType = TriggerType.GOAL_REACHED;
        goal.showInGuide = false;
        goal.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.FIREWORK, 3),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "HEDEF TAMAMLANDI!"),
            ActionSpec.simple(ActionType.PIT_RESET, 1)
        ));
        profile.rules.add(goal);

        return profile;
    }

    public static RuleProfile createParkourChaos() {
        RuleProfile profile = new RuleProfile();
        profile.id = "parkur_kaos";
        profile.name = "Parkur Kaos";
        profile.gameMode = GameModeType.PARKOUR;

        HypeRule rose = new HypeRule();
        rose.id = "pk_rose_kb";
        rose.name = "Rose -> İtme";
        rose.gameModeFilter = GameModeType.PARKOUR;
        rose.triggerType = TriggerType.GIFT_NAME;
        rose.giftName = "Rose";
        rose.showInGuide = true;
        rose.guideLabel = "Rose -> Trol İtme";
        rose.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_KNOCKBACK, 1),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.player.attack.knockback", "", 1)
        ));
        profile.rules.add(rose);

        HypeRule gg = new HypeRule();
        gg.id = "pk_gg_wall";
        gg.name = "GG -> Cam Duvar";
        gg.gameModeFilter = GameModeType.PARKOUR;
        gg.triggerType = TriggerType.GIFT_NAME;
        gg.giftName = "GG";
        gg.showInGuide = true;
        gg.guideLabel = "GG -> Cam Duvar";
        gg.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_GLASS_WALL, 1)
        ));
        profile.rules.add(gg);

        HypeRule heart = new HypeRule();
        heart.id = "pk_heart_blind";
        heart.name = "Finger Heart -> Körlük";
        heart.gameModeFilter = GameModeType.PARKOUR;
        heart.triggerType = TriggerType.GIFT_NAME;
        heart.giftName = "Finger Heart";
        heart.showInGuide = true;
        heart.guideLabel = "Finger Heart -> Körlük";
        heart.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "blindness", "", 4)
        ));
        profile.rules.add(heart);

        HypeRule donut = new HypeRule();
        donut.id = "pk_donut_vanish";
        donut.name = "Doughnut -> Altındaki Blok Sil";
        donut.gameModeFilter = GameModeType.PARKOUR;
        donut.triggerType = TriggerType.GIFT_NAME;
        donut.giftName = "Doughnut";
        donut.showInGuide = true;
        donut.guideLabel = "Doughnut -> Blok Yok Et";
        donut.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_VANISH_UNDER, 1),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "block.glass.break", "", 1)
        ));
        profile.rules.add(donut);

        HypeRule big = new HypeRule();
        big.id = "pk_big_ice_tnt";
        big.name = "50+ Coin -> Buz + Güvenli TNT";
        big.gameModeFilter = GameModeType.PARKOUR;
        big.triggerType = TriggerType.GIFT_COIN_RANGE;
        big.minCoins = 50;
        big.maxCoins = 999999;
        big.showInGuide = true;
        big.guideLabel = "50+ Coin -> Buz + TNT";
        big.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_ICE_FLOOR, 1),
            ActionSpec.simple(ActionType.PARKOUR_SAFE_TNT, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} BUZ + TNT!")
        ));
        profile.rules.add(big);

        HypeRule likes = new HypeRule();
        likes.id = "pk_likes_speed";
        likes.name = "200 Beğeni -> Hız Desteği";
        likes.gameModeFilter = GameModeType.PARKOUR;
        likes.triggerType = TriggerType.LIKE_THRESHOLD;
        likes.likeThreshold = 200;
        likes.showInGuide = true;
        likes.guideLabel = "200 Beğeni -> Hız";
        likes.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "speed", "", 6),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.player.levelup", "", 1)
        ));
        profile.rules.add(likes);

        HypeRule follow = new HypeRule();
        follow.id = "pk_follow_feather";
        follow.name = "Takip -> Yavaş Düşüş";
        follow.gameModeFilter = GameModeType.PARKOUR;
        follow.triggerType = TriggerType.FOLLOW;
        follow.showInGuide = true;
        follow.guideLabel = "Takip -> Yavaş Düşüş";
        follow.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "slow_falling", "", 6)
        ));
        profile.rules.add(follow);

        return profile;
    }
}
