package cn.hotcoco.tacz;

import com.mojang.math.Axis;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;

/** Immutable render snapshots of nearby, loaded stations. No client entity is needed. */
final class Worktops {
    private record Instance(BlockPos pos,int kind,float angle,int light) {}
    private final Map<BlockPos,Integer> stations=new HashMap<>();
    private volatile List<Instance> active=List.of();
    private ClientLevel level;
    private int age;

    void reset(ClientLevel next) {
        level=next;
        stations.clear();
        active=List.of();
        age=0;
    }

    void receive(ClientLevel world,Wire.Fixture f) {
        if (world==null) return;
        if (level!=world) reset(world);
        var p=new BlockPos(f.x(),f.y(),f.z());
        if (f.kind()==0) stations.remove(p);
        else if (stations.size()<4096) stations.put(p,f.kind());
        age=0;
    }
    void unload(int x,int z) {
        if(stations.isEmpty()) return;
        stations.keySet().removeIf(p->p.getX()>>4==x && p.getZ()>>4==z);
        age=0;
    }

    void tick(Minecraft mc) {
        if(mc.level!=level) reset(mc.level);
        if(level==null || mc.player==null || (stations.isEmpty() && active.isEmpty()) || age++%5!=0) return;
        var selected=new ArrayList<Instance>();
        for(var entry:stations.entrySet()) {
            var p=entry.getKey();
            if(mc.player.distanceToSqr(p.getX()+.5,p.getY()+.5,p.getZ()+.5)>32*32 || !level.hasChunkAt(p)) continue;
            var state=level.getBlockState(p);
            if(!state.is(Blocks.BARREL)) continue;
            var facing=state.getValue(BarrelBlock.FACING);
            float angle=facing.getAxis().isHorizontal()?-facing.toYRot():0;
            int light=level.getBrightness(LightLayer.BLOCK,p.above())<<4 | level.getBrightness(LightLayer.SKY,p.above())<<20;
            selected.add(new Instance(p,entry.getValue(),angle,light));
        }
        active=selected;
    }

    void draw(LevelRenderContext context) {
        var entries=active;
        if(entries.isEmpty()) return;
        var camera=context.levelState().cameraRenderState.pos;
        var stack=context.poseStack();
        var mc=Minecraft.getInstance();
        var batch=new ItemStackRenderState[Wire.STATIONS.size()];
        for(var e:entries) {
            var p=e.pos;
            int slot=e.kind-1;
            if(batch[slot]==null) {
                var item=new ItemStack(Items.PAPER);
                item.set(DataComponents.ITEM_MODEL,RangeClient.id("worktop/"+Wire.STATIONS.get(slot)));
                batch[slot]=new ItemStackRenderState();
                mc.getItemModelResolver().updateForTopItem(batch[slot],item,ItemDisplayContext.FIXED,mc.level,null,0);
            }
            stack.pushPose();
            stack.translate(p.getX()+.5-camera.x,p.getY()+.5-camera.y,p.getZ()+.5-camera.z);
            stack.rotateDegrees(Axis.YP,e.angle);
            batch[slot].submit(stack,context.submitNodeCollector(),e.light,OverlayTexture.NO_OVERLAY,0);
            stack.popPose();
        }
    }
}
