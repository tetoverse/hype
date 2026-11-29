package com.hype;

import com.hype.block.ModBlocks;
import com.hype.config.ConfigManager;
import net.fabricmc.api.ModInitializer;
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
        LOGGER.info("hype {} initialized", MOD_VERSION);
    }
}
