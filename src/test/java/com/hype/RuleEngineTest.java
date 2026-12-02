package com.hype;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.DefaultProfiles;
import com.hype.config.GameModeType;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;
import com.hype.live.LiveEvent;
import com.hype.live.QueuedAction;
import com.hype.live.RuleEngine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RuleEngineTest {

    @Test
    void likes300Spawns2TntAndCarryoverWorks() {
        RuleEngine engine = new RuleEngine();
        RuleProfile profile = DefaultProfiles.createPitClassic();

        // 150 likes -> nothing yet
        List<QueuedAction> r1 = engine.evaluate(LiveEvent.like("Ali", "", 150), profile, GameModeType.PIT_TNT);
        assertTrue(r1.isEmpty());

        // +150 likes -> total 300 -> 2x Normal TNT + sound
        List<QueuedAction> r2 = engine.evaluate(LiveEvent.like("Ali", "", 150), profile, GameModeType.PIT_TNT);
        assertTrue(r2.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NORMAL && q.spec().intValue == 2));

        // +600 likes -> 2 triggers -> 4x Normal TNT
        List<QueuedAction> r3 = engine.evaluate(LiveEvent.like("Veli", "", 600), profile, GameModeType.PIT_TNT);
        assertTrue(r3.stream().anyMatch(q -> q.spec().type == ActionType.SPAWN_TNT_NORMAL && q.spec().intValue == 4));
    }

    @Test
    void giftScalingCoinRangeKeywordCooldownAndModeFilter() {
        RuleEngine engine = new RuleEngine();
        RuleProfile profile = DefaultProfiles.createPitClassic();

        // Rose x5 -> 5x Normal TNT
        List<QueuedAction> rose = engine.evaluate(LiveEvent.gift("Ayse", "", "Rose", 5, 1), profile, GameModeType.PIT_TNT);
        assertEquals(1, rose.size());
        assertEquals(ActionType.SPAWN_TNT_NORMAL, rose.get(0).spec().type);
        assertEquals(5, rose.get(0).spec().intValue);

        // Coin range 100+ (Lion = 29999) -> multi-action chain (Rain + Title + Firework)
        List<QueuedAction> lion = engine.evaluate(LiveEvent.gift("Kral", "", "Lion", 1, 29999), profile, GameModeType.PIT_TNT);
        assertEquals(3, lion.size());

        // Comment keyword `!tnt` with 10s cooldown
        long t0 = 1_000_000L;
        LiveEvent c1 = new LiveEvent(com.hype.live.LiveEventType.COMMENT, "Mert", "Mert", "", "", 1, 0, "at !tnt", 0, t0);
        LiveEvent c2 = new LiveEvent(com.hype.live.LiveEventType.COMMENT, "Mert", "Mert", "", "", 1, 0, "!tnt", 0, t0 + 2000L);
        LiveEvent c3 = new LiveEvent(com.hype.live.LiveEventType.COMMENT, "Mert", "Mert", "", "", 1, 0, "!tnt", 0, t0 + 11000L);
        assertEquals(1, engine.evaluate(c1, profile, GameModeType.PIT_TNT).size());
        assertEquals(0, engine.evaluate(c2, profile, GameModeType.PIT_TNT).size());
        assertEquals(1, engine.evaluate(c3, profile, GameModeType.PIT_TNT).size());

        // Mode filter: Pit rule should NOT fire in PARKOUR mode
        HypeRule pitOnly = new HypeRule();
        pitOnly.gameModeFilter = GameModeType.PIT_TNT;
        pitOnly.triggerType = TriggerType.FOLLOW;
        pitOnly.actions.add(ActionSpec.simple(ActionType.PIT_FILL_BLOCKS, 5));
        RuleProfile custom = new RuleProfile();
        custom.rules.add(pitOnly);
        assertTrue(engine.evaluate(LiveEvent.follow("Test", ""), custom, GameModeType.PARKOUR).isEmpty());
        assertEquals(1, engine.evaluate(LiveEvent.follow("Test", ""), custom, GameModeType.PIT_TNT).size());
    }

    @Test
    void likeThresholdRetainsLikesDuringCooldownAndSupportsCommaLists() {
        RuleEngine engine = new RuleEngine();
        RuleProfile custom = new RuleProfile();

        HypeRule likeRule = new HypeRule();
        likeRule.id = "like_cd";
        likeRule.triggerType = TriggerType.LIKE_THRESHOLD;
        likeRule.likeThreshold = 300;
        likeRule.cooldownSec = 5.0;
        likeRule.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 2));
        custom.rules.add(likeRule);

        HypeRule multiGift = new HypeRule();
        multiGift.id = "multi_gift";
        multiGift.triggerType = TriggerType.GIFT_NAME;
        multiGift.giftName = "Rose, Finger Heart";
        multiGift.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_FAST, 1));
        custom.rules.add(multiGift);

        HypeRule multiKw = new HypeRule();
        multiKw.id = "multi_kw";
        multiKw.triggerType = TriggerType.COMMENT_KEYWORD;
        multiKw.commentKeyword = "!tnt, boom";
        multiKw.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1));
        custom.rules.add(multiKw);

        long t0 = 2_000_000L;
        assertEquals(1, engine.evaluate(new LiveEvent(com.hype.live.LiveEventType.LIKE, "A", "A", "", "", 300, 0, "", 0, t0), custom, GameModeType.ALL).size());
        // During cooldown, likes must be accumulated rather than discarded
        assertEquals(0, engine.evaluate(new LiveEvent(com.hype.live.LiveEventType.LIKE, "B", "B", "", "", 350, 0, "", 0, t0 + 1000L), custom, GameModeType.ALL).size());
        assertEquals(350, engine.getLikeProgress("like_cd"));
        // Once cooldown elapses, the next like triggers using the retained progress (350 + 250 = 600 -> 2x -> 4 TNT)
        List<QueuedAction> afterCd = engine.evaluate(new LiveEvent(com.hype.live.LiveEventType.LIKE, "C", "C", "", "", 250, 0, "", 0, t0 + 6000L), custom, GameModeType.ALL);
        assertEquals(1, afterCd.size());
        assertEquals(4, afterCd.get(0).spec().intValue);

        // Comma-separated gift and comment triggers
        assertEquals(1, engine.evaluate(LiveEvent.gift("X", "", "Finger Heart", 2, 5), custom, GameModeType.ALL).size());
        assertEquals(0, engine.evaluate(LiveEvent.gift("X", "", "Galaxy", 1, 1000), custom, GameModeType.ALL).size());
        assertEquals(1, engine.evaluate(LiveEvent.comment("Y", "", "drop boom now"), custom, GameModeType.ALL).size());
    }

    @Test
    void ignoresRuleWithNullTriggerTypeWithoutNpe() {
        RuleEngine engine = new RuleEngine();
        RuleProfile prof = new RuleProfile();
        prof.id = "null_trigger";
        prof.name = "Null Trigger";
        prof.gameMode = GameModeType.ALL;
        HypeRule broken = new HypeRule();
        broken.id = "broken";
        broken.enabled = true;
        broken.triggerType = null;
        broken.actions.add(ActionSpec.simple(ActionType.FIREWORK, 1));
        prof.rules.add(broken);

        HypeRule valid = new HypeRule();
        valid.id = "valid";
        valid.enabled = true;
        valid.triggerType = TriggerType.FOLLOW;
        valid.actions.add(ActionSpec.simple(ActionType.FIREWORK, 1));
        prof.rules.add(valid);

        List<QueuedAction> actions = engine.evaluate(LiveEvent.follow("Viewer", ""), prof, GameModeType.ALL);
        assertEquals(1, actions.size());
        assertEquals(ActionType.FIREWORK, actions.get(0).spec().type);

        // Also ensure LiveService.testRule does not throw when triggerType is null
        com.hype.live.LiveService.get().testRule(broken);
    }
}
