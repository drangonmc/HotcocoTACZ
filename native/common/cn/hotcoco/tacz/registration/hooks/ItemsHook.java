package cn.hotcoco.tacz.registration.hooks;

import cn.hotcoco.tacz.registration.NativeItems;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Items.class)
abstract class ItemsHook {
    @Inject(method="<clinit>", at=@At("TAIL"))
    private static void hotcocoRegister(CallbackInfo ci) { NativeItems.register(); }
}
