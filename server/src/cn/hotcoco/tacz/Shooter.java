package cn.hotcoco.tacz;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static cn.hotcoco.tacz.Armory.*;
import static cn.hotcoco.tacz.Wire.*;
import static org.bukkit.persistence.PersistentDataType.*;

/** One player's mutable state. Only touched on that player's Folia scheduler. */
final class Shooter {
    private final HotcocoTACZ plugin;
    private final Player player;
    private final Armory armory;
    private final Trigger trigger = new Trigger();
    private final List<Ballistics.Bullet> flying = new ArrayList<>();
    private boolean scheduled, closed, aiming, prone, linked, alternate;
    private int sequence, requests, zoom, reload, reserve;
    private long window, drawUntil, aimSince, attractAt, meleeUntil;
    private String identity = "";
    private Loadout kit;
    private final AmmoFeed belt;
    private final Movement movement;
    private ReloadPlan plan;
    private boolean compact, overheated;
    private int age, bashDelay, vision, laser, slide, sinceHeat, lastStability = -1;
    private long lastHeat, nextSlide;
    private double heat;
    private final java.util.function.BiConsumer<Integer,LivingEntity> hit = this::report;

    Shooter(HotcocoTACZ plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        this.armory = plugin.armory;
        this.belt = new AmmoFeed(player,armory);
        this.movement = new Movement(player,plugin);
    }

