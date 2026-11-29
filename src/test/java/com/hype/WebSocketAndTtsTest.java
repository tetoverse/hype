package com.hype;

import com.hype.config.HypeConfig;
import com.hype.live.LiveEvent;
import com.hype.live.LiveEventType;
import com.hype.live.LiveProvider;
import com.hype.live.WebSocketLiveProvider;
import com.hype.media.TtsService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WebSocketAndTtsTest {

    @Test
    void parsesWebSocketGiftsInFinishAndStepModes() {
        List<LiveEvent> events = new ArrayList<>();
        int[] lastStats = {0, 0};
        LiveProvider.Listener listener = new LiveProvider.Listener() {
            @Override public void onConnecting() {}
            @Override public void onConnected(String roomInfo) {}
            @Override public void onDisconnected(String reason) {}
            @Override public void onError(String message) {}
            @Override public void onEvent(LiveEvent event) { events.add(event); }
            @Override public void onRoomStats(int viewers, int totalLikes) {
                lastStats[0] = viewers;
                lastStats[1] = totalLikes;
            }
        };

        // ON_FINISH skips intermediate combo packets and emits full repeatCount on repeatEnd=true
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":2,\"diamondCount\":1,\"repeatEnd\":false}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        assertTrue(events.isEmpty());

        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":5,\"diamondCount\":1,\"repeatEnd\":true}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        assertEquals(1, events.size());
        assertEquals(5, events.get(0).count());

        // ON_STEP emits deltas across combo progression without double counting repeatEnd
        events.clear();
        Map<String, Integer> progress = new HashMap<>();
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":2,\"diamondCount\":1,\"repeatEnd\":false}}",
            HypeConfig.GiftComboMode.ON_STEP,
            progress,
            listener
        );
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":5,\"diamondCount\":1,\"repeatEnd\":false}}",
            HypeConfig.GiftComboMode.ON_STEP,
            progress,
            listener
        );
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":5,\"diamondCount\":1,\"repeatEnd\":true}}",
            HypeConfig.GiftComboMode.ON_STEP,
            progress,
            listener
        );
        assertEquals(2, events.size());
        assertEquals(2, events.get(0).count());
        assertEquals(3, events.get(1).count());
        assertTrue(progress.isEmpty());

        // Like, follow, chat, and roomuser
        events.clear();
        WebSocketLiveProvider.parseMessage("{\"event\":\"like\",\"data\":{\"nickname\":\"Selin\",\"likeCount\":42}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
        WebSocketLiveProvider.parseMessage("{\"event\":\"follow\",\"data\":{\"nickname\":\"Kaan\"}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
        WebSocketLiveProvider.parseMessage("{\"event\":\"chat\",\"data\":{\"nickname\":\"Ece\",\"comment\":\"selam !tnt\"}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
        WebSocketLiveProvider.parseMessage("{\"event\":\"roomuser\",\"data\":{\"viewerCount\":88,\"totalLikeCount\":1200}}", HypeConfig.GiftComboMode.ON_FINISH, null, listener);

        assertEquals(3, events.size());
        assertEquals(LiveEventType.LIKE, events.get(0).type());
        assertEquals(42, events.get(0).count());
        assertEquals(LiveEventType.FOLLOW, events.get(1).type());
        assertEquals(LiveEventType.COMMENT, events.get(2).type());
        assertEquals("selam !tnt", events.get(2).commentText());
        assertEquals(88, lastStats[0]);
        assertEquals(1200, lastStats[1]);
    }

    @Test
    void formatsTurkishUtf8Templates() {
        LiveEvent ev = LiveEvent.gift("Çağrı İŞIK", "", "Gül Şöleni", 3, 15);
        String out = TtsService.formatTemplate("{user} {count} adet {gift} gönderdi ({coins} coin)", ev);
        assertEquals("Çağrı İŞIK 3 adet Gül Şöleni gönderdi (45 coin)", out);
    }
}
