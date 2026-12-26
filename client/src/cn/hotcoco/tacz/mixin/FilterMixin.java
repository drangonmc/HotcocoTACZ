package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;
import java.util.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
abstract class FilterMixin {
    @Inject(method="getActivePostEffects", at=@At("RETURN"), cancellable=true)
    private void taczOptics(CallbackInfoReturnable<List<Identifier>> callback) {
        var lens = RangeClient.sight.filter();
        if (lens==null) return;
        var list = new ArrayList<>(callback.getReturnValue());
        list.add(lens);
        callback.setReturnValue(list);
    }
}
