package cn.hotcoco.tacz;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.List;

/** The append-only index order is the save format. A single integer covers the 23 milestones. */
final class Progress {
    private static final NamespacedKey KEY = Armory.key("progress");
    private static final List<String> IDS = List.of("root", "gun_bench", "ammo_bench", "part_bench", "gun", "part",
            "full", "box", "storage", "display", "case", "statue", "board", "target", "target_hit",
            "timeless50", "kill", "enderman", "flight", "phantom", "hunter", "sniper", "silent");
    private static final List<String> LABEL = List.of("初入工坊", "枪械工作台", "弹药工作台", "配件工作台",
            "第一把枪", "初次改装", "六槽满配", "随身弹药", "储备弹药", "收藏家", "入柜珍藏", "武装雕像",
            "彩色挂板", "靶场练习", "百步穿杨", "永恒之枪", "初次击杀", "击杀末影人", "空中猎手",
            "空战火箭", "远猎高手", "百米狙击", "无声行动");

    static void award(Player p, String id) {
        int index = IDS.indexOf(id);
        if (index < 0) return;
        var tags = p.getPersistentDataContainer();
        int mask = tags.getOrDefault(KEY, PersistentDataType.INTEGER, 0);
        if ((mask & 1 << index) != 0) return;
        tags.set(KEY, PersistentDataType.INTEGER, mask | 1 << index);
        HotcocoTACZ.info(p, "达成挑战 · " + LABEL.get(index));
    }

    static void obtain(Player player, Armory armory, String id) {
        if (armory.catalog.guns().containsKey(id)) {
            award(player, "gun");
            if (id.equals("timeless50")) award(player, id);
        } else if (id.endsWith("_bench")) award(player, id);
        else if (id.endsWith("_box")) award(player, "box");
        else if (id.endsWith("_storage")) award(player, "storage");
        else if (id.endsWith("_target")) award(player, "target");
        else if (Armory.TITLES.containsKey(id)) award(player, "display");
    }

    static void kill(Player p, Loadout kit, LivingEntity victim) {
        award(p, "kill");
        double distance = p.getLocation().distance(victim.getLocation());
        if (victim instanceof Enderman) award(p, "enderman");
        if (p.isGliding()) {
            award(p, "flight");
            if (victim instanceof Phantom && kit.name.equals("rpg7")) award(p, "phantom");
        }
        if (distance >= 75 && kit.name.equals("springfield1873")) award(p, "hunter");
        if (distance >= 100 && victim instanceof Skeleton) award(p, "sniper");
        if (kit.name.equals("hk_mk23") && kit.fitted.contains("laser_peq6")
                && kit.fitted.contains("muzzle_silencer_wraith")) award(p, "silent");
    }

    static void show(Player p) {
        award(p, "root");
        int mask = p.getPersistentDataContainer().getOrDefault(KEY, PersistentDataType.INTEGER, 0);
        var line = new StringBuilder();
        for (int i = 0; i < LABEL.size(); ++i)
            line.append((mask & 1 << i) == 0 ? "○ " : "✓ ").append(LABEL.get(i)).append("   ");
        HotcocoTACZ.info(p, "挑战 " + Integer.bitCount(mask) + " / " + IDS.size() + "  " + line);
    }
}
