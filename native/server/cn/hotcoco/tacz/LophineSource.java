package cn.hotcoco.tacz;

import cn.hotcoco.tacz.registration.NativeItems;
import org.bukkit.*;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.inventory.*;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.*;

/** Native keys are authoritative. A Material value is only an approximation for old Bukkit callers. */
public final class LophineSource implements ItemSource {
    private final Map<String,ItemType> types=new LinkedHashMap<>();
    private final Map<net.minecraft.world.item.Item,String> lookup=new IdentityHashMap<>();
    private final byte[] signature=NativeItems.signature();
    private RegistryGate gate;

    public LophineSource() {
        var items=BuiltInRegistries.ITEM;
        for(var entry:NativeItems.entries()) {
            var name=entry.name();
            var type=Registry.ITEM.get(Armory.key(name));
            if(type==null || !type.getKey().equals(Armory.key(name))) throw new IllegalStateException("Bukkit 缺少物品 "+name);
            types.put(name,type);
            lookup.put(items.getValue(entry.id()),name);
        }
        for(var e:NativeItems.entries()) {
            ItemStack stack=types.get(e.name()).createItemStack();
            if(!actual(stack).equals(e.name()) || stack.getMaxStackSize()!=e.limit()
                    || types.get(e.name()).asMaterial()!=stack.getType() || stack.getType()!=Material.valueOf(e.carrier()) || stack.isEmpty())
                throw new IllegalStateException("物品编号或堆叠上限异常 "+e.name()+" "+stack.getType());
        }
        if (net.minecraft.world.level.block.Blocks.BARREL.asItem()!=net.minecraft.world.item.Items.BARREL ||
                net.minecraft.world.level.block.Blocks.TARGET.asItem()!=net.minecraft.world.item.Items.TARGET)
            throw new IllegalStateException("原版方块物品映射发生变化");
    }

    @Override public ItemStack create(String id,Material fallback) {
        return Objects.requireNonNull(types.get(id),id).createItemStack();
    }

    @Override public String actual(ItemStack item) {
        if(item==null || item.isEmpty()) return "";
        var raw=CraftItemStack.unwrap(item);
        return raw==null ? "" : lookup.getOrDefault(raw.getItem(),"");
    }
    @Override public boolean nativeItems() { return true; }
    @Override public String label() { return "原生注册 "+types.size()+" 项"; }

    @Override public void enable(HotcocoTACZ plugin) {
        gate=new RegistryGate(plugin,signature);
        gate.open();
        plugin.getLogger().info("原生注册核验通过 · Bukkit ItemType "+types.size()+" 项 · "+HexFormat.of().formatHex(signature));
    }
    @Override public void close() { if(gate!=null) gate.close(); }
}
