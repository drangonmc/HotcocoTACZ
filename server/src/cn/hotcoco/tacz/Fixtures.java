package cn.hotcoco.tacz;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.LootGenerateEvent;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.inventory.*;
import java.util.*;
import static cn.hotcoco.tacz.Armory.*;
import static cn.hotcoco.tacz.HotcocoTACZ.*;
import static org.bukkit.persistence.PersistentDataType.STRING;

/** Vanilla tile and entity carriers keep chunk saving in the server's hands. */
final class Fixtures implements Listener {
    private final HotcocoTACZ plugin;
    private final Armory armory;
    private final List<NamespacedKey> keys = new ArrayList<>();
    private static final NamespacedKey OWNER = key("owner"), LOCK = key("locked");

    Fixtures(HotcocoTACZ plugin) {
        this.plugin = plugin;
        armory = plugin.armory;
    }

    void recipes() {
        var iron = Material.IRON_INGOT;
        var planks = new RecipeChoice.MaterialChoice(Tag.PLANKS);
        add(shape("gun_bench", "LLL","IBI","I I").setIngredient('L', new RecipeChoice.MaterialChoice(Tag.LOGS))
                .setIngredient('B', Material.IRON_BLOCK).setIngredient('I', iron));
        add(shape("part_bench","GCG","G G","IBI").setIngredient('G',Material.GLASS).setIngredient('C',Material.REDSTONE_TORCH)
                .setIngredient('I',iron).setIngredient('B',Material.CHEST));
        add(shape("ammo_bench","CC","IB").setIngredient('I',iron).setIngredient('C',Material.COPPER_INGOT)
                .setIngredient('B',RecipeChoice.exactChoice(armory.create("iron_box"),armory.create("gold_box"),armory.create("diamond_box"))));
        for (var entry : Map.of("iron_box",iron,"gold_box",Material.GOLD_INGOT,"diamond_box",Material.DIAMOND).entrySet())
            add(shape(entry.getKey(),"PIP","P P","PPP").setIngredient('I',entry.getValue()).setIngredient('P',planks));
        add(shape("iron_storage","III","I I","III").setIngredient('I',Material.IRON_BLOCK));
        add(shape("gold_storage","GGG","GXG","GGG").setIngredient('G',Material.GOLD_INGOT).setIngredient('X',armory.create("iron_storage")));
        add(shape("diamond_storage","DDD","DXD","DDD").setIngredient('D',Material.DIAMOND).setIngredient('X',armory.create("gold_storage")));
        add(shape("case","III","IGI","III").setIngredient('I',iron).setIngredient('G',Material.GLASS));
        add(shape("pegboard","IBI","BTB","IBI").setIngredient('I',iron).setIngredient('B',Material.IRON_BARS)
                .setIngredient('T',Material.IRON_TRAPDOOR));
        add(shape("glow_board","IGI","BTB","IGI").setIngredient('I',iron).setIngredient('B',Material.IRON_BARS)
                .setIngredient('G',Material.GLOWSTONE_DUST).setIngredient('T',Material.IRON_TRAPDOOR));
        add(shape("statue"," S ","QCQ"," C ").setIngredient('S',Material.QUARTZ_SLAB).setIngredient('Q',Material.QUARTZ_STAIRS)
                .setIngredient('C',Material.CHISELED_QUARTZ_BLOCK));
        add(shape("range_target","III","IRI"," P ").setIngredient('I',iron).setIngredient('R',Material.REDSTONE)
                .setIngredient('P',planks));
        add(shape("rail_target","A","B").setIngredient('A',armory.create("range_target")).setIngredient('B',Material.MINECART));
        add(new ShapelessRecipe(key("powder"),new ItemStack(Material.GUNPOWDER,3)).addIngredient(Material.FLINT)
                .addIngredient(2,Material.SUGAR).addIngredient(3,Material.CHARCOAL));
    }

    private ShapedRecipe shape(String id, String... rows) {
        int amount = id.equals("case") ? 4 : id.endsWith("board") ? 9 : 1;
        return new ShapedRecipe(key(id), armory.create(id).asQuantity(amount)).shape(rows);
    }

    private void add(Recipe recipe) {
        if (Bukkit.addRecipe(recipe)) keys.add(((Keyed) recipe).getKey());
    }
    void close() { for (var key : keys) Bukkit.removeRecipe(key); }

