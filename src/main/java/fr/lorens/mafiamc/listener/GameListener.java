package fr.lorens.mafiamc.listener;

import fr.lorens.mafiamc.config.ConfigMenu;
import fr.lorens.mafiamc.config.MerchantConfigMenu;
import fr.lorens.mafiamc.shop.ShopMenu;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.game.GoldMenu;
import fr.lorens.mafiamc.game.TargetMenu;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GameListener implements Listener {

    private final Game game;
    private final Map<UUID, Long> lockMessages = new HashMap<>();
    private final Map<UUID, Integer> giveClicks = new HashMap<>();

    public GameListener(Game game) {
        this.game = game;
    }

    private GamePlayer active(Player p) {
        if (!game.running()) {
            return null;
        }
        GamePlayer gp = game.get(p);
        return gp != null && gp.isAlive() ? gp : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        GamePlayer gp = active(event.getPlayer());
        if (gp == null || game.cameras().watching(gp.uuid())) {
            return;
        }
        // Le clic qui vient d'ouvrir le menu « donner » ne doit pas aussi utiliser l'objet tenu en main.
        if (org.bukkit.Bukkit.getCurrentTick() - giveClicks.getOrDefault(gp.uuid(), -10) <= 2) {
            event.setCancelled(true);
            return;
        }
        // Les portes s'ouvrent toujours, même avec un objet de rôle en main.
        if (event.getClickedBlock() != null && (event.getClickedBlock().getBlockData() instanceof org.bukkit.block.data.type.Door
                || event.getClickedBlock().getBlockData() instanceof org.bukkit.block.data.type.Gate)) {
            return;
        }
        // Interrupteurs : clic droit sur un luminaire pour l'allumer ou l'éteindre
        if (event.getClickedBlock() != null && game.cfg().getBoolean("nuit.interrupteurs")
                && game.night().toggle(gp, game.night().lights().at(event.getClickedBlock()))) {
            event.setCancelled(true);
            return;
        }
        // Mur d'écrans du poste de sécurité : menu des caméras
        if (game.cameras().interact(gp, event.getClickedBlock())) {
            event.setCancelled(true);
            return;
        }
        // Bar, casino, énigmes
        org.bukkit.block.Block clicked = event.getClickedBlock();
        if (game.bar().interact(gp, clicked) || game.casino().interact(gp, clicked) || game.riddles().interact(gp, clicked)) {
            event.setCancelled(true);
            return;
        }
        if (game.powers().interactWorld(gp)) {
            event.setCancelled(true);
            return;
        }
        String item = Items.idOf(event.getItem());
        if (item != null) {
            event.setCancelled(true);
            game.powers().useItem(gp, item);
        }
    }

    /** Les tableaux ne se décrochent pas. */
    @EventHandler
    public void onPaintingBreak(org.bukkit.event.hanging.HangingBreakEvent event) {
        if (event.getEntity().getScoreboardTags().contains(fr.lorens.mafiamc.villa.VillaPaintings.TAG)) {
            event.setCancelled(true);
        }
    }

    /** Clic droit sur le Marchand : sa boutique. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onMerchant(PlayerInteractEntityEvent event) {
        if (!game.merchant().is(event.getRightClicked())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        GamePlayer gp = active(event.getPlayer());
        if (gp != null) {
            game.merchant().open(gp);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getRightClicked() instanceof org.bukkit.entity.Interaction hitbox) {
            GamePlayer gp = active(event.getPlayer());
            UUID body = game.corpses().victimOf(hitbox);
            if (body != null) {
                event.setCancelled(true);
                if (gp != null) {
                    game.discover(gp, body);
                }
                String held = Items.idOf(event.getPlayer().getInventory().getItemInMainHand());
                if (gp != null && Items.MASQUE.equals(held)) {
                    game.learnRole(gp, body);
                } else if (gp != null && Items.TROUSSE.equals(held)) {
                    game.autopsy(gp, body);
                } else if (gp != null && Items.MIROIR.equals(held)) {
                    game.mirror(gp, body);
                } else if (gp != null && Items.FIOLE.equals(held)) {
                    game.revive(gp, body);
                } else if (gp != null) {
                    game.searchBody(gp, body);
                }
                return;
            }
            if (game.finds().click(gp, hitbox)) {
                event.setCancelled(true);
                return;
            }
            if (game.vineyardRevolver().is(hitbox)) {
                event.setCancelled(true);
                if (gp != null) {
                    game.vineyardRevolver().pickUp(gp);
                }
                return;
            }
            if (gp != null && game.night().toggle(gp, game.night().lights().byEntity(hitbox))) {
                event.setCancelled(true);
            }
            return;
        }
        if (!(event.getRightClicked() instanceof Player target)) {
            return;
        }
        GamePlayer gp = active(event.getPlayer());
        GamePlayer victim = game.get(target);
        if (gp == null || victim == null) {
            return;
        }
        String item = Items.idOf(event.getPlayer().getInventory().getItemInMainHand());
        boolean weapon = Items.REVOLVER.equals(item) || Items.SILENCIEUX.equals(item);
        if (item == null || Items.PLAN.equals(item) || Items.LAMPE_TORCHE.equals(item)
                || (Items.giveable(item) && !weapon && game.finds().canTrade(gp, victim))) {
            event.setCancelled(true);
            giveClicks.put(gp.uuid(), org.bukkit.Bukkit.getCurrentTick());
            game.finds().openGoldMenu(gp, victim);
        } else {
            event.setCancelled(true);
            game.powers().useOnPlayer(gp, item, victim);
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ConfigMenu config) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory() && event.getWhoClicked() instanceof Player p) {
                config.click(p, event.getSlot(), event.getClick());
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopMenu shop) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                shop.click(event.getSlot());
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof MerchantConfigMenu merchantConfig) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory() && event.getWhoClicked() instanceof Player p) {
                merchantConfig.click(p, event.getSlot(), event.getClick());
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof GoldMenu gold) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                gold.click(event.getSlot());
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof fr.lorens.mafiamc.util.ClickMenu menu) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                menu.click(event.getSlot());
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof TargetMenu menu) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                menu.click(event.getSlot());
            }
            return;
        }
        if (event.getWhoClicked() instanceof Player p && game.running() && game.get(p) != null) {
            event.setCancelled(true); // les objets de rôle restent en place
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TargetMenu
                || event.getView().getTopInventory().getHolder() instanceof fr.lorens.mafiamc.util.ClickMenu
                || event.getView().getTopInventory().getHolder() instanceof ConfigMenu
                || event.getView().getTopInventory().getHolder() instanceof MerchantConfigMenu
                || event.getView().getTopInventory().getHolder() instanceof ShopMenu
                || (event.getWhoClicked() instanceof Player p && game.running() && game.get(p) != null)) {
            event.setCancelled(true);
        }
    }

    /** Pièces fermées à clé (cave, fumoir). */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()) {
            return;
        }
        GamePlayer gp = active(event.getPlayer());
        if (gp == null || game.cameras().watching(gp.uuid())) {
            return;
        }
        Room target = game.arena().roomAt(to);
        if (target == null || target == game.arena().roomAt(from) || game.canEnter(gp, target)) {
            return;
        }
        event.setTo(from);
        long now = System.currentTimeMillis();
        Long last = lockMessages.get(gp.uuid());
        if (last == null || now - last > 3000) {
            lockMessages.put(gp.uuid(), now);
            Msg.send(event.getPlayer(), "<gray>La porte de " + target.displayName() + " est fermée à clé.");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCarEnter(VehicleEnterEvent event) {
        if (game.car() == null || !event.getVehicle().equals(game.car()) || !(event.getEntered() instanceof Player p)) {
            return;
        }
        GamePlayer gp = active(p);
        if (gp == null) {
            event.setCancelled(true);
            return;
        }
        game.onCarEnter(gp);
        if (!gp.isAlive()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCarDamage(VehicleDamageEvent event) {
        if (game.car() != null && event.getVehicle().equals(game.car())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCarDestroy(VehicleDestroyEvent event) {
        if (game.car() != null && event.getVehicle().equals(game.car())) {
            event.setCancelled(true);
        }
    }

    /** Les fantômes ne parlent qu'entre eux. */
    @EventHandler
    public void onChat(AsyncChatEvent event) {
        if (!game.running()) {
            return;
        }
        GamePlayer sender = game.get(event.getPlayer());
        if (sender != null && game.merchant().awaitingRumor(sender)) {
            // Rumeur anonyme : le message ne s'affiche pas, il est relayé sans le nom.
            event.setCancelled(true);
            String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message());
            org.bukkit.Bukkit.getScheduler().runTask(game.plugin(), () -> game.merchant().spreadRumor(sender, text));
            return;
        }
        if (sender != null && sender.isAlive()) {
            if (game.secretChat().muted()) {
                event.setCancelled(true);
                String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message());
                org.bukkit.Bukkit.getScheduler().runTask(game.plugin(), () -> game.secretChat().say(sender, text));
            }
            return;
        }
        if (sender == null && !game.secretChat().muted()) {
            return;
        }
        event.viewers().removeIf(audience -> audience instanceof Player p
                && game.get(p) != null && game.get(p).isAlive());
    }

    /** Chat coupé : pas de messages privés non plus entre invités. */
    @EventHandler(ignoreCancelled = true)
    public void onPrivateMessage(org.bukkit.event.player.PlayerCommandPreprocessEvent event) {
        if (active(event.getPlayer()) == null || !game.secretChat().muted()) {
            return;
        }
        String command = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase(java.util.Locale.ROOT).replaceFirst("^minecraft:", "");
        if (java.util.Set.of("msg", "tell", "w", "me", "teammsg", "tm").contains(command)) {
            event.setCancelled(true);
            Msg.send(event.getPlayer(), "<gray>Le chat est coupé pendant la soirée : parle de vive voix.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        game.onQuit(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        game.onJoin(event.getPlayer());
    }
}
