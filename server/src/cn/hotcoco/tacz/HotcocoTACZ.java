package cn.hotcoco.tacz;

import cn.hotcoco.api.HotcocoAPI;
import cn.hotcoco.api.command.Registration;
import cn.hotcoco.api.ui.UiText;
import cn.hotcoco.api.ui.UiTone;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import static cn.hotcoco.tacz.Wire.CHANNEL;

public final class HotcocoTACZ extends JavaPlugin implements Listener, PluginMessageListener {
    private final ConcurrentHashMap<UUID, Shooter> players = new ConcurrentHashMap<>();
    private Registration registration;
    Armory armory;
    Ballistics ballistics;
    Menus menus;
    private Fixtures fixtures;
    StationIndex stations;

    @Override public void onEnable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("HotcocoAPI")) {
            getLogger().severe("HotcocoAPI 未启用，请先检查它的配置。");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        var api = getServer().getServicesManager().load(HotcocoAPI.class);
        if (api == null) {
            getLogger().severe("需要先启用 HotcocoAPI 0.4.0。");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        armory = new Armory(Catalog.load());
        armory.source.enable(this);
        ballistics = new Ballistics(this);
        menus = new Menus(this, api.ui());
        stations=new StationIndex(this);
        fixtures = new Fixtures(this);
        registration = api.commands().register(this, "tacz", "枪械工坊与射击训练", "hotcocotacz.use", new Commands(this));
        var messenger = Bukkit.getMessenger();
        messenger.registerOutgoingPluginChannel(this, CHANNEL);
        messenger.registerIncomingPluginChannel(this, CHANNEL, this);
        for (var listener : new Listener[]{this, ballistics, fixtures, stations})
            Bukkit.getPluginManager().registerEvents(listener, this);
        if (armory.source.nativeItems()) Bukkit.getPluginManager().registerEvents(new NativeInventory(this),this);
        fixtures.recipes();
        getServer().getServicesManager().register(cn.hotcoco.tacz.api.TaczItems.class,new ItemDirectory(armory),
                this,org.bukkit.plugin.ServicePriority.Normal);
        getLogger().info("枪械库已就绪 · " + armory.catalog.guns().size() + " 把枪 · "
                + armory.catalog.recipes().size() + " 张工作台配方");
    }

    @Override public void onDisable() {
        if (registration != null) registration.close();
        if (fixtures != null) fixtures.close();
        if (armory != null) armory.source.close();
        Bukkit.getMessenger().unregisterIncomingPluginChannel(this);
        Bukkit.getMessenger().unregisterOutgoingPluginChannel(this);
        getServer().getServicesManager().unregisterAll(this);
        players.clear();
    }

    Shooter session(Player player) {
        return players.computeIfAbsent(player.getUniqueId(), unused -> new Shooter(this, player));
    }

    @Override public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals(CHANNEL)) return;
        var input = Wire.read(message);
        if (input == null) return;
        if (Bukkit.isOwnedByCurrentRegion(player)) session(player).input(input);
        else player.getScheduler().run(this, task -> session(player).input(input), null);
    }

    static void warn(Player p, String message) { UiText.send(p, "军械库", UiTone.WARNING, message); }
    static void info(Player p, String message) { UiText.send(p, "军械库", UiTone.SUCCESS, message); }

    boolean holdsGun(Player player) {
        return armory.catalog.guns().containsKey(Armory.id(player.getInventory().getItemInMainHand()));
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        var s = players.remove(event.getPlayer().getUniqueId());
        if (s != null) s.close();
    }
    @EventHandler public void death(PlayerDeathEvent event) {
        var s = players.get(event.getEntity().getUniqueId());
        if (s != null) s.resetLife();
    }
    @EventHandler public void respawn(PlayerRespawnEvent event) {
        changed(event.getPlayer());
    }
    @EventHandler(ignoreCancelled=true) public void sprint(PlayerToggleSprintEvent event) {
        var s=players.get(event.getPlayer().getUniqueId());
        if (!event.isSprinting() && s!=null) s.sprintStopped();
    }
    @EventHandler(ignoreCancelled=true) public void gameMode(PlayerGameModeChangeEvent event) { changed(event.getPlayer()); }
    @EventHandler public void change(PlayerItemHeldEvent event) { changed(event.getPlayer()); }
    @EventHandler public void swap(PlayerSwapHandItemsEvent event) { changed(event.getPlayer()); }
    @EventHandler public void drop(PlayerDropItemEvent event) { changed(event.getPlayer()); }
    @EventHandler public void world(PlayerChangedWorldEvent event) { changed(event.getPlayer()); }
    @EventHandler public void open(InventoryOpenEvent event) {
        var s = players.get(event.getPlayer().getUniqueId());
        if (s != null) s.stopActions();
    }
    @EventHandler public void close(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player p) changed(p);
    }

    void changed(Player player) {
        var s = players.get(player.getUniqueId());
        if (s == null) return;
        s.stopActions();
        player.getScheduler().run(this, task -> s.sync(), null);
    }

    @EventHandler public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!holdsGun(p)) return;
        if (e.getAction() == Action.PHYSICAL) return;
        if (e.getClickedBlock() != null && Fixtures.station(e.getClickedBlock()) != null) return;
        e.setCancelled(true);
        if (!session(p).linked()) warn(p, "请使用装有 HotcocoTACZ 和 Fabric API 的 26.3 客户端。");
    }
    @EventHandler public void breakWithGun(BlockDamageEvent e) {
        if (holdsGun(e.getPlayer())) e.setCancelled(true);
    }
    @EventHandler public void vanillaAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && !ballistics.isApplying(p) && holdsGun(p)
                && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) e.setCancelled(true);
    }
}
