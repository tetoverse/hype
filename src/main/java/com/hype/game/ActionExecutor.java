package com.hype.game;

import com.hype.config.ActionSpec;
import com.hype.config.ActionType;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.pit.PitArenaManager;
import com.hype.i18n.HypeText;
import com.hype.live.LiveEvent;
import com.hype.live.LiveEventType;
import com.hype.live.LiveService;
import com.hype.live.QueuedAction;
import com.hype.media.SoundService;
import com.hype.media.TtsService;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Executes rate-limited QueuedActions on the server tick thread.
 */
public final class ActionExecutor {
    private ActionExecutor() {}

    public static void tick(MinecraftServer server) {
        HypeConfig cfg = ConfigManager.get().config();
        List<QueuedAction> batch = LiveService.get().getActionQueue().drainTick(cfg.system, 0.05);
        if (batch.isEmpty()) return;

        var players = server.getPlayerManager().getPlayerList();
        ServerPlayerEntity player = players.isEmpty() ? null : players.get(0);
        ServerWorld world = player != null ? player.getServerWorld() : server.getOverworld();
        if (world == null) return;

        for (QueuedAction qa : batch) {
            executeSingle(server, world, player, qa.spec(), qa.sourceEvent());
        }
    }

    public static void executeSingle(MinecraftServer server, ServerWorld world, ServerPlayerEntity player, ActionSpec spec, LiveEvent event) {
        if (spec == null || spec.type == null) return;
        String sender = event != null ? event.effectiveName() : "Viewer";
        String avatarUrl = event != null ? event.avatarUrl() : "";
        String giftLabel = event != null && !event.giftName().isBlank() ? event.giftName() : "";
        int count = Math.max(1, spec.intValue);
        ServerWorld pitWorld = PitArenaManager.get().resolveArenaWorld(server, world);

        switch (spec.type) {
            case SPAWN_TNT_NORMAL -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.NORMAL, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_FAST -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.FAST, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_MEGA -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.MEGA, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_RAIN -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.RAIN, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_CLUSTER -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.CLUSTER, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_DRILL -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.DRILL, count, sender, avatarUrl, giftLabel);
            case SPAWN_TNT_NUKE -> PitArenaManager.get().spawnTnt(pitWorld, PitArenaManager.TntType.NUKE, count, sender, avatarUrl, giftLabel);
            case PIT_FILL_BLOCKS -> PitArenaManager.get().fillBlocks(pitWorld, count, avatarUrl, sender);
            case PIT_REMOVE_BLOCKS -> PitArenaManager.get().removeBlocks(pitWorld, count);
            case PIT_CLEAR -> PitArenaManager.get().clearPit(pitWorld);
            case PIT_RESET -> PitArenaManager.get().resetRound(pitWorld);
            case PIT_WIN_DELTA -> PitArenaManager.get().addWins(spec.intValue);
            case PIT_LOSE_DELTA -> PitArenaManager.get().addLosses(spec.intValue);
            case PIT_SHIELD -> PitArenaManager.get().activateShield(pitWorld, spec.durationSec, sender);
            case PIT_DEFUSE_TNT -> PitArenaManager.get().defuseActiveTnt(pitWorld, sender);
            case PIT_WELCOME_SPARK -> PitArenaManager.get().triggerPitWelcome(pitWorld, sender, avatarUrl);

            case PARKOUR_KNOCKBACK -> ParkourManager.get().applyKnockback(player, spec.doubleValue);
            case PARKOUR_GLASS_WALL -> ParkourManager.get().placeTempGlassWall(world, player);
            case PARKOUR_VANISH_UNDER -> ParkourManager.get().vanishBlockUnder(world, player);
            case PARKOUR_ICE_FLOOR -> ParkourManager.get().placeTempIceFloor(world, player);
            case PARKOUR_EFFECT -> ParkourManager.get().applyNamedEffect(player, spec.stringValue, spec.durationSec);
            case PARKOUR_CHECKPOINT_BACK -> ParkourManager.get().shiftCheckpoint(world, -Math.max(1, count));
            case PARKOUR_CHECKPOINT_FORWARD -> ParkourManager.get().shiftCheckpoint(world, Math.max(1, count));
            case PARKOUR_SAFE_TNT -> {
                for (int i = 0; i < Math.min(count, 8); i++) {
                    ParkourManager.get().spawnSafeTnt(world, player, sender);
                }
            }
            case PARKOUR_GOLDEN_BRIDGE -> ParkourManager.get().buildGoldenBridge(world, player, count, spec.durationSec, sender);
            case PARKOUR_WELCOME_SPARK -> ParkourManager.get().triggerWelcomeSpark(world, player, sender);

            case SPAWN_MOB -> spawnNamedMob(world, player, spec.stringValue, Math.min(count, 10), sender);
            case GIVE_ITEM -> giveItem(player, spec.stringValue, Math.min(count, 64));
            case TITLE_ANNOUNCE -> {
                String msg = TtsService.formatTemplate(spec.stringValue, event);
                String sub = (spec.stringValue2 != null && !spec.stringValue2.isBlank())
                    ? TtsService.formatTemplate(spec.stringValue2, event)
                    : "";
                LiveService.get().getState().pushStudioBanner(
                    msg, sub, HypeText.tr("DUYURU", "ALERT"), 0xFFD4A338, 3.2f
                );
            }
            case PLAY_SOUND -> SoundService.play(world, spec.stringValue);
            case FIREWORK -> spawnFireworks(world, player, Math.min(count, 5));
            case TTS_SPEAK -> TtsService.get().speakForEvent(event, spec.stringValue, false);
            case RUN_COMMAND -> {
                if (spec.stringValue != null && !spec.stringValue.isBlank()) {
                    String cmd = TtsService.formatTemplate(spec.stringValue, event).trim();
                    if (cmd.startsWith("/")) cmd = cmd.substring(1);
                    ServerCommandSource src = player != null
                        ? player.getCommandSource().withSilent().withLevel(2)
                        : server.getCommandSource().withSilent();
                    server.getCommandManager().executeWithPrefix(src, cmd);
                }
            }
        }

