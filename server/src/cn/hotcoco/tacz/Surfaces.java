package cn.hotcoco.tacz;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.util.Vector;

/** Resolve names and tags once. Neither a client nor a gun pack can expand this list. */
final class Surfaces {
    private final EnumSet<Material> pass, fragile;
    private final double limit;
    private final boolean effects, marks;
    private final HotcocoTACZ plugin;
    Surfaces(HotcocoTACZ plugin) {
        this.plugin=plugin;
        var cfg=plugin.getConfig();
        marks=cfg.getBoolean("bullets.marks",true);
        pass = resolve(cfg.getStringList("bullets.pass-through"));
        fragile = resolve(cfg.getStringList("bullets.fragile"));
        limit = Math.clamp(cfg.getDouble("bullets.max-hardness",1),0,20);
        effects = cfg.getBoolean("bullets.impacts",true);
    }

    private EnumSet<Material> resolve(List<String> entries) {
        var result = EnumSet.noneOf(Material.class);
        for (var entry : entries) {
            if (entry.startsWith("#")) {
                var name=NamespacedKey.fromString(entry.substring(1));
                if (name==null) continue;
                var tag=Bukkit.getTag(Tag.REGISTRY_BLOCKS,name,Material.class);
                if (tag!=null) result.addAll(tag.getValues());
            } else {
                var material=Material.matchMaterial(entry);
                if (material!=null && material.isBlock()) result.add(material);
            }
        }
        return result;
    }

    boolean solid(Block block) { return !pass.contains(block.getType()); }
    boolean filters() { return !pass.isEmpty(); }

    private void mark(Player player,Block block,Location hit,BlockFace face) {
        int side=switch(face) {
            case DOWN -> 0; case UP -> 1; case NORTH -> 2;
            case SOUTH -> 3; case WEST -> 4; case EAST -> 5; default -> -1;
        };
        if(side<0) return;
        var material=block.getType();
        String kind=material.name();
        int style=kind.contains("GLASS") || kind.endsWith("_ICE") ? 1 :
                Tag.PLANKS.isTagged(material)||Tag.LOGS.isTagged(material)?2 :
                kind.contains("COPPER")||kind.contains("IRON")||kind.contains("GOLD")?3:0;
        int x=block.getX(),y=block.getY(),z=block.getZ();
        byte[] packet=new Wire.Mark(x,y,z,side,style,hit.getX()-x,hit.getY()-y,hit.getZ()-z).bytes();
        if (player.getLocation().distanceSquared(hit)<48*48)
            player.sendPluginMessage(plugin,Wire.CHANNEL,packet);
        for(var observer:player.getTrackedBy()) {
            if(observer!=player && Bukkit.isOwnedByCurrentRegion(observer) && observer.getWorld()==hit.getWorld()
                    && observer.getLocation().distanceSquared(hit)<32*32)
                observer.sendPluginMessage(plugin,Wire.CHANNEL,packet);
        }
    }

    void hit(Player player, Block block, Location point, Vector direction,BlockFace hitFace) {
        if (!Bukkit.isOwnedByCurrentRegion(block)) return;
        Material type=block.getType();
        if (effects) {
            var world = block.getWorld();
            var face = point.clone().subtract(direction.clone().multiply(.045));
            world.spawnParticle(Particle.BLOCK,face,3,.03,.03,.03,.04,block.getBlockData());
            if (type==Material.IRON_BLOCK || type==Material.COPPER_BLOCK || type==Material.ANVIL)
                world.spawnParticle(Particle.ELECTRIC_SPARK,face,4,.04,.04,.04,.08);
            if (type==Material.BELL && block.getState() instanceof Bell bell) bell.ring(player);
        }
        if (marks && hitFace!=null && !type.isAir()) mark(player,block,point,hitFace);
        if (!fragile.contains(type) || player.getGameMode()==GameMode.ADVENTURE
                || !player.hasPermission("hotcocotacz.break") || type.getHardness()<0 || type.getHardness()>limit
                || block.getState() instanceof TileState) return;
        var event = new BlockBreakEvent(block,player);
        event.setDropItems(false);
        event.setExpToDrop(0);
        if (event.callEvent() && block.getType()==type) block.setType(Material.AIR);
    }
}
