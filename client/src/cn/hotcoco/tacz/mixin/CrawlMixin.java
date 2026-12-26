package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class CrawlMixin {
    @Inject(method="getDesiredPose", at=@At("RETURN"), cancellable=true)
    private void taczCrawl(CallbackInfoReturnable<Pose> callback) {
        if ((Object)this == Minecraft.getInstance().player && RangeClient.sight.prone()
                && (callback.getReturnValue() == Pose.STANDING || callback.getReturnValue() == Pose.CROUCHING))
            callback.setReturnValue(Pose.SWIMMING);
    }
}
