package cn.hotcoco.tacz.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only our container screens. The preview object is never inserted into the world. */
@Mixin(AbstractContainerScreen.class)
abstract class PreviewMixin {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;
    @Shadow protected Slot hoveredSlot;

    @Unique private static boolean hotcocoVisual(ItemStack stack) {
        var model=stack.get(DataComponents.ITEM_MODEL);
        return model!=null && model.getNamespace().equals("hotcocotacz");
    }

    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void taczPanel(GuiGraphicsExtractor out,int mouseX,int mouseY,float partial,CallbackInfo callback) {
        if (leftPos<108) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return;
        var screen=(AbstractContainerScreen<?>)(Object)this;
        var title=screen.getTitle().getString();
        if (!(title.contains("工作台 · ") || title.startsWith("改装 · ") ||
                title.endsWith("· 适配") || title.equals("确认制作"))) return;
        var focus=hoveredSlot==null ? ItemStack.EMPTY : hoveredSlot.getItem();
        if (!hotcocoVisual(focus)) {
            if (title.startsWith("改装")) focus=mc.player.getMainHandItem();
            else for (var slot:screen.getMenu().slots) {
                if (hotcocoVisual(slot.getItem())) { focus=slot.getItem(); break; }
            }
        }
        if (!hotcocoVisual(focus)) return;
        int w=Math.min(leftPos-10,144),x=leftPos-w-6,y=Math.max(4,topPos);
        int h=Math.min(w+16,148);
        out.fill(x,y,x+w,y+h,0xec111c22);
        out.fill(x,y,x+w,y+2,0xfff2b85a);
        out.text(mc.font,"装具预览",x+7,y+9,0xffffcb75,false);
        String name=focus.getHoverName().getString();
        out.text(mc.font,mc.font.plainSubstrByWidth(name,w-14),x+7,y+h-15,0xffd4eeec,false);
        var state=new ItemEntityRenderState();
        state.entityType=EntityTypes.ITEM;
        state.count=1;
        mc.getItemModelResolver().updateForTopItem(state.item,focus,ItemDisplayContext.FIXED,mc.level,mc.player,0);
        state.shadowRadius=0;
        state.shadowPieces.clear();
        state.bobOffset=state.ageInTicks=0;
        state.lightCoords=0xf000f0;
        float yaw=(float)(System.nanoTime()%12_000_000_000L)/12_000_000_000L*6.2831853f;
        var rotation=new Quaternionf().rotateZ((float)Math.PI).rotateX(.21f).rotateY(yaw);
        float center=.1f + (float)state.item.getModelBoundingBox().getYsize()*.5f;
        out.entity(state,w*.70f,new Vector3f(0,center,0),rotation,null,x+2,y+18,x+w-2,y+h-16);
    }
}
