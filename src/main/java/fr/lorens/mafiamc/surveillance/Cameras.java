package fr.lorens.mafiamc.surveillance;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Caméras de sécurité, consultables par tous au poste de sécurité de l'entrée.
 * <ul>
 *   <li>clic droit sur le mur d'écrans : menu des caméras ;</li>
 *   <li>on voit par l'œil de la caméra (mode spectateur accroché à un repère invisible) pendant quelques secondes,
 *       et on revient à son siège en s'accroupissant ;</li>
 *   <li>chaque caméra balaye lentement de gauche à droite : ce qui sort du champ est un angle mort, et la plupart
 *       des pièces (étages, cave, fumoir, cuisine, bar, salle à manger, vignes, passages) n'en ont aucune ;</li>
 *   <li>pendant la coupure de courant du Neveu, les écrans sont noirs ;</li>
 *   <li>pendant qu'on regarde, un mannequin à notre tête reste assis devant les écrans.</li>
 * </ul>
 */
public class Cameras implements Listener {

    /** Une caméra : point de arena.yml (position de l'œil + orientation au repos), nom affiché, inclinaison. */
    public record Spot(String point, String name, float pitch, Material icon) {
    }

    public static final List<Spot> SPOTS = List.of(
            new Spot("camera-portail", "Portail et route", 20f, Material.IRON_BARS),
            new Spot("camera-parking", "Parking", 18f, Material.MINECART),
            new Spot("camera-escalier", "Grand escalier", 28f, Material.STONE_BRICK_STAIRS),
            new Spot("camera-hall", "Hall d'entrée", 40f, Material.CHISELED_QUARTZ_BLOCK),
            new Spot("camera-terrasse", "Terrasse et piscine", 30f, Material.WATER_BUCKET),
            new Spot("camera-jardin", "Jardin du pavillon", 22f, Material.OAK_SAPLING),
            new Spot("camera-chai", "Chai à barriques", 15f, Material.BARREL));

    private static final String TAG = "mafia-camera";
    private static final Set<Material> SCREENS = Set.of(Material.LIME_STAINED_GLASS, Material.LIGHT_BLUE_STAINED_GLASS,
            Material.CYAN_STAINED_GLASS, Material.BLACK_CONCRETE);

    /** Objets qui s'utilisent sur un joueur, donc aussi sur le mannequin d'un joueur qui regarde une caméra. */
    private static final Set<String> ON_PLAYER = Set.of(Items.PISTOLET, Items.REVOLVER, Items.DERNIERE_BALLE,
            Items.CLES_FERRARI, Items.ROSE);

    private final Game game;
    /** Repère invisible par caméra (l'œil), créé à la demande. */
    private final Map<String, ArmorStand> eyes = new HashMap<>();
    private final Map<UUID, Session> sessions = new LinkedHashMap<>();
    private BukkitTask sweepTask;
    private long ticks;

    private static final class Session {
        Spot spot;
        int until;
        /** Le client voit bien par l'œil de la caméra (sinon on attend qu'il connaisse le repère). */
        boolean attached;
        int waited;
        final Location back;
        final ArmorStand body;

        Session(Spot spot, int until, Location back, ArmorStand body) {
            this.spot = spot;
            this.until = until;
            this.back = back;
            this.body = body;
        }
    }

    public Cameras(Game game) {
        this.game = game;
        Bukkit.getPluginManager().registerEvents(this, game.plugin());
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = game.cfg().getConfigurationSection("cameras");
        return s != null ? s : game.cfg().createSection("cameras");
    }

    public boolean enabled() {
        return cfg().getBoolean("active", true);
    }

    /** Vrai si ce joueur regarde une caméra en ce moment. */
    public boolean watching(UUID uuid) {
        return sessions.containsKey(uuid);
    }

    /** Le siège devant les écrans de ce joueur s'il regarde une caméra, sinon null. */
    public Location seat(UUID uuid) {
        Session s = sessions.get(uuid);
        return s == null ? null : s.back;
    }

