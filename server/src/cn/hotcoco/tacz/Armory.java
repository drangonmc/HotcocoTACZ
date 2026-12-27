package cn.hotcoco.tacz;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import static org.bukkit.persistence.PersistentDataType.*;

/** Guns carry their own state when dropped, stored, sold, or moved between players. */
final class Armory {
    static final String NS = "hotcocotacz";
    static NamespacedKey key(String value) { return new NamespacedKey(NS, value); }
    static final NamespacedKey ID = key("item"), SERIAL = key("serial"), AMMO = key("ammo"),
            COUNT = key("rounds"), MODE = key("mode"), PARTS = key("parts"), HEAT = key("heat"), TIME = key("time");
    static final NamespacedKey SEALED=key("sealed"), HIDDEN=key("hidden"), DUMMY=key("dummy");
    static boolean sealed(ItemStack item) { return get(item,SEALED,INTEGER,0)>0; }
    static int dummy(ItemStack item) { return get(item,DUMMY,INTEGER,-1); }
    static void dummy(ItemStack item,int value) {
        item.editPersistentDataContainer(tags -> {
            if(value<0) tags.remove(DUMMY); else tags.set(DUMMY,INTEGER,value);
        });
    }
    static final Map<String, Integer> BOXES = Map.of("iron_box", 3, "gold_box", 6, "diamond_box", 9,
            "iron_storage", 216, "gold_storage", 432, "diamond_storage", 864);
    static final Map<String, String> TITLES = Map.ofEntries(
            Map.entry("iron_box", "铁弹药盒"), Map.entry("gold_box", "金弹药盒"), Map.entry("diamond_box", "钻石弹药盒"),
            Map.entry("iron_storage", "铁弹药库"), Map.entry("gold_storage", "金弹药库"), Map.entry("diamond_storage", "钻石弹药库"),
            Map.entry("gun_bench", "枪械工作台"), Map.entry("ammo_bench", "弹药工作台"), Map.entry("part_bench", "配件工作台"),
            Map.entry("pegboard", "枪械挂板"), Map.entry("glow_board", "发光挂板"), Map.entry("case", "枪械展示柜"),
            Map.entry("statue", "射击雕像"), Map.entry("range_target", "训练标靶"), Map.entry("rail_target", "移动标靶"));
    static final Map<String, String> SLOTS = Map.of("scope","瞄具","muzzle","枪口","grip","握把","stock","枪托",
            "laser","激光","extended_mag","弹匣","adapter","增高座");
    static final List<String> FLAGS = List.of("scope", "muzzle", "grip", "laser", "extended_mag", "stock", "adapter");
    final Catalog catalog;

    final ItemSource source;
    Armory(Catalog catalog) {
        this.catalog=catalog;
        source=ItemSource.open();
    }

    static <T> T get(ItemStack item, NamespacedKey key, PersistentDataType<?, T> type, T missing) {
        if (item == null || item.isEmpty()) return missing;
        return item.getPersistentDataContainer().getOrDefault(key, type, missing);
    }
    static String id(ItemStack item) { return get(item, ID, STRING, ""); }
    static String serial(ItemStack item) { return get(item, SERIAL, STRING, ""); }
    static int count(ItemStack item) { return get(item, COUNT, INTEGER, 0); }
    static void count(ItemStack item, int amount) {
        item.editPersistentDataContainer(p -> p.set(COUNT, INTEGER, amount));
    }
    static String title(String id) {
        return TITLES.getOrDefault(id, id.toUpperCase(Locale.ROOT).replace('_', ' '));
    }
    boolean known(String id) {
        return catalog.guns().containsKey(id) || catalog.ammo().containsKey(id)
                || catalog.parts().containsKey(id) || TITLES.containsKey(id);
    }

    private Material carrier(String id) {
        return switch (id) {
            case "gun_bench", "ammo_bench", "part_bench", "iron_storage", "gold_storage", "diamond_storage" -> Material.BARREL;
            case "pegboard", "case" -> Material.ITEM_FRAME;
            case "glow_board" -> Material.GLOW_ITEM_FRAME;
            case "range_target" -> Material.TARGET;
            case "rail_target" -> Material.MINECART;
            case "statue" -> Material.ARMOR_STAND;
            default -> Material.PAPER;
        };
    }

