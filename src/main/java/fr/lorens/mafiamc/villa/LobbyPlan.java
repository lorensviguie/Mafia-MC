package fr.lorens.mafiamc.villa;

import java.util.ArrayList;
import java.util.List;

/**
 * Plan de la salle d'attente (« l'Antichambre ») : une salle à part, hors du domaine, où les invités
 * attendent le début de la soirée et reviennent après les révélations.
 * Coordonnées relatives : x vers l'est, z vers le sud, y = 0 au niveau du sol (les pieds sont à y = 1).
 *
 * <pre>
 *  z=0   [ MAFIA ]  [TRAÎTRES]   (titre)   [ POLICE ]  [NEUTRES ]   ← tableau des camps
 *  cheminée + fauteuils      grande table (38 couverts)          cave à vin
 *  salon (canapé)                                                 bar
 *  z=24                          porte  ← arrivée (tapis rouge)
 * </pre>
 */
public final class LobbyPlan {

    public static final int MAX_X = 34, MAX_Y = 9, MAX_Z = 24;
    private static final int CEIL = 8;
    private static final int MID = 17;
    /** Point d'arrivée : x, y, z, yaw (face au nord, vers la table et le tableau des camps). */
    public static final double[] SPAWN = {MID + 0.5, 1.1, 21.5, 180};

    /** Panneau à poser après les blocs : position, orientation, couleur MiniMessage du titre et 4 lignes. */
    public record SignSpec(int x, int y, int z, String facing, String color, String[] lines) {
    }

    private static final String WALL = "calcite";
    private static final String HANG = "lantern[hanging=true,waterlogged=false]";

    private final Voxels v = new Voxels(0, 0, 0, MAX_X, MAX_Y, MAX_Z);
    public final List<SignSpec> signs = new ArrayList<>();

    /**
     * @param police   nombre de joueurs à partir duquel la Police est ajoutée
     * @param neutres  nombre de joueurs à partir duquel un camp neutre est ajouté
     */
    public static LobbyPlan create(int police, int neutres) {
        LobbyPlan plan = new LobbyPlan();
        plan.build(police, neutres);
        return plan;
    }

    public Voxels voxels() {
        return v;
    }

