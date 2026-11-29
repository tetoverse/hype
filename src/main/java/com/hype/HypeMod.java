package com.hype;

import com.hype.block.ModBlocks;
import com.hype.command.HypeCommands;
import com.hype.config.ConfigManager;
import com.hype.game.ActionExecutor;
import com.hype.game.parkour.ParkourManager;
import com.hype.game.parkour.SpiralMapBuilder;
import com.hype.game.parkour.TemporaryBlockManager;
import com.hype.game.pit.PitArenaManager;
import com.hype.media.TtsService;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.ItemGroups;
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
            ActionExecutor.tick(server);
            PitArenaManager.get().tick(server);
            ParkourManager.get().tick(server);
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            PitArenaManager.get().loadFromConfig(server.getOverworld())
        );

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ServerWorld overworld = server.getOverworld();
            if (overworld != null) {
                TemporaryBlockManager.get().restoreAll(overworld);
            }
            TtsService.get().shutdown();
        });

        LOGGER.info("hype {} initialized", MOD_VERSION);
    }
}
