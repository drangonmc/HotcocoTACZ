package cn.hotcoco.tacz;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.*;
import java.util.*;
import static cn.hotcoco.tacz.Wire.*;

/** Client-only feedback. No input can award a hit or insert a round. */
public final class Sight {
    private static final int WHITE=0xfff4f0db, GOLD=0xfff7ba55, RED=0xffff6247, CYAN=0xff69eddc;
    State state;
    public boolean prone() { return state != null && has(PRONE); }
    boolean aiming;
    private float aim, kick;
    private int age, loading, duration, hit, lastHit, inspect, bash, range, cycle, lastShot, dry;
    private String name = "", mode = "";
    private final List<LivingEntity> warm = new ArrayList<>();

    void reset() {
        state = null;
        aiming = false;
        aim = kick = age = loading = hit = inspect = bash = cycle = dry = 0;
        warm.clear();
    }

    void receive(State update) {
        if (state == null || !update.id().equals(state.id())) {
            reset();
            name = update.id().replace('_',' ').toUpperCase(Locale.ROOT);
        }
        state = update;
        mode = switch (state.mode()) {
            case "semi" -> "单发";
            case "auto" -> "全自动";
            case "burst" -> "点射";
            default -> "";
        };
        switch (state.event()) {
            case SHOT -> { kick = 1; lastShot = age; inspect = loading = dry = 0; cycle = update.ticks(); }
            case LOADING -> { duration = loading = Math.max(1, update.ticks()); inspect = 0; }
            case HIT, HEAD, KILL -> { hit = 7; lastHit = update.event(); }
            case CHECK -> inspect = 32;
            case BASH -> bash = 8;
            case EMPTY, HOT -> dry = 18;
            case READY, DRAW, SWITCH -> loading = 0;
            default -> { }
        }
    }

    private boolean has(int mask) { return (state.flags() & mask) != 0; }
    public float power() { return state == null ? 1 : 1 + (state.zoom() - 1) * aim; }

    void tick(Minecraft mc, boolean active) {
        age++;
        if (loading > 0) loading--;
        if (inspect > 0) inspect--;
        if (bash > 0) bash--;
        if (hit > 0) hit--;
        if (dry > 0) dry--;
        kick *= .56f;
        boolean zoom = active && aiming && loading == 0 && inspect == 0 && mc.options.getCameraType().isFirstPerson();
        aim = Math.clamp(aim + (zoom ? .25f : -.33f), 0, 1);
        if (!zoom || !has(THERMAL)) warm.clear();
        if (!zoom || age % 4 != 0) return;
        var player = mc.player;
        if (has(COMPUTE)) {
            var point = player.pick(160,1,false);
            range = (int) Math.round(point.getLocation().distanceTo(player.getEyePosition()));
        }
        if (has(THERMAL)) {
            warm.clear();
            var forward = player.getLookAngle();
            for (var e : mc.level.getEntitiesOfClass(LivingEntity.class,player.getBoundingBox().inflate(64))) {
                if (e == player || e.isInvisibleTo(player) || e.isSpectator() || !e.isAlive()) continue;
                if (forward.dot(e.getEyePosition().subtract(player.getEyePosition()).normalize()) < .82) continue;
                if (player.hasLineOfSight(e)) warm.add(e);
                if (warm.size() == 24) break;
            }
        }
    }

    private float arc(int timer, int full) {
        return timer == 0 ? 0 : (float) Math.sin(Math.PI * timer / Math.max(1, full));
    }

    /** Rotate each forearm about the hand so the grip does not drift during reload or recoil. */
    public void grip(PoseStack stack, int side, boolean support) {
        int arm = support ? -side : side;
        if (support) {
            float pull = arc(loading,duration);
            float slide = cycle < 3 ? 0 : arc(Math.max(0, cycle-age+lastShot),cycle);
            stack.translate(-.048f * side, -.108f - .24f * pull, -.365f + .26f * pull + .1f * slide);
        } else stack.translate(.045f * side, -.17f, .12f);
        stack.rotateDegrees(Axis.YP, arm * (support ? 44 : 23));
        stack.rotateDegrees(Axis.XP, support ? -65 : -51);
        stack.scale(.69f,.82f,.69f);
        stack.translate(.42f * arm, -.67f, 0);
    }

    public void pose(PoseStack stack, int side, float height) {
        float check = arc(inspect,32);
        float reload = arc(loading,duration);
        float strike = arc(bash,8);
        float bolt = cycle < 3 ? 0 : arc(Math.max(0, cycle-age+lastShot),cycle);
        float sway = (float)Math.sin((System.nanoTime()%60000000000L)/520000000d)*.007f*(1-aim);
        float hide = state.zoom() >= 2 ? aim : 0;
        stack.translate(side*(-.37f*aim - .145f*check + sway), .6f*height + .12f*aim - .16f*reload
                        - .86f*hide + .065f*check + .02f*kick - .05f*bolt, .065f*kick - .31f*strike);
        stack.rotateDegrees(Axis.YP, side*(-7*aim + 52*check - 16*reload));
        stack.rotateDegrees(Axis.ZP, side*(38*reload + 12*bolt + 8*check));
        stack.rotateDegrees(Axis.XP, kick*4 - 14*reload + 8*check - 12*strike);
    }