    private void set(int x, int y, int z, String b) { v.set(x, y, z, b); }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String b) { v.fill(x1, y1, z1, x2, y2, z2, b); }

    private static String st(String mat, String facing) {
        return mat + "_stairs[facing=" + facing + ",half=bottom,shape=straight,waterlogged=false]";
    }

    private static String slab(String mat, boolean top) {
        return mat + "_slab[type=" + (top ? "top" : "bottom") + ",waterlogged=false]";
    }

    private void build(int police, int neutres) {
        shell();
        campBoard(police, neutres);
        table();
        fireplace();
        lounge();
        wineAndBar();
        entrance();
        lighting();
        v.connect();
    }

    /** Sol en damier de marbre, murs crème à colombages, plafond à poutres. */
    private void shell() {
        fill(0, 0, 0, MAX_X, 0, MAX_Z, "dark_oak_planks");
        for (int x = 1; x < MAX_X; x++) {
            for (int z = 1; z < MAX_Z; z++) {
                set(x, 0, z, (x + z) % 2 == 0 ? "smooth_quartz" : "polished_deepslate");
            }
        }
        v.walls(0, 1, 0, MAX_X, CEIL - 1, MAX_Z, WALL);
        fill(1, 1, 0, MAX_X - 1, 1, 0, "stripped_spruce_wood[axis=x]");
        fill(1, 1, MAX_Z, MAX_X - 1, 1, MAX_Z, "stripped_spruce_wood[axis=x]");
        fill(0, 1, 1, 0, 1, MAX_Z - 1, "stripped_spruce_wood[axis=z]");
        fill(MAX_X, 1, 1, MAX_X, 1, MAX_Z - 1, "stripped_spruce_wood[axis=z]");
        for (int x : new int[]{0, MID, MAX_X}) {
            fill(x, 1, 0, x, CEIL - 1, 0, "stripped_spruce_log[axis=y]");
        }
        for (int x : new int[]{0, 9, 25, MAX_X}) {
            fill(x, 1, MAX_Z, x, CEIL - 1, MAX_Z, "stripped_spruce_log[axis=y]");
        }
        fill(0, 1, 12, 0, CEIL - 1, 12, "stripped_spruce_log[axis=y]");
        fill(MAX_X, 1, 12, MAX_X, CEIL - 1, 12, "stripped_spruce_log[axis=y]");
        // Fenêtres (vitraux ambrés)
        fill(2, 2, MAX_Z, 7, 5, MAX_Z, "orange_stained_glass_pane");
        fill(27, 2, MAX_Z, 32, 5, MAX_Z, "orange_stained_glass_pane");
        fill(0, 2, 2, 0, 5, 7, "orange_stained_glass_pane");
        fill(0, 2, 17, 0, 5, 22, "orange_stained_glass_pane");
        fill(MAX_X, 6, 2, MAX_X, 6, 10, "orange_stained_glass_pane");
        fill(MAX_X, 6, 14, MAX_X, 6, 22, "orange_stained_glass_pane");
        // Plafond et toit
        fill(0, CEIL, 0, MAX_X, CEIL, MAX_Z, "dark_oak_planks");
        for (int x = 3; x < MAX_X; x += 4) {
            fill(x, CEIL, 1, x, CEIL, MAX_Z - 1, "stripped_dark_oak_log[axis=z]");
        }
        fill(0, CEIL + 1, 0, MAX_X, CEIL + 1, MAX_Z, "smooth_red_sandstone");
    }

    /** Le tableau des camps, au fond de la salle, face à l'arrivée. */
    private void campBoard(int police, int neutres) {
        String[][] camps = {
                {"gold_block", "gold", "MAFIA", "Protéger", "le Parrain", "jusqu'au départ",
                        "Le Parrain,", "sa Femme,", "le Garde…"},
                {"red_concrete", "red", "TRAÎTRES", "Tuer", "le Parrain", "sans se trahir",
                        "Le Neveu,", "le Garagiste,", "le Jardinier…"},
                {"blue_concrete", "blue", "POLICE", "Arrêter", "le Parrain", "dès " + police + " joueurs",
                        "L'Agent", "infiltré et", "l'Inspecteur"},
                {"light_gray_concrete", "gray", "NEUTRES", "Jouer pour", "soi-même", "dès " + neutres + " joueurs",
                        "Le Cambrioleur", "et le", "Paparazzi"}};
        int[] left = {3, 10, 21, 28};
        for (int i = 0; i < camps.length; i++) {
            int x = left[i];
            String[] c = camps[i];
            fill(x - 1, 6, 0, x + 4, 6, 0, "stripped_dark_oak_wood[axis=x]");
            fill(x, 2, 0, x + 3, 2, 0, "stripped_dark_oak_wood[axis=x]");
            fill(x, 3, 0, x + 3, 5, 0, c[0]);
            signs.add(new SignSpec(x + 1, 2, 1, "south", c[1], new String[]{c[2], c[3], c[4], c[5]}));
            signs.add(new SignSpec(x + 2, 2, 1, "south", c[1], new String[]{"Rôles", c[6], c[7], c[8]}));
            for (int bx = x; bx <= x + 3; bx++) {
                set(bx, 1, 3, st("dark_oak", "north"));
            }
        }
        signs.add(new SignSpec(MID, 4, 1, "south", "yellow",
                new String[]{"Les camps", "de la soirée", "", "Rôles : le livre"}));
    }

    /** La grande table du repas : 38 couverts, la place du Parrain en bout de table. */
    private void table() {
        int x1 = 8, x2 = 26, z1 = 11, z2 = 13;
        fill(x1, 1, z1, x2, 1, z2, slab("dark_oak", true));
        for (int x = x1; x <= x2; x++) {
            set(x, 1, z1 - 1, st("spruce", "north"));
            set(x, 1, z2 + 1, st("spruce", "south"));
        }
        set(x1 - 1, 1, 12, st("crimson", "west"));   // place du Parrain
        set(x2 + 1, 1, 12, st("spruce", "east"));
        for (int x = x1 + 1; x <= x2 - 1; x += 2) {
            set(x, 2, z1, "white_carpet");
            set(x, 2, z2, "white_carpet");
        }
        set(x1, 2, 12, "white_candle[candles=3,lit=true,waterlogged=false]");
        set(x2, 2, 12, "white_candle[candles=3,lit=true,waterlogged=false]");
        for (int x : new int[]{11, 23}) {
            set(x, 2, 12, "decorated_pot[facing=north,cracked=false,waterlogged=false]");
        }
        for (int x : new int[]{14, 20}) {
            set(x, 2, 12, "potted_red_tulip");
        }
        set(MID, 2, 12, "cake[bites=0]");
        set(MID - 1, 2, 12, "red_candle[candles=2,lit=true,waterlogged=false]");
        set(MID + 1, 2, 12, "red_candle[candles=2,lit=true,waterlogged=false]");
        fill(6, 1, 9, 28, 1, 9, "red_carpet");
        fill(6, 1, 15, 28, 1, 15, "red_carpet");
    }

    /** Cheminée sur le mur ouest, avec deux fauteuils. */
    private void fireplace() {
        fill(1, 1, 9, 1, CEIL - 1, 15, "bricks");
        set(1, 1, 12, "campfire[lit=true,signal_fire=false,facing=east,waterlogged=false]");
        set(1, 2, 12, "air");
        fill(2, 4, 9, 2, 4, 15, slab("spruce", true));
        set(2, 5, 9, "white_candle[candles=2,lit=true,waterlogged=false]");
        set(2, 5, 15, "white_candle[candles=2,lit=true,waterlogged=false]");
        set(2, 5, 12, "potted_flowering_azalea_bush");
        fill(2, 0, 11, 2, 0, 13, "polished_blackstone");
        set(4, 1, 10, st("crimson", "east"));
        set(4, 1, 14, st("crimson", "east"));
    }

    /** Petit salon dans le coin sud-ouest. */
    private void lounge() {
        fill(1, 1, 18, 7, 1, 22, "white_carpet");
        fill(2, 1, 19, 6, 1, 21, "red_carpet");
        fill(2, 1, 23, 6, 1, 23, st("dark_oak", "south"));
        set(1, 1, 23, "dark_oak_trapdoor[facing=west,half=bottom,open=true,powered=false,waterlogged=false]");
        set(7, 1, 23, "dark_oak_trapdoor[facing=east,half=bottom,open=true,powered=false,waterlogged=false]");
        set(4, 1, 20, "dark_oak_fence");
        set(4, 2, 20, "dark_oak_pressure_plate[powered=false]");
        set(1, 1, 17, "potted_azalea_bush");
        set(1, 1, 1, "potted_azalea_bush");
    }

    /** Cave à vin sur le mur est et bar dans le coin sud-est. */
    private void wineAndBar() {
        fill(MAX_X - 1, 1, 1, MAX_X - 1, 4, 10, "barrel[facing=west,open=false]");
        fill(MAX_X - 1, 1, 14, MAX_X - 1, 4, 16, "barrel[facing=west,open=false]");
        fill(MAX_X - 1, 5, 1, MAX_X - 1, 5, 10, slab("spruce", false));
        fill(MAX_X - 1, 5, 14, MAX_X - 1, 5, 16, slab("spruce", false));
        // Bar
        fill(30, 1, 18, 30, 1, 22, "stripped_dark_oak_wood[axis=z]");
        fill(30, 2, 18, 30, 2, 22, slab("dark_oak", false));
        set(30, 2, 20, "brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]");
        set(30, 2, 18, "potted_fern");
        fill(MAX_X - 1, 1, 18, MAX_X - 1, 3, 22, "barrel[facing=west,open=false]");
        for (int z : new int[]{18, 20, 22}) {
            set(29, 1, z, "dark_oak_fence");
        }
    }

    /** Porte d'entrée (décor), tapis rouge et panneau d'accueil. */
    private void entrance() {
        set(MID, 1, MAX_Z, "iron_door[facing=north,half=lower,hinge=left,open=false,powered=false]");
        set(MID, 2, MAX_Z, "iron_door[facing=north,half=upper,hinge=left,open=false,powered=false]");
        fill(MID - 1, 1, MAX_Z, MID - 1, 3, MAX_Z, "stripped_spruce_log[axis=y]");
        fill(MID + 1, 1, MAX_Z, MID + 1, 3, MAX_Z, "stripped_spruce_log[axis=y]");
        set(MID, 3, MAX_Z, "stripped_spruce_log[axis=x]");
        fill(MID - 1, 1, 16, MID + 1, 1, MAX_Z - 1, "red_carpet");
        set(MID, 1, 16, "yellow_carpet");
        signs.add(new SignSpec(MID, 5, MAX_Z - 1, "north", "gold",
                new String[]{"Bienvenue", "au Repas", "de la Mafia", ""}));
        set(MID - 3, 1, MAX_Z - 1, "potted_red_tulip");
        set(MID + 3, 1, MAX_Z - 1, "potted_red_tulip");
    }

    private void lighting() {
        for (int x = 5; x < MAX_X; x += 6) {
            for (int z : new int[]{5, 19}) {
                set(x, CEIL - 1, z, HANG);
            }
        }
        // Lustres au-dessus de la table
        for (int x : new int[]{11, MID, 23}) {
            set(x, CEIL - 1, 12, "chain[axis=y,waterlogged=false]");
            set(x, CEIL - 2, 12, HANG);
        }
        set(3, CEIL - 1, 12, HANG);
    }
}
