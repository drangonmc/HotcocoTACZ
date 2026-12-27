package cn.hotcoco.tacz.api;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerEvent;

/** Called on the player's Folia thread just before payment. Cancel to enforce a no-fire zone. */
public final class GunFireEvent extends PlayerEvent implements Cancellable {
    private static final HandlerList HANDLERS=new HandlerList();
    private final NamespacedKey weapon;
    private final String mode;
    private final int cartridges;
    private boolean cancelled;
    public GunFireEvent(Player player,NamespacedKey weapon,String mode,int cartridges) {
        super(player);
        this.weapon=weapon;
        this.mode=mode;
        this.cartridges=cartridges;
    }
    public NamespacedKey getWeapon(){return weapon;}
    public String getMode(){return mode;}
    public int getCartridges(){return cartridges;}
    @Override public boolean isCancelled(){return cancelled;}
    @Override public void setCancelled(boolean value){cancelled=value;}
    @Override public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