    /** Les caméras installées sur la carte (celles dont le point existe dans arena.yml). */
    public List<Spot> installed() {
        List<Spot> list = new ArrayList<>();
        for (Spot s : SPOTS) {
            Location at = game.arena().point(s.point());
            if (at != null && at.getWorld() != null) {
                list.add(s);
            }
        }
        return list;
    }

    // ------------------------------------------------------------------
    // Début et fin de partie
    // ------------------------------------------------------------------

    public void start() {
        stop();
        ticks = 0;
        sweepTask = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::sweep, 2L, 2L);
    }

    public void stop() {
        for (UUID uuid : new ArrayList<>(sessions.keySet())) {
            leave(uuid, null);
        }
        if (sweepTask != null) {
            sweepTask.cancel();
            sweepTask = null;
        }
        for (ArmorStand eye : eyes.values()) {
            eye.remove();
        }
        eyes.clear();
    }

    // ------------------------------------------------------------------
    // Écrans
    // ------------------------------------------------------------------

    /** Clic droit sur un bloc : si c'est le mur d'écrans du poste de sécurité, ouvre le menu des caméras. */
    public boolean interact(GamePlayer gp, Block clicked) {
        if (!enabled() || clicked == null || !SCREENS.contains(clicked.getType()) || !nearScreens(clicked.getLocation())) {
            return false;
        }
        Player p = gp.player();
        if (game.blackout()) {
            Msg.send(p, "<dark_gray>Les écrans sont noirs : il n'y a plus de courant.");
            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.5f, 1.4f);
            return true;
        }
        List<Spot> spots = installed();
        if (spots.isEmpty()) {
            Msg.send(p, "<gray>Aucune caméra n'est branchée. <dark_gray>(Reconstruis la villa avec /mafia admin villa.)");
            return true;
        }
        p.openInventory(new CameraMenu(this, gp, spots).getInventory());
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.8f);
        return true;
    }

    private boolean nearScreens(Location at) {
        Location screens = game.arena().point("ecrans");
        if (screens != null && screens.getWorld() == at.getWorld() && screens.distanceSquared(at) <= 25) {
            return true;
        }
        Cuboid room = game.arena().cuboid(Room.SECURITE);
        return room != null && room.contains(at);
    }

    // ------------------------------------------------------------------
    // Regarder une caméra
    // ------------------------------------------------------------------

    void watch(GamePlayer gp, Spot spot) {
        Player p = gp.player();
        if (p == null || !gp.isAlive() || !game.running()) {
            return;
        }
        p.closeInventory();
        if (game.blackout()) {
            Msg.send(p, "<dark_gray>Les écrans viennent de s'éteindre.");
            return;
        }
        ArmorStand eye = eye(spot);
        if (eye == null) {
            Msg.send(p, "<gray>Cette caméra ne répond pas.");
            return;
        }
        int duration = Math.max(3, cfg().getInt("duree", 15));
        Session s = sessions.get(gp.uuid());
        if (s == null) {
            Location back = p.getLocation().clone();
            s = new Session(spot, game.second() + duration, back, spawnBody(p, back));
            sessions.put(gp.uuid(), s);
        } else {
            s.spot = spot;
            s.until = game.second() + duration;
            s.attached = false;
            s.waited = 0;
        }
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(eye.getLocation());
        // On ne s'accroche au repère que quand le client le connaît (voir attachWaiting) : trop tôt, il ignore
        // l'ordre et le joueur se retrouve en spectateur libre.
        game.night().refresh(gp);
        p.showTitle(net.kyori.adventure.title.Title.title(Msg.mm("<gray>" + spot.name()),
                Msg.mm("<dark_gray>Accroupis-toi pour revenir"),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO,
                        java.time.Duration.ofMillis(1500), java.time.Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.2f);
    }

    private static void attach(Player p, Entity eye) {
        if (p.isOnline() && eye.isValid() && p.getGameMode() == GameMode.SPECTATOR && p.getSpectatorTarget() != eye) {
            p.setSpectatorTarget(eye);
        }
    }

    /** Accroche à leur caméra les joueurs dont le client vient de recevoir le repère. */
    private void attachWaiting() {
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) {
            Session s = e.getValue();
            Player p = Bukkit.getPlayer(e.getKey());
            ArmorStand eye = eyes.get(s.spot.point());
            if (s.attached || p == null || eye == null || !eye.isValid()) {
                continue;
            }
            s.waited += 2;
            if (s.waited >= 4 && (eye.getTrackedBy().contains(p) || s.waited >= 60)) {
                s.attached = true;
                attach(p, eye);
            }
        }
    }

    /** Le repère invisible d'une caméra (un porte-armure marqueur : la vue est à l'endroit exact du point). */
    private ArmorStand eye(Spot spot) {
        ArmorStand eye = eyes.get(spot.point());
        if (eye != null && eye.isValid()) {
            return eye;
        }
        Location at = game.arena().point(spot.point());
        if (at == null || at.getWorld() == null) {
            return null;
        }
        Location loc = at.clone();
        loc.setPitch(spot.pitch());
        eye = at.getWorld().spawn(loc, ArmorStand.class, a -> {
            a.setMarker(true);
            a.setInvisible(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setSilent(true);
            a.setPersistent(false);
            a.addScoreboardTag(TAG);
        });
        eyes.put(spot.point(), eye);
        return eye;
    }

    /** Mannequin qui garde la place du joueur devant les écrans. */
    private ArmorStand spawnBody(Player p, Location at) {
        return at.getWorld().spawn(at, ArmorStand.class, a -> {
            a.setArms(true);
            a.setBasePlate(false);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setPersistent(false);
            a.setSilent(true);
            a.addScoreboardTag(TAG);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta skull = (SkullMeta) head.getItemMeta();
            skull.setOwningPlayer(p);
            head.setItemMeta(skull);
            a.getEquipment().setHelmet(head);
            a.getEquipment().setChestplate(suit(Material.LEATHER_CHESTPLATE));
            a.getEquipment().setLeggings(suit(Material.LEATHER_LEGGINGS));
            a.getEquipment().setBoots(suit(Material.LEATHER_BOOTS));
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                for (ArmorStand.LockType lock : ArmorStand.LockType.values()) {
                    try {
                        a.addEquipmentLock(slot, lock);
                    } catch (IllegalArgumentException ignored) {
                        // emplacement inexistant pour un porte-armure (corps d'animal…)
                    }
                }
            }
        });
    }

    private static ItemStack suit(Material material) {
        ItemStack item = new ItemStack(material);
        if (item.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(0x1B1B1F));
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Fait revenir le joueur à son siège devant les écrans (fin du temps, coupure, mort, fin de partie…). */
    public void leave(UUID uuid, String why) {
        Session s = sessions.remove(uuid);
        if (s == null) {
            return;
        }
        s.body.remove();
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) {
            return;
        }
        if (p.getSpectatorTarget() != null) {
            p.setSpectatorTarget(null);
        }
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(s.back);
        GamePlayer gp = game.get(uuid);
        if (gp != null && game.running()) {
            game.night().refresh(gp); // la vue de nuit revient tout de suite
        }
        if (why != null) {
            p.sendActionBar(Msg.mm("<gray>" + why));
        }
    }

    // ------------------------------------------------------------------
    // Une fois par seconde, et balayage des caméras
    // ------------------------------------------------------------------

    public void secondTick() {
        if (sessions.isEmpty()) {
            return;
        }
        boolean blackout = game.blackout();
        for (Map.Entry<UUID, Session> e : new ArrayList<>(sessions.entrySet())) {
            UUID uuid = e.getKey();
            Session s = e.getValue();
            GamePlayer gp = game.get(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || gp == null || !gp.isAlive() || p.getGameMode() != GameMode.SPECTATOR) {
                leave(uuid, null);
            } else if (blackout) {
                leave(uuid, "Coupure de courant : les écrans s'éteignent.");
            } else if (game.second() >= s.until) {
                leave(uuid, "Fin de l'enregistrement. Clic droit sur les écrans pour une autre caméra.");
            } else {
                ArmorStand eye = eyes.get(s.spot.point());
                if (eye == null || !eye.isValid()) {
                    leave(uuid, "La caméra a perdu le signal.");
                } else {
                    if (s.attached) {
                        attach(p, eye);
                    }
                    p.sendActionBar(Msg.mm("<red>● REC</red> <gray>" + s.spot.name() + " • "
                            + (s.until - game.second()) + " s • accroupis-toi pour revenir"));
                }
            }
        }
    }

    /** Chaque caméra tourne lentement d'un côté puis de l'autre : ce qui sort du champ n'est pas filmé. */
    private void sweep() {
        ticks += 2;
        attachWaiting();
        double amplitude = cfg().getDouble("balayage", 35);
        double period = Math.max(2, cfg().getDouble("periode", 12)) * 20;
        for (Map.Entry<String, ArmorStand> e : eyes.entrySet()) {
            ArmorStand eye = e.getValue();
            Location rest = game.arena().point(e.getKey());
            if (!eye.isValid() || rest == null) {
                continue;
            }
            // Décalage par caméra, pour qu'elles ne tournent pas toutes ensemble
            double phase = (e.getKey().hashCode() & 0xff) / 255.0 * Math.PI * 2;
            float yaw = (float) (rest.getYaw() + amplitude * Math.sin(ticks / period * Math.PI * 2 + phase));
            eye.setRotation(yaw, eye.getLocation().getPitch());
        }
    }

    // ------------------------------------------------------------------
    // Événements
    // ------------------------------------------------------------------

    /** S'accroupir pendant qu'on regarde : retour aux écrans. */
    @EventHandler
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Session s = sessions.get(uuid);
        if (s == null || event.getSpectatorTarget() != eyes.get(s.spot.point())) {
            return;
        }
        Bukkit.getScheduler().runTask(game.plugin(), () -> leave(uuid, null));
    }

    /** Pas de téléportation libre du mode spectateur pendant qu'on regarde une caméra. */
    @EventHandler(ignoreCancelled = true)
    public void onSpectatorTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && watching(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof CameraMenu menu)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            Spot spot = menu.spotAt(event.getSlot());
            if (spot != null) {
                // Pas pendant le clic : fermer un menu et changer de mode ici peut désynchroniser le client.
                Bukkit.getScheduler().runTask(game.plugin(), () -> watch(menu.viewer(), spot));
            }
        }
    }

    /** Clic droit avec un objet de rôle sur le mannequin : c'est le joueur assis là qui est visé. */
    @EventHandler
    public void onHitBody(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getRightClicked().getScoreboardTags().contains(TAG)) {
            return;
        }
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) {
            if (!e.getValue().body.equals(event.getRightClicked())) {
                continue;
            }
            event.setCancelled(true);
            Player p = event.getPlayer();
            GamePlayer gp = game.get(p);
            GamePlayer target = game.get(e.getKey());
            String item = Items.idOf(p.getInventory().getItemInMainHand());
            if (gp == null || !gp.isAlive() || target == null || item == null || !ON_PLAYER.contains(item) || !game.running()) {
                return;
            }
            leave(e.getKey(), "Quelqu'un est derrière toi !");
            game.powers().useOnPlayer(gp, item, target);
            return;
        }
    }

    @EventHandler
    public void onManipulate(PlayerArmorStandManipulateEvent event) {
        if (event.getRightClicked().getScoreboardTags().contains(TAG)) {
            event.setCancelled(true);
        }
    }
}
