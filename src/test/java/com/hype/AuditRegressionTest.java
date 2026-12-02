package com.hype;

import com.hype.client.render.HypeTntVisualHelper;
import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.GameModeType;
import com.hype.config.HypeConfig;
import com.hype.config.HypeRule;
import com.hype.config.RuleProfile;
import com.hype.config.TriggerType;
import com.hype.game.pit.HypeTntTracker;
import com.hype.game.pit.PitArenaManager;
import com.hype.live.ActionQueue;
import com.hype.live.DirectTikTokProvider;
import com.hype.live.LiveEvent;
import com.hype.live.LiveEventType;
import com.hype.live.LiveProvider;
import com.hype.live.QueuedAction;
import com.hype.live.WebSocketLiveProvider;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.GiftComboStateType;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AuditRegressionTest {

    @Test
    void liveEventGiftHandlesNullGiftNameAndInvalidCountsSafely() {
        LiveEvent ev = LiveEvent.gift("Alice", null, null, 0, -5);
        assertEquals(LiveEventType.GIFT, ev.type());
        assertEquals("", ev.giftName());
        assertEquals("", ev.avatarUrl());
        assertEquals(1, ev.count());
        assertEquals(0, ev.coins());
        assertEquals(0, ev.totalCoins());
        assertEquals("Alice", ev.effectiveName());

        LiveEvent valid = LiveEvent.gift("Bob", "https://example.com/bob.png", "Rose", 4, 2);
        assertEquals("Rose", valid.giftName());
        assertEquals(8, valid.totalCoins());
    }

    @Test
    void webSocketParseMessageHandlesNullRepeatEndNonPrimitiveFieldsAndMalformedJson() {
        List<LiveEvent> events = new ArrayList<>();
        int[] stats = {0, 0};
        LiveProvider.Listener listener = new LiveProvider.Listener() {
            @Override public void onConnecting() {}
            @Override public void onConnected(String roomInfo) {}
            @Override public void onDisconnected(String reason) {}
            @Override public void onError(String message) {}
            @Override public void onEvent(LiveEvent event) { events.add(event); }
            @Override public void onRoomStats(int viewers, int totalLikes) {
                stats[0] = viewers;
                stats[1] = totalLikes;
            }
        };

        // repeatEnd: null defaults to true in ON_FINISH mode
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":3,\"diamondCount\":1,\"repeatEnd\":null}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        assertEquals(1, events.size());
        assertEquals(LiveEventType.GIFT, events.get(0).type());
        assertEquals(3, events.get(0).count());

        // repeatEnd: null also finishes and cleans comboProgress in ON_STEP mode
        events.clear();
        Map<String, Integer> comboProgress = new HashMap<>();
        comboProgress.put("ahmet:Rose", 2);
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":\"ahmet\",\"giftName\":\"Rose\",\"repeatCount\":5,\"diamondCount\":1,\"repeatEnd\":null}}",
            HypeConfig.GiftComboMode.ON_STEP,
            comboProgress,
            listener
        );
        assertEquals(1, events.size());
        assertEquals(3, events.get(0).count());
        assertTrue(comboProgress.isEmpty());

        // Non-primitive JSON values (objects/arrays/nulls) in string/number/boolean fields must not throw
        events.clear();
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"gift\",\"data\":{\"uniqueId\":{\"nested\":1},\"nickname\":[\"arr\"],\"profilePictureUrl\":null,\"giftName\":{\"id\":9},\"repeatCount\":[4],\"diamondCount\":{\"v\":10},\"repeatEnd\":{\"flag\":false}}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        assertEquals(1, events.size());
        assertEquals("Viewer", events.get(0).username());
        assertEquals("Rose", events.get(0).giftName());
        assertEquals(1, events.get(0).count());

        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"chat\",\"data\":{\"nickname\":{\"x\":1},\"comment\":[\"hello\"]}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        WebSocketLiveProvider.parseMessage(
            "{\"event\":\"roomuser\",\"data\":{\"viewerCount\":{\"bad\":true},\"totalLikeCount\":[123]}}",
            HypeConfig.GiftComboMode.ON_FINISH,
            null,
            listener
        );
        assertEquals(2, events.size());
        assertEquals("", events.get(1).commentText());
        assertEquals(0, stats[0]);
        assertEquals(0, stats[1]);

        // Malformed or empty inputs must not throw or emit
        events.clear();
        assertDoesNotThrow(() -> {
            WebSocketLiveProvider.parseMessage(null, HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("{broken json", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("null", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
            WebSocketLiveProvider.parseMessage("[1,2,3]", HypeConfig.GiftComboMode.ON_FINISH, null, listener);
        });
        assertTrue(events.isEmpty());
    }

    @Test
    void stepComboTrackerEnforcesCapAndTracksCombosAccurately() throws Exception {
        DirectTikTokProvider.StepComboTracker tracker = new DirectTikTokProvider.StepComboTracker();

        // Multi-step combo accuracy
        assertEquals(1, tracker.onComboEvent("userA:100", 1, GiftComboStateType.Begin));
        assertEquals(3, tracker.onComboEvent("userA:100", 4, GiftComboStateType.Active));
        assertEquals(2, tracker.onComboEvent("userA:100", 6, GiftComboStateType.Finished));
        assertEquals(0, tracker.onGiftEvent("userA:100", 6));

        // Null key guard
        assertEquals(0, tracker.onComboEvent(null, 3, GiftComboStateType.Active));
        assertEquals(2, tracker.onGiftEvent(null, 2));

        // Bounding at MAX_ENTRIES = 1024
        for (int i = 0; i < 1500; i++) {
            tracker.onComboEvent("active_" + i + ":1", 1, GiftComboStateType.Active);
            tracker.onComboEvent("finished_" + i + ":2", 1, GiftComboStateType.Finished);
        }

        Field progressField = DirectTikTokProvider.StepComboTracker.class.getDeclaredField("comboProgress");
        progressField.setAccessible(true);
        Map<?, ?> progressMap = (Map<?, ?>) progressField.get(tracker);

        Field finishedField = DirectTikTokProvider.StepComboTracker.class.getDeclaredField("comboFinishedPendingGift");
        finishedField.setAccessible(true);
        Set<?> finishedSet = (Set<?>) finishedField.get(tracker);

        assertTrue(progressMap.size() <= 1024, "comboProgress exceeded cap: " + progressMap.size());
        assertTrue(finishedSet.size() <= 1024, "comboFinishedPendingGift exceeded cap: " + finishedSet.size());
        assertEquals(1024, progressMap.size());
        assertEquals(1024, finishedSet.size());

        tracker.clear();
        assertTrue(progressMap.isEmpty());
        assertTrue(finishedSet.isEmpty());
    }

    @Test
    void actionQueueHandlesConcurrentEnqueueAndDrainSafely() throws Exception {
        ActionQueue queue = new ActionQueue();
        HypeConfig.SystemConfig sys = new HypeConfig.SystemConfig();
        sys.maxActionsPerSecond = 200;
        sys.maxTntPerSecond = 100;

        int producers = 4;
        int itemsPerProducer = 300;
        int queueCap = 64;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch producersDone = new CountDownLatch(producers);
        AtomicReference<Throwable> failure = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(producers + 1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int p = 0; p < producers; p++) {
                final int pid = p;
                futures.add(pool.submit(() -> {
                    try {
                        start.await();
                        LiveEvent ev = LiveEvent.gift("User" + pid, "", "Rose", 1, 1);
                        for (int i = 0; i < itemsPerProducer; i++) {
                            ActionSpec spec = (i % 2 == 0)
                                ? ActionSpec.simple(ActionType.SPAWN_TNT_NORMAL, 2)
                                : ActionSpec.simple(ActionType.PIT_FILL_BLOCKS, 1);
                            queue.enqueue(new QueuedAction(spec, ev, i), queueCap);
                        }
                    } catch (Throwable t) {
                        failure.compareAndSet(null, t);
                    } finally {
                        producersDone.countDown();
                    }
                }));
            }

            futures.add(pool.submit(() -> {
                try {
                    start.await();
                    while (producersDone.getCount() > 0 || queue.getPendingCount() > 0) {
                        List<QueuedAction> drained = queue.drainTick(sys, 0.05);
                        assertTrue(queue.getPendingCount() <= queueCap, "Queue exceeded cap: " + queue.getPendingCount());
                        assertTrue(queue.getPendingTntCount() >= 0);
                        for (QueuedAction qa : drained) {
                            assertNotNull(qa);
                            assertNotNull(qa.spec());
                            assertTrue(qa.spec().intValue >= 1);
                        }
                        Thread.yield();
                    }
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                }
            }));

            start.countDown();
            assertTrue(producersDone.await(15, TimeUnit.SECONDS), "Producers timed out");
            for (Future<?> f : futures) {
                f.get(15, TimeUnit.SECONDS);
            }
            assertNull(failure.get(), () -> "Concurrent queue failure: " + failure.get());
            assertEquals(0, queue.getPendingCount());
            assertEquals(0, queue.getPendingTntCount());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void configManagerSanitizesNullActionSpecStringsAndInvalidRuleThresholds(@TempDir Path tempDir) throws Exception {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);

        RuleProfile profile = new RuleProfile();
        profile.id = "audit_sanitize";
        profile.name = "  ";
        profile.gameMode = null;

        HypeRule rule = new HypeRule();
        rule.id = "";
        rule.name = null;
        rule.triggerType = null;
        rule.gameModeFilter = null;
        rule.giftName = null;
        rule.commentKeyword = null;
        rule.guideLabel = null;
        rule.minCoins = 50;
        rule.maxCoins = 10; // swapped min > max
        rule.likeThreshold = 0;
        rule.viewerThreshold = -4;
        rule.cooldownSec = Double.NaN;

        ActionSpec dirtySpec = new ActionSpec();
        dirtySpec.type = ActionType.TITLE_ANNOUNCE;
        dirtySpec.stringValue = null;
        dirtySpec.stringValue2 = null;
        dirtySpec.doubleValue = Double.NaN;
        dirtySpec.durationSec = -10;

        ActionSpec invalidTypeSpec = new ActionSpec();
        invalidTypeSpec.type = null;

        rule.actions.add(dirtySpec);
        rule.actions.add(null);
        rule.actions.add(invalidTypeSpec);
        profile.rules.add(rule);
        profile.rules.add(null);

        cm.saveProfile(profile);

        // Reload from disk to ensure serialized JSON also round-trips cleanly
        Files.writeString(
            tempDir.resolve("profiles").resolve("audit_disk.json"),
            """
            {
              "id": "audit_disk",
              "name": "",
              "rules": [
                {
                  "id": "r1",
                  "minCoins": -5,
                  "maxCoins": 20,
                  "likeThreshold": -1,
                  "viewerThreshold": 0,
                  "cooldownSec": -2.5,
                  "actions": [
                    { "type": "PLAY_SOUND", "stringValue": null, "stringValue2": null, "durationSec": -1 }
                  ]
                }
              ]
            }
            """,
            StandardCharsets.UTF_8
        );
        cm.initCustomDir(tempDir);

        RuleProfile saved = cm.listProfiles().stream()
            .filter(p -> "audit_sanitize".equals(p.id))
            .findFirst()
            .orElseThrow();
        assertEquals("audit_sanitize", saved.name);
        assertEquals(GameModeType.ALL, saved.gameMode);
        assertEquals(1, saved.rules.size());

        HypeRule sr = saved.rules.get(0);
        assertFalse(sr.id.isBlank());
        assertEquals("rule", sr.name);
        assertEquals(TriggerType.GIFT_NAME, sr.triggerType);
        assertEquals(GameModeType.ALL, sr.gameModeFilter);
        assertEquals("*", sr.giftName);
        assertEquals("", sr.commentKeyword);
        assertEquals("", sr.guideLabel);
        assertEquals(10, sr.minCoins);
        assertEquals(50, sr.maxCoins);
        assertEquals(1, sr.likeThreshold);
        assertEquals(1, sr.viewerThreshold);
        assertEquals(0.0, sr.cooldownSec);
        assertEquals(1, sr.actions.size());

        ActionSpec sa = sr.actions.get(0);
        assertEquals("", sa.stringValue);
        assertEquals("", sa.stringValue2);
        assertEquals(1.0, sa.doubleValue);
        assertEquals(0, sa.durationSec);

        RuleProfile disk = cm.listProfiles().stream()
            .filter(p -> "audit_disk".equals(p.id))
            .findFirst()
            .orElseThrow();
        HypeRule dr = disk.rules.get(0);
        assertEquals(0, dr.minCoins);
        assertEquals(20, dr.maxCoins);
        assertEquals(1, dr.likeThreshold);
        assertEquals(1, dr.viewerThreshold);
        assertEquals(0.0, dr.cooldownSec);
        assertEquals("", dr.actions.get(0).stringValue);
        assertEquals("", dr.actions.get(0).stringValue2);
        assertEquals(0, dr.actions.get(0).durationSec);
    }

    @Test
    void pitArenaManagerOnServerStoppingClearsAllTransientState(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);
        HypeConfig cfg = cm.config();
        cfg.pit.arenaOrigin = new HypeConfig.Pos3(10, 60, 10);
        cfg.pit.width = 5;
        cfg.pit.depth = 5;
        cfg.pit.height = 8;
        cfg.pit.roundDurationSec = 120;
        cfg.pit.arenaBuilt = true;
        cfg.pit.savedWins = 4;
        cfg.pit.savedLosses = 2;

        PitArenaManager pit = PitArenaManager.get();
        try {
            pit.loadFromConfig(null);
            pit.markArenaOriginHere(null, new BlockPos(10, 60, 10));
            pit.pushPopup(12.0, 64.0, 12.0, "-10 BLOK!", "Ayşe", 0xFFD4A338, 1800L);
            pit.recordBlocksDestroyed(null, "MVP1", "", 15);
            pit.recordLiveSupporter("Sup1", "", 20);
            pit.recordBlocksRescued("Resc1", "", 8);
            pit.refreshMvpPodiumFromRound(null);

            assertTrue(pit.isArenaBuilt());
            assertEquals(4, pit.getWins());
            assertEquals(2, pit.getLosses());
            assertTrue(pit.getRemainingSeconds() > 0);
            assertFalse(pit.getActivePopups().isEmpty());
            assertNotNull(pit.getCurrentRoundMvp());
            assertFalse(pit.getPodiumMvp().isEmpty());
            assertNotNull(pit.getTopRescuer());

            pit.onServerStopping();

            assertFalse(pit.isArenaBuilt());
            assertEquals(0, pit.getWins());
            assertEquals(0, pit.getLosses());
            assertEquals(0, pit.getWinStreak());
            assertEquals(0, pit.getFilledBlocks());
            assertEquals(0.0, pit.getFillPercent());
            assertEquals(0, pit.getRemainingSeconds());
            assertEquals(0, pit.getShieldRemainingSeconds());
            assertFalse(pit.isShieldActive());
            assertFalse(pit.isOverdriveActive());
            assertTrue(pit.getActivePopups().isEmpty());
            assertNull(pit.getCurrentRoundMvp());
            assertTrue(pit.getPodiumMvp().isEmpty());
            assertNull(pit.getTopRescuer());
            assertTrue(pit.getRoundTopDestroyers(5).isEmpty());
        } finally {
            pit.onServerStopping();
        }
    }

    @Test
    void hypeTntTrackerAndVisualHelperCacheLifecycleAreSafe() {
        HypeTntTracker.clear();
        try {
            UUID id1 = UUID.randomUUID();
            UUID id2 = UUID.randomUUID();

            HypeTntTracker.track(id1, 4.5f, true, true, false);
            HypeTntTracker.TntMeta meta1 = HypeTntTracker.get(id1);
            assertNotNull(meta1);
            assertEquals(4.5f, meta1.power());
            assertTrue(meta1.noBlockDamage());
            assertTrue(meta1.pitProtected());
            assertFalse(meta1.damagePlayers());
            assertEquals(PitArenaManager.TntType.NORMAL, meta1.tntType());

            HypeTntTracker.TntMeta consumed = HypeTntTracker.consume(id1);
            assertNotNull(consumed);
            assertNull(HypeTntTracker.get(id1));
            assertNull(HypeTntTracker.consume(id1));

            HypeTntTracker.trackPitTyped(
                id2, 6.0f, false, true, false,
                null, null, true, 1, 60, null, true
            );
            HypeTntTracker.TntMeta meta2 = HypeTntTracker.get(id2);
            assertNotNull(meta2);
            assertEquals("", meta2.senderName());
            assertEquals("", meta2.senderAvatarUrl());
            assertEquals(4, meta2.impactFuseTicks());
            assertEquals(PitArenaManager.TntType.NORMAL, meta2.tntType());
            assertTrue(meta2.subMunition());

            assertNull(HypeTntTracker.get(null));
            assertNull(HypeTntTracker.consume(null));

            HypeTntTracker.clear();
            assertTrue(HypeTntTracker.entries().isEmpty());
            assertNull(HypeTntTracker.get(id2));

            assertDoesNotThrow(HypeTntVisualHelper::clearCache);
        } finally {
            HypeTntTracker.clear();
        }
    }
}
