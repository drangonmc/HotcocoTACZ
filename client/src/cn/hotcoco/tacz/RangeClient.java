package cn.hotcoco.tacz;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.phys.EntityHitResult;
import java.util.EnumMap;
import java.util.concurrent.ThreadLocalRandom;

import static cn.hotcoco.tacz.Wire.*;

public final class RangeClient implements ClientModInitializer {
    private static final String MOD = "hotcocotacz";
    public static final Sight sight = new Sight();
    private final ImpactMarks marks=new ImpactMarks();
    private final Worktops worktops=new Worktops();
    private final EnumMap<Action, KeyMapping> keys = new EnumMap<>(Action.class);
    private static boolean active, clicked;
    private boolean firing, connected, hello;
    private String previous = "";
    private int slot = -1, sequence, tick;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(MOD, path); }
    public static boolean active() { return active; }
    public static void tap() { clicked = true; }

    private void bind(Action action, int code, KeyMapping.Category group) {
        String name = "key.hotcocotacz." + action.name().toLowerCase(java.util.Locale.ROOT);
        keys.put(action, KeyMappingHelper.registerKeyMapping(new KeyMapping(name, code, group)));
    }

    @Override public void onInitializeClient() {
        var group = KeyMapping.Category.register(id("range"));
        bind(Action.RELOAD, InputConstants.KEY_R, group);
        bind(Action.MODE, InputConstants.KEY_G, group);
        bind(Action.REFIT, InputConstants.KEY_Z, group);
        bind(Action.INSPECT, InputConstants.KEY_H, group);
        bind(Action.CRAWL, InputConstants.KEY_C, group);
        bind(Action.MELEE, InputConstants.KEY_V, group);
        bind(Action.INTERACT, InputConstants.KEY_O, group);
        bind(Action.LENS, InputConstants.KEY_N, group);
        bind(Action.COLOR, InputConstants.KEY_K, group);
        PayloadTypeRegistry.serverboundPlay().register(Payload.ID, Payload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payload.ID, Payload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Payload.ID, (payload, context) -> {
            var place=Wire.fixture(payload.bytes());
            if(place!=null) {worktops.receive(context.client().level,place);return;}
            var impact=Wire.mark(payload.bytes());
            if(impact!=null) { marks.add(context.client(),impact); return; }
            State update = Wire.apply(sight.state,payload.bytes());
            if (update != null) receive(context.client(), update);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(marks::draw);
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(worktops::draw);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_UNLOAD.register(
                (level,chunk)->worktops.unload(chunk.getPos().x(),chunk.getPos().z()));
        HudElementRegistry.addLast(id("sight"), sight::draw);
    }

    private void reset() {
        connected = firing = active = clicked = hello = false;
        slot = -1;
        sequence = tick = 0;
        previous = "";
        sight.reset();
        marks.reset(null);
        worktops.reset(null);
    }

    private void send(Action action) {
        ClientPlayNetworking.send(new Payload(new Request(action, ++sequence).bytes()));
    }

    public static boolean displayInteraction(Minecraft mc) {
        return mc.hitResult instanceof EntityHitResult hit && (hit.getEntity() instanceof ItemFrame
                || hit.getEntity() instanceof ArmorStand);
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.getConnection() == null) return;
        tick++;
        if (!connected) {
            if ((!hello || tick % 40 == 0) && ClientPlayNetworking.canSend(Payload.ID)) {
                hello = true;
                send(Action.HELLO);
            }
            return;
        }
        var model = mc.player.getMainHandItem().get(DataComponents.ITEM_MODEL);
        String held = model != null && model.getNamespace().equals(MOD) ? model.getPath() : "";
        int selected = mc.player.getInventory().getSelectedSlot();
        if (!held.equals(previous) || selected != slot) {
            if (!held.isEmpty() || !previous.isEmpty()) send(Action.SYNC);
            previous = held;
            slot = selected;
            clicked = false;
        }
        boolean playing = mc.gui.screen() == null && !mc.player.isDeadOrDying() && !mc.player.isSpectator();
        active = playing && !held.isEmpty() && sight.state != null && held.equals(sight.state.id());
        boolean attack = active && (mc.options.keyAttack.isDown() || clicked);
        clicked = false;
        boolean ads = active && mc.options.keyUse.isDown() && !displayInteraction(mc);
        if (ads != sight.aiming) {
            sight.aiming = ads;
            send(ads ? Action.ADS : Action.HIP);
        }
        if (attack != firing) {
            firing = attack;
            send(attack ? Action.DOWN : Action.UP);
        } else if (firing && tick % 4 == 0) send(Action.HOLD);
        for (var entry : keys.entrySet()) {
            while (entry.getValue().consumeClick()) {
                var key = entry.getKey();
                if (!playing || (!active && key != Action.CRAWL)) continue;
                if (key == Action.RELOAD && (InputConstants.isKeyDown(InputConstants.KEY_LALT)
                        || InputConstants.isKeyDown(InputConstants.KEY_RALT))) key = Action.UNLOAD;
                if (key == Action.MELEE && ads) key = Action.ZOOM;
                send(key);
            }
        }
        sight.tick(mc, active);
        marks.update(mc,active ? sight.laser() : 0);
        worktops.tick(mc);
    }

    private void receive(Minecraft mc, State update) {
        if (update.event() == WELCOME) {
            connected = true;
            send(Action.COMPACT);
        }
        if (mc.player == null || !connected) return;
        if (!Float.isFinite(update.zoom()) || update.zoom() < 1 || update.zoom() > 32
                || !Float.isFinite(update.pitch()) || !Float.isFinite(update.yaw())) return;
        sight.receive(update);
        switch (update.event()) {
            case SHOT -> {
                float scale = sight.aiming ? .65f : 1;
                var p = mc.player;
                p.setXRot(Math.clamp(p.getXRot() - scale * Math.min(8, Math.abs(update.pitch())), -90, 90));
                p.setYRot(p.getYRot() + (ThreadLocalRandom.current().nextFloat() * 2 - 1)
                        * scale * Math.clamp(update.yaw(), -5, 5));
            }
            case LOADING -> sound(mc, "insert", .85f);
            case DRAW, CHECK, SWITCH, BASH -> sound(mc, "latch", 1.12f);
            case HIT, HEAD, KILL -> sound(mc, "hit", update.event() == HIT ? 1 : 1.35f);
            case EMPTY, HOT -> sound(mc, "dry", .9f);
            default -> { }
        }
    }

    private static void sound(Minecraft mc, String name, float pitch) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(id(name)), pitch, .45f));
    }
}
