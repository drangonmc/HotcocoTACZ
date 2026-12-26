package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.RangeClient;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandsMixin {
    @Shadow private void renderPlayerHand(PoseStack stack, SubmitNodeCollector collector,
            int light, HumanoidArm arm, PlayerRenderState player) { throw new AssertionError(); }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void taczHands(PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
                           float partial, float pitch, InteractionHand hand, float swing,
                           ItemStack item, float equip, PoseStack stack, SubmitNodeCollector collector,
                           int light, CallbackInfo ci) {
        var local = Minecraft.getInstance().player;
        if (hand==InteractionHand.OFF_HAND && stowed(item)) { ci.cancel(); return; }
        if (hand != InteractionHand.MAIN_HAND || !RangeClient.active() || local == null || local.isInvisible()) return;
        var arm = local.getMainArm();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        stack.pushPose();
        stack.translate(.56f * side, -.52f, -.72f);
        RangeClient.sight.pose(stack, side, 0);
        stack.translate(-.194f * side, .219f, -.075f);
        stack.rotateDegrees(com.mojang.math.Axis.YP, 7 * side);
        stack.pushPose();
        if(RangeClient.sight.weapon(stack,collector,light,item,side,partial)) ci.cancel();
        RangeClient.sight.grip(stack, side, false);
        renderPlayerHand(stack, collector, light, arm, player);
        stack.popPose();
        if (hands.offHandItem.isEmpty() || stowed(hands.offHandItem)) {
            RangeClient.sight.grip(stack, side, true);
            renderPlayerHand(stack, collector, light, arm.getOpposite(), player);
        }
        stack.popPose();
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean stowed(ItemStack item) {
        var id=item.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
        return id!=null && id.getNamespace().equals("hotcocotacz") && !id.getPath().startsWith("rack_")
                && item.has(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
    }

    @Inject(method = "applyItemArmTransform", at = @At("RETURN"))
    private void taczPose(PoseStack stack, HumanoidArm arm, float height, CallbackInfo ci) {
        if (RangeClient.active() && Minecraft.getInstance().player.getMainArm() == arm)
            RangeClient.sight.pose(stack, arm == HumanoidArm.RIGHT ? 1 : -1, height);
    }
}
