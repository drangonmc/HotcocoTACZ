package cn.hotcoco.tacz.registration.hooks;

import cn.hotcoco.tacz.registration.NativeItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.bukkit.Material;
import org.bukkit.craftbukkit.util.CraftMagicNumbers;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Map;

/** Legacy Material is a closed enum. Keep its reverse mapping and all vanilla items untouched. */
@Mixin(value=CraftMagicNumbers.class,remap=false)
abstract class LegacyMaterialHook {
    @Shadow @Final private static Map<Item,Material> ITEM_MATERIAL;
    @Inject(method="<clinit>",at=@At("TAIL"))
    private static void hotcocoLegacy(CallbackInfo ci) {
        var registry=BuiltInRegistries.ITEM;
        for(var entry:NativeItems.entries()) {
            if(!registry.containsKey(entry.id())) throw new IllegalStateException("Missing "+entry.id());
            ITEM_MATERIAL.put(registry.getValue(entry.id()),Material.valueOf(entry.carrier()));
        }
    }
}
