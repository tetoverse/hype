package com.hype.client;

import com.hype.HypeMod;
import net.fabricmc.api.ClientModInitializer;

public class HypeClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        HypeMod.LOGGER.info("hype client initialized");
    }
}
