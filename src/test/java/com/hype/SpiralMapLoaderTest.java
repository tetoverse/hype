package com.hype;

import com.hype.game.parkour.SpiralMapLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpiralMapLoaderTest {

    @Test
    void loadsEmbeddedSpiralParkourMapWithoutPost1211Blocks() throws Exception {
        SpiralMapLoader.SpiralMapData data = SpiralMapLoader.loadEmbedded();
        assertTrue(data.blockCount() > 280_000, "Expected >280k blocks, got " + data.blockCount());
        assertEquals(8, data.checkpoints().size());
        assertEquals(0, data.spawn().x);
        assertEquals(-11, data.spawn().y);
        assertEquals(0, data.spawn().z);
        assertEquals(-21, data.finish().x);
        assertEquals(149, data.finish().y);
        assertEquals(3, data.finish().z);
        assertEquals(2, data.signs().size());

        for (String entry : data.palette()) {
            assertFalse(entry.startsWith("minecraft:iron_chain"), "Unmapped 1.21.11 block found: " + entry);
            assertFalse(entry.startsWith("minecraft:command_block"), "Command block should be replaced: " + entry);
        }
    }
}
