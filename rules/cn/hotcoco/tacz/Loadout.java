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

    public Loadout(Catalog catalog, String name, int index, Collection<String> parts) {
        this.gun = Objects.requireNonNull(catalog.guns().get(name));
        this.name = name;
        this.index = index;
        fitted = List.copyOf(parts);
        adjustment = gun.adjust().getOrDefault(mode(), Map.of());
        for (String id : fitted) {
            if (!gun.accepts().contains(id)) throw new IllegalArgumentException("incompatible " + name + "/" + id);
            var part = catalog.parts().get(id);
            if (slots.put(part.slot(), part) != null) throw new IllegalArgumentException("occupied " + part.slot());
        }
        var mag = slots.get("extended_mag");
        level = mag == null ? 0 : Math.min(gun.extended().length, mag.level());
    }

    public String mode() { return gun.modes().get(index); }
    public Catalog.Part part(String slot) { return slots.get(slot); }
    public int capacity() { return level == 0 ? gun.capacity() : gun.extended()[level - 1]; }
    public int pellets() { return fitted.contains("ammo_mod_slug") ? 1 : gun.pellets(); }
    public boolean singleLoad() { return gun.timing().containsKey("loop"); }
    public boolean quiet() { return slots.containsKey("muzzle") && part("muzzle").quiet(); }

    public double value(String property, double base) {
        double add = 0, percent = 0, factor = 1;
        for (var part : slots.values()) {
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

    public double damage(double distance, boolean head) {
        double base = gun.damage();
        double range = value("effective_range", 1);
        for (var row : gun.ranges()) {
            if (distance <= row[0] * range) {
                base = row[1];
                break;
            }
        }
        double bonus = head && !fitted.contains("ammo_mod_he") ? value("head_shot", gun.head()) : 1;
        return Math.max(0, value("damage", base) * bonus / pellets());
    }

    public int cycleMs(boolean aiming) {
        double bolt = aiming ? gun.cycle() : gun.timing().getOrDefault("bolt_fast_time", gun.cycle());
        if (name.equals("spas_12") && mode().equals("burst")) bolt = 0;
        double period = mode().equals("burst") ? gun.interval() * 1000 : 60000 / Math.max(1, value("rpm", gun.rpm()));
        return (int) Math.round(Math.max(1000 * bolt, period));
    }

    public int reloadTicks(boolean empty) {
        if (singleLoad()) return ticks(gun.timing().getOrDefault(empty ? "intro_empty" : "intro", .4));
        String field = (empty ? "empty" : "reload") + "_xmag_" + level + "_cooldown";
        return ticks(gun.timing().getOrDefault(field, empty ? gun.empty() : gun.tactical()));
    }

    public static int ticks(double seconds) { return Math.max(1, (int) Math.ceil(20 * seconds)); }
}
