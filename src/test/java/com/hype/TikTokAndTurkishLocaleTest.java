package com.hype;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;
import com.hype.live.DirectTikTokProvider;
import com.hype.live.LiveEvent;
import com.hype.live.LiveEventType;
import com.hype.live.LiveProvider;
import com.hype.live.RuleEngine;
import com.hype.live.WebSocketLiveProvider;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.GiftComboStateType;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class TikTokAndTurkishLocaleTest {

    @Test
    void turkishLocaleDoesNotBreakWebSocketEventsOrRuleMatching() {
        Locale prev = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            List<LiveEvent> events = new ArrayList<>();
            LiveProvider.Listener listener = new LiveProvider.Listener() {
                @Override public void onConnecting() {}
                @Override public void onConnected(String roomInfo) {}
                @Override public void onDisconnected(String reason) {}
                @Override public void onError(String message) {}
                @Override public void onEvent(LiveEvent event) { events.add(event); }
                @Override public void onRoomStats(int viewers, int totalLikes) {}
            };

            WebSocketLiveProvider.parseMessage("{\"event\":\"GIFT\",\"data\":{\"uniqueId\":\"Ali\",\"giftName\":\"Rose\",\"repeatCount\":1,\"diamondCount\":1,\"repeatEnd\":true}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("{\"event\":\"LIKE\",\"data\":{\"nickname\":\"Veli\",\"likeCount\":5}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("{\"event\":\"JOIN\",\"data\":{\"nickname\":\"Can\"}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);

            assertEquals(3, events.size());
            assertEquals(LiveEventType.GIFT, events.get(0).type());
            assertEquals(LiveEventType.LIKE, events.get(1).type());
            assertEquals(LiveEventType.JOIN, events.get(2).type());

            RuleProfile profile = new RuleProfile();
            HypeRule rule = new HypeRule();
            rule.id = "tr_kw";
            rule.triggerType = TriggerType.COMMENT_KEYWORD;
            rule.commentKeyword = "!tnt, incoming";
            rule.actions.add(ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 1));
            profile.rules.add(rule);

            RuleEngine engine = new RuleEngine();
            assertEquals(1, engine.evaluate(LiveEvent.comment("Zeynep", "", "AT !TNT"), profile, GameModeType.ALL).size());
            assertEquals(1, engine.evaluate(LiveEvent.comment("Zeynep", "", "INCOMING GIFT"), profile, GameModeType.ALL).size());
        } finally {
            Locale.setDefault(prev);
        }
    }

    @Test
    void tiktokLiveClientBuilderInitializesWithoutMissingDependencies() {
        LiveClient client = TikTokLive.newClient("hype_smoke_test")
            .configure(s -> {
                s.setPrintToConsole(false);
                s.setFetchGifts(false);
            })
            .build();
        assertNotNull(client);
    }

    @Test
    void stepComboTrackerHandlesSingleSendCombosAndNonStreakableWithoutDoubleCount() {
        var tracker = new DirectTikTokProvider.StepComboTracker();

        // 1. Single-send streakable gift (emits only onGift)
        assertEquals(1, tracker.onGiftEvent("Ali:5655", 1));

        // 2. Multi-step streakable combo: Begin(1) -> Active(3) -> Finished(3) -> onGift(3)
        assertEquals(1, tracker.onComboEvent("Veli:5655", 1, GiftComboStateType.Begin));
        assertEquals(2, tracker.onComboEvent("Veli:5655", 3, GiftComboStateType.Active));
        assertEquals(0, tracker.onComboEvent("Veli:5655", 3, GiftComboStateType.Finished));
        assertEquals(0, tracker.onGiftEvent("Veli:5655", 3));

        // 3. Non-streakable gift: Finished(1) -> onGift(1)
        assertEquals(1, tracker.onComboEvent("Zeynep:7000", 1, GiftComboStateType.Finished));
        assertEquals(0, tracker.onGiftEvent("Zeynep:7000", 1));
    }
}
