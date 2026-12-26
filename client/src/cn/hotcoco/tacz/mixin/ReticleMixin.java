package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Hud.class)
abstract class ReticleMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void taczCrosshair(CallbackInfo ci) {
        if (RangeClient.active()) ci.cancel();
    }
}
