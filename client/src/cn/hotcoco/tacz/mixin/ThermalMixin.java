package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Normal depth testing still occludes warm bodies. Never draw hidden or invisible players. */
@Mixin(LivingEntityRenderer.class)
abstract class ThermalMixin {
    private static final Identifier HOTCOCO_HEAT = RangeClient.id("textures/effect/heat.png");
    @Inject(method="getRenderType", at=@At("HEAD"), cancellable=true)
    private void taczThermal(LivingEntityRenderState state, boolean visible, boolean translucent, boolean outline,
                            CallbackInfoReturnable<RenderType> callback) {
        if (visible && !state.isInvisible && !translucent && RangeClient.sight.emissive())
            callback.setReturnValue(RenderTypes.entityCutout(HOTCOCO_HEAT));
    }
}
