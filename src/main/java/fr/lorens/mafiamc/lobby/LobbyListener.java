package fr.lorens.mafiamc.lobby;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Objets et menus de la salle d'attente. */
public class LobbyListener implements Listener {

    private final Lobby lobby;

    public LobbyListener(Lobby lobby) {
        this.lobby = lobby;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        if (!lobby.isGuest(p)) {
            return;
        }
        // Dans la salle, le décor ne s'ouvre pas (tonneaux, alambic, gâteau…)
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.PHYSICAL) {
            event.setUseInteractedBlock(Event.Result.DENY);
        }
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        String id = lobby.idOf(event.getItem());
        if (id != null) {
            event.setCancelled(true);
            lobby.use(p, id);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RolesMenu) {
            event.setCancelled(true);
            return;
        }
        if (event.getWhoClicked() instanceof Player p && lobby.isGuest(p)) {
            event.setCancelled(true); // les objets du lobby restent en place
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RolesMenu
                || (event.getWhoClicked() instanceof Player p && lobby.isGuest(p))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lobby.forget(event.getPlayer());
    }
}
