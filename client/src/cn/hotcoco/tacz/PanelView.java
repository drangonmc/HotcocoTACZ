package cn.hotcoco.tacz;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.*;

/** A rack never receives a copy of the weapon's server data, only a visual identifier. */
public final class PanelView {
    public interface Holder {
        void hotcocoPanel(PanelView view);
        PanelView hotcocoPanel();
    }
    private record Slot(int position,int turn,ItemStackRenderState model) {}
    private final List<Slot> slots = new ArrayList<>();
    private final List<String> keys;

    private PanelView(List<String> keys,ItemFrame entity) {
        this.keys=keys;
        for(int i=0;i<Math.min(16,keys.size());i++) {
            if(keys.get(i).isEmpty()) continue;
            String[] values=keys.get(i).split(",",3);
            if(values.length!=3 || !Handling.known(values[0])) continue;
            int turn,mask;
            try {
                turn=Integer.parseInt(values[1])&7;
                mask=Integer.parseInt(values[2]);
            } catch(NumberFormatException ignored) {continue;}
            var stack=new ItemStack(Items.PAPER);
            stack.set(DataComponents.ITEM_MODEL,RangeClient.id(values[0]));
            var flags=new ArrayList<Boolean>(7);
            for(int k=0;k<7;k++) flags.add((mask&(1<<k))!=0);
            stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(List.of(),flags,List.of(),List.of()));
            var rendered=new ItemStackRenderState();
            Minecraft.getInstance().getItemModelResolver().updateForNonLiving(rendered,stack,ItemDisplayContext.FIXED,entity);
            slots.add(new Slot(i,turn,rendered));
        }
    }

    public static PanelView extract(ItemFrame entity, PanelView previous) {
        var item=entity.getItem();
        var model=item.get(DataComponents.ITEM_MODEL);
        if(model==null || !model.getNamespace().equals("hotcocotacz") || !model.getPath().startsWith("rack_")) return null;
        var data=item.get(DataComponents.CUSTOM_MODEL_DATA);
        if (data==null) return null;
        if(previous!=null && previous.keys.equals(data.strings())) return previous;
        return new PanelView(data.strings(),entity);
    }

    public void submit(PoseStack pose,SubmitNodeCollector nodes,int light) {
        for(Slot slot:slots) {
            pose.pushPose();
            int i=slot.position;
            pose.translate((1.5f-i%4)*.375f,(1.5f-i/4)*.375f,-.10f);
            pose.rotateDegrees(Axis.ZP,slot.turn*45);
            pose.scale(.32f,.32f,.32f);
            slot.model.submit(pose,nodes,light,OverlayTexture.NO_OVERLAY,0);
            pose.popPose();
        }
    }
}
