package cn.hotcoco.tacz;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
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
    private boolean emptyReload;
    private int drawn,chargeStart,chargeDuration;
    private int age, loading, duration, hit, lastHit, inspect, bash, range, cycle, lastShot, dry;
    private String name = "", mode = "";
    private static final Identifier GLASS=RangeClient.id("glass"), HOT=RangeClient.id("white"),
            COLD=RangeClient.id("black"), PALETTE=RangeClient.id("iron"), LOWLIGHT=RangeClient.id("night");
    private static final int[] COLORS={RED,0xff6bff60,0xff56c9ff,0xffffc036,0xffd280ff,0xfff2f7f7};
    private static final int[] SIGNS={-1,1};
    private Handling profile=Handling.FALLBACK;
    private final ActionRig rig = new ActionRig();
    public Identifier filter() {
        if (!RangeClient.active() || state==null || aim<.86f) return null;
        if (has(NIGHT)) return LOWLIGHT;
        if (has(THERMAL)) return has(IRON)?PALETTE:has(BLACK)?COLD:HOT;
        return state.zoom()>=2 ? GLASS : null;
    }
    public boolean emissive() {
        Identifier mode=filter();
        return mode!=null && has(THERMAL) && Minecraft.getInstance().gameRenderer.getAppliedPostEffects().contains(mode);
    }

    void reset() {
        state = null;
        rig.reset();
        chargeDuration=0;
        aiming = false;
        aim = kick = age = loading = hit = inspect = bash = cycle = dry = 0;
        profile = Handling.FALLBACK;
    }

    void receive(State update) {
        if (state == null || !update.id().equals(state.id())) {
            reset();
            profile=Handling.of(update.id());
            name = update.id().replace('_',' ').toUpperCase(Locale.ROOT);
        }
        state = update;
        mode = switch (state.mode()) {
            case "semi" -> "单发";
            case "auto" -> "全自动";
            case "burst" -> "点射";
            default -> "";
        };
        if (state.event()==CHARGE) { chargeStart=age; chargeDuration=state.ticks(); }
        else if (state.event()!=HIT && state.event()!=HEAD && state.event()!=KILL) chargeDuration=0;
        switch (state.event()) {
            case BOLT -> { cycle=state.ticks(); lastShot=age; }
            case SHOT -> { rig.fired(age); kick = 1; lastShot = age; inspect = loading = dry = 0; cycle = update.ticks(); }
            case DRAW -> { loading=0; drawn=age; }
            case LOADING -> {
                if (loading<=0) emptyReload=state.rounds()==0;
                if (loading<=0 || update.ticks()>loading+3) duration=Math.max(1,update.ticks());
                loading=Math.max(1,update.ticks());
                inspect=0;
            }
            case HIT, HEAD, KILL -> { hit = 7; lastHit = update.event(); }
            case CHECK -> inspect = 32;
            case BASH -> bash = 8;
            case EMPTY, Wire.HOT -> dry = 18;
            case READY, SWITCH -> loading = 0;
            default -> { }
        }
    }

    private boolean has(int mask) { return (state.flags() & mask) != 0; }
    int laser() { return state!=null && has(LASER) ? COLORS[Math.floorMod(state.flags()>>COLOR_SHIFT,COLORS.length)] : 0; }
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
        aim = Math.clamp(aim + (zoom ? 1f/Math.max(1,20*profile.seconds()) : -.33f), 0, 1);
        if (!zoom || age%2!=0 || !has(COMPUTE)) return;
        var player=mc.player;
        var start=player.getEyePosition();
        var end=player.pick(512,1,false).getLocation();
        double distance=end.distanceTo(start);
        // Test only visible entities along the optical axis. Block picking limits the far plane.
        for (var entity:mc.level.getEntitiesOfClass(LivingEntity.class,new AABB(start,end).inflate(.25))) {
            if (entity==player || entity.isSpectator() || entity.isInvisibleTo(player) || !entity.isAlive()) continue;
            var point=entity.getBoundingBox().clip(start,end);
            if (point.isPresent()) distance=Math.min(distance,start.distanceTo(point.get()));
        }
        range=(int)Math.round(distance);
    }

    private float arc(int timer, int full) {
        return timer == 0 ? 0 : (float) Math.sin(Math.PI * timer / Math.max(1, full));
    }

    /** Rotate each forearm about the hand so the grip does not drift during reload or recoil. */
    public boolean weapon(PoseStack stack, net.minecraft.client.renderer.SubmitNodeCollector buffer,
                          int light,net.minecraft.world.item.ItemStack item,int side,float partial) {
        if (state==null) return false;
        float bolt=cycle<3 ? 0 : arc(Math.max(0,cycle-age+lastShot),cycle);
        float progress=loading>0 ? 1-Math.clamp((loading-partial)/Math.max(1,duration),0,1) : 0;
        var local=PackModel.get(state.id());
        if(local!=null) {
            String action;
            float fraction;
            if (loading>0) { action=emptyReload ? "reload_empty" : "reload"; fraction=progress; }
            else if (bash>0) {action="melee"; fraction=1-(bash-partial)/8f;}
            else if (inspect>0) {action="inspect"; fraction=1-(inspect-partial)/32f;}
            else if (kick>.15f) {action="shoot"; fraction=1-kick;}
            else if (bolt>0) {action="bolt"; fraction=(age-lastShot+partial)/cycle;}
            else if (age-drawn<6) {action="draw"; fraction=(age-drawn+partial)/6;}
            else {action="idle";fraction=((age%40)+partial)/40;}
            local.draw(stack,buffer,light,action,fraction);
            return true;
        }
        return rig.submit(stack, buffer, light, item, state, side, age + partial, kick, bolt, progress, aim);
    }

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
        int c = has(LASER) ? COLORS[Math.floorMod(state.flags()>>COLOR_SHIFT,COLORS.length)] : WHITE;
        int gap = 4 + (int)(kick*6 + (mc.player.isSprinting() ? 4 : 0));
        if (aim < .75) {
            for (int side : SIGNS) {
                int a = side*gap - (side == 1 ? 0 : 4);
                g.fill(x+a,y,x+a+5,y+1,WHITE);
                g.fill(x,y+a,x+1,y+a+5,WHITE);
            }
        } else if (!has(LASER)) c=RED;
        g.fill(x-1,y-1,x+2,y+2,0x630a0a0a);
        g.fill(x,y,x+1,y+1,c);
        if (hit > 0) {
            int color = lastHit == HEAD ? GOLD : lastHit == KILL ? RED : WHITE;
            for (int i=3;i<8;i++) for (int s : SIGNS) for (int t : SIGNS)
                g.fill(x+s*i,y+t*i,x+s*i+1,y+t*i+1,color);
        }
        int left = w-117, top = h-62;
        g.fill(left,top,w-9,h-17,0xe111181d);
        g.fill(left,top,left+2,h-17,GOLD);
        g.text(mc.font,name,left+8,top+5,GOLD,false);
        g.text(mc.font,mode,w-16-mc.font.width(mode),top+5,0xffbdc9cc,false);
        int count = state.capacity()==0 ? state.reserve() : state.rounds();
        boolean chambered = has(CHAMBER) && count>state.capacity();
        String amount = has(INFINITE) ? "∞" : chambered ? state.capacity()+"+1" : Integer.toString(count);
        g.pose().pushMatrix();
        g.pose().translate(left+8,top+18);
        g.pose().scale(chambered ? 1.2f : 1.7f);
        g.text(mc.font,amount,0,0,count==0 ? RED : WHITE,false);
        g.pose().popMatrix();
        String label = has(INFINITE) ? "创造模式" : state.capacity()==0 ? "热量 "+state.heat()+"%" :
                chambered ? "备 "+state.reserve() : " / "+state.capacity()+"   备 "+state.reserve();
        g.text(mc.font,label,w-15-mc.font.width(label),top+23,WHITE,false);
        float fraction = loading > 0 ? 1-loading/(float)duration : state.capacity()==0 ?
                state.heat()/100f : count/(float)state.capacity();
        g.fill(left+8,top+37,w-16,top+39,0xff3d494d);
        g.fill(left+8,top+37,left+8+(int)(Math.clamp(fraction,0,1)*93),top+39,loading>0?CYAN:GOLD);
        if (chargeDuration>0 && age-chargeStart<=chargeDuration) {
            g.fill(x-20,y+15,x+21,y+18,0xc40c1621);
            g.fill(x-19,y+16,x-19+39*(age-chargeStart)/chargeDuration,y+17,GOLD);
        }
        if (loading>0 || dry>0 || count==0 && !has(INFINITE))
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
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                RangeClient.id("optic"), x-radius,y-radius,2*radius,2*radius);
        for (int s : SIGNS) {
            int start = s < 0 ? -radius : 5, end = s < 0 ? -5 : radius;
            g.fill(x+start,y,x+end,y+1,ink);
            g.fill(x,y+start,x+1,y+end,ink);
            for (int i=10; i<radius*.6;i+=10) {
                int size = i%30==0 ? 4 : 2;
                g.fill(x+s*i,y-size,x+s*i+1,y+size+1,ink);
                g.fill(x-size,y+s*i,x+size+1,y+s*i+1,ink);
            }
        }
        String filter = has(NIGHT) ? "  夜视" : has(THERMAL) ? (has(BLACK) ? "  黑热" : has(IRON) ? "  铁红" : "  白热") : "";
        String text = state.zoom() + "×" + (has(COMPUTE) ? "  " + range + " m" : filter);
        int panel = mc.font.width(text)/2 + 5;
        g.fill(x-panel,y-radius+14,x+panel,y-radius+29,0xbc101515);
        g.centeredText(mc.font,text,x,y-radius+18,WHITE);
        if (has(COMPUTE) && range>0) {
            double loss=profile.drop(range,state.speed());
            if (!Double.isFinite(loss)) return;
            int drop = (int)(loss/range*y/Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()/2)));
            if (drop < radius) g.fill(x-3,y+drop,x+4,y+drop+1,CYAN);
        }
    }
}
