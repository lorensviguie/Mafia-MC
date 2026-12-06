package fr.lorens.mafiamc.villa;

import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.pack.Models;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Petits objets 3D du resource pack posés sur les tables de la villa : assiettes, verres, bouteilles,
 * cendriers, jetons de poker, liasses de billets… Ce sont des entités d'affichage (pas de collision).
 * Coordonnées dans le repère de {@link VillaPlan} ; y = hauteur du dessus de la table.
 */
public final class VillaDecor {

    public static final String TAG = "mafia-decor";

    /** Un objet : modèle, position (centre, dessus de la surface), orientation en degrés. */
    public record Piece(String model, double x, double y, double z, float yaw) {
    }

    private VillaDecor() {
    }

    public static List<Piece> pieces() {
        List<Piece> l = new ArrayList<>();
        int mid = VillaPlan.MID, top = VillaPlan.TOP;

        // --- Salle à manger : table de 18 couverts (x16..23 z68..70, dessus à y=MID+2) ---
        double table = mid + 2;
        for (int x : new int[]{16, 17, 18, 21, 22, 23}) {
            l.add(new Piece(Models.PLATE_PASTA, x + 0.5, table, 68.45, 0));
            l.add(new Piece(Models.PLATE_PASTA, x + 0.5, table, 70.55, 0));
            l.add(new Piece(Models.WINE_GLASS, x + 0.85, table, 68.85, 0));
            l.add(new Piece(Models.WINE_GLASS, x + 0.15, table, 70.15, 0));
        }
        l.add(new Piece(Models.WINE_BOTTLE, 17.0, table, 69.5, 20));
        l.add(new Piece(Models.WINE_BOTTLE, 22.0, table, 69.5, -35));
        l.add(new Piece(Models.CANDELABRA, 18.5, table, 69.5, 90));
        l.add(new Piece(Models.GRAPES, 21.4, table, 69.5, 0));
        l.add(new Piece(Models.CANDELABRA, 23.5, table, 69.5, 90));

        // --- Bar : comptoir en quartz (dessus à y=MID+2,5) et tables-tonneaux ---
        double bar = mid + 2.5;
        l.add(new Piece(Models.WINE_BOTTLE, 17.5, bar, 79.5, 10));
        l.add(new Piece(Models.WINE_BOTTLE, 20.3, bar, 79.4, -15));
        l.add(new Piece(Models.WINE_BOTTLE, 15.5, bar, 83.3, 40));
        l.add(new Piece(Models.WINE_GLASS, 19.5, bar, 79.6, 0));
        l.add(new Piece(Models.WINE_GLASS, 20.8, bar, 79.6, 0));
        l.add(new Piece(Models.WINE_GLASS, 15.5, bar, 80.5, 0));
        l.add(new Piece(Models.WINE_GLASS, 15.6, bar, 82.4, 0));
        l.add(new Piece(Models.WINE_GLASS, 15.5, bar, 85.4, 0));
        l.add(new Piece(Models.ASHTRAY, 16.6, bar, 79.5, 30));
        for (int[] t : new int[][]{{20, 85}, {24, 85}, {24, 80}}) {
            l.add(new Piece(Models.WINE_GLASS, t[0] + 0.8, mid + 2, t[1] + 0.25, 0));
            l.add(new Piece(Models.WINE_GLASS, t[0] + 0.2, mid + 2, t[1] + 0.8, 0));
        }

        // --- Cuisine : plan de travail en quartz (dessus à y=MID+2,5) ---
        l.add(new Piece(Models.PLATE_PASTA, 32.5, bar, 66.5, 0));
        l.add(new Piece(Models.PLATE_PASTA, 34.5, bar, 66.5, 0));
        l.add(new Piece(Models.PLATE_PASTA, 35.5, bar, 67.5, 0));
        l.add(new Piece(Models.WINE_BOTTLE, 32.5, bar, 67.5, 0));
        l.add(new Piece(Models.GRAPES, 34.5, bar, 67.5, 0));

        // --- Belvédère du bar : table en épicéa (x31..35 z83, dessus à y=MID+2) ---
        l.add(new Piece(Models.WINE_BOTTLE, 33.0, mid + 2, 83.5, 0));
        l.add(new Piece(Models.WINE_GLASS, 31.5, mid + 2, 83.3, 0));
        l.add(new Piece(Models.WINE_GLASS, 32.2, mid + 2, 83.7, 0));
        l.add(new Piece(Models.WINE_GLASS, 34.5, mid + 2, 83.3, 0));
        l.add(new Piece(Models.GRAPES, 35.4, mid + 2, 83.5, 0));

        // --- Salon : table de jeu au tapis vert (x54..56 z32..34) ---
        double carpet = top + 2.0625;
        l.add(new Piece(Models.POKER, 55.5, carpet, 33.5, 15));
        l.add(new Piece(Models.CASH, 54.5, carpet, 32.5, 70));
        l.add(new Piece(Models.ASHTRAY, 56.5, carpet, 34.5, 0));
        l.add(new Piece(Models.WINE_GLASS, 54.5, carpet, 34.4, 0));
        l.add(new Piece(Models.WINE_GLASS, 56.5, carpet, 32.6, 0));

        // --- Billard : guéridon (91, 15) ---
        l.add(new Piece(Models.ASHTRAY, 91.5, top + 2.0625, 15.5, 45));

        // --- Bureau du Parrain (étage) : bureau x72..76 z16, dessus à y=TOP+9 ---
        double desk = top + 9;
        l.add(new Piece(Models.PHONE, 73.5, desk, 16.5, 180));
        l.add(new Piece(Models.REVOLVER, 75.5, desk, 16.6, 200));

        // --- Salle secrète : liasses sur les tonneaux du registre ---
        l.add(new Piece(Models.CASH, 63.5, top + 10, 17.5, 90));
        // --- Chambre du Parrain : guéridon (83, 18) ---
        l.add(new Piece(Models.CASH, 83.5, top + 9.0625, 18.5, 0));

        // --- Cave : table de dégustation (x68..70 z16, dessus à y=TOP-5) ---
        double cellar = top - 5;
        l.add(new Piece(Models.WINE_BOTTLE, 68.3, cellar, 16.4, 0));
        l.add(new Piece(Models.WINE_GLASS, 68.75, cellar, 16.75, 0));
        l.add(new Piece(Models.WINE_BOTTLE, 70.6, cellar, 16.6, 30));
        l.add(new Piece(Models.WINE_GLASS, 70.2, cellar, 16.25, 0));

        // --- Fumoir de la casona : table de cartes (x13..15 z122..123, tapis à y=2) ---
        double cards = 2.0625;
        l.add(new Piece(Models.CASH, 13.5, cards, 122.5, 10));
        l.add(new Piece(Models.POKER, 14.5, cards, 122.5, 0));
        l.add(new Piece(Models.ASHTRAY, 15.5, cards, 122.5, 0));
        l.add(new Piece(Models.CIGAR_BOX, 13.5, cards, 123.5, 0));
        l.add(new Piece(Models.WINE_GLASS, 14.5, cards, 123.5, 0));
        l.add(new Piece(Models.WINE_BOTTLE, 15.5, cards, 123.5, 0));
        // Porche de la casona : guéridon (11, 131)
        l.add(new Piece(Models.ASHTRAY, 11.5, 2.0625, 131.5, 0));
        return l;
    }

