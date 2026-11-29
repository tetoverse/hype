package com.hype.block;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

public class AvatarBlockEntity extends BlockEntity {
    private String avatarUrl = "";
    private String ownerName = "";

    public AvatarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.AVATAR_BLOCK_ENTITY, pos, state);
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setAvatarData(String avatarUrl, String ownerName) {
        this.avatarUrl = avatarUrl == null ? "" : avatarUrl;
        this.ownerName = ownerName == null ? "" : ownerName;
        markDirty();
        if (world != null && !world.isClient) {
            world.updateListeners(pos, getCachedState(), getCachedState(), 3);
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putString("AvatarUrl", avatarUrl);
        nbt.putString("OwnerName", ownerName);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        this.avatarUrl = nbt.getString("AvatarUrl");
        this.ownerName = nbt.getString("OwnerName");
    }

    @Override
    public @Nullable Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        return createNbt(registryLookup);
    }
}
