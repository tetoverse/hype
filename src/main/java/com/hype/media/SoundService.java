package com.hype.media;

import com.hype.config.ConfigManager;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;

import java.util.Locale;

public final class SoundService {
    private SoundService() {}

    public static void play(ServerWorld world, String soundIdStr) {
        if (world == null) return;
        var sys = ConfigManager.get().config().system;
        if (!sys.soundsEnabled || sys.soundVolume <= 0.01f) return;

        SoundEvent event = resolveSound(soundIdStr);
        float vol = Math.max(0.05f, Math.min(2.0f, sys.soundVolume));
        for (ServerPlayerEntity p : world.getPlayers()) {
            world.playSound(null, p.getBlockPos(), event, SoundCategory.MASTER, vol, 1.0f);
        }
    }

    private static SoundEvent resolveSound(String raw) {
        if (raw != null && !raw.isBlank()) {
            String clean = raw.trim().toLowerCase(Locale.ROOT);
            String normalized = clean.contains(":") ? clean : "minecraft:" + clean;
            Identifier id = Identifier.tryParse(normalized);
            if (id != null && Registries.SOUND_EVENT.containsId(id)) {
                return Registries.SOUND_EVENT.get(id);
            }
        }
        return SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP;
    }
}
