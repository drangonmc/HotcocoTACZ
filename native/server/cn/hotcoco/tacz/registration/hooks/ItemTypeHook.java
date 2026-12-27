package cn.hotcoco.tacz.registration.hooks;

import org.bukkit.Material;
import org.bukkit.craftbukkit.inventory.CraftItemType;
import org.bukkit.inventory.ItemType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=CraftItemType.class,remap=false)
abstract class ItemTypeHook {
    @Inject(method="asMaterial",at=@At("HEAD"),cancellable=true)
    private void hotcocoMaterial(CallbackInfoReturnable<Material> ci) {
        ItemType type=(ItemType)(Object)this;
        if ("hotcocotacz".equals(type.getKey().getNamespace()))
            ci.setReturnValue(CraftItemType.minecraftToBukkit(CraftItemType.bukkitToMinecraftNew(type)));
    }
}