    ItemStack create(String id) {
        if (!known(id)) throw new IllegalArgumentException(id);
        Material base=carrier(id);
        var item=source.create(id,base);
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, STRING, id);
        if (base == Material.PAPER || BOXES.containsKey(id)) meta.setItemModel(key(id));
        else if (id.endsWith("_bench")) meta.setItemModel(key("worktop/"+id));
        meta.itemName(Component.text(title(id), NamedTextColor.GOLD));
        var gun = catalog.guns().get(id);
        if (gun != null) {
            meta.getPersistentDataContainer().set(SERIAL, STRING, UUID.randomUUID().toString());
            meta.setMaxStackSize(1);
        } else if (BOXES.containsKey(id)) {
            meta.setMaxStackSize(1);
            meta.lore(List.of(Component.text(id.endsWith("_storage") ?
                    "放在地上存取 · 挖下带走" : "右键装入弹药 · 潜行右键取出一组")));
        } else if (catalog.ammo().containsKey(id)) meta.setMaxStackSize(catalog.ammo().get(id));
        else if (catalog.parts().containsKey(id)) meta.lore(List.of(Component.text(
                SLOTS.get(catalog.parts().get(id).slot()) + " · 手持枪械按 Z 改装")));
        item.setItemMeta(meta);
        if (gun != null) fit(item, new Loadout(catalog, id, 0, gun.factory()));
        return item;
    }

    /** Explicit, one-stack, reversible conversion. Nothing in a container is changed on load. */
    ItemStack convert(ItemStack old,boolean toNative) {
        var type=id(old);
        if(!source.nativeItems() || !known(type)) return null;
        var raw=source.actual(old);
        if (toNative==!raw.isEmpty() || !raw.isEmpty() && !raw.equals(type)) return null;
        var material=carrier(type);
        if (old.getType()!=material || catalog.guns().containsKey(type) && read(old)==null) return null;
        var result=toNative ? source.create(type,material) : new ItemStack(material);
        result.copyDataFrom(old,ignored->true);
        if (old.getAmount()>result.getMaxStackSize()) return null;
        result.setAmount(old.getAmount());
        if (!id(result).equals(type) || !serial(old).equals(serial(result))
                || count(old)!=count(result) || dummy(old)!=dummy(result)
                || !get(old,PARTS,STRING,"").equals(get(result,PARTS,STRING,""))
                || !get(old,AMMO,STRING,"").equals(get(result,AMMO,STRING,""))
                || !get(old,MODE,INTEGER,0).equals(get(result,MODE,INTEGER,0))) return null;
        return result;
    }

    Loadout read(ItemStack item) {
        String id = id(item);
        if (!catalog.guns().containsKey(id) || serial(item).isEmpty()) return null;
        String parts = get(item, PARTS, STRING, "");
        if (parts.length() > 384) return null;
        try {
            return new Loadout(catalog, id, get(item, MODE, INTEGER, 0),
                    parts.isEmpty() ? List.of() : Arrays.asList(parts.split(",")));
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            return null;
        }
    }

    static String itemPack(String id) {
        int split=id.indexOf("__");
        return split<0 ? "默认枪包" : id.substring(0,split);
    }
    void fit(ItemStack item, Loadout kit) {
        var meta = item.getItemMeta();
        var tags = meta.getPersistentDataContainer();
        tags.set(PARTS, STRING, String.join(",", kit.fitted));
        tags.set(MODE, INTEGER, kit.index);
        var model = meta.getCustomModelDataComponent();
        model.setFlags(FLAGS.stream().map(slot -> kit.part(slot) != null).toList());
        model.setStrings(FLAGS.stream().map(slot -> kit.fitted.stream()
                .filter(part -> catalog.parts().get(part).slot().equals(slot)).findFirst().orElse("")).toList());
        meta.setCustomModelDataComponent(model);
        var lore = new ArrayList<Component>();
        int mask=get(item,HIDDEN,INTEGER,0);
        if (sealed(item)) lore.add(Component.text("改装已锁定",NamedTextColor.RED));
        if (dummy(item)>=0) lore.add(Component.text("训练供弹 · 不消耗背包弹药",NamedTextColor.YELLOW));
        if ((mask&1)==0) lore.add(Component.text(title(id(item)),NamedTextColor.GOLD));
        if ((mask&2)==0) lore.add(Component.text(title(kit.gun.ammo()) + "  /  " +
                (kit.capacity() == 0 ? "背包供弹" : kit.capacity() + (kit.maxRounds()>kit.capacity() ? " + 1 发" : " 发")), NamedTextColor.AQUA));
        if ((mask&4)==0) lore.add(Component.text("射速 "+kit.gun.rpm()+" RPM  ·  重量 "+
                String.format(Locale.ROOT,"%.2f",kit.weight()),NamedTextColor.GRAY));
        if ((mask&8)==0) lore.add(Component.text("近距伤害 "+String.format(Locale.ROOT,"%.1f",kit.damage(1,false)*kit.pellets())+
                "  ·  爆头 "+String.format(Locale.ROOT,"%.1f",kit.damage(1,true)*kit.pellets()),NamedTextColor.GRAY));
        if ((mask&16)==0) for (String part : kit.fitted) lore.add(Component.text("· " + title(part), NamedTextColor.GRAY));
        if ((mask&32)==0) lore.add(Component.text(itemPack(kit.name),NamedTextColor.DARK_GRAY));
        if ((mask&1)==0) lore.add(Component.text("R 换弹   G 模式   Z 改装   H 检视", NamedTextColor.YELLOW));
        meta.lore(lore);
        item.setItemMeta(meta);
    }

    void store(ItemStack box, String ammo, int rounds) {
        if (rounds == 0) {
            box.setItemMeta(create(id(box)).getItemMeta());
            return;
        }
        var meta = box.getItemMeta();
        var tags = meta.getPersistentDataContainer();
        tags.set(AMMO, STRING, rounds == 0 ? "" : ammo);
        tags.set(COUNT, INTEGER, rounds);
        meta.lore(List.of(Component.text(rounds == 0 ? "空" : title(ammo) + " × " + rounds, NamedTextColor.AQUA),
                Component.text(id(box).endsWith("_storage") ? "放在地上存取 · 挖下带走" : "右键装入 · 潜行右键取出一组")));
        box.setItemMeta(meta);
    }
}
