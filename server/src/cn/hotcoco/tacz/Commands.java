package cn.hotcoco.tacz;

import cn.hotcoco.api.command.*;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.*;

final class Commands implements HotcocoCommand {
    private static final String ADMIN = "hotcocotacz.admin";
    private final HotcocoTACZ plugin;
    private static final Set<String> SETTINGS=Set.of("lock","dummy","tooltip","inspect");
    private final List<String> ids;
    private final String counts;

    Commands(HotcocoTACZ plugin) {
        this.plugin = plugin;
        var c = plugin.armory.catalog;
        var all = new TreeSet<>(c.guns().keySet());
        all.addAll(c.parts().keySet());
        all.addAll(c.ammo().keySet());
        all.addAll(Armory.TITLES.keySet());
        ids = List.copyOf(all);
        long adapters=c.parts().values().stream().filter(part->part.slot().equals("adapter")).count();
        counts=" · "+plugin.armory.source.label()+" · "+c.guns().size()+" 把枪 · "+c.ammo().size()+" 种弹药 · "+
                (c.parts().size()-adapters)+" 个配件 · "+adapters+" 个增高座";
    }

    @Override public String helpTitle() { return "可可军械库"; }
    @Override public List<HelpTopic> help() {
        return List.of(
                HelpTopic.command("menu", "查看图鉴、配方和操作说明").category("工坊").build(),
                HelpTopic.command("refit", "改装主手的枪械").category("工坊").build(),
                HelpTopic.command("progress", "查看已完成的射击挑战").category("训练").build(),
                HelpTopic.command("status", "检查客户端连接和枪械库").category("训练").build(),
                HelpTopic.command("convert","将手中一组装备转换为原生或兼容物品").category("工坊")
                        .arguments("<native|legacy>").example("native").when(sender->plugin.armory.source.nativeItems()).build(),
                HelpTopic.command("packs","查看已载入的枪包及数量").category("工坊").build(),
                HelpTopic.command("lock","锁定或解锁玩家主手枪械改装").permission(ADMIN).category("管理")
                        .arguments("<玩家> <on|off>").example("Steve on").build(),
                HelpTopic.command("dummy","为空枪设置训练备弹或切回背包供弹").permission(ADMIN).category("管理")
                        .arguments("<玩家> <数量|off>").example("Steve 100").build(),
                HelpTopic.command("tooltip","设置主手枪隐藏说明的位值，0 全部显示").permission(ADMIN).category("管理")
                        .arguments("<玩家> <0-63>").example("Steve 0").build(),
                HelpTopic.command("inspect","查看在线玩家主手枪和余弹").permission(ADMIN).category("管理")
                        .arguments("<玩家>").example("Steve").build(),
                HelpTopic.command("give", "发放物品给在线玩家").permission(ADMIN).category("管理")
                        .arguments("<玩家> <物品> [数量]").example("Steve m4a1").build(),
                HelpTopic.command("kit", "发放一把枪、两组弹药和适配配件").permission(ADMIN).category("管理")
                        .arguments("<玩家> [枪名]").example("Steve m4a1").build());
    }

    @Override public void execute(CommandSender sender, List<String> args) {
        String action = args.isEmpty() ? "menu" : args.getFirst().toLowerCase(Locale.ROOT);
        if (action.equals("packs")) {
            Map<String,Integer> packs=new TreeMap<>();
            plugin.armory.catalog.guns().keySet().forEach(k->packs.merge(Armory.itemPack(k),1,Integer::sum));
            packs.forEach((name,n)->sender.sendMessage(name+" · "+n+" 把枪"));
            return;
        }
        if (SETTINGS.contains(action)) {
            if (sender.hasPermission(ADMIN)) configure(sender,args,action);
            return;
        }
        if (action.equals("kit") || action.equals("give")) {
            if (sender.hasPermission(ADMIN)) distribute(sender, args, action.equals("kit"));
            return;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("HotcocoTACZ · " + ids.size() + " 种物品 · /hotcoco tacz help");
            return;
        }
        switch (action) {
            case "menu" -> plugin.menus.main(p);
            case "convert" -> {
                if (args.size()!=2 || !Set.of("native","legacy").contains(args.get(1))) {
                    HotcocoTACZ.warn(p,"请使用 /hotcoco tacz convert native 或 legacy。"); return;
                }
                boolean nativeMode=args.get(1).equals("native");
                var converted=plugin.armory.convert(p.getInventory().getItemInMainHand(),nativeMode);
                if (converted==null) {HotcocoTACZ.warn(p,"未转换。请确认手中是另一种格式的有效装备。");return;}
                p.getInventory().setItemInMainHand(converted);
                plugin.changed(p);
                HotcocoTACZ.info(p,nativeMode?"主手物品已转为原生。":"主手物品已转为兼容格式。");
            }
            case "refit" -> plugin.menus.refit(p);
            case "progress" -> Progress.show(p);
            case "status" -> HotcocoTACZ.info(p, (plugin.session(p).linked() ? "客户端已连接" : "未检测到客户端")
                    + counts);
            default -> HotcocoTACZ.warn(p, "查看 /hotcoco tacz help");
        }
    }

