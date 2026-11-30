package com.hype.block;

import com.hype.HypeMod;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

public final class ModBlocks {
    public static final Identifier AVATAR_BLOCK_ID = Identifier.of(HypeMod.MOD_ID, "avatar_block");
    public static final Identifier MVP_BILLBOARD_ID = Identifier.of(HypeMod.MOD_ID, "mvp_billboard");

    public static final Block AVATAR_BLOCK = new AvatarBlock(
        AbstractBlock.Settings.create()
            .mapColor(MapColor.STONE_GRAY)
            .strength(0.8f, 1.5f)
            .sounds(BlockSoundGroup.STONE)
    );

    public static final Item AVATAR_BLOCK_ITEM = new BlockItem(AVATAR_BLOCK, new Item.Settings());

    public static final BlockEntityType<AvatarBlockEntity> AVATAR_BLOCK_ENTITY =
        BlockEntityType.Builder.create(AvatarBlockEntity::new, AVATAR_BLOCK).build(null);

    public static final Block MVP_BILLBOARD = new MvpBillboardBlock(
        AbstractBlock.Settings.create()
            .mapColor(MapColor.BLACK)
            .strength(-1.0f, 3600000.0f)
            .sounds(BlockSoundGroup.STONE)
    );

    public static final Item MVP_BILLBOARD_ITEM = new BlockItem(MVP_BILLBOARD, new Item.Settings());

    public static final BlockEntityType<MvpBillboardBlockEntity> MVP_BILLBOARD_ENTITY =
        BlockEntityType.Builder.create(MvpBillboardBlockEntity::new, MVP_BILLBOARD).build(null);

    private ModBlocks() {}

    public static void register() {
        Registry.register(Registries.BLOCK, AVATAR_BLOCK_ID, AVATAR_BLOCK);
        Registry.register(Registries.ITEM, AVATAR_BLOCK_ID, AVATAR_BLOCK_ITEM);
        Registry.register(Registries.BLOCK_ENTITY_TYPE, AVATAR_BLOCK_ID, AVATAR_BLOCK_ENTITY);

        Registry.register(Registries.BLOCK, MVP_BILLBOARD_ID, MVP_BILLBOARD);
        Registry.register(Registries.ITEM, MVP_BILLBOARD_ID, MVP_BILLBOARD_ITEM);
        Registry.register(Registries.BLOCK_ENTITY_TYPE, MVP_BILLBOARD_ID, MVP_BILLBOARD_ENTITY);
    }
}
