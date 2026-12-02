package com.hype.mixin;

import com.hype.client.ui.HypeWorldListBadgeHelper;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.world.WorldListWidget;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders each world's hype_world.json game-mode badge onto SelectWorldScreen list entries.
 */
@Mixin(WorldListWidget.WorldEntry.class)
public abstract class WorldEntryRenderMixin {
    @Shadow
    @Final
    LevelSummary level;

    @Inject(method = "render", at = @At("TAIL"))
    private void hype$renderModeBadge(
        DrawContext ctx, int index, int y, int x, int entryWidth, int entryHeight,
        int mouseX, int mouseY, boolean hovered, float tickDelta, CallbackInfo ci
    ) {
        HypeWorldListBadgeHelper.renderWorldBadge(ctx, this.level, x, y, entryWidth);
    }
}
