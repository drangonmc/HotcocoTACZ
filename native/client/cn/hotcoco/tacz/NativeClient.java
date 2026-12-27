package cn.hotcoco.tacz;

import cn.hotcoco.tacz.registration.NativeItems;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.resources.ResourceKey;

/** Native tabs appear only in the matched client build. */
public final class NativeClient implements ModInitializer {
    private record Handshake(byte[] data) implements CustomPacketPayload {
        static final Type<Handshake> ID=new Type<>(Identifier.parse(NativeItems.CHANNEL));
        static final StreamCodec<FriendlyByteBuf,Handshake> CODEC=StreamCodec.of(
                (buf,packet)->buf.writeBytes(packet.data),buf->{
                    int size=buf.readableBytes();
                    if(size>16) {buf.skipBytes(size);return new Handshake(new byte[0]);}
                    byte[] bytes=new byte[size];
                    buf.readBytes(bytes);
                    return new Handshake(bytes);
                });
        @Override public Type<Handshake> type() { return ID; }
    }
    @Override public void onInitialize() {
        PayloadTypeRegistry.serverboundConfiguration().register(Handshake.ID,Handshake.CODEC);
        PayloadTypeRegistry.clientboundConfiguration().register(Handshake.ID,Handshake.CODEC);
        net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents.START.register(
                (listener,client)->listener.send(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
                        new Handshake(NativeItems.signature()))));
        ClientConfigurationNetworking.registerGlobalReceiver(Handshake.ID,(packet,context)->{
            if(packet.data.length==1 && packet.data[0]==3)
                context.responseSender().sendPacket(new Handshake(NativeItems.signature()));
        });
        net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((item,context,flag,lines)->{
            if(item.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)) return;
            var id=BuiltInRegistries.ITEM.getKey(item.getItem());
            if(!id.getNamespace().equals(NativeItems.NAMESPACE)) return;
            String guide="guide.hotcocotacz."+id.getPath();
            if(net.minecraft.locale.Language.getInstance().has(guide))
                lines.add(Component.translatable(guide).withStyle(net.minecraft.ChatFormatting.AQUA));
        });
        tab("gun","枪械","m4a1");
        tab("ammo","弹药","556x45");
        tab("part","配件","scope_acog_ta31");
        tab("fixture","工坊与陈列","gun_bench");
        System.out.println("[HotcocoTACZ] Fabric native items "+java.util.HexFormat.of().formatHex(NativeItems.signature()));
    }

    private static void tab(String group,String title,String icon) {
        var entries=NativeItems.entries().stream().filter(e->e.group().equals(group)).toList();
        var builder=FabricCreativeModeTab.builder().title(Component.literal("可可军械库 · "+title))
                .icon(()->new ItemStack(BuiltInRegistries.ITEM.getValue(RangeClient.id(icon))));
        var key=ResourceKey.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, RangeClient.id(group));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,key,builder.build());
        CreativeModeTabEvents.modifyOutputEvent(key).register(out -> entries.forEach(e->
                out.accept(BuiltInRegistries.ITEM.getValue(e.id()))));
    }
}