    @EventHandler(ignoreCancelled = true) public void bonus(LootGenerateEvent e) {
        if (e.isPlugin() || !e.getLootTable().getKey().toString().equals("minecraft:chests/spawn_bonus_chest")) return;
        e.getLoot().add(armory.create("taurus943"));
        e.getLoot().add(armory.create("22wmr").asQuantity(ThreadLocalRandom.current().nextInt(38, 46)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player player)) return;
        String id = id(e.getItem().getItemStack());
        if (!id.isEmpty()) {
            Progress.obtain(player, armory, id);
            if (armory.catalog.ammo().containsKey(id))
                player.getScheduler().run(plugin, task -> plugin.session(player).sync(), null);
        }
    }

    @EventHandler public void craftPreview(PrepareItemCraftEvent e) {
        if (e.getRecipe() instanceof Keyed k && keys.contains(k.getKey())) return;
        for (var item : e.getInventory().getMatrix()) {
            if (!id(item).isEmpty()) { e.getInventory().setResult(null); return; }
        }
    }

    @EventHandler(ignoreCancelled = true) public void craft(CraftItemEvent e) {
        String name = id(e.getCurrentItem());
        if (name.isEmpty() || !(e.getWhoClicked() instanceof Player p)) return;
        if (!p.hasPermission("hotcocotacz.use")) { e.setCancelled(true); return; }
        Progress.obtain(p, armory, name);
    }

    static String station(Block block) {
        if (block.getType() != Material.BARREL || !(block.getState() instanceof TileState tile)) return null;
        return tile.getPersistentDataContainer().get(ID, STRING);
    }

    @EventHandler(ignoreCancelled = true) public void place(BlockPlaceEvent e) {
        String name = id(e.getItemInHand());
        if ((!name.endsWith("_bench") && !name.endsWith("_storage"))
                || !(e.getBlockPlaced().getState() instanceof Barrel barrel)) return;
        if (!e.getPlayer().hasPermission("hotcocotacz.use")) { e.setCancelled(true); return; }
        barrel.getPersistentDataContainer().set(ID, STRING, name);
        if (name.endsWith("_storage")) Depot.place(barrel, e.getItemInHand());
        barrel.update();
    }

    @EventHandler(ignoreCancelled = true) public void drop(BlockDropItemEvent e) {
        if (!(e.getBlockState() instanceof Barrel barrel)) return;
        String name = barrel.getPersistentDataContainer().get(ID, STRING);
        if (name == null || !TITLES.containsKey(name)) return;
        for (var item : e.getItems()) {
            if (item.getItemStack().getType() != Material.BARREL) continue;
            var output = armory.create(name);
            if (name.endsWith("_storage")) Depot.recover(armory, barrel, output);
            item.setItemStack(output);
            break;
        }
    }

    @EventHandler(ignoreCancelled = true) public void preventTransfer(InventoryMoveItemEvent e) {
        if (e.getDestination().getType() == InventoryType.BARREL && e.getDestination().getHolder(false) instanceof Barrel b
                && b.getPersistentDataContainer().has(ID)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH) public void use(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick()) return;
        var p = e.getPlayer();
        String bench = e.getClickedBlock() == null ? null : station(e.getClickedBlock());
        if (bench != null) {
            boolean permitted = e.useInteractedBlock() != Event.Result.DENY;
            e.setCancelled(true);
            if (!permitted || e.getHand() != EquipmentSlot.HAND || !p.hasPermission("hotcocotacz.use")) return;
            if (bench.endsWith("_storage")) Depot.use(armory, p, (Barrel)e.getClickedBlock().getState(), bench);
            else plugin.menus.list(p, bench, e.getClickedBlock().getLocation());
            return;
        }
        String name = id(e.getItem());
        if (e.getHand() != EquipmentSlot.HAND || !name.endsWith("_box") || !BOXES.containsKey(name)) return;
        e.setCancelled(true);
        if (!p.hasPermission("hotcocotacz.use")) return;
        var box = p.getInventory().getItemInMainHand().clone();
        if (!id(box).equals(name)) return;
        String ammo = get(box, AMMO, STRING, "");
        if (ammo.isEmpty()) {
            for (var item : p.getInventory().getStorageContents()) {
                if (armory.catalog.ammo().containsKey(id(item))) { ammo = id(item); break; }
            }
        }
        if (ammo.isEmpty()) { warn(p, "请先把要存放的子弹放进背包。"); return; }
        var plan = new InventoryPlan(p, armory);
        int rounds = count(box), size = armory.catalog.ammo().get(ammo);
        if (p.isSneaking()) {
            int n = Math.min(rounds, size);
            if (n == 0 || !plan.give(ammo, n)) { warn(p, "弹药盒已空或背包空间不足。"); return; }
            rounds -= n;
        } else rounds += plan.take(ammo, size * BOXES.get(name) - rounds, false);
        armory.store(box, ammo, rounds);
        plan.hand(box);
        plan.commit();
        info(p, title(name) + " · " + title(ammo) + "  " + rounds + " / " + size * BOXES.get(name));
    }

