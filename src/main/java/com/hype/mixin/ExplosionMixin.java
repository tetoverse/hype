package com.hype.mixin;

import com.hype.config.ConfigManager;
import com.hype.game.pit.HypeTntTracker;
import com.hype.game.pit.PitArenaManager;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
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
 * Enforces configurable TNT power, parkour safe TNT (zero block damage),
 * and 100% arena protection for pit walls/floor/platform/outside world.
 */
@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow
    @Final
    private World world;

    @Shadow
    @Final
    @Nullable
    private Entity entity;

    @Shadow
    @Mutable
    @Final
    private float power;

    @Shadow
    @Final
    private ObjectArrayList<BlockPos> affectedBlocks;

    @Unique
    private HypeTntTracker.TntMeta hype$meta;

    @Inject(method = "collectBlocksAndDamageEntities", at = @At("HEAD"))
    private void hype$applyCustomPower(CallbackInfo ci) {
        if (!this.world.isClient && this.entity != null) {
            this.hype$meta = HypeTntTracker.consume(this.entity.getUuid());
            if (this.hype$meta != null && this.hype$meta.power() > 0f) {
                this.power = this.hype$meta.power();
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
        boolean shouldProtect = (this.hype$meta != null && this.hype$meta.pitProtected())
            || (pit.isArenaBuilt() && ConfigManager.get().config().pit.protectArena);
        if (shouldProtect && pit.isArenaBuilt()) {
            this.affectedBlocks.removeIf(pos -> !pit.isInsidePitInterior(pos));
        }
    }
}
