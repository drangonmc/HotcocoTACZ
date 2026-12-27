package cn.hotcoco.tacz;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import java.util.*;

/** Per-face UVs are resolved only when a local pack is read. Omitted faces remain open. */
final class FaceMesh {
    private enum Side {
        NORTH(0,0,-1, 1,0,2,3), SOUTH(0,0,1, 4,5,7,6),
        WEST(-1,0,0, 0,4,6,2), EAST(1,0,0, 5,1,3,7),
        UP(0,1,0, 6,7,3,2), DOWN(0,-1,0, 0,1,5,4);
        final int x,y,z;
        final int[] corners;
        Side(int x,int y,int z,int... corners) { this.x=x;this.y=y;this.z=z;this.corners=corners; }
    }
    private record Quad(Side side,float[] points) {}
    private final List<Quad> quads=new ArrayList<>(6);

    FaceMesh(JsonObject data,float x,float y,float z,float sx,float sy,float sz,
             float inflate,float textureWidth,float textureHeight) {
        for(var face:Side.values()) {
            var id=face.name().toLowerCase(Locale.ROOT);
            if(!data.has(id) || data.get(id).isJsonNull()) continue;
            var spec=data.getAsJsonObject(id);
            var origin=spec.getAsJsonArray("uv");
            float u=origin.get(0).getAsFloat(),v=origin.get(1).getAsFloat();
            float w=face.x==0?sx:sz, h=face.y==0?sy:sz;
            if(spec.has("uv_size")) {
                var size=spec.getAsJsonArray("uv_size");
                w=size.get(0).getAsFloat();
                h=size.get(1).getAsFloat();
            }
            if(!Float.isFinite(u+v+w+h)) throw new IllegalArgumentException("Invalid face UV");
            int rotate=spec.has("uv_rotation")?Math.floorMod(spec.get("uv_rotation").getAsInt()/90,4):0;
            var packed=new float[20];
            for(int i=0;i<4;i++) {
                int corner=face.corners[i],index=(i+rotate)%4;
                packed[5*i]=(x+((corner&1)==0?-inflate:sx+inflate))/16;
                packed[5*i+1]=(y+((corner&2)==0?-inflate:sy+inflate))/16;
                packed[5*i+2]=(z+((corner&4)==0?-inflate:sz+inflate))/16;
                packed[5*i+3]=(u+(index==1||index==2?w:0))/textureWidth;
                packed[5*i+4]=(v+(index<2?h:0))/textureHeight;
            }
            quads.add(new Quad(face,packed));
        }
    }
    void draw(PoseStack.Pose pose,VertexConsumer out,int light) {
        for(var quad:quads) {
            var f=quad.side;
            var p=quad.points;
            for(int i=0;i<20;i+=5)
                out.addVertex(pose,p[i],p[i+1],p[i+2]).setColor(0xffffffff).setUv(p[i+3],p[i+4])
                   .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,f.x,f.y,f.z);
        }
    }
}
