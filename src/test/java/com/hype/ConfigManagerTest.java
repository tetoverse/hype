package com.hype;

import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.config.RuleProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigManagerTest {

    @Test
    void savesAndReloadsConfigAndDefaultProfiles(@TempDir Path tempDir) {
        ConfigManager cm = ConfigManager.get();
        cm.initCustomDir(tempDir);

        HypeConfig cfg = cm.config();
        assertEquals("tr", cfg.system.language);
        assertEquals(HypeConfig.HudPreset.HORIZONTAL_16_9, cfg.hud.preset);
        assertEquals(HypeConfig.AvatarBlockMode.PER_BLOCK, cfg.pit.avatarBlockMode);

        // Mutate & persist
        cfg.pit.width = 15;
        cfg.pit.avatarBlockMode = HypeConfig.AvatarBlockMode.GLOBAL;
        cfg.system.maxTntPerSecond = 14;
        cm.saveConfig();

        // Reload from disk
        cm.initCustomDir(tempDir);
        assertEquals(15, cm.config().pit.width);
        assertEquals(HypeConfig.AvatarBlockMode.GLOBAL, cm.config().pit.avatarBlockMode);
        assertEquals(14, cm.config().system.maxTntPerSecond);

        RuleProfile pitClassic = cm.getActiveProfile();
        assertNotNull(pitClassic);
        assertTrue(pitClassic.rules.stream().anyMatch(r -> r.likeThreshold == 300));
    }
}
