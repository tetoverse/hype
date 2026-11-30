package com.hype.command;

import com.hype.block.ModBlocks;
import com.hype.config.ConfigManager;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.pit.PitArenaManager;
import com.hype.live.LiveService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.item.ItemStack;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

public final class HypeCommands {
    private HypeCommands() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("hype")
            .then(CommandManager.literal("status").executes(ctx -> {
                var st = LiveService.get().getState();
                ctx.getSource().sendFeedback(() -> Text.literal(
                    String.format("hype: %s | @%s | viewers=%d | likes=%d | diamonds=%d | queue=%d",
                        st.getStatus(), st.getActiveUsername(), st.getViewers(),
                        st.getTotalLikes(), st.getTotalDiamonds(),
                        LiveService.get().getActionQueue().getPendingCount())
                ), false);
                return 1;
            }))
            .then(CommandManager.literal("connect")
                .then(CommandManager.argument("username", StringArgumentType.word()).executes(ctx -> {
                    String user = StringArgumentType.getString(ctx, "username");
                    ConfigManager.get().config().connection.username = user;
                    ConfigManager.get().saveConfig();
                    LiveService.get().connect();
                    ctx.getSource().sendFeedback(() -> Text.literal("hype connecting @" + user), false);
                    return 1;
                })))
            .then(CommandManager.literal("disconnect").executes(ctx -> {
                LiveService.get().disconnect();
                ctx.getSource().sendFeedback(() -> Text.literal("hype disconnected"), false);
                return 1;
            }))
            .then(CommandManager.literal("sim")
                .then(CommandManager.literal("gift")
                    .then(CommandManager.argument("gift", StringArgumentType.string())
                        .executes(ctx -> {
                            String gift = StringArgumentType.getString(ctx, "gift");
                            LiveService.get().simulateGift("SimUser", gift, 1);
                            return 1;
                        })
                        .then(CommandManager.argument("count", IntegerArgumentType.integer(1, 500)).executes(ctx -> {
                            String gift = StringArgumentType.getString(ctx, "gift");
                            int count = IntegerArgumentType.getInteger(ctx, "count");
                            LiveService.get().simulateGift("SimUser", gift, count);
                            return 1;
                        }))))
                .then(CommandManager.literal("like")
                    .then(CommandManager.argument("count", IntegerArgumentType.integer(1, 100000)).executes(ctx -> {
                        int count = IntegerArgumentType.getInteger(ctx, "count");
                        LiveService.get().simulateLike("SimLiker", count);
                        return 1;
                    })))
                .then(CommandManager.literal("follow").executes(ctx -> {
                    LiveService.get().simulateFollow("SimFollower");
                    return 1;
                }))
                .then(CommandManager.literal("share").executes(ctx -> {
                    LiveService.get().simulateShare("SimSharer");
                    return 1;
                }))
                .then(CommandManager.literal("comment")
                    .then(CommandManager.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                        LiveService.get().simulateComment("SimChat", StringArgumentType.getString(ctx, "text"));
                        return 1;
                    }))))
            .then(CommandManager.literal("pit")
                .then(CommandManager.literal("build").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    PitArenaManager.get().buildArena(ctx.getSource().getWorld(), player != null ? player.getBlockPos() : null);
                    return 1;
                }))
                .then(CommandManager.literal("reset").executes(ctx -> {
                    PitArenaManager.get().resetRound(ctx.getSource().getWorld());
                    return 1;
                }))
                .then(CommandManager.literal("clear").executes(ctx -> {
                    PitArenaManager.get().clearPit(ctx.getSource().getWorld());
                    return 1;
                }))
                .then(CommandManager.literal("mark").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        PitArenaManager.get().markArenaOriginHere(ctx.getSource().getWorld(), player.getBlockPos());
                    }
                    return 1;
                }))
                .then(CommandManager.literal("give").executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayer();
                    if (player != null) {
                        player.getInventory().offerOrDrop(new ItemStack(ModBlocks.AVATAR_BLOCK_ITEM, 64));
                    }
                    return 1;
                }))
                .then(CommandManager.literal("resetscore").executes(ctx -> {
                    PitArenaManager.get().resetScore();
                    ctx.getSource().sendFeedback(() -> Text.literal("hype pit score reset"), false);
                    return 1;
                }))
                .then(CommandManager.literal("refreshmvp").executes(ctx -> {
                    PitArenaManager.get().refreshMvpPodiumFromRound(ctx.getSource().getWorld());
                    ctx.getSource().sendFeedback(() -> Text.literal("hype pit mvp podium refreshed"), false);
                    return 1;
                })))
            .then(CommandManager.literal("parkour")
                .then(CommandManager.literal("build").executes(ctx -> {
                    SpiralMapBuilder.get().startBuild(ctx.getSource().getWorld(), ConfigManager.get().config().parkour.mapOrigin);
                    return 1;
                }))
                .then(CommandManager.literal("attach").executes(ctx -> {
                    SpiralMapBuilder.get().attachEmbeddedCoordinatesOnly(ConfigManager.get().config().parkour.mapOrigin);
                    ParkourManager.get().startRun(ctx.getSource().getWorld());
                    return 1;
                }))
                .then(CommandManager.literal("start").executes(ctx -> {
                    ParkourManager.get().startRun(ctx.getSource().getWorld());
                    return 1;
                }))
                .then(CommandManager.literal("reset").executes(ctx -> {
                    ParkourManager.get().resetRun(ctx.getSource().getWorld());
                    return 1;
                })))
        );
    }
}