        if (player != null && event != null && event.type() == LiveEventType.GIFT
            && spec.type != ActionType.TITLE_ANNOUNCE
            && spec.type != ActionType.PLAY_SOUND
            && spec.type != ActionType.TTS_SPEAK) {
            String actionTxt = spec.type.label(HypeText.isTurkish()) + (count > 1 ? " x" + count : "");
            String msg = sender + " (" + event.giftName() + ") -> " + actionTxt;
            player.sendMessage(Text.literal(msg), true);
        }
    }

    private static void spawnNamedMob(ServerWorld world, ServerPlayerEntity player, String mobIdStr, int count, String ownerName) {
        if (player == null) return;
        String norm = (mobIdStr == null || mobIdStr.isBlank()) ? "minecraft:zombie" : mobIdStr.trim().toLowerCase(Locale.ROOT);
        if (!norm.contains(":")) norm = "minecraft:" + norm;
        Optional<EntityType<?>> typeOpt = EntityType.get(norm);
        EntityType<?> type = typeOpt.orElse(EntityType.ZOMBIE);

        BlockPos spawnPos = findSafeNearbyPos(world, player.getBlockPos());
        for (int i = 0; i < count; i++) {
            Entity spawned = type.spawn(world, spawnPos, SpawnReason.COMMAND);
            if (spawned != null && ownerName != null && !ownerName.isBlank()) {
                spawned.setCustomName(Text.literal(ownerName));
                spawned.setCustomNameVisible(true);
            }
        }
    }

    private static BlockPos findSafeNearbyPos(ServerWorld world, BlockPos center) {
        int[][] offsets = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {-1, 1}, {1, -1}, {-1, -1},
            {2, 0}, {-2, 0}, {0, 2}, {0, -2}
        };
        for (int[] off : offsets) {
            BlockPos p = center.add(off[0], 0, off[1]);
            if (world.getBlockState(p).isAir() && world.getBlockState(p.up()).isAir()) {
                return p;
            }
        }
        return center;
    }

    private static void giveItem(ServerPlayerEntity player, String itemIdStr, int count) {
        if (player == null) return;
        String norm = (itemIdStr == null || itemIdStr.isBlank()) ? "minecraft:cooked_beef" : itemIdStr.trim().toLowerCase(Locale.ROOT);
        if (!norm.contains(":")) norm = "minecraft:" + norm;
        Identifier id = Identifier.tryParse(norm);
        Item item = (id != null && Registries.ITEM.containsId(id)) ? Registries.ITEM.get(id) : Items.COOKED_BEEF;
        player.getInventory().offerOrDrop(new ItemStack(item, Math.max(1, count)));
    }

    private static void spawnFireworks(ServerWorld world, ServerPlayerEntity player, int count) {
        if (player == null) return;
        FireworksComponent fireworks = new FireworksComponent(
            1,
            List.of(new FireworkExplosionComponent(
                FireworkExplosionComponent.Type.BURST,
                IntList.of(0xC94040, 0x3FA363, 0xC9923A, 0xF0F0F2),
                IntList.of(0xF0F0F2),
                true,
                true
            ))
        );
        for (int i = 0; i < count; i++) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(DataComponentTypes.FIREWORKS, fireworks);
            double ox = (i - (count - 1) / 2.0) * 0.6;
            FireworkRocketEntity fw = new FireworkRocketEntity(world, player.getX() + ox, player.getY() + 2.0, player.getZ(), rocket);
            world.spawnEntity(fw);
        }
    }
}
