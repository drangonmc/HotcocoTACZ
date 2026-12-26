package cn.hotcoco.tacz;

import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import static cn.hotcoco.tacz.Armory.*;
import static org.bukkit.persistence.PersistentDataType.STRING;

/** A plan is confined to one player event. Commit only after both payment and output fit. */
final class InventoryPlan {
    private final Player player;
    private final ItemStack[] slots;
    private final Armory armory;
    private final ItemStack[] original;

    InventoryPlan(Player player, Armory armory) {
        this.player = player;
        this.armory = armory;
        original = player.getInventory().getStorageContents();
        slots = original.clone();
    }

    private boolean matches(ItemStack item, String key) {
        if (item == null || item.isEmpty()) return false;
        String custom = id(item);
        if (!custom.isEmpty()) return custom.equals(key);
        if (item.hasItemMeta() || armory.known(key)) return false;
        return switch (key) {
            case "logs" -> Tag.LOGS.isTagged(item.getType());
            case "wool" -> Tag.WOOL.isTagged(item.getType());
            case "planks" -> Tag.PLANKS.isTagged(item.getType());
            default -> item.getType().getKey().getKey().equals(key);
        };
    }

    int available(String key, boolean includeBoxes) {
        int total = 0;
        for (var item : slots) {
            if (matches(item, key)) total += item.getAmount();
            else if (includeBoxes && BOXES.containsKey(id(item)) && key.equals(get(item, AMMO, STRING, "")))
                total += count(item);
        }
        return total;
    }

    int take(String key, int limit, boolean includeBoxes) {
        int need = limit;
        for (int i = 0; i < slots.length && need > 0; i++) {
            var item = slots[i];
            if (matches(item, key)) {
                int used = Math.min(need, item.getAmount());
                slots[i] = used == item.getAmount() ? null : item.asQuantity(item.getAmount() - used);
                need -= used;
            } else if (includeBoxes && BOXES.containsKey(id(item)) && key.equals(get(item, AMMO, STRING, ""))) {
                int used = Math.min(need, count(item));
                slots[i] = item.clone();
                armory.store(slots[i], key, count(item) - used);
                need -= used;
            }
        }
        return limit - need;
    }

    boolean pay(Map<String, Integer> cost) {
        for (var entry : cost.entrySet()) {
            if (take(entry.getKey(), entry.getValue(), false) != entry.getValue()) return false;
        }
        return true;
    }

    void hand(ItemStack item) { slots[player.getInventory().getHeldItemSlot()] = item; }

    boolean give(String id, int amount) {
        ItemStack output = armory.create(id);
        for (int i = 0; i < slots.length && amount > 0; i++) {
            var slot = slots[i];
            if (slot == null || !slot.isSimilar(output)) continue;
            int n = Math.min(amount, slot.getMaxStackSize() - slot.getAmount());
            if (n <= 0) continue;
            slots[i] = slot.asQuantity(slot.getAmount() + n);
            amount -= n;
        }
        for (int i = 0; i < slots.length && amount > 0; i++) {
            if (slots[i] != null && !slots[i].isEmpty()) continue;
            int n = Math.min(amount, output.getMaxStackSize());
            slots[i] = output.asQuantity(n);
            amount -= n;
            if (amount > 0 && armory.catalog.guns().containsKey(id)) output = armory.create(id);
        }
        return amount == 0;
    }

    void commit() {
        var inventory = player.getInventory();
        for (int i=0;i<slots.length;i++)
            if (slots[i] != original[i]) inventory.setItem(i,slots[i]);
    }
}
