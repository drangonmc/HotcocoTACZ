package cn.hotcoco.tacz.registration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;

/** Runs once before registry freeze on both 26.3 loaders. Never mutates an existing ID. */
public final class NativeItems {
    public static final String NAMESPACE="hotcocotacz";
    public static final String TABLE="/cn/hotcoco/tacz/registration/items.tsv";
    public record Entry(String name,String carrier,int limit,String group) {
        public Identifier id() { return Identifier.fromNamespaceAndPath(NAMESPACE,name); }
    }

    private NativeItems() {}
    private static final List<Entry> ENTRIES=read();

    public static List<Entry> entries() { return ENTRIES; }

    private static List<Entry> read() {
        try (var source=NativeItems.class.getResourceAsStream(TABLE);
             var reader=new BufferedReader(new InputStreamReader(Objects.requireNonNull(source,TABLE),StandardCharsets.UTF_8))) {
            var entries=new ArrayList<Entry>();
            var names=new HashSet<String>();
            for (String line:reader.lines().toList()) {
                String[] parts=line.split("\t",-1);
                if (parts.length!=4 || !names.add(parts[0])) throw new IllegalStateException("Invalid registry entry "+line);
                var entry=new Entry(parts[0],parts[1],Integer.parseInt(parts[2]),parts[3]);
                if (entry.limit()<1 || entry.limit()>99) throw new IllegalStateException(line);
                entries.add(entry);
            }
            if (entries.isEmpty()) throw new IllegalStateException("Empty item registry");
            return List.copyOf(entries);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static final String CHANNEL="hotcoco:tacz_registry";
    /** Compare every local numeric ID as well as the table. Not an authentication token. */
    public static byte[] signature() {
        var ids=new java.util.zip.CRC32();
        var entries=new java.util.zip.CRC32();
        var items=BuiltInRegistries.ITEM;
        for(var e:ENTRIES) {
            if(!items.containsKey(e.id())) throw new IllegalStateException("Missing "+e.id());
            int raw=items.getId(items.getValue(e.id()));
            ids.update(raw>>>24); ids.update(raw>>>16); ids.update(raw>>>8); ids.update(raw);
            entries.update((e.name()+"|"+e.limit()+"|"+e.carrier()+"|"+e.group()+"\n").getBytes(StandardCharsets.UTF_8));
        }
        return java.nio.ByteBuffer.allocate(16).putInt(3).putInt(ENTRIES.size())
                .putInt((int)entries.getValue()).putInt((int)ids.getValue()).array();
    }

    public static void register() {
        var items=BuiltInRegistries.ITEM;
        for(var e:ENTRIES) if(items.containsKey(e.id()))
            throw new IllegalStateException("HotcocoTACZ item already exists: "+e.id());
        for(var e:ENTRIES) {
            var key=ResourceKey.create(Registries.ITEM,e.id());
            var p=new Item.Properties().setId(key).stacksTo(e.limit()).useItemDescriptionPrefix();
            if(e.group().equals("gun")) p.rarity(Rarity.UNCOMMON);
            // Use the regular registry call directly. Do not replace the default drop of a vanilla block.
            Item item=switch(e.carrier()) {
                case "BARREL" -> new BlockItem(Blocks.BARREL,p);
                case "TARGET" -> new BlockItem(Blocks.TARGET,p);
                case "ITEM_FRAME" -> new ItemFrameItem(EntityTypes.ITEM_FRAME,p);
                case "GLOW_ITEM_FRAME" -> new ItemFrameItem(EntityTypes.GLOW_ITEM_FRAME,p);
                case "MINECART" -> new MinecartItem(EntityTypes.MINECART,p);
                case "ARMOR_STAND" -> new ArmorStandItem(p);
                case "PAPER" -> new Item(p);
                default -> throw new IllegalStateException(e.carrier());
            };
            Registry.register(items,key,item);
        }
        System.out.println("[HotcocoTACZ] Registered "+ENTRIES.size()+" native items before freeze.");
    }
}
