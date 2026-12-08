package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Event « un revolver caché dans les vignes » : une arme (une balle) est posée au pied d'un cep tiré au hasard
 * autour de la cabane de vendange. Le premier qui la trouve la garde ; les autres savent seulement qu'elle a été prise.
 */
public class VineyardRevolver {

    /** Point facultatif de arena.yml, pour imposer la cachette. */
    public static final String POINT = "revolver-vignes";

    private final Game game;
    private Interaction hitbox;
    private ItemDisplay display;
    /** Où il est caché, jusqu'à ce que quelqu'un le trouve. */
    private Location spot;

    VineyardRevolver(Game game) {
        this.game = game;
    }

    /** Vrai s'il y a des vignes (ou un point réglé à la main) sur la carte. */
    boolean possible() {
        return game.arena().point(POINT) != null || game.arena().cuboid(Room.VIGNOBLE) != null;
    }

    /** Où est caché le revolver, ou null (pas encore caché, ou déjà trouvé). */
    public Location location() {
        return spot;
    }

    public boolean is(Entity entity) {
        return hitbox != null && hitbox.equals(entity);
    }

    /** L'event commence : on cache l'arme et on prévient tout le monde. */
    void hide() {
        clear();
        Location at = pickSpot();
        if (at == null) {
            return;
        }
        spot = at.clone();
        spawn(at);
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p != null) {
                p.showTitle(Title.title(Msg.mm("<gold>Un revolver dans les vignes"), Msg.mm("<gray>Le premier qui le trouve le garde")));
            }
        }
        game.playAll(Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.7f);
        game.broadcast("<gold>Un revolver est caché au pied d'un cep, dans les vignes du bas,</gold> autour de la cabane de vendange. "
                + "<gray>Une seule balle : le premier qui le trouve le garde. Il reste là jusqu'à la fin ; le Marchand vend un indice.");
        game.log().add(game.second(), "Un revolver est caché dans les vignes.");
    }

    /** Chaque seconde : tant que personne ne l'a trouvé, le revolver reste à sa place quoi qu'il arrive. */
    void secondTick() {
        if (spot != null && (hitbox == null || !hitbox.isValid() || display == null || !display.isValid())) {
            removeEntities();
            spawn(spot);
        }
    }

    private void spawn(Location at) {
        // Le chunk reste chargé (ticket) : sinon ces entités disparaîtraient quand personne n'est dans les vignes.
        at.getChunk().addPluginChunkTicket(game.plugin());
        hitbox = at.getWorld().spawn(at, Interaction.class, i -> {
            i.setInteractionWidth(1.2f);
            i.setInteractionHeight(0.8f);
            i.setResponsive(true);
            i.setPersistent(false);
        });
        display = at.getWorld().spawn(at.clone().add(0, 0.25, 0), ItemDisplay.class, d -> {
            d.setItemStack(Items.create(Items.REVOLVER));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            d.setPersistent(false);
        });
    }

    public void pickUp(GamePlayer gp) {
        Player p = gp.player();
        if (p == null || spot == null) {
            return;
        }
        clear();
        p.getInventory().addItem(Items.create(Items.REVOLVER));
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
        Msg.send(p, "<gold>Tu as trouvé le revolver !</gold> <gray>Une seule balle : clic droit sur un joueur proche et en vue.");
        game.broadcast("<dark_red>Quelqu'un a trouvé le revolver des vignes…");
        game.log().add(game.second(), gp.name() + " trouve le revolver des vignes.");
    }

    void clear() {
        if (spot != null) {
            spot.getChunk().removePluginChunkTicket(game.plugin());
            game.finds().keepChunks();
            spot = null;
        }
        removeEntities();
    }

    private void removeEntities() {
        if (hitbox != null) {
            hitbox.remove();
            hitbox = null;
        }
        if (display != null) {
            display.remove();
            display = null;
        }
    }

    /** Le point réglé à la main, sinon le pied d'un cep au hasard. */
    private Location pickSpot() {
        Location fixed = game.arena().point(POINT);
        if (fixed != null && fixed.getWorld() != null) {
            return fixed;
        }
        return vineSpot();
    }

    /** Le pied d'un cep au hasard autour de la cabane de vendange, sinon la cabane, sinon null. */
    Location vineSpot() {
        Cuboid shed = game.arena().cuboid(Room.VIGNOBLE);
        World w = shed == null ? null : Bukkit.getWorld(shed.world());
        if (w == null) {
            return null;
        }
        int radius = Math.max(5, game.t("revolver-vignes.rayon"));
        int y = shed.minY();
        List<Location> spots = new ArrayList<>();
        for (int x = shed.minX() - radius; x <= shed.maxX() + radius; x++) {
            for (int z = shed.minZ() - radius; z <= shed.maxZ() + radius; z++) {
                Block vine = w.getBlockAt(x, y, z);
                if (vine.getType() != Material.OAK_FENCE || vine.getRelative(BlockFace.DOWN).getType() != Material.COARSE_DIRT
                        || !vine.getRelative(BlockFace.UP).getType().name().endsWith("_LEAVES")) {
                    continue;
                }
                for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH}) {
                    Block foot = vine.getRelative(face);
                    if (foot.isPassable() && !foot.isLiquid() && foot.getRelative(BlockFace.UP).isPassable()
                            && foot.getRelative(BlockFace.DOWN).getType().isSolid()) {
                        spots.add(foot.getLocation().add(0.5, 0, 0.5));
                    }
                }
            }
        }
        return spots.isEmpty() ? shed.floorCenter(w) : spots.get(game.random().nextInt(spots.size()));
    }
}
