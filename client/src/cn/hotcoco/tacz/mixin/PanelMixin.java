package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.PanelView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.WeakHashMap;

@Mixin(ItemFrameRenderer.class)
abstract class PanelMixin {
    @Unique private final WeakHashMap<ItemFrame,PanelView> hotcocoCache=new WeakHashMap<>();

    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/decoration/ItemFrame;Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;F)V",at=@At("TAIL"))
    private void taczEntries(ItemFrame entity,ItemFrameRenderState state,float partial,CallbackInfo ci) {
        var view=PanelView.extract(entity,hotcocoCache.get(entity));
        if(view!=null) hotcocoCache.put(entity,view);
        ((PanelView.Holder)state).hotcocoPanel(view);
    }

    @Inject(method="submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void taczPanel(ItemFrameRenderState state, PoseStack stack, SubmitNodeCollector collector,CameraRenderState camera,CallbackInfo ci) {
        var view=((PanelView.Holder)state).hotcocoPanel();
        if(view!=null && state.distanceToCameraSq<48*48) view.submit(stack,collector,state.isGlowFrame ? 0xf000f0 : state.lightCoords);
    }
}
