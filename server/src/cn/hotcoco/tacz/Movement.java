package cn.hotcoco.tacz;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.*;
import org.bukkit.entity.Player;
import static org.bukkit.attribute.AttributeModifier.Operation.*;

/** Only transient, namespaced effects are ours. Never overwrite other plugins' base speed. */
final class Movement {
    private static final NamespacedKey WEIGHT = Armory.key("weight");
    private static final NamespacedKey STANCE = Armory.key("stance");
    private final Player player;
    private final double factor;
    Movement(Player player, HotcocoTACZ plugin) {
        this.player = player;
        factor = Math.clamp(plugin.getConfig().getDouble("weight-factor", .015), 0, 1);
    }

    void update(Loadout kit, boolean reload, boolean ads, boolean prone) {
        var attribute = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute == null) return;
        double weight = kit == null ? 0 : -factor * kit.weight();
        double stance = kit == null ? 0 : kit.movement(reload ? "reload" : ads ? "aim" : "base");
        adjust(attribute, WEIGHT, weight, ADD_SCALAR);
        adjust(attribute, STANCE, prone ? Math.min(-.55,stance) : stance, MULTIPLY_SCALAR_1);
    }

    private void adjust(AttributeInstance attribute, NamespacedKey id, double amount, AttributeModifier.Operation op) {
        amount = Math.clamp(amount, -.85, .5);
        var old = attribute.getModifier(id);
        if (old!=null && old.getAmount()==amount) return;
        if (old!=null) attribute.removeModifier(id);
        if (amount!=0) attribute.addTransientModifier(new AttributeModifier(id,amount,op));
    }
}
