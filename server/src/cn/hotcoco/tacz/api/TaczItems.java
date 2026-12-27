package cn.hotcoco.tacz.api;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/**
 * Acquire through Bukkit.getServicesManager().load(TaczItems.class).
 * Use on the owning region thread when handing in a live stack.
 * No mutable catalog, player or inventory references are exposed.
 */
public interface TaczItems {
    enum Kind { GUN, AMMO, ATTACHMENT, ADAPTER, FIXTURE }
    record Type(NamespacedKey key,Kind kind,int stackSize) {}
    record Gun(String serial,String ammo,String fireMode,int rounds,int magazineSize,int maxWithChamber,
               List<String> attachments,boolean locked,int trainingReserve,double weight,
               double damagePerPellet,double armorPenetration) {
        public Gun { attachments=List.copyOf(attachments); }
    }
    record View(Type type,boolean nativeItem,Optional<Gun> gun) {}
    boolean nativeMode();
    Collection<Type> types();
    Optional<View> inspect(ItemStack stack);
    /** A new empty weapon always receives a fresh serial. */
    Optional<ItemStack> create(NamespacedKey id);
}
