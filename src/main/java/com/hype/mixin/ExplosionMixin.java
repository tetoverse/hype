package com.hype.mixin;

import com.hype.config.ConfigManager;
import com.hype.game.pit.HypeTntTracker;
import com.hype.game.pit.NoPlayerDamageExplosionBehavior;
import com.hype.game.pit.PitArenaManager;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Enforces configurable TNT power, optional zero-damage to streamer,
 * parkour safe TNT (zero block damage), and scoped 100% arena protection.
 */
@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow
    @Final
    private World world;

    @Shadow
    @Final
    private double x;

    @Shadow
    @Final
    private double y;

    @Shadow
    @Final
    private double z;

    @Shadow
    @Final
    @Nullable
    private Entity entity;

    @Shadow
    @Mutable
    @Final
    private float power;

    @Shadow
    @Mutable
    @Final
    private ExplosionBehavior behavior;

    @Shadow
    @Final
    private ObjectArrayList<BlockPos> affectedBlocks;

    @Unique
    private HypeTntTracker.TntMeta hype$meta;

    @Inject(method = "collectBlocksAndDamageEntities", at = @At("HEAD"))
    private void hype$applyCustomBehavior(CallbackInfo ci) {
        if (!this.world.isClient && this.entity != null) {
            this.hype$meta = HypeTntTracker.consume(this.entity.getUuid());
            if (this.hype$meta != null) {
                if (this.hype$meta.power() > 0f) {
                    this.power = this.hype$meta.power();
                }
                if (!this.hype$meta.damagePlayers() && this.behavior != null) {
                    this.behavior = new NoPlayerDamageExplosionBehavior(this.behavior);
                }
            }
        }
    }

    @Inject(method = "collectBlocksAndDamageEntities", at = @At("TAIL"))
    private void hype$protectBlocks(CallbackInfo ci) {
        if (this.world.isClient) return;

        if (this.hype$meta != null && this.hype$meta.noBlockDamage()) {
            this.affectedBlocks.clear();
            return;
        }

        PitArenaManager pit = PitArenaManager.get();
        if (pit.isArenaBuilt()
            && pit.isArenaWorld(this.world)
            && pit.isShieldActive()
            && pit.isNearArena(this.x, this.y, this.z, 24.0)) {
            this.affectedBlocks.clear();
            if (this.world instanceof ServerWorld sw) {
                pit.onShieldDeflect(sw, this.x, this.y, this.z);
            }
            return;
        }

        boolean nearArena = pit.isArenaBuilt()
            && pit.isArenaWorld(this.world)
            && ConfigManager.get().config().pit.protectArena
            && pit.isNearArena(this.x, this.y, this.z, 48.0);
        if ((this.hype$meta != null && this.hype$meta.pitProtected()) || nearArena) {
            if (pit.isArenaBuilt()) {
                for (int i = this.affectedBlocks.size() - 1; i >= 0; i--) {
                    if (!pit.isInsidePitInterior(this.affectedBlocks.get(i))) {
                        this.affectedBlocks.remove(i);
                    }
                }
            }
        }

        if (this.hype$meta != null && this.world instanceof ServerWorld sw) {
            int destroyed = 0;
            for (BlockPos p : this.affectedBlocks) {
                if (!sw.getBlockState(p).isAir()) {
                    destroyed++;
                }
            }
            if (destroyed > 0 && !this.hype$meta.senderName().isBlank()) {
                pit.recordBlocksDestroyed(sw, this.hype$meta.senderName(), this.hype$meta.senderAvatarUrl(), destroyed);
            }
            pit.onTrackedTntDetonated(sw, this.x, this.y, this.z, this.hype$meta, destroyed);
        }
    }
}