    void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (!RangeClient.active() || state == null || mc.gui.hud.isHidden()) return;
        int w = g.guiWidth(), h = g.guiHeight(), x = w/2, y = h/2;
        if (aim > .85 && state.zoom() >= 2) optic(mc, g, x, y);
        if (kick > .65f && aim < .6 && !has(QUIET) && mc.options.getCameraType().isFirstPerson()) {
            int sx = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
            int mx = x + (int)(x * .18 * sx * (1-aim)), my = y + (int)(y * .165 * (1-aim));
            g.fill(mx-10,my-1,mx+11,my+2,0xafff9c1e);
            g.fill(mx-2,my-9,mx+3,my+8,0xafff9c1e);
            g.fill(mx-4,my-4,mx+5,my+5,0xddfff6ce);
        }
        int c = has(LASER) ? RED : WHITE;
        int gap = 4 + (int)(kick*6 + (mc.player.isSprinting() ? 4 : 0));
        if (aim < .75) {
            for (int side : new int[]{-1, 1}) {
                int a = side*gap - (side == 1 ? 0 : 4);
                g.fill(x+a,y,x+a+5,y+1,WHITE);
                g.fill(x,y+a,x+1,y+a+5,WHITE);
            }
        } else c = RED;
        g.fill(x-1,y-1,x+2,y+2,0x630a0a0a);
        g.fill(x,y,x+1,y+1,c);
        if (hit > 0) {
            int color = lastHit == HEAD ? GOLD : lastHit == KILL ? RED : WHITE;
            for (int i=3;i<8;i++) for (int s : new int[]{-1,1}) for (int t : new int[]{-1,1})
                g.fill(x+s*i,y+t*i,x+s*i+1,y+t*i+1,color);
        }
        int left = w-117, top = h-62;
        g.fill(left,top,w-9,h-17,0xe111181d);
        g.fill(left,top,left+2,h-17,GOLD);
        g.text(mc.font,name,left+8,top+5,GOLD,false);
        g.text(mc.font,mode,w-16-mc.font.width(mode),top+5,0xffbdc9cc,false);
        int count = state.capacity()==0 ? state.reserve() : state.rounds();
        String amount = Integer.toString(count);
        g.pose().pushMatrix();
        g.pose().translate(left+8,top+18);
        g.pose().scale(1.7f);
        g.text(mc.font,amount,0,0,count==0 ? RED : WHITE,false);
        g.pose().popMatrix();
        String label = state.capacity()==0 ? "热量 "+state.heat()+"%" : " / "+state.capacity()+"   备 "+state.reserve();
        g.text(mc.font,label,w-15-mc.font.width(label),top+23,WHITE,false);
        float fraction = loading > 0 ? 1-loading/(float)duration : state.capacity()==0 ?
                state.heat()/100f : count/(float)state.capacity();
        g.fill(left+8,top+37,w-16,top+39,0xff3d494d);
        g.fill(left+8,top+37,left+8+(int)(Math.clamp(fraction,0,1)*93),top+39,loading>0?CYAN:GOLD);
        if (loading>0 || dry>0 || count==0)
            g.centeredText(mc.font,loading>0 ? "正在装填" : state.heat()>=99 ? "枪管过热" :
                    state.reserve()>0 ? "[ R ]  换弹" : "弹药不足",x,y+30,GOLD);
        if (aim > .85 && has(DIGITAL)) g.text(mc.font,amount,x+9,y+8,CYAN);
        if (inspect>0) g.centeredText(mc.font,"R 换弹   Alt + R 卸弹   G 模式   Z 改装   V 近战",x,h-48,WHITE);
    }

    private void optic(Minecraft mc, GuiGraphicsExtractor g, int x, int y) {
        int radius = (int)(Math.min(x,y)*.89);
        int ink = 0xff090c0e;
        g.fill(0,0,2*x+1,y-radius,ink);
        g.fill(0,y+radius,2*x+1,2*y+1,ink);
        g.fill(0,y-radius,x-radius,y+radius,ink);
        g.fill(x+radius,y-radius,2*x+1,y+radius,ink);
        if (has(THERMAL)) {
            g.fill(x-radius,y-radius,x+radius,y+radius,0x6a193445);
            for (var e : warm) {
                Vec3 screen = mc.gameRenderer.projectPointToScreen(e.getBoundingBox().getCenter());
                int a=(int)(screen.x*x), b=(int)(-screen.y*y);
                if (Math.hypot(a,b) < radius-8 && e.isAlive() && mc.player.hasLineOfSight(e))
                    g.fill(x+a-3,y+b-6,x+a+4,y+b+6,0xddffedd2);
            }
        }
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                RangeClient.id("optic"), x-radius,y-radius,2*radius,2*radius);
        for (int s : new int[]{-1,1}) {
            int start = s < 0 ? -radius : 5, end = s < 0 ? -5 : radius;
            g.fill(x+start,y,x+end,y+1,ink);
            g.fill(x,y+start,x+1,y+end,ink);
            for (int i=10; i<radius*.6;i+=10) {
                int size = i%30==0 ? 4 : 2;
                g.fill(x+s*i,y-size,x+s*i+1,y+size+1,ink);
                g.fill(x-size,y+s*i,x+size+1,y+s*i+1,ink);
            }
        }
        String text = state.zoom() + "×" + (has(COMPUTE) ? "  " + range + " m" : "");
        int panel = mc.font.width(text)/2 + 5;
        g.fill(x-panel,y-radius+14,x+panel,y-radius+29,0xbc101515);
        g.centeredText(mc.font,text,x,y-radius+18,WHITE);
        if (has(COMPUTE) && range>0) {
            double ticks = range * 20.0 / Math.max(1,state.speed());
            int drop = (int)(.075*ticks*ticks/range*y/Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()/2)));
            if (drop < radius) g.fill(x-3,y+drop,x+4,y+drop+1,CYAN);
        }
    }
}
