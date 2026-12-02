package com.hype;

import com.hype.block.ModBlocks;
import com.hype.command.HypeCommands;
import com.hype.config.ConfigManager;
import com.hype.game.ActionExecutor;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SkyParkourBuilder;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.parkour.TemporaryBlockManager;
import com.hype.game.pit.HypeTntTracker;
import com.hype.game.pit.PitArenaManager;
import com.hype.game.world.HypeWorldManager;
import com.hype.live.LiveService;
import com.hype.media.TtsService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemGroups;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HypeMod implements ModInitializer {
    public static final String MOD_ID = "hype";
    public static final String MOD_VERSION = "0.1.0";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ConfigManager.get().initDefaultDir();
        ModBlocks.register();

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries ->
            entries.add(ModBlocks.AVATAR_BLOCK_ITEM)
        );

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            HypeCommands.register(dispatcher)
        );

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            SpiralMapBuilder.get().tick(server);
            SkyParkourBuilder.get().tick(server);
            ActionExecutor.tick(server);
            PitArenaManager.get().tick(server);
            ParkourManager.get().tick(server);
            if (server.getTicks() % 10 == 0) {
                syncStudioReach(server);
            }
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            HypeWorldManager.get().onServerStarted(server)
        );

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
            HypeWorldManager.get().onPlayerJoin(server, handler.getPlayer())
        );

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HypeWorldManager.get().onServerStopping();
            SpiralMapBuilder.get().cancel();
            SkyParkourBuilder.get().resetForServerStop();
            PitArenaManager.get().onServerStopping();
            ParkourManager.get().stopRun();
            ParkourManager.get().clearSkyCourse();
            LiveService.get().getState().clearStudioBanner();
            LiveService.get().getActionQueue().clear();
            HypeTntTracker.clear();
            TemporaryBlockManager.get().restoreAll(server);
            TtsService.get().shutdown();
        });

        LOGGER.info("hype {} initialized", MOD_VERSION);
    }

    private static void syncStudioReach(MinecraftServer server) {
        var sys = ConfigManager.get().config().system;
        double blockReach = sys.studioReachEnabled ? Math.max(4.5, Math.min(64.0, sys.studioReachDistance)) : 4.5;
        double entityReach = sys.studioReachEnabled ? Math.max(3.0, Math.min(64.0, sys.studioReachDistance)) : 3.0;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            var blockAttr = player.getAttributeInstance(EntityAttributes.PLAYER_BLOCK_INTERACTION_RANGE);
            if (blockAttr != null && Math.abs(blockAttr.getBaseValue() - blockReach) > 0.01) {
                blockAttr.setBaseValue(blockReach);
            }
            var entityAttr = player.getAttributeInstance(EntityAttributes.PLAYER_ENTITY_INTERACTION_RANGE);
            if (entityAttr != null && Math.abs(entityAttr.getBaseValue() - entityReach) > 0.01) {
                entityAttr.setBaseValue(entityReach);
            }
        }
    }
}
