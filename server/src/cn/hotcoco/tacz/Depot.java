package cn.hotcoco.tacz;

import org.bukkit.block.Barrel;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import static cn.hotcoco.tacz.Armory.*;
import static cn.hotcoco.tacz.HotcocoTACZ.*;
import static org.bukkit.persistence.PersistentDataType.*;

/** Barrel and player are adjacent and owned by this region. No asynchronous inventory writes. */
final class Depot {
    private Depot() {}

    static void place(Barrel block, ItemStack hand) {
        var tags = block.getPersistentDataContainer();
        tags.set(AMMO, STRING, get(hand, AMMO, STRING, ""));
        tags.set(COUNT, INTEGER, count(hand));
    }

    static void recover(Armory armory, Barrel block, ItemStack output) {
        var tags = block.getPersistentDataContainer();
        armory.store(output, tags.getOrDefault(AMMO, STRING, ""), tags.getOrDefault(COUNT, INTEGER, 0));
    }

    static void use(Armory armory, Player player, Barrel block, String name) {
        var held = player.getInventory().getItemInMainHand().clone();
        var tags = block.getPersistentDataContainer();
        int stacks = BOXES.get(name);
        var depot = new AmmoStore(tags.getOrDefault(AMMO, STRING, ""), tags.getOrDefault(COUNT, INTEGER, 0), stacks);
        var plan = new InventoryPlan(player, armory);
        String type = id(held);
        String ammo = depot.ammo();
        if (type.endsWith("_box") && BOXES.containsKey(type)) {
            var box = new AmmoStore(get(held, AMMO, STRING, ""), count(held), BOXES.get(type));
            boolean withdraw = player.isSneaking() || box.rounds() == 0;
            var from = withdraw ? depot : box;
            var to = withdraw ? box : depot;
            ammo = from.ammo();
            int moved = from.transferTo(to, Integer.MAX_VALUE, armory.catalog.ammo().getOrDefault(ammo, 0));
            if (moved == 0) { warn(player, "弹种不符、来源已空或目标已满。"); return; }
            armory.store(held, box.ammo(), box.rounds());
            plan.hand(held);
        } else if (held.isEmpty() || player.isSneaking()) {
            int amount = Math.min(depot.rounds(), armory.catalog.ammo().getOrDefault(ammo, 0));
            if (amount == 0) { warn(player, "弹药库为空。拿着子弹右键即可存入。"); return; }
            if (!plan.give(ammo, amount)) { warn(player, "背包空间不足。"); return; }
            depot = new AmmoStore(ammo, depot.rounds()-amount, stacks);
        } else if (armory.catalog.ammo().containsKey(type) && (ammo.isEmpty() || type.equals(ammo))) {
            ammo = type;
            int capacity = stacks * armory.catalog.ammo().get(ammo);
            int moved = plan.take(ammo, capacity - depot.rounds(), false);
            if (moved == 0) { warn(player, "没有可存入的散装弹药或弹药库已满。"); return; }
            depot = new AmmoStore(ammo, depot.rounds()+moved, stacks);
        } else {
            warn(player, "库存 " + (ammo.isEmpty() ? "空" : title(ammo) + " × " + depot.rounds())
                    + "。手持同类子弹或弹药盒存入，空手取出。");
            return;
        }
        tags.set(AMMO, STRING, depot.ammo());
        tags.set(COUNT, INTEGER, depot.rounds());
        if (!block.update(false, false)) { warn(player, "弹药库已变化，请重试。"); return; }
        plan.commit();
        info(player, title(name) + " · " + title(ammo) + " × " + depot.rounds());
    }
}