    @EventHandler(ignoreCancelled = true) public void hanging(HangingPlaceEvent e) {
        var p = e.getPlayer();
        String name = id(e.getItemStack());
        if (p == null || !(e.getEntity() instanceof ItemFrame frame) || !TITLES.containsKey(name)) return;
        var tags = frame.getPersistentDataContainer();
        tags.set(ID, STRING, name);
        tags.set(OWNER, STRING, p.getUniqueId().toString());
        frame.setVisible(name.equals("case"));
        frame.setItemDropChance(1);
    }

    private boolean locked(ItemFrame frame) { return frame.getPersistentDataContainer().has(LOCK); }

    @EventHandler(ignoreCancelled = true) public void frame(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof ItemFrame frame)) return;
        var tags = frame.getPersistentDataContainer();
        String name = tags.get(ID, STRING);
        if (name == null) return;
        var p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND) { e.setCancelled(true); return; }
        var item = p.getInventory().getItemInMainHand();
        if (name.equals("case") && p.isSneaking() && item.isEmpty()
                && p.getUniqueId().toString().equals(tags.get(OWNER, STRING))) {
            e.setCancelled(true);
            if (locked(frame)) tags.remove(LOCK); else tags.set(LOCK, STRING, "1");
            info(p, locked(frame) ? "展示柜已锁定。" : "展示柜已解锁。");
        } else if (locked(frame)) e.setCancelled(true);
        else if (item.getType().name().endsWith("_DYE") && name.endsWith("board")) {
            String color = item.getType().name().replace("_DYE", "");
            var dye = DyeColor.valueOf(color);
            frame.customName(net.kyori.adventure.text.Component.text("◆ " + title(name),
                    net.kyori.adventure.text.format.TextColor.color(dye.getColor().asRGB())));
            frame.setCustomNameVisible(true);
            if (p.getGameMode() != GameMode.CREATIVE) item.subtract();
            Progress.award(p, "board");
            e.setCancelled(true);
        } else if (plugin.holdsGun(p) && frame.getItem().isEmpty() && name.equals("case")) Progress.award(p, "case");
    }

    @EventHandler public void protect(HangingBreakEvent e) {
        if (e.getEntity() instanceof ItemFrame frame && locked(frame)) e.setCancelled(true);
    }
    @EventHandler public void hit(EntityDamageEvent e) {
        if (e.getEntity() instanceof ItemFrame frame && locked(frame)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true) public void stand(EntityPlaceEvent e) {
        if (e.getPlayer() == null || e.getHand() == null) return;
        String name = id(e.getPlayer().getInventory().getItem(e.getHand()));
        if (name.equals("statue") && e.getEntity() instanceof ArmorStand stand) {
            stand.setArms(true);
            stand.getPersistentDataContainer().set(ID, STRING, name);
        }
        if (name.equals("rail_target") && e.getEntity() instanceof Minecart cart) {
            cart.setDisplayBlockData(Material.TARGET.createBlockData());
            cart.getPersistentDataContainer().set(ID, STRING, name);
        }
    }
    @EventHandler(ignoreCancelled = true) public void statue(PlayerArmorStandManipulateEvent e) {
        if (e.getRightClicked().getPersistentDataContainer().has(ID) && armory.read(e.getPlayerItem()) != null)
            Progress.award(e.getPlayer(), "statue");
    }
}
