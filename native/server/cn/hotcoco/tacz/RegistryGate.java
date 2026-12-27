package cn.hotcoco.tacz;

import io.papermc.paper.connection.PlayerConnection;
import io.papermc.paper.event.connection.configuration.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.plugin.messaging.PluginMessageListener;
import net.kyori.adventure.text.Component;
import java.util.Arrays;
import java.util.concurrent.*;
import static cn.hotcoco.tacz.registration.NativeItems.CHANNEL;

/** The login configuration worker, never a game tick, waits for the client's early registry. */
final class RegistryGate implements Listener,PluginMessageListener {
    private final HotcocoTACZ plugin;
    private final byte[] expected;
    private final java.util.Map<PlayerConnection,CompletableFuture<Boolean>> pending=
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    RegistryGate(HotcocoTACZ plugin,byte[] expected) {
        this.plugin=plugin;
        this.expected=expected.clone();
    }
    void open() {
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin,CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin,CHANNEL,this);
    }
    void close() {
        pending.values().forEach(future->future.complete(false));
        pending.clear();
    }

    @EventHandler
    public void start(PlayerConnectionInitialConfigureEvent event) {
        pending.put(event.getConnection(),new CompletableFuture<>());
    }

    @EventHandler
    public void configure(AsyncPlayerConnectionConfigureEvent event) {
        var connection=event.getConnection();
        var future=pending.computeIfAbsent(connection,key->new CompletableFuture<>());
        boolean valid=false;
        try {
            if (!future.isDone() && connection.getListeningPluginChannels().contains(CHANNEL))
                connection.sendPluginMessage(plugin,CHANNEL,new byte[]{3});
            valid=future.get(7,TimeUnit.SECONDS);
        } catch(InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch(ExecutionException | TimeoutException ex) {
            plugin.getLogger().warning("未收到客户端原生物品清单 · "+connection.getProfile().getName());
        } finally {
            pending.remove(connection,future);
            if (!valid && connection.isConnected()) connection.disconnect(Component.text(
                    "本服已启用 HotcocoTACZ 原生物品。请安装本服配套的 Fabric 原生版并重启游戏。"));
        }
    }

    @Override public void onPluginMessageReceived(String channel,Player player,byte[] bytes) {}
    @Override public void onPluginMessageReceived(String channel,PlayerConnection sender,byte[] bytes) {
        var request=pending.get(sender);
        if(request!=null && channel.equals(CHANNEL)) request.complete(Arrays.equals(expected,bytes));
    }
}
