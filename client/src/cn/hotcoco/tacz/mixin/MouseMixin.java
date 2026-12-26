package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Minecraft.class)
abstract class MouseMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void taczAttack(CallbackInfoReturnable<Boolean> ci) {
        if (RangeClient.active()) {
            RangeClient.tap();
            ci.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void taczBreak(boolean down, CallbackInfo ci) {
        if (RangeClient.active()) ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void taczAim(CallbackInfo ci) {
        if (RangeClient.active() && !RangeClient.displayInteraction(Minecraft.getInstance())) ci.cancel();
    }
}
