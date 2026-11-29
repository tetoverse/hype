package com.hype.block;

import com.hype.game.pit.PitArenaManager;
import com.hype.live.LiveService;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class AvatarBlock extends BlockWithEntity {
    public static final MapCodec<AvatarBlock> CODEC = createCodec(AvatarBlock::new);

    public AvatarBlock(Settings settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new AvatarBlockEntity(pos, state);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (!world.isClient && world.getBlockEntity(pos) instanceof AvatarBlockEntity be) {
            var live = LiveService.get().getState();
            String url = live.getLatestAvatarUrl();
            String user = live.getLatestAvatarUser();
            if ((url == null || url.isBlank()) && (user != null && !user.isBlank())) {
                url = "sim://" + user;
            }
            be.setAvatarData(url, user);
            PitArenaManager.get().notifyBlockPlaced(pos);
        }
    }
}
