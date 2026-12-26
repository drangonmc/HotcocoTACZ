package cn.hotcoco.tacz;

import cn.hotcoco.api.command.*;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.*;

final class Commands implements HotcocoCommand {
    private static final String ADMIN = "hotcocotacz.admin";
    private final HotcocoTACZ plugin;
    private final List<String> ids;

    Commands(HotcocoTACZ plugin) {
        this.plugin = plugin;
        var c = plugin.armory.catalog;
        var all = new TreeSet<>(c.guns().keySet());
        all.addAll(c.parts().keySet());
        all.addAll(c.ammo().keySet());
        all.addAll(Armory.TITLES.keySet());
        ids = List.copyOf(all);
    }

    @Override public String helpTitle() { return "可可军械库"; }
    @Override public List<HelpTopic> help() {
        return List.of(
                HelpTopic.command("menu", "查看图鉴、配方和操作说明").category("工坊").build(),
                HelpTopic.command("refit", "改装主手的枪械").category("工坊").build(),
                HelpTopic.command("progress", "查看已完成的射击挑战").category("训练").build(),
                HelpTopic.command("status", "检查客户端连接和枪械库").category("训练").build(),
                HelpTopic.command("give", "发放物品给在线玩家").permission(ADMIN).category("管理")
                        .arguments("<玩家> <物品> [数量]").example("Steve m4a1").build(),
                HelpTopic.command("kit", "发放一把枪、两组弹药和适配配件").permission(ADMIN).category("管理")
                        .arguments("<玩家> [枪名]").example("Steve m4a1").build());
    }

    @Override public void execute(CommandSender sender, List<String> args) {
        String action = args.isEmpty() ? "menu" : args.getFirst().toLowerCase(Locale.ROOT);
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
            case "refit" -> plugin.menus.refit(p);
            case "progress" -> Progress.show(p);
            case "status" -> HotcocoTACZ.info(p, (plugin.session(p).linked() ? "客户端已连接" : "未检测到客户端")
                    + " · 70 把枪 · 25 种弹药 · 128 个配件 · 6 个增高座");
            default -> HotcocoTACZ.warn(p, "查看 /hotcoco tacz help");
        }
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
        if (!sender.hasPermission(ADMIN) || args.size() < 2) return List.of();
        boolean kit = args.getFirst().equalsIgnoreCase("kit");
        if (!kit && !args.getFirst().equalsIgnoreCase("give")) return List.of();
        String prefix = args.getLast().toLowerCase(Locale.ROOT);
        if (args.size() == 2) return Bukkit.getOnlinePlayers().stream()
                .filter(p -> !(sender instanceof Player searcher) || searcher.canSee(p))
                .map(Player::getName).filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        if (args.size() == 3) return ids.stream().filter(id -> !kit || plugin.armory.catalog.guns().containsKey(id))
                .filter(id -> id.startsWith(prefix)).toList();
        return List.of();
    }
}
