package cn.hotcoco.tacz.mixin;

import cn.hotcoco.tacz.LocalPack;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import java.util.List;

@Mixin(MultiPackResourceManager.class)
abstract class PackMixin {
    @ModifyVariable(method="<init>", at=@At("HEAD"), argsOnly=true)
    private static List<PackResources> taczLocal(List<PackResources> packs, PackType type, List<PackResources> original) {
        return type == PackType.CLIENT_RESOURCES ? LocalPack.overlay(packs) : packs;
    }
}
