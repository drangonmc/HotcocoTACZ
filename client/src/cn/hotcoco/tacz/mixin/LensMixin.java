package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Camera.class)
abstract class LensMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void taczZoom(float partial, CallbackInfoReturnable<Float> ci) {
        if (RangeClient.active()) ci.setReturnValue(ci.getReturnValue() / RangeClient.sight.power());
    }
}
