package com.hype.mixin;

import com.hype.client.ui.HypeWorldCreatorUi;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces vanilla CreateWorldScreen with hype's mode-driven Void studio world creator.
 * Delegates all widgets/rendering to HypeWorldCreatorUi with zero inner classes inside com.hype.mixin.
 */
@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin extends Screen implements HypeWorldCreatorUi.Host {
    @Shadow
    @Final
    WorldCreator worldCreator;

    @Unique
    private HypeWorldCreatorUi hype$ui;

    protected CreateWorldScreenMixin(Text title) {
        super(title);
    }

    @Invoker("createLevel")
    public abstract void hype$invokeCreateLevel();

    @Invoker("onCloseScreen")
    public abstract void hype$invokeOnCloseScreen();

    @Override
    public CreateWorldScreen hype$asScreen() {
        return (CreateWorldScreen) (Object) this;
    }

    @Override
    public WorldCreator hype$getWorldCreator() {
        return this.worldCreator;
    }

    @Override
    public <T extends Element & Drawable & Selectable> T hype$addWidget(T widget) {
        return this.addDrawableChild(widget);
    }

    @Override
    public void hype$clearWidgets() {
        this.clearChildren();
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void hype$initStudioCreator(CallbackInfo ci) {
        if (this.hype$ui == null) {
            this.hype$ui = new HypeWorldCreatorUi(this);
        }
        this.hype$ui.init(this.width, this.height, this.textRenderer);
        ci.cancel();
    }

    @Inject(method = "setInitialFocus", at = @At("HEAD"), cancellable = true)
    private void hype$skipVanillaInitialFocus(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "initTabNavigation", at = @At("HEAD"), cancellable = true)
    private void hype$skipVanillaTabNav(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "renderDarkening", at = @At("HEAD"), cancellable = true)
    private void hype$skipVanillaDarkening(DrawContext ctx, CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hype$studioKeyPressed(int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (this.hype$ui != null && this.hype$ui.keyPressed(keyCode, scanCode, modifiers)) {
            cir.setReturnValue(true);
            return;
        }
        cir.setReturnValue(super.keyPressed(keyCode, scanCode, modifiers));
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void hype$renderStudioCreator(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.hype$ui != null) {
            this.hype$ui.render(ctx, this.textRenderer, this.width, this.height, mouseX, mouseY, delta);
        }
        ci.cancel();
    }
}
