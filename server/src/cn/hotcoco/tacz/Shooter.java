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

    Shooter(HotcocoTACZ plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        this.armory = plugin.armory;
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
        if (request.action() == Action.SYNC) { sync(); return; }
        if (request.action() == Action.CRAWL) { crawl(!prone); return; }
        if (request.action() == Action.UP) { trigger.release(); return; }
        if (request.action() == Action.HIP) { aiming = false; return; }
        if (kit == null || !identity.equals(serial(hand()))) { sync(); return; }
        switch (request.action()) {
            case DOWN -> {
                if (reload > 0 && kit.singleLoad() && count(hand()) > 0) reload = 0;
                if (reload > 0 || time < drawUntil || time < meleeUntil) return;
                trigger.press(time, kit);
                wake();
            }
            case HOLD -> trigger.sustain(time);
            case ADS -> {
                if (!aiming) aimSince = time;
                aiming = true;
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
                reserve = new InventoryPlan(player, armory).available(kit.gun.ammo(), true);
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
            case INTERACT -> {
                alternate = !alternate;
                send(SWITCH, 0);
            }
            case MELEE -> {
                if (reload > 0 || time < meleeUntil || time < drawUntil) return;
                trigger.cancel();
                meleeUntil = time + 900;
                send(BASH, 8);
                int event = plugin.ballistics.bash(player, kit);
                if (event > 0) send(event, 0);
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
            stopActions();
            identity = next;
            alternate = false;
            zoom = 0;
            drawUntil = now() + (replacement == null ? 0 : (long) (replacement.gun.draw() * 1000));
        }
        kit = replacement;
        if (kit != null) reserve = new InventoryPlan(player, armory).available(kit.gun.ammo(), true);
        send(now() < drawUntil ? DRAW : reload > 0 ? LOADING : READY, reload);
    }

    void stopActions() {
        reload = 0;
        aiming = false;
        trigger.cancel();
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
        if (prone) crawl(false);
    }

    private void crawl(boolean start) {
        if (start && (player.isSleeping() || player.isInsideVehicle() || player.isFlying() || player.isGliding()
                || player.isInWater() || kit != null && kit.name.equals("minigun"))) return;
        prone = start;
        player.setPose(start ? Pose.SWIMMING : Pose.STANDING, start);
        send(READY, 0);
    }

    private void startReload() {
        var item = hand();
        if (reload > 0 || kit.capacity() == 0 || count(item) >= kit.capacity()) return;
        reserve = new InventoryPlan(player, armory).available(kit.gun.ammo(), true);
        if (reserve == 0) { send(EMPTY, 0); return; }
        stopActions();
        reload = kit.reloadTicks(count(item) == 0);
        send(LOADING, reload);
        wake();
    }

    private void feed() {
        var item = hand().clone();
        var mag = new Magazine(count(item));
        int need = Math.min(kit.capacity() - mag.rounds(), kit.singleLoad() ? 1 : Integer.MAX_VALUE);
        var plan = new InventoryPlan(player, armory);
        int moved = plan.take(kit.gun.ammo(), need, true);
        if (mag.fill(kit.capacity(), moved) > 0) {
            count(item, mag.rounds());
            plan.hand(item);
            plan.commit();
        }
        reserve = plan.available(kit.gun.ammo(), true);
        if (kit.singleLoad() && moved > 0 && mag.rounds() < kit.capacity() && reserve > 0)
            reload = Loadout.ticks(kit.gun.timing().get("loop"));
        send(reload > 0 ? LOADING : READY, reload);
    }

    private void unload() {
        stopActions();
        var item = hand().clone();
        var mag = new Magazine(count(item));
        var plan = new InventoryPlan(player, armory);
        if (!plan.give(kit.gun.ammo(), mag.unload())) {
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
            if (closed || !allowed() || (!trigger.active() && reload == 0 && flying.isEmpty())) {
                if (closed || !allowed()) { stopActions(); flying.clear(); }
                scheduled = false;
                task.cancel();
            }
        }, () -> scheduled = false, 1, 1);
    }

    private void tick() {
        long time = now();
        if (kit != null && !identity.equals(serial(hand()))) sync();
        if (kit != null && reload > 0 && --reload == 0) feed();
        if (kit != null && trigger.due(time)) shoot(time);
        for (int i = flying.size() - 1; i >= 0; --i) {
            if (!flying.get(i).advance(player, this::report)) {
                int last = flying.size() - 1;
                if (i != last) flying.set(i, flying.get(last));
                flying.remove(last);
            }
        }
    }

    private void report(int event, LivingEntity target) {
        send(event, 0);
        if (target == null) return;
        if (event == KILL && target != null && kit != null) Progress.kill(player, kit, target);
    }

    private void shoot(long time) {
        if (flying.size() + kit.pellets() > 256 || player.isSprinting() || player.isInsideVehicle() && prone) {
            trigger.cancel();
            return;
        }
        ItemStack item = hand();
        if (kit.capacity() == 0) {
            int heat = heat(item);
            if (heat >= 500) { trigger.cancel(); send(HOT, 50); return; }
            var plan = new InventoryPlan(player, armory);
            if (plan.take(kit.gun.ammo(), 1, true) == 0) { dry(); return; }
            int next = heat + 2;
            var updated = item.clone();
            updated.editPersistentDataContainer(tags -> {
                tags.set(HEAT, INTEGER, next);
                tags.set(TIME, LONG, System.currentTimeMillis() + (next >= 500 ? 2500 : 100));
            });
            plan.hand(updated);
            plan.commit();
            reserve = plan.available(kit.gun.ammo(), true);
        } else {
            var mag = new Magazine(count(item));
            if (!mag.fire()) { dry(); return; }
            count(item, mag.rounds());
        }
        boolean steady = aiming && time - aimSince >= kit.value("ads", kit.gun.aim()) * 1000;
        plugin.ballistics.fire(player, kit, steady, prone, flying, time >= attractAt);
        if (time >= attractAt) attractAt = time + 1500;
        if (steady && kit.gun.cycle() > 0) trigger.delay(time + kit.cycleMs(true));
        send(SHOT, Loadout.ticks(kit.gun.cycle()));
    }

    private void dry() { trigger.cancel(); send(EMPTY, 0); }

    private int heat(ItemStack item) {
        long delta = Math.max(0, System.currentTimeMillis() - get(item, TIME, LONG, 0L));
        return (int) Math.max(0, get(item, HEAT, INTEGER, 0) - delta * .065);
    }

    private void send(int event, int ticks) {
        if (!linked || closed) return;
        int flags = prone ? PRONE : 0;
        State state;
        if (kit == null) {
            state = new State("", "", 0, 0, 0, event, ticks, 1, 0, 0, flags, 0, 0);
        } else {
            var scope = kit.part("scope");
            float magnification = scope == null ? 1.32f : (float) scope.zoom()[zoom % scope.zoom().length];
            if (kit.quiet()) flags |= QUIET;
            if (kit.part("laser") != null && !alternate) flags |= LASER;
            if (kit.fitted.contains("scope_xm157")) flags |= COMPUTE;
            if (kit.fitted.contains("sight_uh1")) flags |= DIGITAL;
            if (!alternate && (kit.fitted.contains("scope_xl50") || kit.fitted.contains("scope_reap_ir")
                    || kit.fitted.contains("sight_infitac_fmp13"))) flags |= THERMAL;
            float stability = prone ? .5f : player.isSneaking() ? .8f : 1;
            var item = hand();
            state = new State(kit.name, kit.mode(), kit.capacity(), count(item), reserve, event, ticks,
                    magnification, stability * (float) kit.value("pitch", kit.gun.pitch()),
                    stability * (float) kit.value("yaw", kit.gun.yaw()), flags,
                    kit.capacity() == 0 ? heat(item) / 5 : 0, (int) kit.value("ammo_speed", kit.gun.speed()));
        }
        player.sendPluginMessage(plugin, CHANNEL, state.bytes());
    }
}
