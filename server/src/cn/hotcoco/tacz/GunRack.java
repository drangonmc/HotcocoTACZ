package cn.hotcoco.tacz;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import static cn.hotcoco.tacz.Armory.*;
import static cn.hotcoco.tacz.HotcocoTACZ.*;
import static org.bukkit.persistence.PersistentDataType.*;

/** One vanilla carrier per 4x4 panel. Actual items stay server-side on the carrier;
 * the display stack contains only public model identifiers, rotation and attachment flags.
 */
final class GunRack {
    private static final NamespacedKey OWNER=key("owner"), LOCK=key("locked"), TINT=key("tint"),
            FLIP=key("flip"), CELLS=key("cells"), TURN=key("turn"), PANEL=key("panel");
    private static final Set<String> TYPES=Set.of("case","pegboard","glow_board");
    private final Armory armory;
    GunRack(Armory armory) { this.armory=armory; }

    private String type(ItemFrame frame) {return frame.getPersistentDataContainer().getOrDefault(ID,STRING,"");}
    boolean isRack(ItemFrame frame) { return TYPES.contains(type(frame)); }
    boolean protectedRack(ItemFrame frame) {
        var tags=frame.getPersistentDataContainer();
        return tags.has(LOCK) || tags.has(CELLS);
    }

    void create(Player owner, ItemFrame frame, String name) {
        if (!TYPES.contains(name)) return;
        var tags=frame.getPersistentDataContainer();
        tags.set(ID,STRING,name);
        tags.set(OWNER,STRING,owner.getUniqueId().toString());
        tags.set(PANEL,BYTE,(byte)1);
        frame.setVisible(false);
        frame.setItemDropChance(0);
        refresh(frame,new ItemStack[32],new byte[32]);
    }

    private int pick(Player player,ItemFrame frame,boolean flip) {
        BlockFace face=frame.getFacing();
        Vector normal=face.getDirection();
        Vector center=frame.getBoundingBox().getCenter();
        Vector eye=player.getEyeLocation().toVector();
        Vector direction=player.getEyeLocation().getDirection();
        double dot=direction.dot(normal);
        if (Math.abs(dot)<.001) return -1;
        double offset=center.clone().subtract(eye).dot(normal)/dot;
        if (offset<0 || offset>6) return -1;
        var local=eye.add(direction.multiply(offset)).subtract(center);
        double x=face.getModY()==0 ? local.getX()*face.getModZ()-local.getZ()*face.getModX() : local.getX();
        double y=face.getModY()==0 ? local.getY() : -local.getZ()*face.getModY();
        return RackGrid.index(x,y,flip);
    }

    /** Pre-upgrade frames keep their vanilla gun until it is removed normally. */
    boolean interact(Player p,ItemFrame frame) {
        var tags=frame.getPersistentDataContainer();
        String name=type(frame);
        if (!TYPES.contains(name)) return false;
        if (!tags.has(PANEL)) {
            if (!frame.getItem().isEmpty()) {
                if (tags.has(LOCK) && p.isSneaking() && p.getInventory().getItemInMainHand().isEmpty()
                        && (p.getUniqueId().toString().equals(tags.get(OWNER,STRING)) || p.hasPermission("hotcocotacz.admin"))) {
                    tags.remove(LOCK);
                    info(p,"旧展示柜已解锁，请取下旧物品后启用分格模式。");
                    return true;
                }
                return tags.has(LOCK);
            }
            tags.set(PANEL,BYTE,(byte)1);
            frame.setItemDropChance(0);
            frame.setVisible(false);
        }
        if (!p.hasPermission("hotcocotacz.use")) return true;
        var held=p.getInventory().getItemInMainHand();
        boolean glass=name.equals("case"), flipped=tags.has(FLIP);
        var cells=tags.has(CELLS) ? ItemStack.deserializeItemsFromBytes(tags.get(CELLS,BYTE_ARRAY)) : new ItemStack[32];
        var turns=tags.getOrDefault(TURN,BYTE_ARRAY,new byte[32]);
        if (p.isSneaking() && held.isEmpty() && glass) {
            if (!p.getUniqueId().toString().equals(tags.get(OWNER,STRING)) && !p.hasPermission("hotcocotacz.admin")) {
                warn(p,"只有放置者或管理员能切换展示柜锁。");
                return true;
            }
            if (tags.has(LOCK)) tags.remove(LOCK); else tags.set(LOCK,STRING,"1");
            info(p,tags.has(LOCK)?"已锁定展示柜。":"已解锁展示柜。");
        } else if (tags.has(LOCK)) {
            warn(p,"展示柜已锁定。");
            return true;
        } else if (p.isSneaking() && held.isEmpty()) {
            if (flipped) tags.remove(FLIP); else tags.set(FLIP,BYTE,(byte)1);
            info(p,flipped?"已翻回正面。":"已翻到背面。");
        } else if (!glass && held.getType().name().endsWith("_DYE")) {
            tags.set(TINT,STRING,held.getType().name().replace("_DYE","").toLowerCase(Locale.ROOT));
            if (p.getGameMode()!=GameMode.CREATIVE) held.subtract();
            Progress.award(p,"board");
        } else {
            int index=pick(p,frame,flipped);
            if (index<0) return true;
            var stored=cells[index];
            boolean empty=stored==null || stored.isEmpty();
            if (held.getType()==Material.STICK && !empty) {
                turns[index]=(byte)((turns[index]+1)%8);
            } else if (held.isEmpty() && !empty) {
                p.getInventory().setItemInMainHand(stored);
                cells[index]=null;
                turns[index]=0;
            } else if (empty && armory.read(held)!=null && held.getAmount()==1) {
                cells[index]=held.clone();
                p.getInventory().setItemInMainHand(null);
                if (glass) Progress.award(p,"case");
            } else {
                warn(p,empty ? "手持枪械右键放入，木棍旋转，空手取回。" : "这个位置已有枪械，请先空手取回。");
                return true;
            }
            if (Arrays.stream(cells).noneMatch(i -> i!=null && !i.isEmpty())) tags.remove(CELLS);
            else tags.set(CELLS,BYTE_ARRAY,ItemStack.serializeItemsAsBytes(cells));
            tags.set(TURN,BYTE_ARRAY,turns);
        }
        refresh(frame,cells,turns);
        return true;
    }

    private void refresh(ItemFrame frame,ItemStack[] cells,byte[] turns) {
        var tags=frame.getPersistentDataContainer();
        var display=new ItemStack(Material.PAPER);
        var meta=display.getItemMeta();
        boolean glass=type(frame).equals("case");
        String panel=glass ? tags.has(LOCK)?"rack_locked":"rack_glass" : "rack_"+tags.getOrDefault(TINT,STRING,"slate");
        meta.setItemModel(key(panel));
        var styles=meta.getCustomModelDataComponent();
        var view=new ArrayList<String>(16);
        for(int i=0;i<16;i++) {
            int cell=tags.has(FLIP)?16+(i/4)*4+(3-i%4):i;
            var item=cells[cell];
            if (item==null || item.isEmpty()) { view.add(""); continue; }
            int mask=0;
            var flags=item.getItemMeta().getCustomModelDataComponent().getFlags();
            for(int j=0;j<Math.min(7,flags.size());j++) if (flags.get(j)) mask|=1<<j;
            view.add(id(item)+","+turns[cell]+","+mask);
        }
        styles.setStrings(view);
        meta.setCustomModelDataComponent(styles);
        display.setItemMeta(meta);
        frame.setRotation(Rotation.NONE);
        frame.setItem(display,false);
    }
}
