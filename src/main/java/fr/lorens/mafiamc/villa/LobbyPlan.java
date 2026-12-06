package fr.lorens.mafiamc.villa;

import java.util.ArrayList;
import java.util.List;

/**
 * Plan de la salle d'attente (« l'Antichambre ») : une petite salle à part où les invités
 * attendent le début de la soirée et reviennent après les révélations.
 * Coordonnées relatives : x vers l'est, z vers le sud, y = 0 au niveau du sol (les pieds sont à y = 1).
 *
 * <pre>
 *  z=0   [ MAFIA ]  [TRAÎTRES]  (titre)  [ POLICE ]  [NEUTRES ]   ← tableau des camps (panneaux)
 *        cheminée          longue table (30 couverts)          cave à vin + comptoir
 *  z=16                       porte  ← arrivée (tapis rouge)
 * </pre>
 */
public final class LobbyPlan {

    public static final int MAX_X = 22, MAX_Y = 7, MAX_Z = 16;
    /** Point d'arrivée : x, y, z, yaw (face au nord, vers la table et le tableau des camps). */
    public static final double[] SPAWN = {11.5, 1.1, 13.5, 180};

    /** Panneau à poser après les blocs : position, orientation, couleur MiniMessage du texte et 4 lignes. */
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
        wineCorner();
        entrance();
        lighting();
        v.connect();
    }

    /** Sol en damier de marbre, murs crème à colombages, plafond à poutres. */
    private void shell() {
        // Sol
        fill(0, 0, 0, MAX_X, 0, MAX_Z, "dark_oak_planks");
        for (int x = 1; x < MAX_X; x++) {
            for (int z = 1; z < MAX_Z; z++) {
                set(x, 0, z, (x + z) % 2 == 0 ? "smooth_quartz" : "polished_deepslate");
            }
        }
        // Murs
        v.walls(0, 1, 0, MAX_X, 5, MAX_Z, WALL);
        fill(1, 1, 0, MAX_X - 1, 1, 0, "stripped_spruce_wood[axis=x]");
        fill(1, 1, MAX_Z, MAX_X - 1, 1, MAX_Z, "stripped_spruce_wood[axis=x]");
        fill(0, 1, 1, 0, 1, MAX_Z - 1, "stripped_spruce_wood[axis=z]");
        fill(MAX_X, 1, 1, MAX_X, 1, MAX_Z - 1, "stripped_spruce_wood[axis=z]");
        for (int x : new int[]{0, 11, MAX_X}) {
            fill(x, 1, 0, x, 5, 0, "stripped_spruce_log[axis=y]");
        }
        for (int x : new int[]{0, 6, 16, MAX_X}) {
            fill(x, 1, MAX_Z, x, 5, MAX_Z, "stripped_spruce_log[axis=y]");
        }
        for (int z : new int[]{8}) {
            fill(MAX_X, 1, z, MAX_X, 5, z, "stripped_spruce_log[axis=y]");
        }
        // Fenêtres (vitraux ambrés)
        for (int[] w : new int[][]{{2, 4}, {18, 20}}) {
            fill(w[0], 2, MAX_Z, w[1], 4, MAX_Z, "orange_stained_glass_pane");
        }
        fill(0, 2, 2, 0, 4, 4, "orange_stained_glass_pane");
        fill(0, 2, 12, 0, 4, 14, "orange_stained_glass_pane");
        // Plafond et toit
        fill(0, 6, 0, MAX_X, 6, MAX_Z, "dark_oak_planks");
        for (int x = 3; x < MAX_X; x += 4) {
            fill(x, 6, 1, x, 6, MAX_Z - 1, "stripped_dark_oak_log[axis=z]");
        }
        fill(0, 7, 0, MAX_X, 7, MAX_Z, "smooth_red_sandstone");
    }

    /** Le tableau des camps, au fond de la salle, face à l'arrivée. */
    private void campBoard(int police, int neutres) {
        String[][] camps = {
                {"gold_block", "gold", "MAFIA", "Protéger", "le Parrain", "jusqu'au départ"},
                {"red_concrete", "red", "TRAÎTRES", "Tuer", "le Parrain", "sans se trahir"},
                {"blue_concrete", "blue", "POLICE", "Arrêter", "le Parrain", "dès " + police + " joueurs"},
                {"light_gray_concrete", "gray", "NEUTRES", "Jouer pour", "soi-même", "dès " + neutres + " joueurs"}};
        int[] left = {2, 7, 13, 18};
        for (int i = 0; i < camps.length; i++) {
            int x = left[i];
            fill(x - 1, 5, 0, x + 3, 5, 0, "stripped_dark_oak_wood[axis=x]");
            fill(x, 2, 0, x + 2, 2, 0, "stripped_dark_oak_wood[axis=x]");
            fill(x, 3, 0, x + 2, 4, 0, camps[i][0]);
            signs.add(new SignSpec(x + 1, 2, 1, "south", camps[i][1],
                    new String[]{camps[i][2], camps[i][3], camps[i][4], camps[i][5]}));
        }
        signs.add(new SignSpec(11, 3, 1, "south", "yellow",
                new String[]{"Les camps", "de la soirée", "", "Rôles : livre"}));
        // Banquettes sous le tableau
        for (int x : new int[]{2, 3, 4, 7, 8, 9, 13, 14, 15, 18, 19, 20}) {
            set(x, 1, 2, st("dark_oak", "north"));
        }
    }

    /** La grande table du repas : 30 couverts, la place du Parrain en bout de table. */
    private void table() {
        fill(5, 1, 7, 17, 1, 9, slab("dark_oak", true));
        for (int x = 5; x <= 17; x++) {
            set(x, 1, 6, st("spruce", "north"));
            set(x, 1, 10, st("spruce", "south"));
        }
        set(4, 1, 8, st("crimson", "west"));   // place du Parrain
        set(18, 1, 8, st("spruce", "east"));
        // Couverts et décor
        for (int x = 6; x <= 16; x += 2) {
            set(x, 2, 7, "white_carpet");
            set(x, 2, 9, "white_carpet");
        }
        set(5, 2, 8, "white_candle[candles=3,lit=true,waterlogged=false]");
        set(17, 2, 8, "white_candle[candles=3,lit=true,waterlogged=false]");
        set(8, 2, 8, "decorated_pot[facing=north,cracked=false,waterlogged=false]");
        set(14, 2, 8, "decorated_pot[facing=north,cracked=false,waterlogged=false]");
        set(11, 2, 8, "cake[bites=0]");
        set(10, 2, 8, "red_candle[candles=2,lit=true,waterlogged=false]");
        set(12, 2, 8, "red_candle[candles=2,lit=true,waterlogged=false]");
        // Tapis sous la table
        fill(3, 1, 5, 19, 1, 5, "red_carpet");
        fill(3, 1, 11, 19, 1, 11, "red_carpet");
    }

    /** Cheminée sur le mur ouest. */
    private void fireplace() {
        fill(1, 1, 6, 1, 5, 10, "bricks");
        set(1, 1, 8, "campfire[lit=true,signal_fire=false,facing=east,waterlogged=false]");
        set(1, 2, 8, "air");
        set(1, 1, 7, "bricks");
        set(1, 1, 9, "bricks");
        fill(2, 3, 6, 2, 3, 10, slab("spruce", true));
        set(2, 4, 6, "white_candle[candles=2,lit=true,waterlogged=false]");
        set(2, 4, 10, "white_candle[candles=2,lit=true,waterlogged=false]");
        set(2, 4, 8, "potted_flowering_azalea_bush");
        fill(2, 0, 7, 2, 0, 9, "polished_blackstone");
    }

    /** Cave à vin et petit comptoir dans le coin est. */
    private void wineCorner() {
        fill(MAX_X - 1, 1, 1, MAX_X - 1, 3, 6, "barrel[facing=west,open=false]");
        fill(MAX_X - 1, 1, 10, MAX_X - 1, 3, 15, "barrel[facing=west,open=false]");
        fill(MAX_X - 1, 4, 1, MAX_X - 1, 4, 6, slab("spruce", false));
        fill(MAX_X - 1, 4, 10, MAX_X - 1, 4, 15, slab("spruce", false));
        // Comptoir
        fill(19, 1, 12, 19, 1, 14, "stripped_dark_oak_wood[axis=z]");
        fill(19, 2, 12, 19, 2, 14, slab("dark_oak", false));
        set(19, 2, 13, "brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]");
        set(19, 2, 12, "potted_fern");
    }

    /** Porte d'entrée (décor), tapis rouge et panneau d'accueil. */
    private void entrance() {
        set(11, 1, MAX_Z, "iron_door[facing=north,half=lower,hinge=left,open=false,powered=false]");
        set(11, 2, MAX_Z, "iron_door[facing=north,half=upper,hinge=left,open=false,powered=false]");
        fill(10, 1, MAX_Z, 10, 3, MAX_Z, "stripped_spruce_log[axis=y]");
        fill(12, 1, MAX_Z, 12, 3, MAX_Z, "stripped_spruce_log[axis=y]");
        set(11, 3, MAX_Z, "stripped_spruce_log[axis=x]");
        fill(10, 1, 12, 12, 1, MAX_Z - 1, "red_carpet");
        set(11, 1, 12, "yellow_carpet");
        signs.add(new SignSpec(11, 4, MAX_Z - 1, "north", "gold",
                new String[]{"Bienvenue", "au Repas", "de la Mafia", ""}));
        set(1, 1, 15, "potted_azalea_bush");
        set(1, 1, 1, "potted_azalea_bush");
        set(9, 1, 15, "potted_red_tulip");
        set(13, 1, 15, "potted_red_tulip");
    }

    private void lighting() {
        for (int x : new int[]{5, 11, 17}) {
            for (int z : new int[]{4, 13}) {
                set(x, 5, z, HANG);
            }
        }
        // Lustres au-dessus de la table
        for (int x : new int[]{8, 14}) {
            set(x, 5, 8, "chain[axis=y,waterlogged=false]");
            set(x, 4, 8, HANG);
        }
    }
}
