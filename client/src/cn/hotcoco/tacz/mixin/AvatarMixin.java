package cn.hotcoco.tacz.mixin;

import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AvatarRenderer.class)
abstract class AvatarMixin {
    @Inject(method="getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
            at=@At("HEAD"), cancellable=true)
    private static void taczCarry(Avatar player, ItemStack item, InteractionHand hand, CallbackInfoReturnable<ArmPose> callback) {
        var model = item.get(DataComponents.ITEM_MODEL);
        if (hand == InteractionHand.MAIN_HAND && model != null && model.getNamespace().equals("hotcocotacz")
                && item.has(DataComponents.CUSTOM_MODEL_DATA)) callback.setReturnValue(ArmPose.CROSSBOW_HOLD);
    }
}
