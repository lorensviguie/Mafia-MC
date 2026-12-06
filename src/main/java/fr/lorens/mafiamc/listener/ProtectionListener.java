package fr.lorens.mafiamc.listener;

import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.lobby.Lobby;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

/** Personne ne peut se taper : pas de dégâts, pas de faim, pas de casse (en partie et dans la salle d'attente). */
public class ProtectionListener implements Listener {

    private final Game game;
    private final Lobby lobby;

    public ProtectionListener(Game game, Lobby lobby) {
        this.game = game;
        this.lobby = lobby;
    }

    private boolean inGame(Player p) {
        return (game.state() != Game.State.LOBBY && game.get(p) != null) || lobby.isGuest(p);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && inGame(p)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player p && inGame(p)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        if (inGame(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (inGame(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (inGame(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (inGame(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
}
