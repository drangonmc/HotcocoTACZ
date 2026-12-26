package cn.hotcoco.tacz;

import cn.hotcoco.api.text.Gradient;
import cn.hotcoco.api.ui.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import static cn.hotcoco.tacz.Armory.*;
import static cn.hotcoco.tacz.HotcocoTACZ.*;

final class Menus {
    private final HotcocoTACZ plugin;
    private final HotcocoUi ui;
    private final Armory armory;
    private final Catalog catalog;
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("logs", "原木"), Map.entry("planks","木板"), Map.entry("wool","羊毛"),
            Map.entry("iron_ingot","铁锭"), Map.entry("gold_ingot","金锭"), Map.entry("amethyst_shard","紫水晶碎片"),
            Map.entry("blaze_rod","烈焰棒"), Map.entry("copper_ingot","铜锭"), Map.entry("diamond","钻石"),
            Map.entry("lapis_lazuli","青金石"), Map.entry("netherite_ingot","下界合金锭"), Map.entry("quartz","石英"),
            Map.entry("gunpowder","火药"), Map.entry("leather","皮革"), Map.entry("glass","玻璃"),
            Map.entry("redstone","红石粉"), Map.entry("glowstone_dust","荧石粉"), Map.entry("iron_nugget","铁粒"),
            Map.entry("stick","木棍"), Map.entry("crying_obsidian","哭泣的黑曜石"), Map.entry("shroomlight","菌光体"),
            Map.entry("observer","侦测器"), Map.entry("ender_eye","末影之眼"), Map.entry("end_crystal","末地水晶"),
            Map.entry("fire_charge","火焰弹"), Map.entry("blaze_powder","烈焰粉"), Map.entry("copper_block","铜块"));

    Menus(HotcocoTACZ plugin, HotcocoUi ui) {
        this.plugin = plugin;
        this.ui = ui;
        armory = plugin.armory;
        catalog = armory.catalog;
    }

    private boolean allowed(Player p) { return p.hasPermission("hotcocotacz.use") && !p.isDead(); }

    void main(Player player) {
        var intro = UiButton.of(Material.CROSSBOW, "✦", "可可军械库")
                .description("在对应工作台右键，消耗材料制作")
                .description("左键开火 · 右键开镜 · R 装填 · Alt + R 卸弹")
                .description("G 模式 · Z 改装 · H 检视 · C 趴下 · V 近战或变倍").build();
        var menu = ChestMenu.main(Gradient.BRAND.text("可可军械库"), intro).access(this::allowed);
        int i = 20;
        for (String id : List.of("gun_bench","ammo_bench","part_bench")) {
            menu.button(i, UiButton.of(icon(id), "◆", title(id)).left("浏览图鉴", p -> list(p, id, null)).build());
            i += 2;
        }
        menu.button(30, UiButton.of(Material.ANVIL, "✧", "改装主手").left("查看适用配件", this::refit).build());
        menu.button(32, UiButton.of(Material.TARGET, "◎", "训练挑战").left("查看进度", Progress::show).build());
        ui.open(plugin, player, menu.build());
    }

    private static final Map<String,String> CATEGORIES = Map.of(
            "rifle","步枪","sniper","狙击","dmr","射手","pistol","手枪",
            "mg","机枪","shotgun","霰弹枪","smg","冲锋枪","rpg","发射器");

    private String group(String id) {
        if (catalog.guns().containsKey(id)) return CATEGORIES.getOrDefault(catalog.guns().get(id).category(),"其他");
        if (catalog.parts().containsKey(id)) return SLOTS.get(catalog.parts().get(id).slot());
        return "弹药";
    }

    private Material icon(String table) {
        return switch (table) {
            case "gun_bench" -> Material.CROSSBOW;
            case "ammo_bench" -> Material.COPPER_INGOT;
            default -> Material.SPYGLASS;
        };
    }

    private boolean near(Player player, String id, Location at) {
        return allowed(player) && at != null && player.getWorld() == at.getWorld()
                && player.getLocation().distanceSquared(at) <= 36 && Bukkit.isOwnedByCurrentRegion(at)
                && at.isChunkLoaded() && id.equals(Fixtures.station(at.getBlock()));
    }

    void list(Player player, String table, Location at) {
        browse(player,table,at,"","全部",false);
    }

    private void browse(Player player, String table, Location at, String search, String category, boolean matching) {
        if (!allowed(player) || at != null && !near(player,table,at)) return;
        Collection<String> keys = switch (table) {
            case "gun_bench" -> catalog.guns().keySet();
            case "ammo_bench" -> catalog.ammo().keySet();
            default -> catalog.parts().keySet();
        };
        var held = armory.read(player.getInventory().getItemInMainHand());
        String needle=search.replace(' ','_').toLowerCase(Locale.ROOT);
        var ids = keys.stream().filter(id -> id.contains(needle) || group(id).contains(needle))
                .filter(id -> category.equals("全部") || category.equals(group(id)))
                .filter(id -> !matching || held!=null && (held.gun.accepts().contains(id)
                        || held.gun.ammo().equals(id) || held.name.equals(id))).toList();
        var classes = new ArrayList<>(List.of("全部"));
        keys.stream().map(this::group).distinct().sorted().forEach(classes::add);
        var next=classes.get((classes.indexOf(category)+1)%classes.size());
        var stock=new InventoryPlan(player,armory);
        Consumer<Player> back=p -> browse(p,table,at,search,category,matching);
        var menu = ChestMenu.child(Gradient.BRAND.text(title(table) + (at == null ? " · 图鉴" : " · 制作")), this::main, this::main)
                .access(p -> at == null ? allowed(p) : near(p, table, at))
                .button(2,UiButton.of(Material.SPYGLASS,"⌕","搜索 · "+ids.size()+" 件")
                        .description(search.isEmpty() ? "输入编号、口径或类型" : search)
                        .left("输入关键词",p -> ui.search(plugin,p,"搜索军械库",search,
                                (who,q)->browse(who,table,at,q.strip(),category,matching),back))
                        .right("重置所有筛选",p -> list(p,table,at)).build())
                .button(4,UiButton.of(Material.HOPPER,"◆","分类 · "+category)
                        .left("切换到"+next,p->browse(p,table,at,search,next,matching))
                        .right("查看全部",p->list(p,table,at)).build())
                .button(6,UiButton.of(Material.CROSSBOW,"◎",matching?"主手适配":"全部型号")
                        .description(held==null?"请主手持枪筛选":title(held.name))
                        .left("切换主手筛选",p->browse(p,table,at,search,category,!matching)).build())
                .items(ids.size(), i -> {
                    String id = ids.get(i);
                    var button = item(id);
                    var recipe = catalog.recipes().get(id);
                    if (recipe == null) button.description("原厂或特殊配件 · 无独立配方");
                    else {
                        button.field("材料", cost(recipe));
                        String missing=recipe.cost().entrySet().stream().map(e -> {
                            int n=e.getValue()-stock.available(e.getKey(),false);
                            return n<=0 ? "" : NAMES.getOrDefault(e.getKey(),e.getKey())+" × "+n;
                        }).filter(x -> !x.isEmpty()).collect(Collectors.joining("  "));
                        button.field("还缺",missing.isEmpty() ? "材料已备齐" : missing);
                        if (at != null) button.left("核对并制作", p -> confirm(p, table, at, id));
                        else button.left("转到准星所指工作台", p -> {
                            var block=p.getTargetBlockExact(5);
                            if (block==null || !table.equals(Fixtures.station(block))) {
                                warn(p,"请面向"+title(table)+"再打开图鉴。");
                                return;
                            }
                            confirm(p,table,block.getLocation(),id);
                        });
                    }
                    if (catalog.guns().containsKey(id)) button.right("查看弹药和适配配件", p -> compatible(p,id,back));
                    else button.right("查看适用枪械",p->compatible(p,id,back));
                    if (creative(player)) button.on(UiClick.SHIFT_RIGHT,"创造模式领取",UiSound.CONFIRM,p->{
                        if (!creative(p)) return;
                        var plan=new InventoryPlan(p,armory);
                        if (plan.give(id,catalog.ammo().getOrDefault(id,1))) {
                            plan.commit();
                            plugin.session(p).sync();
                            info(p,"已领取 "+title(id));
                        } else warn(p,"背包空间不足。");
                    });
                    return button.build();
                });
        ui.open(plugin, player, menu.build());
    }

    private boolean creative(Player p) {
        return p.getGameMode()==GameMode.CREATIVE && allowed(p) && p.hasPermission("hotcocotacz.admin");
    }

    private void compatible(Player p, String gun, Consumer<Player> back) {
        var ids=new ArrayList<String>();
        var type=catalog.guns().get(gun);
        if (type!=null) { ids.add(type.ammo()); ids.addAll(type.accepts()); }
        else catalog.guns().forEach((name,g)->{
            if (g.ammo().equals(gun)||g.accepts().contains(gun)) ids.add(name);
        });
        var menu = ChestMenu.child(Gradient.BRAND.text(title(gun) + " · 适配"), back, this::main)
                .items(ids.size(), i -> item(ids.get(i)).build()).access(this::allowed).build();
        ui.open(plugin, p, menu);
    }

    private String cost(Catalog.Recipe recipe) {
        return recipe.cost().entrySet().stream().map(x -> NAMES.getOrDefault(x.getKey(), x.getKey())
                + " × " + x.getValue()).collect(Collectors.joining("  "));
    }

    private UiButton.Builder item(String id) {
        var button = UiButton.of(armory.create(id), "◆", title(id), UiTone.ITEM);
        var gun = catalog.guns().get(id);
        if (gun != null) {
            button.field("类别",group(id)).field("弹药", title(gun.ammo()) + " · " + (gun.capacity() == 0 ? "背包供弹" : gun.capacity() + " 发"))
                    .field("伤害 / 射速", gun.damage() + " / " + gun.rpm() + " RPM");
        }
        var part = catalog.parts().get(id);
        if (part != null) {
            button.field("位置", SLOTS.get(part.slot()));
            if (part.slot().equals("scope")) button.field("倍率", Arrays.toString(part.zoom()));
            if (part.quiet()) button.description("降低枪声并避免惊动附近怪物");
            if (part.blade() > 0) button.field("近战", String.valueOf(part.blade()));
        }
        var recipe = catalog.recipes().get(id);
        if (recipe != null && recipe.amount() > 1) button.badge("× " + recipe.amount());
        return button;
    }

    private void confirm(Player p, String table, Location at, String id) {
        var recipe = catalog.recipes().get(id);
        Consumer<Player> back = who -> list(who, table, at);
        ui.confirm(plugin, p, new Confirmation(Gradient.BRAND.text("确认制作"),
                item(id).field("材料", cost(recipe)).build(), back, this::main, who -> near(who, table, at),
                who -> {
                    if (!near(who, table, at)) return;
                    var plan = new InventoryPlan(who, armory);
                    if (!plan.pay(recipe.cost())) { warn(who, "背包材料不足，未扣除物品。"); return; }
                    if (!plan.give(id, recipe.amount())) { warn(who, "请腾出背包空间，材料已保留。"); return; }
                    plan.commit();
                    Progress.obtain(who, armory, id);
                    info(who, "制作完成 · " + title(id) + " × " + recipe.amount());
                    plugin.session(who).sync();
                }, back));
    }

    void refit(Player player) {
        if (!allowed(player)) return;
        var hand = player.getInventory().getItemInMainHand();
        var kit = armory.read(hand);
        if (kit == null) { warn(player, "请先把枪拿在主手。"); return; }
        if (sealed(hand)) { warn(player,"这把枪已锁定改装。"); return; }
        plugin.session(player).stopActions();
        String token = serial(hand);
        var plan = new InventoryPlan(player, armory);
        var ids = new ArrayList<>(kit.gun.accepts());
        ids.sort(Comparator.comparingInt(id -> kit.fitted.contains(id) ? 0 :
                free(kit, id) || plan.available(id, false) > 0 ? 1 : 2));
        var menu = ChestMenu.child(Gradient.BRAND.text("改装 · " + title(kit.name)), this::main, this::main)
                .access(p -> allowed(p) && token.equals(serial(p.getInventory().getItemInMainHand())))
                .items(ids.size(), i -> {
                    var id = ids.get(i);
                    boolean on = kit.fitted.contains(id);
                    var button = item(id);
                    if (on) button.badge("已安装");
                    else if (free(kit, id)) button.badge("内置");
                    else if (plan.available(id, false) == 0) return button.locked("背包中没有该配件");
                    return button.left(on ? "卸下" : "安装", p -> change(p, token, id, on)).build();
                });
        ui.open(plugin, player, menu.build());
    }

    private boolean free(Loadout kit, String id) {
        return kit.gun.builtins().contains(id) || catalog.parts().get(id).slot().equals("adapter");
    }

    private void change(Player player, String token, String part, boolean remove) {
        var item = player.getInventory().getItemInMainHand().clone();
        if (!allowed(player) || sealed(item) || !token.equals(serial(item))) return;
        var kit = armory.read(item);
        if (kit == null || !kit.gun.accepts().contains(part) || kit.fitted.contains(part) != remove) return;
        var fitted = new ArrayList<>(kit.fitted);
        String slot = catalog.parts().get(part).slot();
        String old = fitted.stream().filter(id -> catalog.parts().get(id).slot().equals(slot)).findFirst().orElse(null);
        var plan = new InventoryPlan(player, armory);
        if (!remove && !free(kit, part) && plan.take(part, 1, false) != 1) { warn(player, "配件已不在背包。"); return; }
        if (old != null) {
            if (!free(kit, old) && !plan.give(old, 1)) { warn(player, "请给拆下的配件留一格。"); return; }
            fitted.remove(old);
        }
        if (!remove) fitted.add(part);
        var next = new Loadout(catalog, kit.name, kit.index, fitted);
        if (next.maxRounds() < count(item)) { warn(player, "请先按 Alt + R 卸弹。"); return; }
        var riser = next.part("adapter");
        if (riser != null && fitted.stream().anyMatch(id -> catalog.parts().get(id).slot().equals("scope")
                && !riser.fits().contains(id))) { warn(player, "当前瞄具与增高座不兼容。"); return; }
        armory.fit(item, next);
        plan.hand(item);
        plan.commit();
        Progress.award(player, "part");
        if (FLAGS.subList(0, 6).stream().allMatch(s -> next.part(s) != null)) Progress.award(player, "full");
        plugin.session(player).sync();
        refit(player);
    }
}
