package cn.hotcoco.tacz;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import static org.bukkit.persistence.PersistentDataType.INTEGER_ARRAY;

/** Index only chunks with workstations. No tick task, display entity or forced chunk load. */
final class StationIndex implements Listener {
    private static final NamespacedKey KEY=Armory.key("station_visuals");
    private record Address(UUID world,long chunk) {}
    private final Map<Address,List<Wire.Fixture>> visible=new ConcurrentHashMap<>();
    private final HotcocoTACZ plugin;

    StationIndex(HotcocoTACZ plugin) { this.plugin=plugin; }
    private static Address address(Chunk chunk) { return new Address(chunk.getWorld().getUID(),chunk.getChunkKey()); }

    private List<Wire.Fixture> read(Chunk chunk) {
        var data=chunk.getPersistentDataContainer().get(KEY,INTEGER_ARRAY);
        if(data==null) return List.of();
        var stations=new ArrayList<Wire.Fixture>();
        for(int v:data) {
            int kind=(v>>>8)&15;
            if (kind==0 || kind>Wire.STATIONS.size()) continue;
            int x=(chunk.getX()<<4)+(v&15), z=(chunk.getZ()<<4)+((v>>>4)&15),y=v>>12;
            if(y<chunk.getWorld().getMinHeight() || y>=chunk.getWorld().getMaxHeight()) continue;
            stations.add(new Wire.Fixture(x,y,z,kind));
        }
        return List.copyOf(stations);
    }

    @EventHandler public void load(ChunkLoadEvent event) {
        var chunk=event.getChunk();
        var entries=read(chunk);
        if (!entries.isEmpty()) visible.put(address(chunk),entries);
    }
    @EventHandler public void unload(ChunkUnloadEvent event) { visible.remove(address(event.getChunk())); }
    @EventHandler public void watch(PlayerChunkLoadEvent event) {
        if(visible.isEmpty()) return;
        var addr=address(event.getChunk());
        var list=visible.get(addr);
        if(list!=null) send(event.getPlayer(),addr,list);
    }

    void join(Player player) {
        if(visible.isEmpty()) return;
        UUID world=player.getWorld().getUID();
        for(var entry:visible.entrySet()) {
            var key=entry.getKey();
            if(key.world.equals(world) && player.isChunkSent(key.chunk))
                send(player,key,entry.getValue());
        }
    }

    private void send(Player player,Address key,List<Wire.Fixture> list) {
        player.getScheduler().run(plugin, task->{
            if(!player.isOnline() || !player.getWorld().getUID().equals(key.world) ||
                    !player.isChunkSent(key.chunk) || !player.getListeningPluginChannels().contains(Wire.CHANNEL)) return;
            for(var v:list) player.sendPluginMessage(plugin,Wire.CHANNEL,v.bytes());
        },null);
    }

    void record(Block block,String name) {
        int kind=Wire.STATIONS.indexOf(name)+1;
        var chunk=block.getChunk();
        var address=address(chunk);
        var original=visible.get(address);
        if(original==null) original=read(chunk);
        int x=block.getX(),y=block.getY(),z=block.getZ();
        var update=new Wire.Fixture(x,y,z,kind);
        if (original.contains(update)) return;
        var list=new ArrayList<>(original);
        boolean found=list.removeIf(f->f.x()==x && f.y()==y && f.z()==z);
        if (!found && kind==0) return;
        if (kind!=0) list.add(update);
        if (list.isEmpty()) {
            chunk.getPersistentDataContainer().remove(KEY);
            visible.remove(address);
        } else {
            int[] data=new int[list.size()];
            for(int i=0;i<data.length;i++) {
                var f=list.get(i);
                data[i]=(f.y()<<12)|(f.kind()<<8)|((f.z()&15)<<4)|(f.x()&15);
            }
            chunk.getPersistentDataContainer().set(KEY,INTEGER_ARRAY,data);
            visible.put(address,List.copyOf(list));
        }
        for(var p:chunk.getPlayersSeeingChunk()) send(p,address,List.of(update));
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType()==Material.BARREL)
            record(event.getBlockPlaced(),Armory.id(event.getItemInHand()));
    }

    private void remove(Block block) { if (block.getType()==Material.BARREL) record(block,""); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent event) { remove(event.getBlock()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explosion(BlockExplodeEvent event) { event.blockList().forEach(this::remove); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explosion(EntityExplodeEvent event) { event.blockList().forEach(this::remove); }
}
