package cn.hotcoco.tacz;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Pieces are built once from our own part atlas. A shot never causes a resource reload. */
final class ActionRig {
    private static final Identifier SHEET=RangeClient.id("textures/effect/range.png");
    private static final String[] SLOTS={"0","1","2","3","4","5","6"};
    private static final EnumSet<Direction> FACES=EnumSet.allOf(Direction.class);
    private static final Map<String,Map<String,ModelPart>> MODELS=read();
    private final int[] shells = new int[9];
    private int index;

    private static Map<String,Map<String,ModelPart>> read() {
        var models = new HashMap<String,Map<String,ModelPart>>();
        try(var in=ActionRig.class.getResourceAsStream("/rigs.json")) {
            var all=JsonParser.parseReader(new InputStreamReader(in,UTF_8)).getAsJsonObject();
            for(var model:all.entrySet()) {
                var parts=new HashMap<String,ModelPart>();
                for(var group:model.getValue().getAsJsonObject().entrySet()) {
                    var cubes=new ArrayList<ModelPart.Cube>();
                    for(var row:group.getValue().getAsJsonArray()) {
                        var v=row.getAsJsonArray();
                        int mat=v.get(0).getAsInt();
                        cubes.add(new ModelPart.Cube(128*(mat%4),32*(mat/4),
                                v.get(1).getAsFloat(),v.get(2).getAsFloat(),v.get(3).getAsFloat(),
                                v.get(4).getAsFloat(),v.get(5).getAsFloat(),v.get(6).getAsFloat(),
                                0,0,0,false,512,128,FACES));
                    }
                    parts.put(group.getKey(),new ModelPart(cubes,Map.of()));
                }
                models.put(model.getKey(),parts);
            }
        } catch(IOException e) { throw new UncheckedIOException(e); }
        return models;
    }

    void reset() { Arrays.fill(shells, -100); }
    void fired(int tick) { shells[index++ % shells.length]=tick; }

    private static void draw(PoseStack pose,SubmitNodeCollector buffer,int light,ModelPart part) {
        if (part!=null) buffer.submitModelPart(part,pose,RenderTypes.entityCutout(SHEET),light,OverlayTexture.NO_OVERLAY,null);
    }

    boolean submit(PoseStack pose,SubmitNodeCollector buffer,int light,ItemStack item,
                   Wire.State state,int side,float time,float kick,float cycle,float reload,float aim) {
        var parts=MODELS.get(state.id());
        var model=item.get(DataComponents.ITEM_MODEL);
        if (model==null || !model.getNamespace().equals("hotcocotacz") || !model.getPath().equals(state.id()) || parts==null) return false;
        var equipment=item.get(DataComponents.CUSTOM_MODEL_DATA);
        if(equipment==null) return false;
        pose.pushPose();
        pose.scale(1.1f,1.1f,1.1f);
        int lit=kick>.7f && (state.flags()&Wire.QUIET)==0 ? 0xf000f0 : light;
        draw(pose,buffer,lit,parts.get("body"));
        float pull=reload<=0 ? 0 : (float)Math.pow(Math.sin(Math.PI*reload),1.5);
        float bolt=Math.max(cycle, kick);
        pose.pushPose();
        pose.translate(0,0,.105f*bolt);
        draw(pose,buffer,lit,parts.get("slide"));
        draw(pose,buffer,lit,parts.get("pump"));
        pose.translate(.04f*cycle,.042f*cycle,0);
        pose.rotateDegrees(Axis.ZP,15*cycle);
        draw(pose,buffer,lit,parts.get("bolt"));
        pose.popPose();
        if (parts.containsKey("rotor")) {
            pose.pushPose();
            pose.rotateDegrees(Axis.ZP,(time*36)%360);
            draw(pose,buffer,lit,parts.get("rotor"));
            pose.popPose();
        }
        if (state.rounds()>0 || reload>0) draw(pose,buffer,lit,parts.get("rocket"));
        pose.pushPose();
        pose.translate(-.13f*side*pull,-.36f*pull,.03f*pull);
        pose.rotateDegrees(Axis.ZP,-side*pull*18);
        draw(pose,buffer,lit,parts.get("magazine"));
        if (Boolean.TRUE.equals(equipment.getBoolean(4))) draw(pose,buffer,lit,parts.get("4"));
        pose.popPose();
        for (int i=0;i<SLOTS.length;i++) {
            if (i==4 || !Boolean.TRUE.equals(equipment.getBoolean(i))) continue;
            String name=equipment.getString(i);
            if (name!=null && (name.endsWith("_cover") || name.endsWith("_removed") || name.startsWith("oem_sight"))) continue;
            String key=i==0 && name!=null && name.startsWith("sight_") ? "dot" : SLOTS[i];
            pose.pushPose();
            if(i==0 && Boolean.TRUE.equals(equipment.getBoolean(6))) pose.translate(0,.04f,0);
            draw(pose,buffer,lit,parts.get(key));
            pose.popPose();
        }
        if (aim<.7f && !parts.containsKey("rocket")) {
            for(int born:shells) {
                float t=(time-born)*.05f;
                if(t<0 || t>.38f) continue;
                pose.pushPose();
                pose.translate(side*(.085f+1.62f*t),.05f+1.46f*t-4.905f*t*t,-.03f+.67f*t);
                pose.rotateDegrees(Axis.ZP,side*1240*t);
                pose.rotateDegrees(Axis.XP,680*t);
                draw(pose,buffer,lit,parts.get("case"));
                pose.popPose();
            }
        }
        pose.popPose();
        return true;
    }
}
