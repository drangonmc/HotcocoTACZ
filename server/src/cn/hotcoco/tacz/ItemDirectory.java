package cn.hotcoco.tacz;

import cn.hotcoco.tacz.api.TaczItems;
import java.util.*;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import static cn.hotcoco.tacz.Armory.*;

final class ItemDirectory implements TaczItems {
    private final Armory armory;
    private final Map<String,Type> types;

    ItemDirectory(Armory armory) {
        this.armory=armory;
        var table=new TreeMap<String,Type>();
        var c=armory.catalog;
        c.guns().keySet().forEach(name->table.put(name,new Type(key(name),Kind.GUN,1)));
        c.ammo().forEach((name,limit)->table.put(name,new Type(key(name),Kind.AMMO,limit)));
        c.parts().forEach((name,p)->table.put(name,new Type(key(name),
                p.slot().equals("adapter")?Kind.ADAPTER:Kind.ATTACHMENT,64)));
        for(String name:TITLES.keySet())
            table.put(name,new Type(key(name),Kind.FIXTURE,armory.create(name).getMaxStackSize()));
        types=Collections.unmodifiableMap(table);
    }

    @Override public boolean nativeMode() { return armory.source.nativeItems(); }
    @Override public Collection<Type> types() { return types.values(); }
    @Override public Optional<ItemStack> create(NamespacedKey id) {
        return id!=null && NS.equals(id.getNamespace()) && types.containsKey(id.getKey())
                ? Optional.of(armory.create(id.getKey())) : Optional.empty();
    }
    @Override public Optional<View> inspect(ItemStack stack) {
        String nativeKey=armory.source.actual(stack), saved=id(stack);
        if (!nativeKey.isEmpty() && !saved.isEmpty() && !nativeKey.equals(saved)) return Optional.empty();
        var type=types.get(nativeKey.isEmpty()?saved:nativeKey);
        if(type==null) return Optional.empty();
        Loadout kit=type.kind()==Kind.GUN ? armory.read(stack) : null;
        Gun gun=kit==null ? null : new Gun(serial(stack),kit.gun.ammo(),kit.mode(),count(stack),
                kit.capacity(),kit.maxRounds(),kit.fitted,sealed(stack),dummy(stack),kit.weight(),
                kit.damage(0,false),kit.penetration());
        return Optional.of(new View(type,!nativeKey.isEmpty(),Optional.ofNullable(gun)));
    }
}
