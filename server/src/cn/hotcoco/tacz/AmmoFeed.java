package cn.hotcoco.tacz;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import static cn.hotcoco.tacz.Armory.*;
import static org.bukkit.persistence.PersistentDataType.STRING;

/** One-slot consumption for belt-fed weapons. The cached slot is only a hint.
 * Revalidate the actual stack and ammo type on every shot, even after a transfer.
 */
final class AmmoFeed {
    private final Player player;
    private final Armory armory;
    private int slot = -1;
    AmmoFeed(Player player, Armory armory) {
        this.player = player;
        this.armory = armory;
    }

    boolean consume(String ammo) {
        if (slot >= 0 && take(slot, ammo)) return true;
        for (int i=0; i<36; i++) {
            if (i != slot && take(i, ammo)) {
                slot = i;
                return true;
            }
        }
        slot = -1;
        return false;
    }

    private boolean take(int index, String ammo) {
        var inv = player.getInventory();
        ItemStack item = inv.getItem(index);
        if (item == null || item.isEmpty()) return false;
        String id = id(item);
        if (id.equals(ammo)) {
            if (item.getAmount()==1) inv.setItem(index,null);
            else item.setAmount(item.getAmount()-1);
            return true;
        }
        if (!BOXES.containsKey(id) || !get(item,AMMO,STRING,"").equals(ammo)) return false;
        int rounds = count(item);
        if (rounds <= 0) return false;
        armory.store(item,ammo,rounds-1);
        return true;
    }
}
