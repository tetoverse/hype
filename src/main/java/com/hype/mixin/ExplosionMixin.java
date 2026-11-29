package com.hype.mixin;

import com.hype.config.ConfigManager;
import com.hype.game.pit.HypeTntTracker;
import com.hype.game.pit.PitArenaManager;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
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

import java.util.Optional;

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
                    final ExplosionBehavior delegate = this.behavior;
                    this.behavior = new ExplosionBehavior() {
                        @Override
                        public Optional<Float> getBlastResistance(Explosion exp, BlockView view, BlockPos pos, BlockState block, FluidState fluid) {
                            return delegate.getBlastResistance(exp, view, pos, block, fluid);
                        }

                        @Override
                        public boolean canDestroyBlock(Explosion exp, BlockView view, BlockPos pos, BlockState state, float pow) {
                            return delegate.canDestroyBlock(exp, view, pos, state, pow);
                        }

                        @Override
                        public boolean shouldDamage(Explosion exp, Entity target) {
                            if (target instanceof PlayerEntity) {
                                return false;
                            }
                            return delegate.shouldDamage(exp, target);
                        }

                        @Override
                        public float getKnockbackModifier(Entity target) {
                            return delegate.getKnockbackModifier(target);
                        }

                        @Override
                        public float calculateDamage(Explosion exp, Entity target) {
                            if (target instanceof PlayerEntity) {
                                return 0.0f;
                            }
                            return delegate.calculateDamage(exp, target);
                        }
                    };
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
        boolean nearArena = pit.isArenaBuilt()
            && ConfigManager.get().config().pit.protectArena
            && pit.isNearArena(this.x, this.y, this.z, 24.0);
        if ((this.hype$meta != null && this.hype$meta.pitProtected()) || nearArena) {
            if (pit.isArenaBuilt()) {
                this.affectedBlocks.removeIf(pos -> !pit.isInsidePitInterior(pos));
            }
        }
    }
}
