package cn.hotcoco.tacz;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import java.util.*;

/** Optional client-only Bedrock box UV rig. Numeric channels only, never expressions or scripts. */
final class PackModel {
    private static volatile Map<String,PackModel> current = Map.of();
    static void replace(Map<String,PackModel> models) { current=Map.copyOf(models); }
    static PackModel get(String id) { return current.get(id); }
    private record XYZ(float x,float y,float z) {
        static final XYZ ZERO=new XYZ(0,0,0), ONE=new XYZ(1,1,1);
        static XYZ read(JsonElement input) {
            if (input==null) return ZERO;
            if (input.isJsonPrimitive()) {
                float magnitude=number(input);
                return new XYZ(magnitude,magnitude,magnitude);
            }
            if (input.isJsonObject()) {
                var object=input.getAsJsonObject();
                return read(object.has("post") ? object.get("post") : object.get("pre"));
            }
            var a=input.getAsJsonArray();
            return new XYZ(number(a.get(0)),number(a.get(1)),number(a.get(2)));
        }
        private static float number(JsonElement v) {
            float f=v.getAsFloat();
            if (!Float.isFinite(f) || Math.abs(f)>8192) throw new IllegalArgumentException("Invalid coordinate");
            return f;
        }
        void move(PoseStack stack,float sign) { stack.translate(x*sign/16,y*sign/16,z*sign/16); }
        void rotate(PoseStack stack) {
            if (z!=0) stack.rotateDegrees(Axis.ZP,z);
            if (y!=0) stack.rotateDegrees(Axis.YP,y);
            if (x!=0) stack.rotateDegrees(Axis.XP,x);
        }
    }

    private record Key(XYZ pre,XYZ post,String mode) {
        static Key read(JsonElement value) {
            if (!value.isJsonObject()) {
                XYZ constant=XYZ.read(value);
                return new Key(constant,constant,"linear");
            }
            var frame=value.getAsJsonObject();
            var before=XYZ.read(frame.has("pre")?frame.get("pre"):frame.get("post"));
            var after=frame.has("post")?XYZ.read(frame.get("post")):before;
            return new Key(before,after,frame.has("lerp_mode")?frame.get("lerp_mode").getAsString():"linear");
        }
    }

    private record Channel(NavigableMap<Float,Key> values,XYZ fallback) {
        static Channel read(JsonElement input,XYZ fallback) {
            var values=new TreeMap<Float,Key>();
            if (input==null) return new Channel(values,fallback);
            if (!input.isJsonObject()) values.put(0f,Key.read(input));
            else for (var key:input.getAsJsonObject().entrySet()) {
                if (values.size()>=512) throw new IllegalArgumentException("Too many keyframes");
                float time=Float.parseFloat(key.getKey());
                if(!Float.isFinite(time)) throw new IllegalArgumentException("Bad key time");
                values.put(time,Key.read(key.getValue()));
            }
            return new Channel(values,fallback);
        }
        private static float curve(float a,float b,float c,float d,float f) {
            return .5f*(2*b+f*((c-a)+f*((2*a-5*b+4*c-d)+f*(3*(b-c)+d-a))));
        }
        XYZ at(float t) {
            if(values.isEmpty()) return fallback;
            var a=values.floorEntry(t);
            var b=values.higherEntry(t);
            if(a==null) return b.getValue().pre;
            var x=a.getValue().post;
            if(b==null || a.getValue().mode.equals("step")) return x;
            var y=b.getValue().pre;
            float f=(t-a.getKey())/(b.getKey()-a.getKey());
            if (a.getValue().mode.equals("catmullrom") || b.getValue().mode.equals("catmullrom")) {
                var prev=values.lowerEntry(a.getKey());
                var next=values.higherEntry(b.getKey());
                XYZ p=prev==null?x:prev.getValue().post;
                XYZ q=next==null?y:next.getValue().pre;
                return new XYZ(curve(p.x,x.x,y.x,q.x,f),curve(p.y,x.y,y.y,q.y,f),curve(p.z,x.z,y.z,q.z,f));
            }
            return new XYZ(x.x+f*(y.x-x.x),x.y+f*(y.y-x.y),x.z+f*(y.z-x.z));
        }
    }
    private record Motion(Channel rotation,Channel position,Channel scale) {}
    private record Clip(float seconds,Map<String,Motion> tracks) {}
    private record Joint(String name,XYZ pivot,XYZ angles,ModelPart mesh,List<FaceMesh> faces,List<Joint> children) {}
    private final Identifier skin;
    private final List<Joint> roots=new ArrayList<>();
    private final Map<String,Clip> actions=new HashMap<>();
    private final float scale;
    private final XYZ offset;
    private static final EnumSet<Direction> ALL=EnumSet.allOf(Direction.class);