    private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }
    private ItemStack hand() { return player.getInventory().getItemInMainHand(); }
    boolean linked() { return linked; }

    void input(Request request) {
        long time = now();
        if (closed || request.seq() <= sequence || !allowed()) return;
        if (time - window >= 1000) {
            window = time;
            requests = 0;
        }
        if (++requests > 48) return;
        sequence = request.seq();
        if (request.action() == Action.HELLO) {
            linked = true;
            Progress.award(player, "root");
            sync();
            send(WELCOME, 0);
            return;
        }
        if (!linked) return;
        if (request.action() == Action.COMPACT) { compact=true; return; }
        if (request.action() == Action.SYNC) { sync(); return; }
        if (request.action() == Action.CRAWL) { crawl(!prone); return; }
        if (request.action() == Action.UP) { trigger.release(); return; }
        if (request.action() == Action.HIP) { aiming = false; updateSpeed(); return; }
        if (kit == null || !identity.equals(serial(hand()))) { sync(); return; }
        switch (request.action()) {
            case DOWN -> {
                if (reload > 0 && kit.singleLoad() && count(hand()) > 0) {
                    cancelLoad();
                    trigger.delay(time + Math.round(kit.gun.timing().getOrDefault("ending",0d)*1000));
                    send(READY,0);
                }
                if (reload > 0 || time < drawUntil || time < meleeUntil) return;
                trigger.press(time, kit);
                wake();
            }
            case HOLD -> trigger.sustain(time);
            case ADS -> {
                if (!aiming) aimSince = time;
                aiming = true;
                updateSpeed();
            }
            case RELOAD -> startReload();
            case UNLOAD -> unload();
            case MODE -> {
                if (reload > 0) return;
                trigger.cancel();
                kit = new Loadout(armory.catalog, kit.name, (kit.index + 1) % kit.gun.modes().size(), kit.fitted);
                armory.fit(hand(), kit);
                send(SWITCH, 0);
            }
            case INSPECT -> {
                reserve = ammunition();
                send(CHECK, 32);
            }
            case REFIT -> {
                stopActions();
                plugin.menus.refit(player);
            }
            case ZOOM -> {
                var optic = kit.part("scope");
                if (optic != null) zoom = (zoom + 1) % optic.zoom().length;
                send(SWITCH, 0);
            }
            case LENS -> {
                if (kit.part("scope") != null) {
                    vision = (vision + 1) % 5;
                    send(SWITCH,0);
                }
            }
            case COLOR -> {
                if (kit.part("laser") != null) {
                    laser = (laser+1)%6;
                    hand().editPersistentDataContainer(tags -> tags.set(key("laser_color"),INTEGER,laser));
                    send(SWITCH,0);
                }
            }
            case INTERACT -> {
                alternate = !alternate;
                send(SWITCH, 0);
            }
            case MELEE -> {
                if (reload > 0 || time < meleeUntil || time < drawUntil) return;
                trigger.cancel();
                meleeUntil = time + Math.round(1000*(kit.gun.bashTime()+kit.strike().cooldown()));
                bashDelay = Loadout.ticks(kit.strike().windup());
                send(BASH, Math.max(8,bashDelay*2));
                wake();
            }
            default -> { }
        }
    }

    private boolean allowed() {
        return !player.isDead() && player.isOnline() && player.hasPermission("hotcocotacz.use")
                && player.getGameMode() != GameMode.SPECTATOR;
    }

    void sync() {
        if (!linked || closed) return;
        ItemStack held = hand();
        var replacement = allowed() ? armory.read(held) : null;
        String next = replacement == null ? "" : serial(held);
        if (!identity.equals(next)) {
            if (kit != null && kit.gun.heat().max()>0) stashHeat();
            stopActions();
            identity = next;
            alternate = false;
            zoom = 0;
            vision = 0;
            laser = Math.clamp(get(held,key("laser_color"),INTEGER,0),0,5);
            heat = 0;
            overheated = false;
            lastStability = -1;
            if (replacement!=null && replacement.gun.heat().max()>0) {
                var model = replacement.gun.heat();
                long last = get(held,TIME,LONG,0L);
                long elapsed = Math.max(0,System.currentTimeMillis()-last);
                heat = Heat.remaining(model,get(held,HEAT,INTEGER,0),elapsed,true);
                overheated = get(held,key("locked"),INTEGER,0)==1 && heat>0;
                lastHeat = now();
                if (heat > 0) wake();
            }
            drawUntil = now() + (replacement == null ? 0 : (long) (replacement.gun.draw() * 1000));
        }
        kit = replacement;
        if (prone && kit!=null && !kit.gun.canProne()) crawl(false);
        updateSpeed();
        if (kit != null) reserve = ammunition();
        send(now() < drawUntil ? DRAW : reload > 0 ? LOADING : READY, reload);
    }

    private void stashHeat() {
        for (var item : player.getInventory().getStorageContents()) {
            if (!identity.equals(serial(item))) continue;
            writeHeat(item);
            break;
        }
    }

    private void updateSpeed() { movement.update(kit,reload>0,aiming,prone); }
    private void cancelLoad() {
        reload=0;
        plan=null;
        updateSpeed();
    }
    void stopActions() {
        aiming = false;
        bashDelay = 0;
        trigger.cancel();
        cancelLoad();
    }

    void close() {
        closed = true;
        resetLife();
    }

    void resetLife() {
        flying.clear();
        stopActions();
        kit = null;
        identity = "";
        heat=0;
        if (prone) crawl(false);
        updateSpeed();
    }

    private void crawl(boolean start) {
        if (start && (player.isSleeping() || player.isInsideVehicle() || player.isFlying() || player.isGliding()
                || player.isInWater() || kit != null && !kit.gun.canProne())) return;
        slide=0;
        if (start && player.isSprinting() && player.isOnGround() && now()>=nextSlide && (kit==null || kit.gun.canSlide())) {
            slide=9;
            nextSlide=now()+1500;
            var facing=player.getLocation().getDirection().setY(0);
            if (facing.lengthSquared()>.001) player.setVelocity(facing.normalize().multiply(.72));
            wake();
        }
        prone = start;
        updateSpeed();
        player.setPose(start ? Pose.SWIMMING : Pose.STANDING, start);
        send(READY, 0);
    }

    private int ammunition() {
        int virtual=dummy(hand());
        return virtual>=0 ? virtual : new InventoryPlan(player,armory).available(kit.gun.ammo(),true);
    }

    private void startReload() {
        var item = hand();
        if (reload > 0 || kit.capacity() == 0 || bashDelay>0 || player.isSprinting()) return;
        var candidate = ReloadPlan.begin(kit,count(item));
        if (candidate.duration()==0) return;
        reserve = ammunition();
        if (reserve == 0) { send(EMPTY, 0); return; }
        stopActions();
        plan = candidate;
        age = 0;
        reload = plan.duration();
        updateSpeed();
        send(LOADING, reload);
        wake();
    }

    private void feed() {
        int change = plan.at(++age);
        reload--;
        if (change!=0) {
            var item = hand().clone();
            var inventory = new InventoryPlan(player, armory);
            String ammo = kit.gun.ammo();
            int before=count(item);
            int virtual=dummy(item);
            if (virtual>=0) {
                int moved=change<0 ? -Math.min(before,-change) : Math.min(virtual,Math.min(plan.limit()-before,change));
                dummy(item,virtual-moved);
                count(item,before+moved);
            } else if (change<0) {
                int out=Math.min(before,-change);
                if (!inventory.give(ammo,out)) {
                    cancelLoad();
                    send(READY,0);
                    HotcocoTACZ.warn(player,"退弹需要背包空位，本次换弹已中止。");
                    return;
                }
                count(item,before-out);
            } else {
                int moved=inventory.take(ammo,Math.min(plan.limit()-before,change),true);
                count(item,before+moved);
                if (moved<change) reload=Math.min(reload,Loadout.ticks(kit.gun.timing().getOrDefault("ending",.2)));
            }
            inventory.hand(item);
            inventory.commit();
            reserve=virtual>=0 ? dummy(item) : inventory.available(ammo,true);
            if (reserve==0 && kit.singleLoad() && change>0)
                reload=Math.min(reload,Loadout.ticks(kit.gun.timing().getOrDefault("ending",.2)));
            if (reload>0) send(LOADING,reload);
        }
        if (reload==0) { cancelLoad(); send(READY,0); }
    }

    private void unload() {
        stopActions();
        var item = hand().clone();
        var mag = new Magazine(count(item));
        var plan = new InventoryPlan(player, armory);
        if (dummy(item)>=0) dummy(item,dummy(item)+mag.unload());
        else if (!plan.give(kit.gun.ammo(), mag.unload())) {
            HotcocoTACZ.warn(player, "背包放不下全部子弹，已保留原弹匣。");
            return;
        }
        count(item, 0);
        plan.hand(item);
        plan.commit();
        sync();
    }

    // Demand-driven. A holstered or idle gun owns no periodic task.
    private void wake() {
        if (scheduled || closed) return;
        scheduled = true;
        player.getScheduler().runAtFixedRate(plugin, task -> {
            if (!closed && allowed()) tick();
            if (closed || !allowed() || (!trigger.active() && reload == 0 && bashDelay == 0 && slide == 0 && heat<=0 && flying.isEmpty())) {
                if (closed || !allowed()) { stopActions(); flying.clear(); }
                scheduled = false;
                task.cancel();
            }
        }, () -> scheduled = false, 1, 1);
    }

    private void tick() {
        long time = now();
        if (kit != null && !identity.equals(serial(hand()))) sync();
        if (slide > 0 && --slide==0) crawl(false);
        if (prone && (player.isInsideVehicle() || player.isGliding() || player.isInWater())) crawl(false);
        if (kit != null && reload > 0) feed();
        if (kit != null && bashDelay>0 && --bashDelay==0) {
            int result=plugin.ballistics.bash(player,kit);
            if (result>0) send(result,0);
        }
        if (kit != null && heat>0 && ++sinceHeat>=5 && !trigger.active()) {
            sinceHeat=0;
            var current=cooledHeat(time);
            if (current<=0) {
                heat=0;
                overheated=false;
                writeHeat(hand());
            }
            send(READY,0);
        }
        if (kit != null && trigger.due(time)) shoot(time);
        for (int i = flying.size() - 1; i >= 0; --i) {
            if (!flying.get(i).advance(player, hit)) {
                int last = flying.size() - 1;
                if (i != last) flying.set(i, flying.get(last));
                flying.remove(last);
            }
        }
    }

    private void report(int event, LivingEntity target) { send(event,0); }

    private void shoot(long time) {
        if (flying.size()+kit.pellets()*kit.shotsPerCycle()>256 || player.isSprinting() || player.isInsideVehicle() && prone) {
            trigger.cancel();
            return;
        }
        var item = hand();
        int shots=kit.shotsPerCycle();
        double scatter = 1;
        if (kit.capacity()==0) {
            double current=cooledHeat(time);
            if (overheated && current>0) { trigger.cancel(); send(HOT,50); return; }
            int virtual=dummy(item);
            if (virtual==0 || (virtual<0 && !belt.consume(kit.gun.ammo()))) { reserve=0; dry(); return; }
            if (virtual>0) dummy(item,virtual-1);
            reserve=Math.max(0,reserve-1);
            var model=kit.gun.heat();
            heat=Math.min(model.max(),current+model.cost());
            lastHeat=time;
            overheated=heat>=model.max();
            scatter += (model.spread()-1)*heat/model.max();
            writeHeat(item);
        } else {
            int rounds=count(item);
            shots=Math.min(shots,rounds);
            if (shots<=0) { dry(); return; }
            count(item,rounds-shots);
        }
        boolean steady = aiming && time - aimSince >= kit.value("ads", kit.gun.aim()) * 1000;
        for(int i=0;i<shots;i++) plugin.ballistics.fire(player,kit,steady,prone,flying,i==0 && time>=attractAt,scatter);
        if (time >= attractAt) attractAt = time + 1500;
        if (steady && kit.gun.cycle() > 0) trigger.delay(time + kit.cycleMs(true));
        send(SHOT, Loadout.ticks(kit.gun.cycle()));
    }

    private void dry() { trigger.cancel(); send(EMPTY, 0); }

    private double cooledHeat(long time) {
        return Heat.remaining(kit.gun.heat(),heat,Math.max(0,time-lastHeat),false);
    }

    private void writeHeat(ItemStack item) {
        int amount = (int)Math.ceil(cooledHeat(now()));
        item.editPersistentDataContainer(tags -> {
            tags.set(HEAT,INTEGER,amount);
            tags.set(TIME,LONG,System.currentTimeMillis());
            tags.set(key("locked"),INTEGER,overheated && amount>0 ? 1 : 0);
        });
    }

    private void send(int event, int ticks) {
        if (!linked || closed) return;
        int flags = prone ? PRONE : 0;
        State state;
        if (kit == null) {
            state = new State("", "", 0, 0, 0, event, ticks, 1, 0, 0, flags, 0, 0);
        } else {
            var scope = kit.part("scope");
            float magnification = scope == null ? (float)kit.gun.zoom() : (float) scope.zoom()[zoom % scope.zoom().length];
            if (kit.quiet()) flags |= QUIET;
            if (kit.part("laser") != null && !alternate) flags |= LASER;
            if (kit.fitted.contains("scope_xm157")) flags |= COMPUTE;
            if (kit.fitted.contains("sight_uh1")) flags |= DIGITAL;
            if (kit.maxRounds()>kit.capacity()) flags|=CHAMBER;
            if (slide>0) flags|=SLIDING;
            if (scope!=null && !alternate && scope.lens().startsWith("THERMAL")) {
                flags |= switch (vision) {
                    case 0 -> THERMAL | (scope.lens().equals("THERMAL_IRONBOW") ? IRON : WHITE);
                    case 1 -> THERMAL | BLACK;
                    case 2 -> THERMAL | (scope.lens().equals("THERMAL_IRONBOW") ? WHITE : IRON);
                    case 3 -> NIGHT;
                    default -> 0;
                };
            }
            flags |= laser<<COLOR_SHIFT;
            float stability=prone ? (float) kit.gun.proneKick() : player.isSneaking() ? .8f : 1;
            var item=hand();
            int temperature = kit.capacity()==0 ? (int)Math.ceil(100*cooledHeat(now())/kit.gun.heat().max()) : 0;
            if (compact && lastStability == Float.floatToIntBits(stability) && (event==SHOT || event==HIT || event==HEAD || event==KILL)) {
                player.sendPluginMessage(plugin,CHANNEL,Wire.changes(event,ticks,count(item),reserve,temperature));
                return;
            }
            lastStability=Float.floatToIntBits(stability);
            state = new State(kit.name, kit.mode(), kit.capacity(), count(item), reserve, event, ticks,
                    magnification, stability * (float) kit.value("pitch", kit.gun.pitch()),
                    stability * (float) kit.value("yaw", kit.gun.yaw()), flags,
                    temperature, (int)kit.projectileSpeed(plugin.ballistics.speedMultiplier()));
        }
        player.sendPluginMessage(plugin, CHANNEL, state.bytes());
    }
}
