package cn.hotcoco.tacz;

import java.util.*;
import static cn.hotcoco.tacz.Loadout.ticks;

/** Feeding and returning the gun to ready are separate. Only a feed changes inventory.
 * A negative transfer returns loose rounds. A plan never holds a Player or an ItemStack.
 */
public final class ReloadPlan {
    private final int limit, duration;
    private final int[] transfers;

    private ReloadPlan(int limit, int duration, Map<Integer,Integer> changes) {
        this.limit = limit;
        this.duration = duration;
        this.transfers = new int[duration+1];
        changes.forEach((tick, rounds) -> transfers[tick] = rounds);
    }

    public int limit() { return limit; }
    public int duration() { return duration; }
    public int at(int tick) { return tick > 0 && tick <= duration ? transfers[tick] : 0; }

    public static ReloadPlan begin(Loadout kit, int loaded) {
        var gun = kit.gun;
        var t = gun.timing();
        boolean empty = loaded == 0;
        boolean clip = empty && kit.name.equals("kar98") && kit.part("scope")==null;
        boolean fillsChamber = kit.singleLoad() && !kit.name.equals("m1866");
        int max = empty && !fillsChamber ? kit.capacity() : kit.maxRounds();
        if (loaded >= max) return new ReloadPlan(max,0,Map.of());
        if (clip) return new ReloadPlan(max,ticks(t.get("clip_load")),Map.of(ticks(t.get("clip_load_feed")),max));
        if (!kit.singleLoad()) {
            boolean mk23 = kit.name.equals("hk_mk23");
            String phase = empty ? "empty" : mk23 ? "tactical" : "reload";
            if (mk23 && empty && kit.mode().equals("semi")) phase = "empty_pump";
            int level = mk23 ? Math.min(2,kit.level()) : kit.level();
            String prefix = phase + (level == 0 ? "" : "_xmag_" + level);
            int duration = ticks(t.getOrDefault(prefix+"_cooldown", empty ? gun.empty() : gun.tactical()));
            double feed = t.getOrDefault(prefix+"_feed",empty ? gun.emptyFeed() : gun.tacticalFeed());
            int transfer = feed <= 0 ? duration : Math.min(duration,ticks(feed));
            return new ReloadPlan(max, duration, Map.of(transfer, max-loaded));
        }
        var steps = new TreeMap<Integer,Integer>();
        int ejected = Math.min(loaded, t.getOrDefault("unload_amount",0d).intValue());
        if (ejected>0) steps.put(ticks(t.get("unload_time")), -ejected);
        String suffix = kit.name.equals("spas_12") && kit.mode().equals("semi") ? "_semi" : "";
        double intro = t.getOrDefault("intro",0d);
        int left = max-loaded+ejected;
        if (empty) {
            intro = t.getOrDefault("intro_empty"+suffix,t.getOrDefault("intro_empty",intro));
            if (t.containsKey("intro_empty_feed") && !kit.name.equals("kar98")) {
                steps.put(ticks(t.getOrDefault("intro_empty_feed"+suffix,t.get("intro_empty_feed"))),1);
                left--;
            }
        }
        double cursor = intro;
        while (left>0) {
            boolean pair = left>=2 && t.containsKey("loop_2");
            String loop = pair ? "_2" : "";
            int amount = pair ? 2 : 1;
            double feed = pair && cursor > intro ? t.get("loop_feed_2") : t.get("loop_feed");
            steps.merge(ticks(cursor + feed),amount,Integer::sum);
            cursor += t.get("loop"+loop);
            left -= amount;
        }
        double finish = t.getOrDefault(empty ? "ending_empty" : "ending",t.getOrDefault("ending",0d));
        return new ReloadPlan(max, Math.max(steps.lastKey(),ticks(cursor + finish)), steps);
    }
}