    /**
     * Pose le décor (en retirant l'ancien) pour une villa dont le coin du plan est à {@code origin}.
     * @return le nombre d'objets posés, ou -1 si le resource pack n'est pas actif
     */
    public static int place(World world, int ox, int oy, int oz) {
        if (!Glyphs.enabled()) {
            return -1;
        }
        remove(world, ox, oy, oz);
        int count = 0;
        for (Piece p : pieces()) {
            // Le modèle commence à y=0 px, soit 0,5 bloc sous le centre de l'entité
            Location at = new Location(world, ox + p.x(), oy + p.y() + 0.5, oz + p.z());
            world.spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(Models.item(Material.PAPER, p.model()));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setTransformation(new Transformation(new Vector3f(),
                        new Quaternionf().rotateY((float) Math.toRadians(-p.yaw())),
                        new Vector3f(1f, 1f, 1f), new Quaternionf()));
                d.addScoreboardTag(TAG);
            });
            count++;
        }
        return count;
    }

    public static void remove(World world, int ox, int oy, int oz) {
        BoundingBox box = new BoundingBox(ox + VillaPlan.MIN_X, oy + VillaPlan.MIN_Y, oz + VillaPlan.MIN_Z,
                ox + VillaPlan.MAX_X + 1, oy + VillaPlan.MAX_Y + 1, oz + VillaPlan.MAX_Z + 1);
        for (Entity e : world.getNearbyEntities(box, e -> e.getScoreboardTags().contains(TAG))) {
            e.remove();
        }
    }
}
