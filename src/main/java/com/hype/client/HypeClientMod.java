package com.hype.client;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.license.LicenseManager;
import net.fabricmc.api.ClientModInitializer;

public class HypeClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ConfigManager.get().initDefaultDir();
        LicenseManager.startupCheckAsync();
        HypeMod.LOGGER.info("hype client initialized");
    }
}
