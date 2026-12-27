package cn.hotcoco.tacz;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** Client-local surfaces, normal depth test, no world entities, bounded even under sustained fire. */
final class ImpactMarks {
    private record Detail(Vec3 point,Direction face,int tint,int index,float radius) {}
    private record Entry(Detail detail,BlockPos pos,BlockState state,int expires) {}
    private static final int CAP=96;
    private static final Identifier ATLAS=RangeClient.id("textures/effect/impacts.png");
    private static final Direction[] NORMAL={Direction.DOWN,Direction.UP,Direction.NORTH,
            Direction.SOUTH,Direction.WEST,Direction.EAST};
    private final Deque<Entry> entries=new ArrayDeque<>();
    private int tick;
    private ClientLevel level;
    private volatile List<Detail> visible=List.of();

    void add(Minecraft client,Wire.Mark mark) {
        if(client.level==null || client.player==null) return;
        if(client.level!=level) reset(client.level);
        var pos=new BlockPos(mark.x(),mark.y(),mark.z());
        if(!level.hasChunkAt(pos) || client.player.distanceToSqr(mark.x()+.5,mark.y()+.5,mark.z()+.5)>49*49) return;
        var state=level.getBlockState(pos);
        if(state.isAir()) return;
        if(entries.size()>=CAP) entries.removeFirst();
        var point=new Vec3(mark.x()+mark.u(),mark.y()+mark.v(),mark.z()+mark.w());
        var detail=new Detail(point,NORMAL[mark.side()],0xffffffff,mark.surface(),mark.surface()==1?.115f:.068f);
        entries.addLast(new Entry(detail,pos,state,tick+400));
    }

    void reset(ClientLevel next) {
        entries.clear();
        visible=List.of();
        tick=0;
        level=next;
    }

    void update(Minecraft client,int beam) {
        if(client.level!=level) reset(client.level);
        tick++;
        if(level==null || client.player==null || (entries.isEmpty() && beam==0 && visible.isEmpty())) return;
        if(tick%5==0)
            entries.removeIf(e -> e.expires<=tick || !level.hasChunkAt(e.pos) || level.getBlockState(e.pos)!=e.state);
        ArrayList<Detail> frame=new ArrayList<>(entries.size()+1);
        for(var entry:entries) frame.add(entry.detail);
        if(beam!=0 && client.player.pick(64,1,false) instanceof BlockHitResult hit &&
                hit.getType()==HitResult.Type.BLOCK) {
            frame.add(new Detail(hit.getLocation(),hit.getDirection(),beam,4,.045f));
        }
        visible=frame;
    }

    void draw(LevelRenderContext context) {
        var frame=visible;
        if(frame.isEmpty()) return;
        var camera=context.levelState().cameraRenderState.pos;
        var stack=context.poseStack();
        for (var detail:frame) {
            var p=detail.point;
            double d=camera.distanceToSqr(p);
            if(d>48*48) continue;
            var n=detail.face;
            double lift=.002+Math.sqrt(d)*.0001;
            stack.pushPose();
            stack.translate(p.x-camera.x+n.getStepX()*lift,p.y-camera.y+n.getStepY()*lift,p.z-camera.z+n.getStepZ()*lift);
            switch(n) {
                case NORTH -> stack.rotateDegrees(Axis.YP,180);
                case WEST -> stack.rotateDegrees(Axis.YP,-90);
                case EAST -> stack.rotateDegrees(Axis.YP,90);
                case UP -> stack.rotateDegrees(Axis.XP,-90);
                case DOWN -> stack.rotateDegrees(Axis.XP,90);
                default -> { }
            }
            var pipeline=detail.index==4 ? RenderTypes.entityTranslucentEmissive(ATLAS) : RenderTypes.entityCutout(ATLAS);
            context.submitNodeCollector().submitCustomGeometry(stack,pipeline,(pose,out)->{
                float r=detail.radius,u=detail.index/8f;
                vertex(pose,out,-r,-r,u,1,detail.tint);
                vertex(pose,out,r,-r,u+.125f,1,detail.tint);
                vertex(pose,out,r,r,u+.125f,0,detail.tint);
                vertex(pose,out,-r,r,u,0,detail.tint);
            });
            stack.popPose();
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,float x,float y,float u,float v,int tint) {
        out.addVertex(pose,x,y,0).setColor(tint).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,0,0,1);
    }
}