    PackModel(Identifier texture,JsonObject model,JsonObject animation,JsonObject display) {
        skin=texture;
        var config=display.getAsJsonObject("hotcoco");
        scale=config==null || !config.has("scale") ? 1 : XYZ.number(config.get("scale"));
        offset=config==null ? XYZ.ZERO : XYZ.read(config.get("offset"));
        JsonObject geo=model.has("minecraft:geometry") ?
                model.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject() : model;
        var description=geo.getAsJsonObject("description");
        float width=description.get("texture_width").getAsFloat(),height=description.get("texture_height").getAsFloat();
        if(!(width>0 && height>0 && scale>0 && scale<=8)) throw new IllegalArgumentException("Bad geometry scale");
        var nodes=new LinkedHashMap<String,Joint>();
        var parents=new HashMap<String,String>();
        int total=0;
        for(var elem:geo.getAsJsonArray("bones")) {
            var obj=elem.getAsJsonObject();
            String name=obj.get("name").getAsString();
            if(obj.has("parent")) parents.put(name,obj.get("parent").getAsString());
            var cubes=new ArrayList<ModelPart.Cube>();
            var nested=new ArrayList<Joint>();
            var faces=new ArrayList<FaceMesh>();
            if(obj.has("cubes")) for(var entry:obj.getAsJsonArray("cubes")) {
                if (++total>4096) throw new IllegalArgumentException("Too many boxes");
                var c=entry.getAsJsonObject();
                var p=XYZ.read(c.get("origin"));
                var size=XYZ.read(c.get("size"));
                float inflate=c.has("inflate")?XYZ.number(c.get("inflate")):0;
                if (c.has("uv") && c.get("uv").isJsonObject()) {
                    FaceMesh mesh=new FaceMesh(c.getAsJsonObject("uv"),p.x,p.y,p.z,size.x,size.y,size.z,inflate,width,height);
                    if(c.has("rotation")) nested.add(new Joint("",XYZ.read(c.get("pivot")),XYZ.read(c.get("rotation")),null,List.of(mesh),List.of()));
                    else faces.add(mesh);
                    continue;
                }
                var uv=c.getAsJsonArray("uv");
                boolean mirror=c.has("mirror") && c.get("mirror").getAsBoolean();
                var box=new ModelPart.Cube(uv.get(0).getAsInt(),uv.get(1).getAsInt(),p.x,p.y,p.z,size.x,size.y,size.z,
                        inflate,inflate,inflate,mirror,width,height,ALL);
                if(c.has("rotation")) nested.add(new Joint("",XYZ.read(c.get("pivot")),XYZ.read(c.get("rotation")),
                        new ModelPart(List.of(box),Map.of()),List.of(),List.of()));
                else cubes.add(box);
            }
            if(nodes.size()>=512 || nodes.put(name,new Joint(name,XYZ.read(obj.get("pivot")),XYZ.read(obj.get("rotation")),
                    cubes.isEmpty()?null:new ModelPart(cubes,Map.of()),faces,nested))!=null) throw new IllegalArgumentException("Invalid bones");
        }
        if(total==0) throw new IllegalArgumentException("Empty model");
        nodes.forEach((name,joint)->{
            var parent=parents.get(name);
            int depth=0;
            for(String key=parent;key!=null;key=parents.get(key))
                if(++depth>48 || !nodes.containsKey(key)) throw new IllegalArgumentException("Invalid parent");
            if(parent==null) roots.add(joint);
            else nodes.get(parent).children.add(joint);
        });
        if(animation!=null && animation.has("animations")) loadActions(animation.getAsJsonObject("animations"));
    }

    private void loadActions(JsonObject clips) {
        for(var e:clips.entrySet()) {
            String label=e.getKey().substring(e.getKey().lastIndexOf('.')+1);
            if(!Set.of("idle","shoot","reload","reload_empty","inspect","bolt","draw","melee").contains(label)) continue;
            var clip=e.getValue().getAsJsonObject();
            if(!clip.has("bones") || !clip.has("animation_length")) continue;
            var tracks=new HashMap<String,Motion>();
            for(var row:clip.getAsJsonObject("bones").entrySet()) {
                var channels=row.getValue().getAsJsonObject();
                tracks.put(row.getKey(),new Motion(Channel.read(channels.get("rotation"),XYZ.ZERO),
                        Channel.read(channels.get("position"),XYZ.ZERO),Channel.read(channels.get("scale"),XYZ.ONE)));
            }
            actions.put(label,new Clip(XYZ.number(clip.get("animation_length")),tracks));
        }
    }

    void draw(PoseStack pose,SubmitNodeCollector collector,int light,String action,float progress) {
        pose.pushPose();
        pose.scale(scale,scale,scale);
        offset.move(pose,1);
        Clip clip=actions.getOrDefault(action,actions.get("idle"));
        float time=clip==null?0:clip.seconds*Math.clamp(progress,0,1);
        for(var joint:roots) drawBone(joint,pose,collector,light,clip,time);
        pose.popPose();
    }

    private void drawBone(Joint bone,PoseStack pose,SubmitNodeCollector out,int light,Clip clip,float time) {
        pose.pushPose();
        bone.pivot.move(pose,1);
        bone.angles.rotate(pose);
        Motion motion=clip==null?null:clip.tracks.get(bone.name);
        if(motion!=null) {
            motion.position.at(time).move(pose,1);
            motion.rotation.at(time).rotate(pose);
            var size=motion.scale.at(time);
            if (size.x==0 || size.y==0 || size.z==0) {pose.popPose();return;}
            pose.scale(size.x,size.y,size.z);
        }
        bone.pivot.move(pose,-1);
        if(bone.mesh!=null) out.submitModelPart(bone.mesh,pose,RenderTypes.entityCutout(skin),light,OverlayTexture.NO_OVERLAY,null);
        if(!bone.faces.isEmpty()) out.submitCustomGeometry(pose,RenderTypes.entityCutout(skin),
                (transform,vertices)->{for(var faces:bone.faces) faces.draw(transform,vertices,light);});
        for(var child:bone.children) drawBone(child,pose,out,light,clip,time);
        pose.popPose();
    }
}
