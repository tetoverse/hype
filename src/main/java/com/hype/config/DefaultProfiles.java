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

        // 1. 300 Likes -> 2x Normal TNT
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

        // 2. Follow -> +8 Avatar Blocks
        HypeRule follow = new HypeRule();
        follow.id = "pit_follow";
        follow.name = "Takip -> +8 Blok";
        follow.gameModeFilter = GameModeType.PIT_TNT;
        follow.triggerType = TriggerType.FOLLOW;
        follow.showInGuide = true;
        follow.guideLabel = "Takip -> +8 Blok";
        follow.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PIT_FILL_BLOCKS, 8),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.experience_orb.pickup", "", 1)
        ));
        profile.rules.add(follow);

        // 3. Share -> Defuse Active TNT
        HypeRule share = new HypeRule();
        share.id = "pit_share_defuse";
        share.name = "Paylaşım -> TNT İmha Et";
        share.gameModeFilter = GameModeType.PIT_TNT;
        share.triggerType = TriggerType.SHARE;
        share.showInGuide = true;
        share.guideLabel = "Paylaşım -> TNT İmha";
        share.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PIT_DEFUSE_TNT, 1)
        ));
        profile.rules.add(share);

        // 4. Join -> Welcome Spark + 1 Block
        HypeRule join = new HypeRule();
        join.id = "pit_join_welcome";
        join.name = "Katılım -> Hoş Geldin +1 Blok";
        join.gameModeFilter = GameModeType.PIT_TNT;
        join.triggerType = TriggerType.JOIN;
        join.cooldownSec = 3.0;
        join.showInGuide = false;
        join.guideLabel = "Katılım -> +1 Blok";
        join.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PIT_WELCOME_SPARK, 1)
        ));
        profile.rules.add(join);

        // 5. Comment !tnt -> 1x TNT (10s cooldown)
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

        // 6. Rose -> 1x TNT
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

        // 7. GG -> 8s Pit Energy Shield
        HypeRule ggShield = new HypeRule();
        ggShield.id = "pit_gg_shield";
        ggShield.name = "GG -> 8s Kalkan";
        ggShield.gameModeFilter = GameModeType.PIT_TNT;
        ggShield.triggerType = TriggerType.GIFT_NAME;
        ggShield.giftName = "GG";
        ggShield.showInGuide = false;
        ggShield.guideLabel = "GG -> 8s Kalkan";
        ggShield.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PIT_SHIELD, 1, 1.0, "", "", 8)
        ));
        profile.rules.add(ggShield);

        // 8. Finger Heart -> 3x Fast TNT
        HypeRule heart = new HypeRule();
        heart.id = "pit_finger_heart";
        heart.name = "Finger Heart -> 3x Hızlı TNT";
        heart.gameModeFilter = GameModeType.PIT_TNT;
        heart.triggerType = TriggerType.GIFT_NAME;
        heart.giftName = "Finger Heart";
        heart.showInGuide = false;
        heart.guideLabel = "Finger Heart -> 3x Hızlı";
        heart.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_FAST, 3)
        ));
        profile.rules.add(heart);

        // 9. Doughnut -> Mega TNT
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

        // 10. 50-99 Coin -> Cluster TNT (splits into 5 sub-TNTs)
        HypeRule clusterGift = new HypeRule();
        clusterGift.id = "pit_cluster_50";
        clusterGift.name = "50+ Coin -> Küme TNT";
        clusterGift.gameModeFilter = GameModeType.PIT_TNT;
        clusterGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        clusterGift.minCoins = 50;
        clusterGift.maxCoins = 99;
        clusterGift.showInGuide = false;
        clusterGift.guideLabel = "50+ Coin -> Küme TNT";
        clusterGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_CLUSTER, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} KÜME TNT!")
        ));
        profile.rules.add(clusterGift);

        // 11. 100-249 Coin -> Staggered TNT Rain
        HypeRule rainGift = new HypeRule();
        rainGift.id = "pit_rain_100";
        rainGift.name = "100+ Coin -> TNT Yağmuru";
        rainGift.gameModeFilter = GameModeType.PIT_TNT;
        rainGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        rainGift.minCoins = 100;
        rainGift.maxCoins = 249;
        rainGift.showInGuide = true;
        rainGift.guideLabel = "100+ Coin -> TNT Yağmuru";
        rainGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_RAIN, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} TNT YAĞMURU!"),
            ActionSpec.simple(ActionType.FIREWORK, 2)
        ));
        profile.rules.add(rainGift);

        // 12. 250-499 Coin -> 3-Stage Drill TNT
        HypeRule drillGift = new HypeRule();
        drillGift.id = "pit_drill_250";
        drillGift.name = "250+ Coin -> Matkap TNT";
        drillGift.gameModeFilter = GameModeType.PIT_TNT;
        drillGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        drillGift.minCoins = 250;
        drillGift.maxCoins = 499;
        drillGift.showInGuide = false;
        drillGift.guideLabel = "250+ Coin -> Matkap TNT";
        drillGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_DRILL, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} MATKAP TNT!")
        ));
        profile.rules.add(drillGift);

        // 13. 500+ Coin -> Layer-Clearing Nuke TNT
        HypeRule nukeGift = new HypeRule();
        nukeGift.id = "pit_nuke_500";
        nukeGift.name = "500+ Coin -> Nükleer TNT";
        nukeGift.gameModeFilter = GameModeType.PIT_TNT;
        nukeGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        nukeGift.minCoins = 500;
        nukeGift.maxCoins = 999999;
        nukeGift.showInGuide = false;
        nukeGift.guideLabel = "500+ Coin -> Nükleer TNT";
        nukeGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.SPAWN_TNT_NUKE, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} NÜKLEER TNT!"),
            ActionSpec.simple(ActionType.FIREWORK, 3)
        ));
        profile.rules.add(nukeGift);

        // 14. Goal Reached -> Fireworks + Studio Banner + Pit Reset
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

        // --- Free Stream Interactions (NO comment triggers; comments stay in Live Feed HUD) ---
        HypeRule likes = new HypeRule();
        likes.id = "pk_likes_boost";
        likes.name = "100 Beğeni -> Hız + Zıplama";
        likes.gameModeFilter = GameModeType.PARKOUR;
        likes.triggerType = TriggerType.LIKE_THRESHOLD;
        likes.likeThreshold = 100;
        likes.showInGuide = true;
        likes.guideLabel = "100 Beğeni -> Hız + Zıplama";
        likes.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "speed", "", 6),
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "jump_boost", "", 6),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.player.levelup", "", 1)
        ));
        profile.rules.add(likes);

        HypeRule follow = new HypeRule();
        follow.id = "pk_follow_feather";
        follow.name = "Takip -> Yavaş Düşüş + Havai Fişek";
        follow.gameModeFilter = GameModeType.PARKOUR;
        follow.triggerType = TriggerType.FOLLOW;
        follow.showInGuide = true;
        follow.guideLabel = "Takip -> Tüy + Fişek";
        follow.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "slow_falling", "", 6),
            ActionSpec.simple(ActionType.FIREWORK, 1)
        ));
        profile.rules.add(follow);

        HypeRule share = new HypeRule();
        share.id = "pk_share_bridge";
        share.name = "Paylaşım -> 2 Adım Altın Köprü";
        share.gameModeFilter = GameModeType.PARKOUR;
        share.triggerType = TriggerType.SHARE;
        share.showInGuide = true;
        share.guideLabel = "Paylaşım -> Altın Köprü";
        share.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_GOLDEN_BRIDGE, 2, 1.0, "", "", 12),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.experience_orb.pickup", "", 1)
        ));
        profile.rules.add(share);

        HypeRule join = new HypeRule();
        join.id = "pk_join_welcome";
        join.name = "Katılım -> Hoş Geldin Parıltısı";
        join.gameModeFilter = GameModeType.PARKOUR;
        join.triggerType = TriggerType.JOIN;
        join.cooldownSec = 3.0;
        join.showInGuide = false;
        join.guideLabel = "Katılım -> Hoş Geldin";
        join.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_WELCOME_SPARK, 1)
        ));
        profile.rules.add(join);

        // --- TikTok Gifts (Escalating Chaos & Trolls) ---
        HypeRule rose = new HypeRule();
        rose.id = "pk_rose_kb";
        rose.name = "Rose -> Trol İtme";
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

        HypeRule tiktok = new HypeRule();
        tiktok.id = "pk_tiktok_jump";
        tiktok.name = "TikTok -> Yüksek Zıplama";
        tiktok.gameModeFilter = GameModeType.PARKOUR;
        tiktok.triggerType = TriggerType.GIFT_NAME;
        tiktok.giftName = "TikTok";
        tiktok.showInGuide = false;
        tiktok.guideLabel = "TikTok -> Zıplama";
        tiktok.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "jump_boost", "", 6)
        ));
        profile.rules.add(tiktok);

        HypeRule iceCream = new HypeRule();
        iceCream.id = "pk_icecream_ice";
        iceCream.name = "Ice Cream -> Buz Zemin";
        iceCream.gameModeFilter = GameModeType.PARKOUR;
        iceCream.triggerType = TriggerType.GIFT_NAME;
        iceCream.giftName = "Ice Cream Cone";
        iceCream.showInGuide = false;
        iceCream.guideLabel = "Ice Cream -> Buz Zemin";
        iceCream.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_ICE_FLOOR, 1)
        ));
        profile.rules.add(iceCream);

        HypeRule gg = new HypeRule();
        gg.id = "pk_gg_wall";
        gg.name = "GG -> Cam Duvar";
        gg.gameModeFilter = GameModeType.PARKOUR;
        gg.triggerType = TriggerType.GIFT_NAME;
        gg.giftName = "GG";
        gg.showInGuide = false;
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
        heart.showInGuide = false;
        heart.guideLabel = "Finger Heart -> Körlük";
        heart.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "blindness", "", 4)
        ));
        profile.rules.add(heart);

        HypeRule perfume = new HypeRule();
        perfume.id = "pk_perfume_dizzy";
        perfume.name = "Perfume -> Bulantı + Yavaşlık";
        perfume.gameModeFilter = GameModeType.PARKOUR;
        perfume.triggerType = TriggerType.GIFT_NAME;
        perfume.giftName = "Perfume";
        perfume.showInGuide = false;
        perfume.guideLabel = "Perfume -> Bulantı+Yavaş";
        perfume.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "nausea", "", 5),
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "slowness", "", 5)
        ));
        profile.rules.add(perfume);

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

        HypeRule midGift = new HypeRule();
        midGift.id = "pk_mid_ice_tnt";
        midGift.name = "50-199 Coin -> Buz + Güvenli TNT";
        midGift.gameModeFilter = GameModeType.PARKOUR;
        midGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        midGift.minCoins = 50;
        midGift.maxCoins = 199;
        midGift.showInGuide = true;
        midGift.guideLabel = "50+ Coin -> Buz + TNT";
        midGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_ICE_FLOOR, 1),
            ActionSpec.simple(ActionType.PARKOUR_SAFE_TNT, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} BUZ + TNT!")
        ));
        profile.rules.add(midGift);

        HypeRule highGift = new HypeRule();
        highGift.id = "pk_high_cp_back";
        highGift.name = "200-499 Coin -> 1 CP Geri At";
        highGift.gameModeFilter = GameModeType.PARKOUR;
        highGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        highGift.minCoins = 200;
        highGift.maxCoins = 499;
        highGift.showInGuide = false;
        highGift.guideLabel = "200+ Coin -> 1 CP Geri";
        highGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_CHECKPOINT_BACK, 1),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} 1 CP GERİ ATTI!"),
            new ActionSpec(ActionType.PLAY_SOUND, 1, 1.0, "entity.enderman.teleport", "", 1)
        ));
        profile.rules.add(highGift);

        HypeRule megaGift = new HypeRule();
        megaGift.id = "pk_mega_chaos";
        megaGift.name = "500+ Coin -> Gökyüzü Kaosu";
        megaGift.gameModeFilter = GameModeType.PARKOUR;
        megaGift.triggerType = TriggerType.GIFT_COIN_RANGE;
        megaGift.minCoins = 500;
        megaGift.maxCoins = 999999;
        megaGift.showInGuide = false;
        megaGift.guideLabel = "500+ Coin -> Gökyüzü Kaosu";
        megaGift.actions = new ArrayList<>(List.of(
            ActionSpec.simple(ActionType.PARKOUR_SAFE_TNT, 3),
            ActionSpec.simple(ActionType.PARKOUR_KNOCKBACK, 1),
            ActionSpec.simple(ActionType.FIREWORK, 3),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "{user} GÖKYÜZÜ KAOSU!")
        ));
        profile.rules.add(megaGift);

        HypeRule goal = new HypeRule();
        goal.id = "pk_goal_reward";
        goal.name = "Hedef Dolunca -> Altın Köprü";
        goal.gameModeFilter = GameModeType.PARKOUR;
        goal.triggerType = TriggerType.GOAL_REACHED;
        goal.showInGuide = false;
        goal.guideLabel = "Hedef -> Altın Köprü";
        goal.actions = new ArrayList<>(List.of(
            new ActionSpec(ActionType.PARKOUR_GOLDEN_BRIDGE, 3, 1.0, "", "", 15),
            new ActionSpec(ActionType.PARKOUR_EFFECT, 1, 1.0, "speed", "", 8),
            ActionSpec.simple(ActionType.FIREWORK, 3),
            ActionSpec.text(ActionType.TITLE_ANNOUNCE, "HEDEF TAMAMLANDI!")
        ));
        profile.rules.add(goal);

        return profile;
    }
}
