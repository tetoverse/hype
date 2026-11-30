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

/**
 * Stores MVP rank (1..3), display size (blocks), viewer name, avatar URL, and destroyed block count.
 */
public class MvpBillboardBlockEntity extends BlockEntity {
    private int rank = 1;
    private int widthBlocks = 4;
    private int heightBlocks = 4;
    private String viewerName = "";
    private String avatarUrl = "";
    private int destroyedBlocks = 0;

    public MvpBillboardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MVP_BILLBOARD_ENTITY, pos, state);
    }

    public int getRank() {
        return rank;
    }

    public int getWidthBlocks() {
        return widthBlocks;
    }

    public int getHeightBlocks() {
        return heightBlocks;
    }

    public String getViewerName() {
        return viewerName;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public int getDestroyedBlocks() {
        return destroyedBlocks;
    }

    public void setMvpData(int rank, int widthBlocks, int heightBlocks, String viewerName, String avatarUrl, int destroyedBlocks) {
        this.rank = Math.max(0, Math.min(3, rank));
        this.widthBlocks = Math.max(2, Math.min(8, widthBlocks));
        this.heightBlocks = Math.max(2, Math.min(8, heightBlocks));
        this.viewerName = viewerName == null ? "" : viewerName;
        this.avatarUrl = avatarUrl == null ? "" : avatarUrl;
        this.destroyedBlocks = Math.max(0, destroyedBlocks);
        markDirty();
        if (world != null && !world.isClient) {
            world.updateListeners(pos, getCachedState(), getCachedState(), 3);
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putInt("Rank", rank);
        nbt.putInt("WidthBlocks", widthBlocks);
        nbt.putInt("HeightBlocks", heightBlocks);
        nbt.putString("ViewerName", viewerName);
        nbt.putString("AvatarUrl", avatarUrl);
        nbt.putInt("DestroyedBlocks", destroyedBlocks);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        this.rank = nbt.contains("Rank") ? Math.max(0, Math.min(3, nbt.getInt("Rank"))) : 1;
        this.widthBlocks = nbt.contains("WidthBlocks") ? Math.max(2, Math.min(8, nbt.getInt("WidthBlocks"))) : 4;
        this.heightBlocks = nbt.contains("HeightBlocks") ? Math.max(2, Math.min(8, nbt.getInt("HeightBlocks"))) : 4;
        this.viewerName = nbt.getString("ViewerName");
        this.avatarUrl = nbt.getString("AvatarUrl");
        this.destroyedBlocks = nbt.getInt("DestroyedBlocks");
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