    private void configure(CommandSender sender,List<String> args,String action) {
        if (args.size()!=(action.equals("inspect")?2:3)) {sender.sendMessage("请查看 /hotcoco tacz help");return;}
        var player=Bukkit.getPlayerExact(args.get(1));
        if(player==null) {sender.sendMessage("玩家不在线。");return;}
        String option=args.getLast().toLowerCase(Locale.ROOT);
        int value=parse(option);
        player.getScheduler().run(plugin,task->{
            var item=player.getInventory().getItemInMainHand();
            var kit=plugin.armory.read(item);
            if(kit==null) {sender.sendMessage("目标主手没有枪。");return;}
            if(action.equals("inspect")) {
                sender.sendMessage(player.getName()+" · "+kit.name+" · "+Armory.count(item)+" 发 · "+
                        (Armory.dummy(item)<0?"背包供弹":"训练备弹 "+Armory.dummy(item))+" · "+kit.fitted);
                return;
            }
            var integer=org.bukkit.persistence.PersistentDataType.INTEGER;
            switch(action) {
                case "lock" -> {
                    if (!option.equals("on")&&!option.equals("off")) {sender.sendMessage("请输入 on 或 off。");return;}
                    item.editPersistentDataContainer(p->p.set(Armory.SEALED,integer,option.equals("on")?1:0));
                }
                case "tooltip" -> {
                    if (value<0 || value>63) {sender.sendMessage("范围 0 到 63。");return;}
                    item.editPersistentDataContainer(p->p.set(Armory.HIDDEN,integer,value));
                }
                case "dummy" -> {
                    if(Armory.count(item)>0) {sender.sendMessage("请先让玩家用 Alt + R 卸空弹匣。");return;}
                    if (!option.equals("off") && (value<0 || value>100000)) {sender.sendMessage("请填 0 到 100000 或 off。");return;}
                    Armory.dummy(item,option.equals("off")?-1:value);
                }
                default -> {return;}
            }
            plugin.armory.fit(item,kit);
            var state=plugin.session(player);
            state.stopActions();
            state.sync();
            HotcocoTACZ.info(player,"主手枪械设置已更新 · "+kit.name);
            if(sender!=player) sender.sendMessage("已更新 "+player.getName()+" 的 "+kit.name+" · "+action+" "+option);
        },null);
    }

    private void distribute(CommandSender sender, List<String> args, boolean kit) {
        if (args.size() < (kit ? 2 : 3) || args.size() > (kit ? 3 : 4)) {
            sender.sendMessage("请查看 /hotcoco tacz help");
            return;
        }
        var target = Bukkit.getPlayerExact(args.get(1));
        if (target == null) { sender.sendMessage("玩家不在线。"); return; }
        String name = args.size() >= 3 ? args.get(2).toLowerCase(Locale.ROOT) : "m4a1";
        var armory = plugin.armory;
        var gun = armory.catalog.guns().get(name);
        if (!armory.known(name) || kit && gun == null) { sender.sendMessage("物品不存在。"); return; }
        int amount = args.size() == 4 ? parse(args.get(3)) : 1;
        if (amount < 1 || amount > (armory.catalog.ammo().containsKey(name) ? 1024 : 64)) {
            sender.sendMessage("数量范围为 1 到 64，弹药上限 1024。");
            return;
        }
        target.getScheduler().run(plugin, task -> {
            var plan = new InventoryPlan(target, armory);
            boolean fits = plan.give(name, amount);
            if (kit) {
                fits &= plan.give(gun.ammo(), 2 * armory.catalog.ammo().get(gun.ammo()));
                for (String id : List.of("sight_t2","scope_acog_ta31","extended_mag_3","muzzle_silencer_mirage","grip_cobra"))
                    if (gun.accepts().contains(id)) fits &= plan.give(id, 1);
            }
            if (fits) {
                plan.commit();
                Progress.obtain(target, armory, name);
                plugin.session(target).sync();
                HotcocoTACZ.info(target, "已收到 " + Armory.title(name) + (kit ? " 训练套装，按 R 装弹。" : " × " + amount));
            } else HotcocoTACZ.warn(target, "背包空间不足，本次没有发放物品。");
            if (sender != target) sender.sendMessage("HotcocoTACZ " + target.getName() + " " + name +
                    (fits ? " 已发放" : " 背包空间不足"));
        }, null);
    }

    private static int parse(String text) {
        try { return Integer.parseInt(text); } catch (NumberFormatException ex) { return 0; }
    }

    @Override public List<String> suggest(CommandSender sender, List<String> args) {
        if (args.size()==2 && args.getFirst().equalsIgnoreCase("convert") && plugin.armory.source.nativeItems())
            return List.of("native","legacy").stream().filter(x->x.startsWith(args.getLast())).toList();
        if (!sender.hasPermission(ADMIN) || args.size() < 2) return List.of();
        boolean kit = args.getFirst().equalsIgnoreCase("kit");
        String action=args.getFirst().toLowerCase(Locale.ROOT);
        if (!kit && !action.equals("give") && !SETTINGS.contains(action)) return List.of();
        String prefix = args.getLast().toLowerCase(Locale.ROOT);
        if (args.size() == 2) return Bukkit.getOnlinePlayers().stream()
                .filter(p -> !(sender instanceof Player searcher) || searcher.canSee(p))
                .map(Player::getName).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        if (args.size()==3 && SETTINGS.contains(action)) {
            List<String> values=switch(action) {
                case "lock" -> List.of("on","off");
                case "dummy" -> List.of("off","0","100","500");
                case "tooltip" -> List.of("0","63");
                default -> List.of();
            };
            return values.stream().filter(v->v.startsWith(prefix)).toList();
        }
        if (args.size() == 3) return ids.stream().filter(id -> !kit || plugin.armory.catalog.guns().containsKey(id))
                .filter(id -> id.startsWith(prefix)).toList();
        return List.of();
    }
}
