package cn.hotcoco.tacz.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerItemInHandLayer.class)
abstract class SlingMixin {
    @Inject(method="submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at=@At("HEAD"),cancellable=true)
    private void taczSling(AvatarRenderState player, ItemStackRenderState rendered, ItemStack item,
                           HumanoidArm arm, PoseStack pose, SubmitNodeCollector nodes, int light, CallbackInfo callback) {
        if (arm==player.mainArm || !item.has(DataComponents.CUSTOM_MODEL_DATA)) return;
        var id=item.get(DataComponents.ITEM_MODEL);
        if (id==null || !id.getNamespace().equals("hotcocotacz") || id.getPath().startsWith("rack_")) return;
        callback.cancel();
        pose.pushPose();
        if (player.isCrouching) {
            pose.translate(0,.13,.12);
            pose.rotateDegrees(Axis.XP,28);
        }
        pose.translate(0,.38,.24);
        pose.rotateDegrees(Axis.ZP,arm==HumanoidArm.LEFT ? 55 : -55);
        pose.rotateDegrees(Axis.YP,90);
        pose.rotateDegrees(Axis.XP,180);
        pose.scale(.74f,.74f,.74f);
        rendered.submit(pose,nodes,light,OverlayTexture.NO_OVERLAY,0);
        pose.popPose();
    }
}
