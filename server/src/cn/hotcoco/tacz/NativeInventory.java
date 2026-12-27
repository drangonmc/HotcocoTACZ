package cn.hotcoco.tacz;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static cn.hotcoco.tacz.Armory.*;

/** /minecraft:give and creative tabs provide a real item without the plugin's per-stack state.
 * Prepare it on the owning player's next tick. Never replace a slot based on a stale packet.
 */
final class NativeInventory implements Listener {
    private final HotcocoTACZ plugin;
    private final Armory armory;
    private final Set<UUID> queued=ConcurrentHashMap.newKeySet();

    NativeInventory(HotcocoTACZ plugin) { this.plugin=plugin; armory=plugin.armory; }

    @EventHandler(priority=EventPriority.MONITOR)
    public void change(PlayerInventorySlotChangeEvent e) {
        var item=e.getNewItemStack();
        if(!item.isEmpty() && !armory.source.actual(item).isEmpty() && id(item).isEmpty()) queue(e.getPlayer());
    }
    @EventHandler public void join(PlayerJoinEvent event) { queue(event.getPlayer()); }
    @EventHandler public void leave(PlayerQuitEvent event) { queued.remove(event.getPlayer().getUniqueId()); }

    private void queue(Player player) {
        var uuid=player.getUniqueId();
        if (!queued.add(uuid)) return;
        player.getScheduler().run(plugin,task->{
            queued.remove(uuid);
            if (!player.isOnline()) return;
            var inventory=player.getInventory();
            boolean held=false;
            for (int slot=0;slot<inventory.getSize();slot++) {
                var stack=inventory.getItem(slot);
                var nativeId=armory.source.actual(stack);
                if (nativeId.isEmpty() || !id(stack).isEmpty() || !armory.known(nativeId)) continue;
                var replacement=armory.create(nativeId);
                if (stack.getAmount()>replacement.getMaxStackSize()) continue;
                replacement.setAmount(stack.getAmount());
                var name=stack.getItemMeta().customName();
                if (name!=null) replacement.editMeta(meta->meta.customName(name));
                inventory.setItem(slot,replacement);
                if (slot==inventory.getHeldItemSlot()) held=true;
                Progress.obtain(player,armory,nativeId);
            }
            if (held) plugin.changed(player);
        },()->queued.remove(uuid));
    }
}
