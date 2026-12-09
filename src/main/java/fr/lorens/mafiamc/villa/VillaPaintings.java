package fr.lorens.mafiamc.villa;

import fr.lorens.mafiamc.arena.Arena;
import org.bukkit.Art;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Painting;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Les vrais tableaux du domaine, accrochés le temps d'une partie sur leurs panneaux de bois. Jamais deux soirées pareilles. */
public final class VillaPaintings {

    public static final String TAG = "mafia-tableau";
    private static final String[] ARTS = {"bouquet", "cavebird", "cotan", "fern", "owlemons", "sunflowers", "tides", "endboss"};

    private final List<Painting> hung = new ArrayList<>();

    public void hang(JavaPlugin plugin, Arena arena) {
        clear();
        Location origin = new VillaBuilder(plugin, arena).originFromArena();
        if (origin == null) {
            return;
        }
        List<Art> arts = new ArrayList<>();
        for (String id : ARTS) {
            Art art = Registry.ART.get(NamespacedKey.minecraft(id));
            if (art != null && art.getBlockWidth() == 3 && art.getBlockHeight() == 3) {
                arts.add(art);
            }
        }
        if (arts.isEmpty()) {
            return;
        }
        Collections.shuffle(arts);
        int i = 0;
        for (VillaStyle.Painting p : VillaPlan.create().paintings) {
            Location at = origin.clone().add(p.x(), p.y(), p.z());
            BlockFace face = BlockFace.valueOf(p.facing().toUpperCase(java.util.Locale.ROOT));
            Block wall = at.getBlock().getRelative(face.getOppositeFace());
            if (wall.getType() != Material.STRIPPED_DARK_OAK_WOOD) {
                continue; // une autre carte, ou une villa pas encore réparée
            }
            at.getChunk().addPluginChunkTicket(plugin);
            Art art = arts.get(i++ % arts.size());
            hung.add(at.getWorld().spawn(at, Painting.class, e -> {
                e.setFacingDirection(face, true);
                e.setArt(art, true);
                e.setPersistent(false);
                e.addScoreboardTag(TAG);
            }));
        }
    }

    public void clear() {
        hung.forEach(Painting::remove);
        hung.clear();
    }
}
