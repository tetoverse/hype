package com.hype.game.pit;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;

import java.util.Optional;

/**
 * ExplosionBehavior wrapper disabling player explosion damage without putting inner classes in the mixin package.
 */
public class NoPlayerDamageExplosionBehavior extends ExplosionBehavior {
    private final ExplosionBehavior delegate;

    public NoPlayerDamageExplosionBehavior(ExplosionBehavior delegate) {
        this.delegate = delegate;
    }

    @Override
    public Optional<Float> getBlastResistance(Explosion exp, BlockView view, BlockPos pos, BlockState block, FluidState fluid) {
        return delegate.getBlastResistance(exp, view, pos, block, fluid);
    }

    @Override
    public boolean canDestroyBlock(Explosion exp, BlockView view, BlockPos pos, BlockState state, float power) {
        return delegate.canDestroyBlock(exp, view, pos, state, power);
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
}
