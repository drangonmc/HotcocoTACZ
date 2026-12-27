package cn.hotcoco.tacz;

import java.util.*;

/** Computed on equip or refit. All choices come from the server's catalog. */
public final class Loadout {
    public final Catalog.Gun gun;
    public final String name;
    public final int index;
    public final List<String> fitted;
    private final Map<String, Catalog.Part> slots = new HashMap<>();
    private final Map<String, Double> adjustment;
    private final int level;
    private final Catalog.Effects[] effects;
    private final Catalog.Strike strike;
    private final double weight;

    public Loadout(Catalog catalog, String name, int index, Collection<String> parts) {
        this.gun = Objects.requireNonNull(catalog.guns().get(name));
        this.name = name;
        this.index = index;
        fitted = List.copyOf(parts);
        adjustment = gun.adjust().getOrDefault(mode(), Map.of());
        effects = new Catalog.Effects[fitted.size()];
        double totalWeight = gun.weight();
        Catalog.Strike best = gun.strike();
        int i = 0;
        for (String id : fitted) {
            if (!gun.accepts().contains(id)) throw new IllegalArgumentException("incompatible " + name + "/" + id);
            var part = catalog.parts().get(id);
            if (slots.put(part.slot(), part) != null) throw new IllegalArgumentException("occupied " + part.slot());
            var effect = gun.special().getOrDefault(id, part.effects());
            effects[i++] = effect;
            totalWeight += effect.weight();
            if (effect.strike()!=null && effect.strike().damage()>=best.damage()) best = effect.strike();
        }
        strike = best;
        weight = totalWeight;
        var mag = slots.get("extended_mag");
        level = mag == null ? 0 : Math.min(gun.extended().length, mag.level());
    }

    public String mode() { return gun.modes().get(index); }
    public Catalog.Part part(String slot) { return slots.get(slot); }
    public int capacity() { return level == 0 ? gun.capacity() : gun.extended()[level - 1]; }
    public int level() { return level; }
    public int maxRounds() { return capacity() + (gun.bolt().equals("open_bolt") ? 0 : 1); }
    public int pellets() { return fitted.contains("ammo_mod_slug") ? 1 : gun.pellets(); }
    public boolean singleLoad() { return gun.timing().containsKey("loop"); }
    public boolean quiet() { return slots.containsKey("muzzle") && part("muzzle").quiet(); }

    public double weight() { return weight; }
    public double movement(String pose) { return gun.movement().getOrDefault(pose, 0d); }
    public Catalog.Strike strike() { return strike; }
    public int shotsPerCycle() { return name.equals("db_short") && mode().equals("burst") ? 2 : 1; }
    public double projectileSpeed(double multiplier) { return value("ammo_speed", gun.speed()) * multiplier; }
    public double push(String stance) {
        double push = gun.push().get(stance);
        for (var e : effects) push += e.push().get(stance) * (1 + (pellets()-1)*e.push().get("extra"));
        return push;
    }

    public double value(String property, double base) {
        double add = 0, percent = 0, factor = 1;
        for (var part : effects) {
            var effect = part.mods().get(property);
            if (effect != null) {
                add += effect[0];
                percent += effect[1];
                factor *= effect[2];
            }
        }
        String key = switch (property) {
            case "ammo_speed" -> "speed";
            case "head_shot" -> "head_shot_multiplier";
            case "inaccuracy" -> "other_inaccuracy";
            default -> property;
        };
        return (base + adjustment.getOrDefault(key, 0d) + add) * (1 + percent) * factor;
    }

    public double penetration() {
        double armor=value("armor_ignore",gun.armor());
        if (fitted.contains("ammo_mod_fmj")) armor*=armor>.5 ? 1.5 : 1.75;
        return Math.clamp(armor,0,1);
    }

    public boolean explosive() { return gun.explosive() || fitted.contains("ammo_mod_he"); }
    public int fuseTicks() {
        return !explosive() || gun.fuse() < 0 ? Integer.MAX_VALUE : Math.max(1, (int)(gun.fuse()*20));
    }

    public double damage(double distance, boolean head) {
        double base = gun.damage();
        double range = value("effective_range", 1);
        if (gun.ranges().length > 0) base = 0;
        for (int i = 0; i < gun.ranges().length; i++) {
            var row = gun.ranges()[i];
            if (distance < row[0] * (i == 0 ? range : 1)) {
                base = row[1];
                break;
            }
        }
        double bonus = head && !fitted.contains("ammo_mod_he") ? value("head_shot", gun.head()) : 1;
        return Math.max(0, value("damage", base) * bonus / pellets());
    }

    public int periodMs(double heat) {
        if (gun.heat().max() == 0 || !mode().equals("auto")) return cycleMs(false);
        double progress = Math.clamp(heat/gun.heat().max(),0,1);
        double speed = Math.clamp(value("rpm",gun.rpm()),1,1200);
        double factor = 1 + progress*(gun.heat().rate()-1);
        return 60000 / Math.clamp((int)(speed*factor),1,2400);
    }

    public int boltTicks(boolean aiming) {
        if (!gun.bolt().equals("manual_action") || name.equals("spas_12") && mode().equals("burst")) return 0;
        return ticks(aiming ? gun.cycle() : gun.timing().getOrDefault("bolt_fast_time",gun.cycle()));
    }

    public int feedTicks(boolean aiming) {
        int total=boltTicks(aiming);
        var values=gun.timing();
        double normal=values.getOrDefault("bolt_feed_time",gun.cycle());
        return Math.min(total,ticks(aiming ? normal : values.getOrDefault("bolt_feed_fast_time",normal)));
    }

    public int cycleMs(boolean aiming) {
        double bolt=boltTicks(aiming)*.05;
        double period = mode().equals("burst") ? gun.interval() * 1000 : 60000 / Math.max(1, value("rpm", gun.rpm()));
        return (int) Math.round(Math.max(1000 * bolt, period));
    }

    public int reloadTicks(boolean empty) {
        if (singleLoad()) return ticks(gun.timing().getOrDefault(empty ? "intro_empty" : "intro", .4));
        String field = (empty ? "empty" : "reload") + "_xmag_" + level + "_cooldown";
        return ticks(gun.timing().getOrDefault(field, empty ? gun.empty() : gun.tactical()));
    }

    public static int ticks(double seconds) { return Math.max(1, (int) Math.ceil(20 * seconds - 1e-7)); }
}
