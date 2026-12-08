package fr.lorens.mafiamc.villa;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Plan du domaine « Finca Don Vittorio » : un domaine viticole à flanc de colline, au pied des Andes.
 * Coordonnées relatives : x vers l'est, z vers le sud, y = 0 au niveau du bas du domaine.
 * Le portail est au sud (en bas de la colline), la villa au nord (en haut).
 *
 * <pre>
 *  HAUT   (sol y=16, z 1..43)   villa (hall, salon, salle de bain, salon de musique, billard ; étage :
 *                               bibliothèque, salle secrète, bureau, chambre ; cave dessous),
 *                               terrasse (asado, piscine, bar de la piscine, grotte), tour, poste de garde
 *  pente  (z 44..57)            jardins en terrasses, escalier ouest, grand escalier
 *  MILIEU (sol y=8, z 58..97)   pavillon de dégustation (salle à manger, cuisine, bar, belvédère), bodega
 *                               (production, garage = quai de chargement, accueil, chai), silo, vigne haute
 *  pente  (z 98..114)           vignes en terrasses, deux escaliers
 *  BAS    (sol y=0, z 115..159) portail, poste de sécurité (écrans), parking, casona (fumoir),
 *                               vigne basse avec la cabane de vendange, miradors
 * </pre>
 * Sous la villa, à l'ouest de la cave : la prison (4 cellules).
 * Passages secrets : bibliothèque ↔ bureau (salle secrète du registre), cave de la villa ↔ garage de la bodega
 * (tunnel des contrebandiers), fumoir de la casona ↔ grotte de la terrasse (long tunnel sous la colline).
 */
public final class VillaPlan {

    public static final int MIN_X = 0, MAX_X = 179;
    public static final int MIN_Y = -8, MAX_Y = 64;
    public static final int MIN_Z = -40, MAX_Z = 159;

    static final int TOP = 16, MID = 8, LOW = 0;

    /** Pièce : x1, y1, z1, x2, y2, z2 (bornes incluses, y = hauteur des pieds). */
    public final Map<String, int[]> rooms = new LinkedHashMap<>();
    /** Point : x, y, z, yaw. */
    public final Map<String, double[]> points = new LinkedHashMap<>();
    public final Map<String, PassageSpec> passages = new LinkedHashMap<>();
    /** Cachettes possibles des lampes torches : x, y, z (hauteur des pieds), une par coin du domaine. */
    public final List<double[]> lamps = new ArrayList<>();

    /** Une plante ou un ornement ajouté à la fin du plan. */
    public record Extra(int x, int y, int z) {
    }

    public final List<Extra> extras = new ArrayList<>();

    public record PassageSpec(int[] zone, double[] doorA, double[] doorB, double[] insideA, double[] insideB) {
    }

    private static final String HANG = "lantern[hanging=true]";
    private static final String STAND = "lantern[hanging=false]";
    private static final String VILLA = "calcite";
    private static final String TRIM = "stripped_spruce_log";
    private static final String ROOF = "smooth_red_sandstone";
    private static final String COPPER = "waxed_weathered_cut_copper";

    private final Voxels v = new Voxels(MIN_X, MIN_Y, MIN_Z, MAX_X, MAX_Y, MAX_Z);
    private final Random random = new Random(1987);
    private final int[] ground = new int[(MAX_X - MIN_X + 1) * (MAX_Z - MIN_Z + 1)];

    /** Pied de chaque olivier (x, y, z) et coins de chaque tableau, pour {@link VillaStyle}. */
    final List<int[]> olives = new ArrayList<>();
    final List<int[]> frames = new ArrayList<>();
    /** Vrais tableaux à accrocher pendant la partie. */
    final List<VillaStyle.Painting> paintings = new ArrayList<>();

    public static VillaPlan create() {
        return create(true);
    }

    /** @param styled avec l'habillage de {@link VillaStyle} ; sans, c'est le domaine tel qu'il était construit avant. */
    static VillaPlan create(boolean styled) {
        VillaPlan plan = new VillaPlan();
        plan.build(styled);
        return plan;
    }

    /** Zones retouchées par /mafia admin villa reparer (sans reconstruire le domaine) : escaliers du hall, de la cave et de la bodega. */
    public static final int[][] REPAIRS = {
            {66, TOP + 1, 25, 69, TOP + 13, 35},
            {76, TOP - 7, 27, 80, TOP + 13, 35},
            {63, MID + 1, 57, 77, MID + 3, 57},
            {20, MID + 1, 56, 26, MID + 3, 60},
            {38, MID + 1, 96, 42, MID + 3, 96},
            {26, MID + 1, 64, 26, MID + 4, 69},     // porte cuisine ↔ salle à manger
            {81, TOP, 13, 94, TOP + 6, 26},         // casino
            {94, 1, 44, 99, 5, 50},                 // salle de l'énigme des contrebandiers
            {5, -5, 78, 10, -1, 84},                // grotte des cristaux
    };

    public Voxels voxels() {
        return v;
    }

    private void build(boolean styled) {
        VillaStyle style = new VillaStyle(this);
        terrain();
        mountains();
        stairways();
        estateWall();
        lowerLevel();
        middleLevel();
        upperLevel();
        tunnels();
        layout();
        if (styled) {
            style.structure();
        }
        lighting();
        embellish();
        if (styled) {
            style.garden();
            paintings.addAll(style.paintings());
        }
        v.connect();
    }

    // ==================================================================
    // Outils
    // ==================================================================

    private void set(int x, int y, int z, String b) { v.set(x, y, z, b); }

    private String get(int x, int y, int z) { return v.get(x, y, z); }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String b) { v.fill(x1, y1, z1, x2, y2, z2, b); }

    private void air(int x1, int y1, int z1, int x2, int y2, int z2) { v.fill(x1, y1, z1, x2, y2, z2, "air"); }

    private static String st(String mat, String facing) {
        return mat + "_stairs[facing=" + facing + ",half=bottom,shape=straight,waterlogged=false]";
    }

    private static String stTop(String mat, String facing) {
        return mat + "_stairs[facing=" + facing + ",half=top,shape=straight,waterlogged=false]";
    }

    private static String slab(String mat, boolean top) {
        return mat + "_slab[type=" + (top ? "top" : "bottom") + ",waterlogged=false]";
    }

    private static String log(String mat, char axis) {
        return mat + "[axis=" + axis + "]";
    }

    private static String opposite(String f) {
        return switch (f) {
            case "north" -> "south";
            case "south" -> "north";
            case "east" -> "west";
            default -> "east";
        };
    }

    private void door(int x, int y, int z, String mat, String facing, String hinge) {
        set(x, y, z, mat + "_door[facing=" + facing + ",half=lower,hinge=" + hinge + ",open=false,powered=false]");
        set(x, y + 1, z, mat + "_door[facing=" + facing + ",half=upper,hinge=" + hinge + ",open=false,powered=false]");
    }

    private void doubleDoor(int x, int y, int z, String mat, String facing) {
        boolean alongX = facing.equals("north") || facing.equals("south");
        door(x, y, z, mat, facing, "left");
        if (alongX) {
            door(x + 1, y, z, mat, facing, "right");
        } else {
            door(x, y, z + 1, mat, facing, "right");
        }
    }

    private void lights(int x1, int z1, int x2, int z2, int y, int step) {
        for (int x = x1 + step / 2; x <= x2; x += step) {
            for (int z = z1 + step / 2; z <= z2; z += step) {
                if (get(x, y, z).equals("air") && !get(x, y + 1, z).equals("air")) {
                    set(x, y, z, HANG);
                }
            }
        }
    }

    private void chandelier(int x, int z, int top, int bottom) {
        fill(x, bottom + 1, z, x, top, z, "chain[axis=y]");
        set(x, bottom, z, HANG);
        if (top - bottom >= 3) {
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                set(x + d[0], bottom + 1, z + d[1], "white_candle[candles=3,lit=true]");
            }
            set(x, bottom + 1, z, "iron_block");
        }
    }

    private void lampPost(int x, int y, int z) {
        fill(x, y, z, x, y + 1, z, "dark_oak_fence");
        set(x, y + 2, z, STAND);
    }

    /** Caméra de surveillance accrochée à un mur (décor) : elle regarde vers {@code facing}. */
    private void camera(int x, int y, int z, String facing) {
        set(x, y, z, "observer[facing=" + opposite(facing) + ",powered=false]");
        set(x, y + 1, z, slab("polished_blackstone", false));
    }

    private void potted(int x, int y, int z) {
        String[] pots = {"potted_fern", "potted_azalea_bush", "potted_flowering_azalea_bush", "potted_red_tulip",
                "potted_cactus", "potted_oak_sapling", "potted_allium"};
        set(x, y, z, pots[random.nextInt(pots.length)]);
    }

    /** Tapis avec une bordure. */
    private void rug(int x1, int z1, int x2, int z2, int y, String inner, String border) {
        fill(x1, y, z1, x2, y, z2, border + "_carpet");
        if (x2 - x1 >= 2 && z2 - z1 >= 2) {
            fill(x1 + 1, y, z1 + 1, x2 - 1, y, z2 - 1, inner + "_carpet");
        }
    }

    /** Tableau en blocs, cadre en bois sombre (sur un mur ou contre lui). */
    private void painting(int x1, int y1, int z1, int x2, int y2, int z2) {
        String[][] themes = {
                {"light_blue_terracotta", "white_terracotta", "green_terracotta", "lime_terracotta"},
                {"orange_terracotta", "yellow_terracotta", "red_terracotta", "brown_terracotta"},
                {"blue_terracotta", "cyan_terracotta", "white_terracotta", "black_terracotta"},
                {"purple_terracotta", "magenta_terracotta", "pink_terracotta", "white_terracotta"}};
        frames.add(new int[]{x1, y1, z1, x2, y2, z2});
        String[] t = themes[random.nextInt(themes.length)];
        for (int y = y1; y <= y2; y++) {
            for (int z = z1; z <= z2; z++) {
                for (int x = x1; x <= x2; x++) {
                    boolean edge = y == y1 || y == y2 || (x1 == x2 ? (z == z1 || z == z2) : (x == x1 || x == x2));
                    set(x, y, z, edge ? "stripped_dark_oak_wood[axis=y]" : t[random.nextInt(t.length)]);
                }
            }
        }
    }

    /** Table (dalles hautes) avec chaises autour. */
    private void table(int x1, int z1, int x2, int z2, int y, String wood, boolean chairs) {
        fill(x1, y, z1, x2, y, z2, slab(wood, true));
        if (!chairs) {
            return;
        }
        if (x2 - x1 >= z2 - z1) {
            for (int x = x1; x <= x2; x += 2) {
                set(x, y, z1 - 1, st(wood, "north"));
                set(x, y, z2 + 1, st(wood, "south"));
            }
            set(x1 - 1, y, (z1 + z2) / 2, st(wood, "west"));
            set(x2 + 1, y, (z1 + z2) / 2, st(wood, "east"));
        } else {
            for (int z = z1; z <= z2; z += 2) {
                set(x1 - 1, y, z, st(wood, "west"));
                set(x2 + 1, y, z, st(wood, "east"));
            }
        }
    }

    /** Canapé, dossier du côté {@code back}, accoudoirs en trappes. */
    private void sofa(int x1, int z1, int x2, int z2, int y, String back) {
        fill(x1, y, z1, x2, y, z2, st("dark_oak", back));
        if (back.equals("north") || back.equals("south")) {
            set(x1 - 1, y, z1, "dark_oak_trapdoor[facing=west,half=bottom,open=true]");
            set(x2 + 1, y, z1, "dark_oak_trapdoor[facing=east,half=bottom,open=true]");
        } else {
            set(x1, y, z1 - 1, "dark_oak_trapdoor[facing=north,half=bottom,open=true]");
            set(x1, y, z2 + 1, "dark_oak_trapdoor[facing=south,half=bottom,open=true]");
        }
    }

    private void smallTable(int x, int y, int z) {
        set(x, y, z, "dark_oak_fence");
        set(x, y + 1, z, "dark_oak_pressure_plate");
    }

    /** Mur à bouteilles : tonneaux et casiers. */
    private void wineWall(int x1, int y1, int z1, int x2, int y2, int z2, String facing) {
        for (int y = y1; y <= y2; y++) {
            for (int z = z1; z <= z2; z++) {
                for (int x = x1; x <= x2; x++) {
                    set(x, y, z, random.nextInt(5) == 0 ? "chiseled_bookshelf[facing=" + facing + "]" : "barrel[facing=" + facing + ",open=false]");
                }
            }
        }
    }

    /** Cheminée de 5 de large adossée à un mur, ouverte vers {@code facing}. */
    private void fireplace(int x, int y, int z, String facing) {
        boolean alongX = facing.equals("north") || facing.equals("south");
        int dx = alongX ? 1 : 0, dz = alongX ? 0 : 1;
        for (int i = -2; i <= 2; i++) {
            fill(x + dx * i, y, z + dz * i, x + dx * i, y + 3, z + dz * i, "bricks");
        }
        for (int i = -1; i <= 1; i++) {
            air(x + dx * i, y, z + dz * i, x + dx * i, y + 1, z + dz * i);
        }
        set(x, y, z, "campfire[lit=true,facing=" + facing + ",signal_fire=false,waterlogged=false]");
        for (int i = -2; i <= 2; i++) {
            set(x + dx * i, y + 2, z + dz * i, "polished_blackstone_bricks");
        }
        set(x - dx * 2, y + 4, z - dz * 2, "candle[candles=2,lit=true]");
        set(x + dx * 2, y + 4, z + dz * 2, "decorated_pot");
    }

    /** Toit à quatre pans. */
    private void hipRoof(int x1, int z1, int x2, int z2, int y, String stairs, String full) {
        for (int k = 0; ; k++) {
            int ax = x1 + k, bx = x2 - k, az = z1 + k, bz = z2 - k, yy = y + k;
            if (bx < ax || bz < az) {
                break;
            }
            if (bx - ax <= 1 || bz - az <= 1) {
                fill(ax, yy, az, bx, yy, bz, full);
                break;
            }
            for (int x = ax; x <= bx; x++) {
                set(x, yy, az, st(stairs, "south"));
                set(x, yy, bz, st(stairs, "north"));
            }
            for (int z = az; z <= bz; z++) {
                set(ax, yy, z, st(stairs, "east"));
                set(bx, yy, z, st(stairs, "west"));
            }
            set(ax, yy, az, full);
            set(bx, yy, az, full);
            set(ax, yy, bz, full);
            set(bx, yy, bz, full);
        }
    }

    /** Toit à deux pans ; les pignons sont remplis avec {@code gable}. */
    private void gableRoof(int x1, int z1, int x2, int z2, int y, String stairs, String full, boolean ridgeAlongX, String gable) {
        for (int k = 0; ; k++) {
            int yy = y + k;
            if (ridgeAlongX) {
                int az = z1 + k, bz = z2 - k;
                if (bz < az) {
                    break;
                }
                if (bz - az <= 1) {
                    fill(x1, yy, az, x2, yy, bz, full);
                    break;
                }
                fill(x1, yy, az, x2, yy, az, st(stairs, "south"));
                fill(x1, yy, bz, x2, yy, bz, st(stairs, "north"));
                fill(x1 + 1, yy, az + 1, x1 + 1, yy, bz - 1, gable);
                fill(x2 - 1, yy, az + 1, x2 - 1, yy, bz - 1, gable);
            } else {
                int ax = x1 + k, bx = x2 - k;
                if (bx < ax) {
                    break;
                }
                if (bx - ax <= 1) {
                    fill(ax, yy, z1, bx, yy, z2, full);
                    break;
                }
                fill(ax, yy, z1, ax, yy, z2, st(stairs, "east"));
                fill(bx, yy, z1, bx, yy, z2, st(stairs, "west"));
                fill(ax + 1, yy, z1 + 1, bx - 1, yy, z1 + 1, gable);
                fill(ax + 1, yy, z2 - 1, bx - 1, yy, z2 - 1, gable);
            }
        }
    }

    /** Boîte : sol, murs, plafond, intérieur vidé. */
    private void shell(int x1, int z1, int x2, int z2, int floor, int ceil, String wall, String floorMat, String ceilMat) {
        air(x1, floor + 1, z1, x2, ceil, z2);
        fill(x1, floor, z1, x2, floor, z2, floorMat);
        v.walls(x1, floor + 1, z1, x2, ceil - 1, z2, wall);
        fill(x1, ceil, z1, x2, ceil, z2, ceilMat);
    }

    /** Fenêtres de 2 de large tous les {@code step} blocs dans un mur. */
    private void windows(int x1, int z1, int x2, int z2, int y1, int y2, int step, String glass) {
        boolean alongX = z1 == z2;
        int a = alongX ? x1 : z1, b = alongX ? x2 : z2;
        for (int t = a + 2; t <= b - 2; t++) {
            int m = (t - a - 2) % step;
            if (m == 0 || m == 1) {
                if (alongX) {
                    fill(t, y1, z1, t, y2, z1, glass);
                } else {
                    fill(x1, y1, t, x1, y2, t, glass);
                }
            }
        }
    }

    /** Volets ouverts de part et d'autre des fenêtres d'un mur extérieur. */
    private void shutters(int x1, int z1, int x2, int z2, int y, String outside) {
        boolean alongX = z1 == z2;
        int a = alongX ? x1 : z1, b = alongX ? x2 : z2;
        int ox = outside.equals("east") ? 1 : outside.equals("west") ? -1 : 0;
        int oz = outside.equals("south") ? 1 : outside.equals("north") ? -1 : 0;
        String shutter = "spruce_trapdoor[facing=" + outside + ",half=bottom,open=true]";
        for (int t = a; t <= b; t++) {
            int wx = alongX ? t : x1, wz = alongX ? z1 : t;
            if (!get(wx, y, wz).contains("pane")) {
                continue;
            }
            for (int s : new int[]{-1, 1}) {
                int nx = alongX ? t + s : x1, nz = alongX ? z1 : t + s;
                if (!get(nx, y, nz).contains("pane") && get(nx + ox, y, nz + oz).equals("air") && get(nx + ox, y + 1, nz + oz).equals("air")) {
                    fill(nx + ox, y, nz + oz, nx + ox, y + 1, nz + oz, shutter);
                }
            }
        }
    }

    private void cypress(int x, int y, int z, int h) {
        set(x, y, z, log("spruce_log", 'y'));
        fill(x, y + 1, z, x, y + h, z, "spruce_leaves[persistent=true]");
        for (int yy = y + 2; yy <= y + h - 2; yy++) {
            set(x + 1, yy, z, "spruce_leaves[persistent=true]");
            set(x - 1, yy, z, "spruce_leaves[persistent=true]");
            set(x, yy, z + 1, "spruce_leaves[persistent=true]");
            set(x, yy, z - 1, "spruce_leaves[persistent=true]");
        }
    }

    private void olive(int x, int y, int z) {
        olives.add(new int[]{x, y, z});
        fill(x, y, z, x, y + 2, z, log("oak_log", 'y'));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int yy = y + 2; yy <= y + 3; yy++) {
                    int d = Math.abs(dx) + Math.abs(dz);
                    if (d <= (yy == y + 2 ? 3 : 2) && random.nextInt(6) > 0 && get(x + dx, yy, z + dz).equals("air")) {
                        set(x + dx, yy, z + dz, random.nextBoolean() ? "azalea_leaves[persistent=true]" : "oak_leaves[persistent=true]");
                    }
                }
            }
        }
        set(x, y + 4, z, "azalea_leaves[persistent=true]");
    }

    /** Voiture en blocs (décor), alignée selon z. */
    private void blockCar(int x, int y, int z, String color) {
        fill(x, y, z, x + 2, y, z + 6, color + "_concrete");
        fill(x, y + 1, z + 2, x + 2, y + 1, z + 4, "black_stained_glass");
        fill(x, y + 1, z, x + 2, y + 1, z + 1, slab("smooth_stone", false));
        fill(x, y + 1, z + 5, x + 2, y + 1, z + 6, slab("smooth_stone", false));
        for (int[] w : new int[][]{{-1, 1}, {3, 1}, {-1, 5}, {3, 5}}) {
            set(x + w[0], y, z + w[1], "coal_block");
        }
    }

    // ==================================================================
    // Terrain en terrasses
    // ==================================================================

    private int gIndex(int x, int z) {
        return (z - MIN_Z) * (MAX_X - MIN_X + 1) + (x - MIN_X);
    }

    int groundAt(int x, int z) {
        if (x < MIN_X || x > MAX_X || z < MIN_Z || z > MAX_Z) {
            return 0;
        }
        return ground[gIndex(x, z)];
    }

    /** Début de la pente haute (le haut est au nord). Droit au niveau des escaliers. */
    static int a1(int x) {
        if (x >= 18 && x <= 25) {
            x = 21;
        } else if (x >= 68 && x <= 77) {
            x = 72;
        }
        return 44 + (int) Math.round(1.5 + 1.5 * Math.sin(x / 9.0));
    }

    /** Début de la pente basse. */
    static int a2(int x) {
        if (x >= 36 && x <= 44) {
            x = 40;
        } else if (x >= 138 && x <= 145) {
            x = 141;
        }
        return 98 + (int) Math.round(1.5 + 1.5 * Math.sin(x / 11.0));
    }

    static int profile(int x, int z) {
        int a1 = a1(x), b1 = a1 + 10, a2 = a2(x), b2 = a2 + 14;
        if (z < a1) {
            return TOP;
        }
        if (z < b1) {
            return TOP - 2 * (int) Math.floor((z - a1) * 4.0 / (b1 - a1));
        }
        if (z < a2) {
            return MID;
        }
        if (z < b2) {
            return MID - 2 * (int) Math.floor((z - a2) * 4.0 / (b2 - a2));
        }
        return LOW;
    }

    private void column(int x, int z, int h) {
        ground[gIndex(x, z)] = h;
        fill(x, MIN_Y, z, x, h - 4, z, "stone");
        fill(x, h - 3, z, x, h - 1, z, "dirt");
        set(x, h, z, "grass_block[snowy=false]");
        air(x, h + 1, z, x, MAX_Y, z);
    }

    private void terrain() {
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                column(x, z, profile(x, z));
            }
        }
        // Murets de pierre sèche sur les ressauts
        String[] stones = {"cobblestone", "mossy_cobblestone", "stone", "cobblestone", "andesite"};
        for (int x = MIN_X + 1; x < MAX_X; x++) {
            for (int z = 0; z < MAX_Z; z++) {
                int h = groundAt(x, z);
                int lower = Math.min(Math.min(groundAt(x, z + 1), groundAt(x, z - 1)), Math.min(groundAt(x + 1, z), groundAt(x - 1, z)));
                for (int y = lower + 1; y < h; y++) {
                    set(x, y, z, stones[random.nextInt(stones.length)]);
                }
            }
        }
    }

    /** Remet le sol à plat sur une zone. */
    private void flatten(int x1, int z1, int x2, int z2, int h) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                column(x, z, h);
            }
        }
    }

    private void path(int x1, int z1, int x2, int z2, String mat) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                set(x, groundAt(x, z), z, mat);
            }
        }
    }

    private void mountains() {
        int[][] peaks = {{15, -26, 28, 20}, {48, -32, 40, 26}, {85, -24, 30, 20}, {120, -34, 44, 28}, {160, -26, 32, 22}, {178, -14, 18, 12}};
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= -3; z++) {
                double h = 0;
                for (int[] p : peaks) {
                    double d = Math.hypot(x - p[0], z - p[1]);
                    h = Math.max(h, p[2] * (1 - d / p[3]));
                }
                int top = TOP + (int) Math.round(h + Math.sin(x * 0.7) * 0.8 + Math.cos(z * 0.9) * 0.8);
                if (top <= TOP) {
                    continue;
                }
                top = Math.min(top, MAX_Y);
                int rel = top - TOP;
                for (int y = TOP + 1; y <= top; y++) {
                    set(x, y, z, ((x * 7 + y * 3 + z * 5) % 11 == 0) ? "andesite" : "stone");
                }
                int n = Math.floorMod(x * 31 + z * 17, 7);
                String cap;
                if (rel >= 26) {
                    cap = "snow_block";
                    fill(x, top - 2, z, x, top - 1, z, "snow_block");
                } else if (rel >= 16) {
                    cap = n < 4 ? "stone" : n < 6 ? "andesite" : "coarse_dirt";
                } else if (rel >= 8) {
                    cap = n < 4 ? "grass_block[snowy=false]" : n < 6 ? "coarse_dirt" : "stone";
                } else {
                    cap = "grass_block[snowy=false]";
                }
                set(x, top, z, cap);
            }
        }
    }

    /** Escalier de pierre qui descend vers le sud sur la largeur x1..x2, du niveau hTop au niveau hLow. */
    private void stairway(int x1, int x2, int zTop, int hTop, int hLow) {
        int len = hTop - hLow;
        for (int i = -1; i <= 18; i++) {
            int z = zTop + i;
            boolean onSlope = false;
            for (int x = x1 - 1; x <= x2 + 1; x++) {
                onSlope |= profile(x, z) != hLow;
            }
            if (i > len + 1 && !onSlope) {
                break;
            }
            // Niveau du sol sous la marche, et niveau où l'on a les pieds
            int base = i <= 0 ? hTop : Math.max(hLow, hTop - i);
            int stand = i <= 0 ? hTop : (i <= len ? hTop - i + 1 : hLow);
            for (int x = x1; x <= x2; x++) {
                column(x, z, base);
                if (i >= 1 && i <= len) {
                    set(x, base + 1, z, st("stone_brick", "north"));
                    set(x, base, z, "stone_bricks");
                    ground[gIndex(x, z)] = base + 1;
                } else {
                    set(x, base, z, "stone_bricks");
                }
            }
            for (int x : new int[]{x1 - 1, x2 + 1}) {
                int th = groundAt(x, z);
                int top = Math.max(stand, th);
                fill(x, Math.min(stand, th) - 1, z, x, top, z, "stone_bricks");
                air(x, top + 1, z, x, top + 4, z);
                set(x, top + 1, z, "stone_brick_wall");
                if (i % 4 == 0) {
                    set(x, top + 2, z, STAND);
                }
                ground[gIndex(x, z)] = top;
            }
        }
    }

    private void stairways() {
        // Haut ↔ milieu
        stairway(20, 23, a1(21) - 1, TOP, MID);
        stairway(70, 75, a1(72) - 1, TOP, MID);
        // Milieu ↔ bas
        stairway(38, 42, a2(40) - 1, MID, LOW);
        stairway(140, 143, a2(141) - 1, MID, LOW);
    }

    private void estateWall() {
        for (int z = 0; z <= MAX_Z; z++) {
            wallColumn(0, z);
            wallColumn(MAX_X, z);
        }
        for (int x = 0; x <= MAX_X; x++) {
            wallColumn(x, 0);
            wallColumn(x, MAX_Z);
        }
        // Portail
        air(36, 1, MAX_Z, 43, 5, MAX_Z);
        fill(36, 1, MAX_Z, 43, 3, MAX_Z, "iron_bars");
        fill(35, 1, MAX_Z, 35, 5, MAX_Z, "stone_bricks");
        fill(44, 1, MAX_Z, 44, 5, MAX_Z, "stone_bricks");
        set(35, 6, MAX_Z, STAND);
        set(44, 6, MAX_Z, STAND);
    }

    private void wallColumn(int x, int z) {
        int h = groundAt(x, z);
        int maxAround = Math.max(Math.max(groundAt(x + 1, z), groundAt(x - 1, z)), Math.max(groundAt(x, z + 1), groundAt(x, z - 1)));
        int top = Math.max(h, maxAround) + 3;
        for (int y = h + 1; y <= top; y++) {
            int r = random.nextInt(10);
            set(x, y, z, r == 0 ? "mossy_stone_bricks" : r == 1 ? "cracked_stone_bricks" : "stone_bricks");
        }
        set(x, top + 1, z, slab("stone_brick", false));
    }

    // ==================================================================
    // BAS : entrée, poste de sécurité, parking, casona, vigne basse
    // ==================================================================

    private void lowerLevel() {
        lowerVineyard();
        // Route du portail jusqu'à l'escalier ouest
        path(37, a2(40) + 10, 42, MAX_Z - 1, "gravel");
        for (int z = 118; z <= 156; z += 8) {
            lampPost(36, 1, z);
            lampPost(43, 1, z + 4);
        }
        securityPost();
        parking();
        casona();
        watchTower(164, 1, 120);
        watchTower(166, 1, 146);
        // Barrière levée de l'entrée
        set(43, 1, 152, "red_concrete");
        for (int y = 2; y <= 5; y++) {
            set(43, y, 152, y % 2 == 0 ? "white_concrete" : "red_concrete");
        }
        set(43, 6, 152, "redstone_lamp[lit=false]");
    }

    private void securityPost() {
        // Poste de sécurité x46..55 z145..154
        shell(45, 144, 56, 155, 0, 5, "polished_andesite", "gray_concrete", "smooth_stone");
        fill(44, 5, 143, 57, 5, 156, slab("smooth_stone", true));
        windows(45, 144, 45, 155, 2, 3, 3, "glass_pane");
        windows(45, 144, 56, 144, 2, 3, 3, "glass_pane");
        door(45, 1, 149, "spruce", "west", "left");
        // Mur d'écrans des caméras
        for (int z = 146; z <= 153; z++) {
            set(55, 2, z, (z % 3 == 0) ? "lime_stained_glass" : "light_blue_stained_glass");
            set(55, 3, z, (z % 2 == 0) ? "light_blue_stained_glass" : "cyan_stained_glass");
            set(55, 4, z, "black_concrete");
        }
        set(55, 1, 145, "black_concrete");
        set(55, 1, 154, "black_concrete");
        fill(54, 1, 146, 54, 1, 153, slab("smooth_quartz", true));
        for (int z = 147; z <= 152; z += 2) {
            set(53, 1, z, st("polished_blackstone", "west"));
        }
        set(54, 2, 148, "lever[face=floor,facing=west,powered=false]");
        set(54, 2, 150, "black_candle[candles=1,lit=true]");
        set(54, 2, 152, "light_weighted_pressure_plate[power=0]");
        // Casiers, café, carte
        fill(47, 1, 154, 52, 2, 154, "iron_trapdoor[facing=north,half=bottom,open=true]");
        fill(47, 3, 154, 52, 3, 154, "polished_andesite");
        fill(47, 1, 145, 49, 1, 145, "barrel[facing=south,open=false]");
        set(48, 2, 145, "brewing_stand");
        set(50, 1, 150, "cartography_table");
        set(49, 1, 150, st("spruce", "west"));
        rug(48, 147, 51, 152, 1, "gray", "black");
        set(50, 1, 150, "cartography_table");
        lights(46, 145, 55, 154, 4, 4);
        camera(44, 4, 150, "west");
        camera(57, 4, 150, "east");
        // Guérite de l'autre côté de la route
        shell(32, 148, 34, 151, 0, 4, "polished_andesite", "gray_concrete", "smooth_stone");
        set(34, 2, 149, "glass_pane");
        set(34, 2, 150, "glass_pane");
        door(33, 1, 151, "spruce", "south", "left");
        set(33, 3, 149, HANG);
        camera(33, 4, 147, "north");
    }

    private void parking() {
        for (int x = 4; x <= 30; x++) {
            for (int z = 137; z <= 156; z++) {
                set(x, 0, z, (x - 4) % 5 == 0 && z != 146 && z != 147 ? "white_concrete" : "gray_concrete");
            }
        }
        path(31, 145, 36, 148, "gray_concrete");
        blockCar(6, 1, 138, "red");
        blockCar(11, 1, 138, "black");
        blockCar(21, 1, 139, "white");
        blockCar(16, 1, 149, "blue");
        blockCar(26, 1, 149, "black");
        for (int x = 4; x <= 30; x += 13) {
            lampPost(x, 1, 146);
        }
    }

    /** La casona : vieille maison de pierre du contremaître, devenue le fumoir. */
    private void casona() {
        // Corps principal x8..24 z118..128 : fumoir x9..19, vestibule x21..23
        shell(8, 118, 24, 128, 0, 6, "cobblestone", "dark_oak_planks", "spruce_planks");
        for (int x = 8; x <= 24; x++) {
            for (int z = 118; z <= 128; z++) {
                for (int y = 1; y <= 5; y++) {
                    if (get(x, y, z).equals("cobblestone") && random.nextInt(4) == 0) {
                        set(x, y, z, random.nextBoolean() ? "mossy_cobblestone" : "stone_bricks");
                    }
                }
            }
        }
        fill(20, 1, 119, 20, 5, 127, "spruce_planks");
        windows(8, 118, 8, 128, 2, 3, 4, "glass_pane");
        windows(8, 118, 24, 118, 2, 3, 4, "glass_pane");
        windows(24, 118, 24, 128, 2, 3, 4, "glass_pane");
        for (int[] c : new int[][]{{8, 118}, {24, 118}, {8, 128}, {24, 128}, {20, 118}, {20, 128}}) {
            fill(c[0], 1, c[1], c[0], 5, c[1], log(TRIM, 'y'));
        }
        fill(8, 6, 118, 24, 6, 118, log(TRIM, 'x'));
        fill(8, 6, 128, 24, 6, 128, log(TRIM, 'x'));
        shutters(8, 118, 24, 118, 2, "north");
        shutters(24, 118, 24, 128, 2, "east");
        // Toit et cheminée
        gableRoof(7, 117, 25, 129, 6, "spruce", "spruce_planks", true, "cobblestone");
        fill(13, 1, 128, 15, 4, 128, "bricks");
        fill(14, 5, 128, 14, 13, 128, "bricks");
        // Porche
        fill(9, 0, 129, 23, 0, 133, "stone_bricks");
        for (int x : new int[]{9, 14, 18, 23}) {
            fill(x, 1, 133, x, 3, 133, log("stripped_dark_oak_log", 'y'));
        }
        fill(8, 4, 129, 24, 4, 134, slab("spruce", false));
        set(10, 1, 131, st("spruce", "west"));
        set(12, 1, 131, st("spruce", "east"));
        smallTable(11, 1, 131);
        set(16, 3, 131, HANG);
        potted(22, 1, 132);
        // Portes
        doubleDoor(21, 1, 128, "spruce", "south");
        door(20, 1, 123, "dark_oak", "west", "left");
        // Vestibule
        set(23, 1, 119, "barrel[facing=up,open=false]");
        set(23, 2, 119, "potted_dead_bush");
        set(23, 1, 122, "spruce_trapdoor[facing=west,half=bottom,open=true]");
        set(22, 5, 123, HANG);
        // Fumoir x9..19 z119..127
        rug(10, 120, 18, 126, 1, "red", "brown");
        fill(9, 1, 119, 9, 3, 127, "bookshelf");
        fill(8, 1, 123, 9, 2, 123, "chiseled_bookshelf[facing=east]");
        // Table de cartes
        fill(13, 1, 122, 15, 1, 123, "dark_oak_planks");
        fill(13, 2, 122, 15, 2, 123, "green_carpet");
        set(12, 1, 122, st("spruce", "west"));
        set(16, 1, 123, st("spruce", "east"));
        set(14, 1, 121, st("spruce", "north"));
        set(14, 1, 124, st("spruce", "south"));
        fireplace(14, 1, 127, "north");
        sofa(17, 125, 18, 125, 1, "south");
        smallTable(18, 1, 122);
        set(18, 2, 122, "flower_pot");
        fill(11, 1, 119, 13, 2, 119, "chiseled_bookshelf[facing=south]");
        set(19, 1, 119, "barrel[facing=up,open=false]");
        set(19, 2, 119, "brewing_stand");
        set(17, 1, 119, "skeleton_skull[rotation=8]");
        set(10, 1, 119, "jukebox[has_record=false]");
        painting(19, 2, 120, 19, 4, 122);
        set(19, 1, 127, "potted_dead_bush");
        lights(9, 119, 19, 127, 5, 5);
        camera(25, 5, 124, "east");
    }

    private void lowerVineyard() {
        int[] lanes = {74, 75, 100, 101, 126, 127, 152, 153};
        for (int z = 117; z <= 156; z += 3) {
            for (int x = 60; x <= 176; x++) {
                boolean lane = false;
                for (int l : lanes) {
                    lane |= x == l;
                }
                boolean shed = x >= 100 && x <= 120 && z >= 125 && z <= 144;
                boolean towers = x >= 160 && x <= 172 && ((z >= 116 && z <= 126) || (z >= 142 && z <= 152));
                if (lane || shed || towers) {
                    continue;
                }
                vineAt(x, z, LOW, x == 60 || x == 176 || x == 73 || x == 76 || x == 99 || x == 102
                        || x == 125 || x == 128 || x == 151 || x == 154);
            }
        }
        // Vignes sur les terrasses de la pente basse
        for (int x = 46; x <= 176; x++) {
            if (x >= 136 && x <= 147) {
                continue;
            }
            int a2 = a2(x);
            for (int z = a2 + 1; z < a2 + 14; z++) {
                int h = groundAt(x, z);
                if (h > LOW && h < MID && groundAt(x, z + 1) == h && groundAt(x, z - 1) == h && groundAt(x, z - 2) == h) {
                    vineAt(x, z, h, x % 25 == 0);
                }
            }
        }
        grapeShed();
        path(100, 116, 101, 156, "dirt_path");
        path(43, 115, 176, 116, "dirt_path");
    }

    private void vineAt(int x, int z, int h, boolean post) {
        set(x, h, z, "coarse_dirt");
        if (post) {
            fill(x, h + 1, z, x, h + 2, z, log("stripped_oak_log", 'y'));
        } else {
            set(x, h + 1, z, "oak_fence");
            int r = random.nextInt(8);
            set(x, h + 2, z, r == 0 ? "flowering_azalea_leaves[persistent=true]" : r == 1 ? "dark_oak_leaves[persistent=true]" : "oak_leaves[persistent=true]");
        }
    }

    /** Cabane de vendange (pièce « vignoble ») au milieu de la vigne basse. */
    private void grapeShed() {
        flatten(100, 125, 120, 144, LOW);
        shell(104, 128, 115, 137, 0, 6, "spruce_planks", "coarse_dirt", "spruce_planks");
        for (int[] c : new int[][]{{104, 128}, {115, 128}, {104, 137}, {115, 137}, {109, 137}, {109, 128}}) {
            fill(c[0], 1, c[1], c[0], 5, c[1], log("stripped_dark_oak_log", 'y'));
        }
        gableRoof(103, 127, 116, 138, 6, "dark_oak", "dark_oak_planks", false, "spruce_planks");
        air(106, 1, 137, 108, 4, 137);
        air(110, 1, 137, 113, 4, 137);
        fill(105, 5, 137, 114, 5, 137, log("stripped_dark_oak_log", 'x'));
        windows(104, 128, 104, 137, 2, 3, 3, "glass_pane");
        windows(115, 128, 115, 137, 2, 3, 3, "glass_pane");
        // Intérieur : caisses, compost, grappes, outils
        fill(105, 1, 129, 107, 2, 130, "barrel[facing=up,open=false]");
        fill(112, 1, 129, 114, 1, 130, "composter[level=8]");
        fill(112, 1, 133, 114, 1, 134, "hay_block[axis=x]");
        set(113, 2, 133, "hay_block[axis=z]");
        fill(108, 1, 130, 110, 1, 131, "purple_concrete_powder");
        set(109, 2, 130, "purple_concrete_powder");
        set(105, 1, 133, "grindstone[face=floor,facing=east]");
        set(105, 1, 134, "smithing_table");
        set(105, 1, 135, "cauldron");
        fill(106, 3, 129, 108, 3, 129, "chain[axis=x]");
        painting(114, 2, 135, 114, 4, 136);
        lights(105, 129, 114, 136, 5, 4);
        // Petit tracteur devant
        fill(108, 1, 140, 110, 1, 143, "green_concrete");
        fill(108, 2, 142, 110, 2, 143, "green_concrete");
        set(109, 3, 142, "iron_block");
        for (int[] w : new int[][]{{107, 140}, {111, 140}, {107, 143}, {111, 143}}) {
            set(w[0], 1, w[1], "coal_block");
        }
        path(106, 138, 113, 139, "dirt_path");
        lampPost(103, 1, 139);
        lampPost(117, 1, 139);
        camera(116, 5, 132, "east");
    }

    private void watchTower(int x, int y, int z) {
        for (int[] c : new int[][]{{0, 0}, {3, 0}, {0, 3}, {3, 3}}) {
            fill(x + c[0], y, z + c[1], x + c[0], y + 9, z + c[1], log("spruce_log", 'y'));
        }
        fill(x, y + 6, z, x + 3, y + 6, z + 3, "spruce_planks");
        for (int i = 1; i <= 2; i++) {
            set(x + i, y + 7, z, "spruce_fence");
            set(x + i, y + 7, z + 3, "spruce_fence");
            set(x, y + 7, z + i, "spruce_fence");
            set(x + 3, y + 7, z + i, "spruce_fence");
        }
        hipRoof(x - 1, z - 1, x + 4, z + 4, y + 10, "dark_oak", "dark_oak_planks");
        fill(x + 1, y, z + 1, x + 1, y + 5, z + 1, "ladder[facing=south,waterlogged=false]");
        set(x + 1, y + 6, z + 1, "spruce_trapdoor[facing=south,half=top,open=false]");
        set(x + 2, y + 9, z + 2, HANG);
        camera(x + 3, y + 5, z + 4, "south");
    }

    // ==================================================================
    // MILIEU : pavillon de dégustation, bodega, belvédère
    // ==================================================================

    private void middleLevel() {
        int y = MID;
        // Route du milieu
        path(8, 92, 172, 95, "gravel");
        for (int x = 12; x <= 170; x += 14) {
            if ((x < 43 || x > 57) && !inStairAxis(x, 96)) {
                lampPost(x, y + 1, 96);
            }
        }
        tastingPavilion();
        bodega();
        // Jardin entre le pavillon et la bodega, avec une fontaine
        int cx = 49, cz = 74;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= 2.5) {
                    set(cx + dx, y - 1, cz + dz, "stone_bricks");
                    set(cx + dx, y, cz + dz, "water[level=0]");
                } else if (d <= 3.5) {
                    set(cx + dx, y, cz + dz, "stone_bricks");
                    set(cx + dx, y + 1, cz + dz, slab("stone_brick", false));
                } else if (d <= 4.6) {
                    set(cx + dx, y, cz + dz, "gravel");
                }
            }
        }
        fill(cx, y, cz, cx, y + 2, cz, "chiseled_stone_bricks");
        set(cx, y + 3, cz, STAND);
        path(49, 60, 49, 69, "gravel");
        path(49, 79, 49, 91, "gravel");
        path(39, 74, 44, 74, "gravel");
        path(54, 74, 61, 74, "gravel");
        path(49, 58, 72, 59, "gravel");
        path(22, 55, 23, 61, "gravel");
        path(24, 58, 49, 59, "gravel");
        olive(43, y + 1, 64);
        olive(55, y + 1, 66);
        olive(43, y + 1, 85);
        olive(55, y + 1, 85);
        set(46, y + 1, 70, st("spruce", "west"));
        set(46, y + 1, 78, st("spruce", "west"));
        set(52, y + 1, 70, st("spruce", "east"));
        set(52, y + 1, 78, st("spruce", "east"));
        // Belvédère au bord de la pente
        fill(44, y, 96, 56, y, 97, "smooth_stone");
        for (int x = 44; x <= 56; x++) {
            set(x, y + 1, 97, "stone_brick_wall");
        }
        set(44, y + 1, 96, "stone_brick_wall");
        set(56, y + 1, 96, "stone_brick_wall");
        set(47, y + 1, 96, st("spruce", "north"));
        set(53, y + 1, 96, st("spruce", "north"));
        set(50, y + 2, 97, STAND);
        // Vigne haute à l'est
        for (int z = 60; z <= 86; z += 3) {
            for (int x = 128; x <= 172; x++) {
                if (x == 150 || x == 151) {
                    continue;
                }
                vineAt(x, z, MID, x == 128 || x == 172 || x == 149 || x == 152);
            }
        }
        // Poste de garde du milieu
        shell(122, 86, 126, 90, y, y + 4, "polished_andesite", "gray_concrete", "smooth_stone");
        set(122, y + 2, 88, "glass_pane");
        set(124, y + 2, 86, "glass_pane");
        set(124, y + 2, 90, "glass_pane");
        door(126, y + 1, 88, "spruce", "east", "left");
        set(124, y + 3, 88, HANG);
        set(123, y + 1, 87, st("polished_blackstone", "north"));
        camera(124, y + 4, 91, "south");
        // Cyprès au pied de la pente
        for (int x : new int[]{10, 16, 28, 34, 58, 64, 84, 90}) {
            cypress(x, y + 1, 58, 6);
        }
    }

    /** Pavillon de dégustation : salle à manger, cuisine, cellier, bar, terrasse-belvédère. */
    private void tastingPavilion() {
        int y = MID;
        String wall = "smooth_quartz";
        // Aile nord x12..38 z62..76 et aile sud x12..27 z76..88
        shell(12, 62, 38, 76, y, y + 6, wall, "spruce_planks", "dark_oak_planks");
        shell(12, 76, 27, 88, y, y + 6, wall, "mangrove_planks", "dark_oak_planks");
        fill(27, y + 1, 63, 27, y + 5, 75, wall);
        // Toits plats débordants en bois sombre, jardinières dessus
        fill(11, y + 6, 61, 39, y + 6, 77, slab("dark_oak", false));
        fill(11, y + 6, 77, 28, y + 6, 89, slab("dark_oak", false));
        for (int x = 14; x <= 36; x += 4) {
            set(x, y + 7, 63, "potted_azalea_bush");
        }
        // Baies vitrées
        windows(12, 62, 38, 62, y + 2, y + 4, 4, "glass_pane");
        windows(12, 62, 12, 88, y + 2, y + 4, 4, "glass_pane");
        windows(38, 62, 38, 76, y + 2, y + 4, 4, "glass_pane");
        fill(27, y + 1, 78, 27, y + 4, 87, "glass_pane");
        fill(13, y + 1, 88, 26, y + 4, 88, "glass_pane");
        for (int[] c : new int[][]{{12, 62}, {27, 62}, {38, 62}, {12, 76}, {38, 76}, {12, 88}, {27, 88}, {27, 76}}) {
            fill(c[0], y + 1, c[1], c[0], y + 5, c[1], log("stripped_dark_oak_log", 'y'));
        }
        // Portes
        doubleDoor(19, y + 1, 62, "dark_oak", "north");
        doubleDoor(19, y + 1, 88, "dark_oak", "south");
        doubleDoor(24, y + 1, 76, "dark_oak", "south");
        door(27, y + 1, 67, "spruce", "east", "left");
        door(32, y + 1, 62, "spruce", "north", "left");
        doubleDoor(27, y + 1, 82, "birch", "east");

        // --- Salle à manger x13..26 z63..75 ---
        rug(15, 66, 24, 72, y + 1, "red", "black");
        table(16, 68, 23, 70, y + 1, "dark_oak", true);
        for (int x : new int[]{17, 22}) {
            chandelier(x, 69, y + 5, y + 3);
        }
        set(19, y + 2, 69, "white_candle[candles=3,lit=true]");
        set(20, y + 2, 68, "decorated_pot");
        set(20, y + 2, 70, "red_candle[candles=2,lit=true]");
        wineWall(13, y + 1, 64, 13, y + 3, 74, "east");
        fireplace(19, y + 1, 75, "north");
        fill(22, y + 1, 63, 26, y + 1, 63, stTop("spruce", "south"));
        set(23, y + 2, 63, "brewing_stand");
        set(25, y + 2, 63, "potted_flowering_azalea_bush");
        painting(26, y + 2, 66, 26, y + 4, 68);
        air(26, y + 2, 66, 26, y + 4, 68); // pas de tableau devant la porte de la cuisine (tiré quand même, pour ne pas changer le reste)
        painting(26, y + 2, 71, 26, y + 4, 73);
        potted(14, y + 1, 63);
        set(16, y + 1, 63, "barrel[facing=up,open=false]");
        lights(13, 63, 26, 75, y + 5, 6);

        // --- Cuisine x28..37 z63..70, cellier z72..75 ---
        fill(28, y + 1, 71, 37, y + 5, 71, wall);
        air(33, y + 1, 71, 33, y + 2, 71);
        String[] counter = {"smoker[facing=south,lit=true]", "furnace[facing=south,lit=false]", "polished_andesite",
                "water_cauldron[level=3]", "polished_andesite", "barrel[facing=up,open=false]", "crafting_table",
                "polished_andesite", "smoker[facing=south,lit=false]", "polished_andesite"};
        for (int i = 0; i < counter.length; i++) {
            if (28 + i != 32) {
                set(28 + i, y + 1, 63, counter[i]);
                set(28 + i, y + 3, 63, "spruce_trapdoor[facing=south,half=top,open=false]");
            }
        }
        fill(31, y + 1, 66, 35, y + 1, 67, "polished_andesite");
        fill(31, y + 2, 66, 35, y + 2, 67, slab("smooth_quartz", false));
        set(33, y + 3, 66, "cake");
        set(31, y + 3, 67, "decorated_pot");
        fill(37, y + 1, 64, 37, y + 1, 70, "barrel[facing=west,open=false]");
        set(37, y + 2, 66, "potted_red_tulip");
        set(29, y + 1, 70, "cauldron");
        set(29, y, 70, "magma_block");
        fill(31, y + 5, 67, 35, y + 5, 67, "chain[axis=x]");
        set(33, y + 4, 66, HANG);
        lights(28, 63, 37, 70, y + 5, 5);
        // Cellier
        wineWall(28, y + 1, 75, 37, y + 3, 75, "north");
        fill(29, y + 1, 72, 30, y + 2, 73, "barrel[facing=up,open=false]");
        set(36, y + 1, 72, "hay_block[axis=x]");
        set(33, y + 5, 73, HANG);

        // --- Bar x13..26 z77..87 ---
        fill(15, y + 1, 79, 15, y + 1, 85, "dark_oak_planks");
        fill(15, y + 1, 79, 21, y + 1, 79, "dark_oak_planks");
        fill(15, y + 2, 79, 15, y + 2, 85, slab("smooth_quartz", false));
        fill(16, y + 2, 79, 21, y + 2, 79, slab("smooth_quartz", false));
        set(15, y + 3, 81, "brewing_stand");
        set(18, y + 3, 79, "brewing_stand");
        set(15, y + 3, 84, "white_candle[candles=3,lit=true]");
        for (int z = 81; z <= 85; z += 2) {
            set(16, y + 1, z, "dark_oak_fence");
        }
        for (int x = 17; x <= 21; x += 2) {
            set(x, y + 1, 80, "dark_oak_fence");
        }
        wineWall(13, y + 1, 78, 13, y + 4, 87, "east");
        fill(14, y + 1, 77, 21, y + 3, 77, "barrel[facing=south,open=false]");
        for (int[] t : new int[][]{{20, 85}, {24, 85}, {24, 80}}) {
            set(t[0], y + 1, t[1], "barrel[facing=up,open=false]");
            set(t[0], y + 2, t[1], "white_candle[candles=1,lit=true]");
            set(t[0] + 1, y + 1, t[1], st("dark_oak", "east"));
            set(t[0] - 1, y + 1, t[1], st("dark_oak", "west"));
        }
        rug(18, 82, 25, 86, y + 1, "orange", "brown");
        set(26, y + 1, 87, "jukebox[has_record=false]");
        potted(26, y + 1, 78);
        chandelier(19, 83, y + 5, y + 3);
        lights(13, 77, 26, 87, y + 5, 5);

        // --- Terrasse-belvédère du bar x28..38 z77..88 ---
        fill(28, y, 77, 38, y, 88, "stripped_spruce_wood[axis=x]");
        for (int x = 28; x <= 38; x++) {
            set(x, y + 1, 88, "spruce_fence");
        }
        for (int z = 77; z <= 88; z++) {
            set(38, y + 1, z, "spruce_fence");
        }
        set(38, y + 1, 84, "spruce_fence_gate[facing=east,open=false,in_wall=false,powered=false]");
        for (int[] c : new int[][]{{29, 79}, {29, 87}, {37, 79}, {37, 87}}) {
            fill(c[0], y + 1, c[1], c[0], y + 4, c[1], log("dark_oak_log", 'y'));
        }
        fill(29, y + 5, 79, 37, y + 5, 79, "dark_oak_planks");
        fill(29, y + 5, 87, 37, y + 5, 87, "dark_oak_planks");
        for (int x = 29; x <= 37; x += 2) {
            fill(x, y + 5, 80, x, y + 5, 86, slab("dark_oak", false));
            if (random.nextBoolean()) {
                fill(x, y + 6, 80 + random.nextInt(3), x, y + 6, 83 + random.nextInt(3), "flowering_azalea_leaves[persistent=true]");
            }
        }
        table(31, 83, 35, 83, y + 1, "spruce", true);
        set(33, y + 4, 83, "chain[axis=y]");
        set(33, y + 3, 83, HANG);
        camera(39, y + 5, 70, "east");
        camera(11, y + 5, 80, "west");
    }

    /** La bodega : salle de production, garage (quai de chargement), accueil, chai à barriques, silo. */
    private void bodega() {
        int y = MID;
        String brick = "mud_bricks";
        // Production x63..84 z60..74 (haute), garage x86..104 z60..76, accueil x63..74 z76..90, chai x76..104 z78..90
        shell(62, 59, 85, 75, y, y + 11, brick, "polished_andesite", "spruce_planks");
        shell(85, 59, 105, 77, y, y + 7, brick, "polished_andesite", "spruce_planks");
        shell(62, 75, 75, 91, y, y + 6, brick, "polished_granite", "spruce_planks");
        shell(75, 77, 105, 91, y, y + 6, brick, "spruce_planks", "dark_oak_planks");
        fill(76, y + 1, 76, 84, y + 6, 76, brick);
        // Piliers de brique
        for (int x : new int[]{62, 68, 74, 80, 85}) {
            fill(x, y + 1, 59, x, y + 10, 59, "bricks");
        }
        fill(62, y + 11, 59, 85, y + 11, 59, "bricks");
        for (int x : new int[]{95, 105}) {
            fill(x, y + 1, 59, x, y + 6, 59, "bricks");
        }
        for (int x : new int[]{62, 75, 90, 105}) {
            fill(x, y + 1, 91, x, y + 5, 91, "bricks");
        }
        // Grandes fenêtres cintrées de la salle de production
        for (int x = 64; x <= 82; x += 6) {
            fill(x, y + 3, 59, x + 2, y + 8, 59, "glass_pane");
            set(x, y + 9, 59, stTop("mud_brick", "east"));
            set(x + 2, y + 9, 59, stTop("mud_brick", "west"));
            set(x + 1, y + 9, 59, "glass_pane");
        }
        windows(62, 59, 62, 75, y + 3, y + 8, 5, "glass_pane");
        windows(62, 75, 62, 91, y + 2, y + 4, 4, "glass_pane");
        windows(75, 91, 105, 91, y + 2, y + 4, 5, "glass_pane");
        windows(85, 59, 105, 59, y + 3, y + 5, 5, "glass_pane");
        // Toits de cuivre
        gableRoof(61, 58, 86, 75, y + 11, COPPER, COPPER, true, brick);
        hipRoof(84, 58, 106, 78, y + 7, COPPER, COPPER);
        hipRoof(61, 75, 76, 92, y + 6, COPPER, COPPER);
        gableRoof(74, 77, 106, 92, y + 6, COPPER, COPPER, true, brick);
        // Portes
        doubleDoor(72, y + 1, 59, "spruce", "north");
        doubleDoor(68, y + 1, 91, "spruce", "south");
        door(68, y + 1, 75, "spruce", "south", "left");
        door(75, y + 1, 84, "spruce", "east", "left");
        door(85, y + 1, 66, "spruce", "east", "left");
        air(105, y + 1, 63, 105, y + 5, 72);
        fill(105, y + 6, 62, 105, y + 6, 73, log("stripped_dark_oak_log", 'z'));
        air(90, y + 1, 77, 92, y + 3, 77);

        // --- Production : cuves, pressoir, tapis, passerelle ---
        for (int[] t : new int[][]{{65, 62}, {70, 62}, {75, 62}, {65, 68}, {70, 68}, {75, 68}}) {
            vat(t[0], y + 1, t[1]);
        }
        fill(80, y + 1, 62, 83, y + 1, 65, "polished_andesite");
        fill(80, y + 2, 62, 83, y + 2, 65, "purple_concrete_powder");
        fill(81, y + 2, 63, 82, y + 2, 64, "hopper[facing=down,enabled=true]");
        fill(81, y + 3, 63, 82, y + 4, 64, "piston[facing=down,extended=false]");
        fill(80, y + 5, 62, 83, y + 5, 65, "iron_block");
        fill(80, y + 1, 67, 80, y + 1, 71, "powered_rail[shape=north_south,powered=false,waterlogged=false]");
        fill(81, y + 1, 69, 83, y + 2, 71, "barrel[facing=up,open=false]");
        // Passerelle (accès par un escalier à l'est)
        fill(63, y + 5, 73, 79, y + 5, 74, "iron_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]");
        for (int x = 63; x <= 79; x++) {
            set(x, y + 6, 72, "iron_bars");
        }
        for (int i = 0; i < 5; i++) {
            fill(84 - i, y + 1 + i, 73, 84 - i, y + 1 + i, 74, st("polished_andesite", "west"));
            if (i > 0) {
                fill(84 - i, y + 1, 73, 84 - i, y + i, 74, "polished_andesite");
            }
        }
        fill(63, y + 9, 65, 84, y + 9, 65, "chain[axis=x]");
        fill(63, y + 9, 71, 84, y + 9, 71, "chain[axis=x]");
        lights(63, 60, 84, 72, y + 10, 6);
        camera(63, y + 8, 60, "south");
        camera(84, y + 8, 60, "west");

        // --- Garage x86..104 z60..76 ---
        fill(93, y, 66, 100, y, 73, "gray_concrete");
        fill(88, y + 1, 61, 90, y + 3, 66, "white_concrete");
        fill(88, y + 1, 67, 90, y + 2, 69, "red_concrete");
        fill(88, y + 2, 68, 90, y + 2, 68, "black_stained_glass");
        for (int z : new int[]{62, 65, 68}) {
            set(87, y + 1, z, "coal_block");
            set(91, y + 1, z, "coal_block");
        }
        for (int x = 96; x <= 102; x += 3) {
            fill(x, y + 1, 61, x + 1, y + 1, 62, slab("spruce", false));
            fill(x, y + 2, 61, x + 1, y + 3, 62, "barrel[facing=up,open=false]");
        }
        fill(101, y + 1, 74, 102, y + 2, 75, "yellow_concrete");
        set(101, y + 1, 73, "iron_bars");
        set(102, y + 1, 73, "iron_bars");
        set(86, y + 1, 72, "crafting_table");
        set(86, y + 1, 73, "anvil[facing=north]");
        set(86, y + 1, 74, "grindstone[face=floor,facing=east]");
        set(86, y + 1, 75, "barrel[facing=east,open=false]");
        fill(86, y + 3, 71, 86, y + 4, 75, "chain[axis=z]");
        set(90, y + 1, 74, "iron_trapdoor[facing=north,half=bottom,open=false,powered=false,waterlogged=false]");
        set(97, y + 1, 72, "black_carpet");
        lights(86, 60, 104, 76, y + 6, 6);
        camera(104, y + 6, 76, "west");
        // Cour de chargement
        path(106, 60, 121, 82, "gray_concrete");
        for (int z = 62; z <= 72; z += 5) {
            fill(106, y + 1, z, 107, y + 1, z, "yellow_concrete");
        }

        // --- Accueil x63..74 z76..90 ---
        fill(65, y + 1, 84, 71, y + 1, 84, "dark_oak_planks");
        fill(65, y + 2, 84, 71, y + 2, 84, slab("polished_andesite", false));
        set(68, y + 1, 83, st("polished_blackstone", "south"));
        wineWall(63, y + 1, 77, 63, y + 3, 89, "east");
        rug(65, 86, 72, 89, y + 1, "light_gray", "gray");
        potted(74, y + 1, 76);
        potted(74, y + 1, 90);
        painting(74, y + 2, 78, 74, y + 4, 80);
        set(70, y + 2, 84, "brewing_stand");
        lights(63, 76, 74, 90, y + 5, 5);

        // --- Chai à barriques x76..104 z78..90 ---
        for (int z = 80; z <= 89; z += 3) {
            for (int x = 79; x <= 103; x++) {
                if (x == 90 || x == 91) {
                    continue;
                }
                fill(x, y + 1, z, x, y + 2, z, "barrel[facing=east,open=false]");
            }
        }
        lights(76, 78, 104, 90, y + 5, 5);
        camera(76, y + 5, 89, "east");

        // --- Silo et cuves extérieures ---
        silo(113, y + 1, 63);
        for (int z : new int[]{72, 78}) {
            vat(110, y + 1, z);
            vat(116, y + 1, z);
        }
        camera(106, y + 7, 70, "east");
    }

    /** Cuve de fermentation (3x3, 5 de haut). */
    private void vat(int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean corner = dx != 0 && dz != 0;
                fill(x + dx, y + (corner ? 1 : 0), z + dz, x + dx, y + 4, z + dz, corner ? "iron_block" : "smooth_stone");
                if (corner) {
                    set(x + dx, y, z + dz, "iron_bars");
                }
            }
        }
        set(x, y + 5, z, "iron_trapdoor[facing=north,half=bottom,open=false,powered=false,waterlogged=false]");
        set(x, y + 2, z + 2, "lever[face=wall,facing=south,powered=false]");
        set(x, y + 1, z + 1, "light_gray_concrete");
    }

    private void silo(int cx, int y, int cz) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double d = Math.hypot(dx, dz);
                if (d <= 3.3) {
                    String wallMat = (dz + 3) % 2 == 0 ? "smooth_stone" : "iron_block";
                    fill(cx + dx, y, cz + dz, cx + dx, y + 18, cz + dz, d >= 2.3 ? wallMat : "air");
                    if (d < 2.3) {
                        set(cx + dx, y + 18, cz + dz, "smooth_stone");
                    }
                    set(cx + dx, y + 19, cz + dz, d <= 2.5 ? "iron_block" : slab("smooth_stone", false));
                }
            }
        }
        set(cx, y + 20, cz, "lightning_rod[facing=up,powered=false,waterlogged=false]");
        fill(cx - 4, y, cz, cx - 4, y + 18, cz, "ladder[facing=west,waterlogged=false]");
    }

    // ==================================================================
    // HAUT : villa, cave, terrasse
    // ==================================================================

    private void upperLevel() {
        int y = TOP;
        terrace();
        villa();
        cellar();
        prison();
        // Jardin devant la villa et départ du grand escalier
        path(69, 37, 76, a1(72) - 1, "gravel");
        path(52, 41, 96, 42, "gravel");
        for (int x : new int[]{54, 60, 66, 79, 90, 96}) {
            cypress(x, y + 1, 39, 6);
        }
        olive(99, y + 1, 30);
        olive(99, y + 1, 14);
        // Vigne du plateau à l'est de la villa, coupée par une allée d'oliviers
        for (int z = 4; z <= 37; z += 3) {
            for (int x = 106; x <= 174; x++) {
                if (x >= 136 && x <= 144) {
                    continue;
                }
                vineAt(x, z, y, x == 106 || x == 174 || x == 135 || x == 145);
            }
        }
        path(138, 2, 142, 40, "dirt_path");
        path(100, 40, 174, 41, "dirt_path");
        for (int z = 6; z <= 38; z += 8) {
            olive(136, y + 1, z);
            olive(144, y + 1, z);
        }
        for (int x = 110; x <= 170; x += 15) {
            lampPost(x, y + 1, 42);
        }
        // Poste de garde devant la villa
        shell(82, 37, 86, 41, y, y + 4, "polished_andesite", "gray_concrete", "smooth_stone");
        set(82, y + 2, 39, "glass_pane");
        set(84, y + 2, 41, "glass_pane");
        door(86, y + 1, 39, "spruce", "east", "left");
        set(84, y + 3, 39, HANG);
        set(83, y + 1, 38, st("polished_blackstone", "south"));
        camera(84, y + 4, 42, "south");
        // Tour-belvédère au coin nord-ouest de la villa
        shell(46, 5, 51, 10, y, y + 14, VILLA, "dark_oak_planks", "dark_oak_planks");
        for (int yy = y + 3; yy <= y + 12; yy += 4) {
            fill(46, yy, 7, 46, yy + 1, 8, "glass_pane");
            fill(48, yy, 5, 49, yy + 1, 5, "glass_pane");
        }
        door(48, y + 1, 10, "spruce", "south", "left");
        hipRoof(45, 4, 52, 11, y + 14, ROOF, ROOF);
        set(48, y + 13, 7, HANG);
        camera(45, y + 12, 9, "west");
    }

    private void villa() {
        int y = TOP;
        int up = y + 7;
        // Rez-de-chaussée du corps principal x52..95 z12..27, salon x52..65 z22..36, hall x65..80 z24..36
        shell(52, 12, 95, 27, y, up, VILLA, "spruce_planks", "spruce_planks");
        shell(52, 22, 65, 36, y, up, VILLA, "dark_oak_planks", "spruce_planks");
        shell(65, 24, 80, 36, y, up, VILLA, "polished_diorite", "spruce_planks");
        // Étage x52..95 z12..27
        shell(52, 12, 95, 27, up, up + 7, VILLA, "dark_oak_planks", "spruce_planks");
        // Le hall monte sur deux niveaux à partir de z28
        fill(65, up, 28, 65, up + 6, 36, VILLA);
        fill(80, up, 28, 80, up + 6, 36, VILLA);
        fill(65, up, 36, 80, up + 6, 36, VILLA);
        air(66, up, 28, 79, up + 6, 35);
        fill(65, up + 7, 27, 80, up + 7, 36, "spruce_planks");
        for (int x = 66; x <= 79; x++) {
            for (int z = 25; z <= 35; z++) {
                set(x, y, z, (x + z) % 2 == 0 ? "polished_diorite" : "polished_deepslate");
            }
        }

        // --- Murs intérieurs du rez-de-chaussée ---
        fill(61, y + 1, 13, 61, up - 1, 21, VILLA);
        fill(65, y + 1, 13, 65, up - 1, 23, VILLA);
        fill(80, y + 1, 13, 80, up - 1, 26, VILLA);
        // --- Murs de l'étage : chambres au nord (z13..22), couloir z24..26 ---
        fill(53, up + 1, 23, 94, up + 6, 23, VILLA);
        for (int x : new int[]{62, 67, 80}) {
            fill(x, up + 1, 13, x, up + 6, 22, VILLA);
        }
        fill(66, up + 1, 27, 79, up + 1, 27, "dark_oak_fence");
        air(66, up + 2, 27, 79, up + 6, 27);

        // --- Poutres d'angle et bandeaux ---
        for (int[] c : new int[][]{{52, 12}, {95, 12}, {95, 27}, {80, 27}}) {
            fill(c[0], y + 1, c[1], c[0], up + 6, c[1], log(TRIM, 'y'));
        }
        for (int[] c : new int[][]{{52, 36}, {65, 36}, {52, 27}}) {
            fill(c[0], y + 1, c[1], c[0], up - 1, c[1], log(TRIM, 'y'));
        }
        fill(80, y + 1, 36, 80, up + 6, 36, log(TRIM, 'y'));
        fill(65, up, 36, 65, up + 6, 36, log(TRIM, 'y'));
        fill(52, up, 12, 95, up, 12, log(TRIM, 'x'));
        fill(80, up, 27, 95, up, 27, log(TRIM, 'x'));
        fill(52, up, 36, 65, up, 36, log(TRIM, 'x'));
        fill(52, y, 12, 95, y, 12, "polished_granite");

        // --- Fenêtres et volets ---
        windows(52, 12, 95, 12, y + 2, y + 4, 4, "glass_pane");
        windows(52, 12, 95, 12, up + 2, up + 4, 4, "glass_pane");
        windows(52, 12, 52, 22, y + 2, y + 4, 4, "glass_pane");
        windows(52, 12, 52, 27, up + 2, up + 4, 4, "glass_pane");
        windows(95, 12, 95, 27, y + 2, y + 4, 4, "glass_pane");
        windows(95, 12, 95, 27, up + 2, up + 4, 4, "glass_pane");
        windows(80, 27, 95, 27, y + 2, y + 4, 4, "glass_pane");
        windows(52, 36, 65, 36, y + 2, y + 4, 4, "glass_pane");
        windows(65, 36, 80, 36, up + 1, up + 4, 4, "glass_pane");
        windows(65, 28, 65, 36, up + 2, up + 4, 3, "glass_pane");
        windows(80, 28, 80, 36, up + 2, up + 4, 3, "glass_pane");
        shutters(52, 12, 95, 12, y + 2, "north");
        shutters(52, 12, 95, 12, up + 2, "north");
        shutters(52, 36, 65, 36, y + 2, "south");
        shutters(80, 27, 95, 27, y + 2, "south");
        shutters(95, 12, 95, 27, y + 2, "east");
        shutters(95, 12, 95, 27, up + 2, "east");
        shutters(52, 12, 52, 27, up + 2, "west");
        // Baie du salon sur la terrasse
        fill(52, y + 1, 24, 52, y + 4, 34, "glass_pane");
        doubleDoor(52, y + 1, 29, "dark_oak", "west");

        // --- Toits ---
        hipRoof(51, 11, 96, 28, up + 7, ROOF, ROOF);
        hipRoof(51, 28, 65, 37, up, ROOF, ROOF);
        hipRoof(64, 28, 81, 37, up + 7, ROOF, ROOF);
        // Balcon de l'étage, au-dessus du billard
        fill(81, up, 28, 94, up, 30, "dark_oak_planks");
        for (int x = 81; x <= 94; x++) {
            set(x, up + 1, 30, "dark_oak_fence");
        }
        set(81, up + 1, 29, "dark_oak_fence");
        set(94, up + 1, 29, "dark_oak_fence");
        set(81, up + 1, 28, "dark_oak_fence");
        set(94, up + 1, 28, "dark_oak_fence");
        doubleDoor(87, up + 1, 27, "dark_oak", "south");
        set(83, up + 1, 28, "potted_flowering_azalea_bush");
        set(92, up + 1, 28, "potted_flowering_azalea_bush");
        set(90, up + 1, 29, st("spruce", "south"));
        set(84, up + 1, 29, st("spruce", "south"));
        // Portique d'entrée
        fill(69, y, 37, 76, y, 40, "polished_andesite");
        for (int x : new int[]{69, 76}) {
            fill(x, y + 1, 40, x, y + 5, 40, "quartz_pillar[axis=y]");
        }
        fill(68, y + 6, 37, 77, y + 6, 41, slab("smooth_quartz", false));
        set(72, y + 5, 38, HANG);
        set(73, y + 5, 38, HANG);
        set(70, y + 1, 41, "potted_flowering_azalea_bush");
        set(75, y + 1, 41, "potted_flowering_azalea_bush");
        doubleDoor(72, y + 1, 36, "dark_oak", "south");
        camera(64, up - 1, 37, "south");
        camera(96, up - 1, 20, "east");
        camera(72, up + 6, 35, "north"); // caméra du hall (vue plongeante, consultable au poste de sécurité)
        camera(51, up + 4, 15, "west");

        // --- Portes intérieures ---
        door(61, y + 1, 17, "birch", "east", "left");
        door(63, y + 1, 22, "spruce", "south", "left");
        door(65, y + 1, 17, "spruce", "east", "left");
        doubleDoor(65, y + 1, 30, "dark_oak", "east");
        door(72, y + 1, 24, "spruce", "north", "left");
        door(80, y + 1, 25, "spruce", "east", "left");
        air(57, up + 1, 23, 58, up + 3, 23);
        door(73, up + 1, 23, "dark_oak", "north", "left");
        door(87, up + 1, 23, "dark_oak", "north", "left");
        // Couloir de l'étage
        fill(53, up, 24, 94, up, 26, "dark_oak_planks");
        rug(53, 24, 94, 26, up + 1, "red", "black");
        air(66, up + 1, 27, 67, up + 4, 27);

        hall();
        salon();
        bathroom();
        musicRoom();
        billiardRoom();
        library();
        secretRoom();
        office();
        bedroom();
        lights(53, 24, 94, 26, up + 6, 7);
    }

    private void hall() {
        int y = TOP;
        int f = TOP - 7;
        // Escalier vers la galerie, contre le mur ouest (x66..67), montant vers le nord.
        // Deux blocs libres (z34..35) devant la première marche : on le prend de face, pas collé au mur du fond.
        for (int i = 0; i < 7; i++) {
            int z = 33 - i;
            if (i > 0) {
                fill(66, y + 1, z, 67, y + i, z, "dark_oak_planks");
            }
            fill(66, y + 1 + i, z, 67, y + 1 + i, z, st("dark_oak", "north"));
            if (i > 0 && z >= 28) {
                // Limon côté hall ; la première marche reste libre pour monter
                fill(68, y + 1, z, 68, y + i, z, "dark_oak_planks");
                set(68, y + 1 + i, z, "dark_oak_slab[type=bottom]");
                set(68, y + 2 + i, z, "dark_oak_fence");
            }
        }
        // Passage sous l'escalier : la porte du salon (z30..31) donne vraiment dans le hall
        air(66, y + 1, 30, 68, y + 2, 31);
        // Descente vers la cave (x78..79), en descendant vers le nord ; palier libre (z34..35) devant.
        // La première marche est au niveau du sol du hall, les deux dernières sont posées dans cellar().
        fill(77, f - 1, 28, 80, y - 1, 36, "stone_bricks");
        for (int i = 1; i <= 5; i++) {
            int z = 34 - i;
            fill(78, y - i + 1, z, 79, y - i + 1, z, st("stone_brick", "south"));
            if (i > 1) {
                air(78, y - i + 2, z, 79, y, z);
            }
        }
        for (int z = 29; z <= 33; z++) {
            set(77, y + 1, z, "dark_oak_fence");
        }
        // Spots dans les murs de la descente vers la cave
        set(80, y - 1, 30, "shroomlight");
        set(77, y - 3, 28, "shroomlight");
        set(78, y + 1, 28, "dark_oak_fence");
        set(79, y + 1, 28, "dark_oak_fence");
        // Colonnes, lustres, tapis, miroir doré
        for (int x : new int[]{70, 75}) {
            fill(x, y + 1, 28, x, y + 13, 28, "quartz_pillar[axis=y]");
        }
        rug(71, 29, 74, 35, y + 1, "red", "yellow");
        chandelier(72, 31, y + 13, y + 9);
        chandelier(73, 31, y + 13, y + 9);
        painting(66, y + 2, 25, 66, y + 4, 27);
        fill(79, y + 2, 26, 79, y + 4, 27, "gold_block");
        set(79, y + 3, 27, "white_stained_glass");
        potted(69, y + 1, 35);
        potted(76, y + 1, 35);
        // Pas de pots au pied des escaliers (tirés quand même, pour ne pas changer le reste du décor)
        set(69, y + 1, 35, "air");
        set(76, y + 1, 35, "air");
        set(70, y + 1, 25, "barrel[facing=up,open=false]");
        set(70, y + 2, 25, "potted_red_tulip");
        set(75, y + 1, 25, "barrel[facing=up,open=false]");
        set(75, y + 2, 25, "potted_allium");
        lights(66, 25, 79, 27, y + 6, 4);
    }

    private void salon() {
        int y = TOP;
        // Salon x53..64 z23..35
        rug(54, 25, 62, 33, y + 1, "white", "brown");
        fireplace(58, y + 1, 23, "south");
        sofa(56, 27, 60, 27, y + 1, "south");
        set(55, y + 1, 29, st("spruce", "west"));
        set(61, y + 1, 29, st("spruce", "east"));
        smallTable(58, y + 1, 29);
        set(58, y + 2, 29, "white_candle[candles=3,lit=true]");
        // Table de jeu et piano
        fill(54, y + 1, 32, 56, y + 1, 34, "dark_oak_planks");
        fill(54, y + 2, 32, 56, y + 2, 34, "green_carpet");
        fill(62, y + 1, 33, 64, y + 1, 33, "black_concrete");
        fill(62, y + 2, 33, 64, y + 2, 33, slab("polished_blackstone", false));
        set(63, y + 1, 34, st("dark_oak", "south"));
        wineWall(64, y + 1, 24, 64, y + 3, 28, "west");
        potted(53, y + 1, 23);
        potted(53, y + 1, 35);
        potted(64, y + 1, 35);
        chandelier(58, 30, y + 6, y + 4);
        lights(53, 23, 64, 35, y + 6, 6);
    }

    private void bathroom() {
        int y = TOP;
        // Salle de bain x53..60 z13..21
        fill(53, y, 13, 60, y, 21, "smooth_quartz");
        fill(54, y + 1, 14, 57, y + 1, 16, "smooth_quartz");
        fill(55, y + 1, 15, 56, y + 1, 15, "water_cauldron[level=3]");
        fill(53, y + 1, 19, 53, y + 1, 21, "smooth_quartz");
        set(53, y + 1, 20, "water_cauldron[level=3]");
        set(60, y + 1, 13, "potted_fern");
        fill(58, y + 1, 20, 59, y + 1, 21, "white_carpet");
        set(60, y + 1, 21, "barrel[facing=up,open=false]");
        set(59, y + 1, 16, "white_candle[candles=4,lit=true]");
        painting(60, y + 2, 13, 60, y + 4, 15);
        lights(53, 13, 60, 21, y + 6, 4);
        // Couloir x62..64 z13..21
        rug(62, 13, 64, 21, y + 1, "red", "red");
        set(62, y + 1, 13, "potted_azalea_bush");
        set(64, y + 1, 13, "barrel[facing=up,open=false]");
        lights(62, 13, 64, 21, y + 6, 4);
    }

    private void musicRoom() {
        int y = TOP;
        // Salon de musique x66..79 z13..23 (décor)
        rug(68, 15, 77, 21, y + 1, "blue", "white");
        fill(68, y + 1, 14, 70, y + 1, 14, "black_concrete");
        fill(68, y + 2, 14, 70, y + 2, 14, slab("polished_blackstone", false));
        set(69, y + 1, 15, st("dark_oak", "south"));
        set(74, y + 1, 18, "note_block");
        set(76, y + 1, 18, "jukebox[has_record=false]");
        sofa(72, 21, 76, 21, y + 1, "south");
        wineWall(79, y + 1, 14, 79, y + 3, 22, "west");
        painting(66, y + 2, 18, 66, y + 4, 20);
        potted(66, y + 1, 13);
        chandelier(72, 18, y + 6, y + 4);
        lights(66, 13, 79, 23, y + 6, 6);
    }

    private void billiardRoom() {
        int y = TOP;
        // Le casino clandestin x81..94 z13..26
        fill(81, y, 13, 94, y, 26, "polished_blackstone");
        rug(82, 14, 93, 25, y + 1, "red", "black");
        // Colonnes noir et or
        for (int[] c : new int[][]{{81, 13}, {94, 13}, {94, 26}, {88, 13}}) {
            fill(c[0], y + 1, c[1], c[0], y + 6, c[1], "polished_blackstone");
            set(c[0], y + 2, c[1], "gold_block");
            set(c[0], y + 5, c[1], "gold_block");
        }
        // Table de roulette : tapis vert et plateau tournant
        fill(85, y + 1, 18, 88, y + 1, 21, "dark_oak_planks");
        fill(85, y + 2, 18, 88, y + 2, 21, "green_carpet");
        fill(85, y + 1, 19, 85, y + 1, 20, "target[power=0]");
        fill(85, y + 2, 19, 85, y + 2, 20, "air");
        for (int x = 85; x <= 88; x++) {
            set(x, y + 1, 16, st("crimson", "north"));
            set(x, y + 1, 23, st("crimson", "south"));
        }
        chandelier(86, 19, y + 6, y + 4);
        // Table du barillet
        set(91, y + 1, 15, "dark_oak_planks");
        set(91, y + 2, 15, "red_carpet");
        set(90, y + 1, 15, st("dark_oak", "west"));
        set(92, y + 1, 15, st("dark_oak", "east"));
        // Machines à sous le long du mur est
        for (int z = 18; z <= 22; z += 2) {
            set(94, y + 1, z, "polished_blackstone");
            set(94, y + 2, z, "dispenser[facing=west,triggered=false]");
            set(94, y + 3, z, "gold_block");
        }
        for (int z = 19; z <= 21; z += 2) {
            fill(94, y + 1, z, 94, y + 3, z, "red_nether_bricks");
        }
        // Petit bar et jukebox
        fill(83, y + 1, 13, 86, y + 1, 13, "dark_oak_planks");
        set(84, y + 2, 13, "brewing_stand");
        set(86, y + 2, 13, "red_candle[candles=3,lit=true]");
        set(90, y + 1, 26, "jukebox[has_record=false]");
        painting(81, y + 2, 18, 81, y + 4, 20);
        sofa(81, 19, 81, 20, y + 1, "west");
        lights(81, 13, 94, 26, y + 6, 6);
    }

    private void library() {
        int y = TOP + 7;
        // Bibliothèque x53..61 z13..22 ; le mur est (x62) est la porte secrète
        fill(53, y + 1, 13, 53, y + 4, 22, "bookshelf");
        fill(62, y + 1, 13, 62, y + 5, 22, "bookshelf");
        fill(62, y + 1, 14, 62, y + 2, 14, "chiseled_bookshelf[facing=west]");
        fill(55, y + 1, 16, 59, y + 3, 16, "bookshelf");
        fill(55, y + 1, 19, 59, y + 3, 19, "bookshelf");
        set(57, y + 1, 16, "chiseled_bookshelf[facing=south]");
        painting(54, y + 2, 23, 56, y + 4, 23);
        rug(54, 20, 60, 22, y + 1, "green", "brown");
        set(60, y + 1, 17, "lectern[facing=west,has_book=false,powered=false]");
        set(60, y + 1, 21, st("spruce", "east"));
        set(54, y + 1, 21, st("spruce", "west"));
        smallTable(57, y + 1, 21);
        set(57, y + 2, 21, "candle[candles=3,lit=true]");
        potted(61, y + 1, 22);
        lights(53, 13, 61, 22, y + 6, 4);
    }

    private void secretRoom() {
        int y = TOP + 7;
        // Salle secrète x63..66 z13..22, entre la bibliothèque et le bureau
        fill(63, y, 13, 66, y, 22, "stone_bricks");
        fill(67, y + 1, 13, 67, y + 5, 22, "dark_oak_planks");
        set(64, y + 1, 18, "lectern[facing=south,has_book=false,powered=false]");
        fill(66, y + 1, 16, 66, y + 3, 20, "chiseled_bookshelf[facing=west]");
        fill(63, y + 1, 16, 63, y + 2, 17, "barrel[facing=east,open=false]");
        set(63, y + 3, 16, "candle[candles=3,lit=true]");
        set(65, y + 1, 20, "white_candle[candles=2,lit=true]");
        set(64, y + 6, 18, HANG);
        set(65, y + 6, 14, "soul_lantern[hanging=true]");
        set(64, y + 6, 22, "soul_lantern[hanging=true]");
        for (int[] c : new int[][]{{63, 13}, {66, 13}, {63, 22}, {66, 22}}) {
            set(c[0], y + 6, c[1], "cobweb");
        }
        // Côté bureau : panneau sculpté (porte secrète)
        fill(67, y + 1, 20, 67, y + 3, 22, "stripped_dark_oak_wood[axis=y]");
        fill(67, y + 1, 21, 67, y + 2, 21, "chiseled_bookshelf[facing=east]");
    }

    private void office() {
        int y = TOP + 7;
        // Bureau du Parrain x68..79 z13..22
        rug(69, 15, 78, 21, y + 1, "red", "black");
        fill(72, y + 1, 16, 76, y + 1, 16, "dark_oak_planks");
        set(72, y + 2, 16, STAND);
        set(76, y + 2, 16, "potted_dead_bush");
        set(74, y + 2, 16, "black_candle[candles=1,lit=true]");
        set(74, y + 1, 14, st("dark_oak", "north"));
        set(73, y + 1, 18, st("spruce", "south"));
        set(75, y + 1, 18, st("spruce", "south"));
        // Coffre-fort
        set(79, y + 1, 13, "vault[facing=west]");
        set(79, y + 2, 13, "iron_block");
        set(78, y + 1, 13, "iron_block");
        set(78, y + 2, 13, "iron_block");
        fill(79, y + 1, 15, 79, y + 3, 21, "bookshelf");
        fill(68, y + 1, 13, 68, y + 3, 18, "bookshelf");
        set(68, y + 4, 16, "skeleton_skull[rotation=4]");
        painting(76, y + 2, 23, 78, y + 4, 23);
        potted(78, y + 1, 22);
        smallTable(70, y + 1, 21);
        set(70, y + 2, 21, "brewing_stand");
        chandelier(74, 18, y + 6, y + 4);
        lights(68, 13, 79, 22, y + 6, 6);
        camera(79, y + 5, 22, "west");
    }

    private void bedroom() {
        int y = TOP + 7;
        // Chambre du Parrain x81..94 z13..22
        rug(84, 14, 91, 20, y + 1, "white", "red");
        for (int x : new int[]{87, 88}) {
            set(x, y + 1, 14, "red_bed[facing=north,part=head,occupied=false]");
            set(x, y + 1, 15, "red_bed[facing=north,part=foot,occupied=false]");
        }
        fill(86, y + 1, 13, 89, y + 3, 13, "dark_oak_planks");
        set(85, y + 1, 14, "barrel[facing=up,open=false]");
        set(90, y + 1, 14, "barrel[facing=up,open=false]");
        set(85, y + 2, 14, STAND);
        set(90, y + 2, 14, STAND);
        fill(94, y + 1, 14, 94, y + 3, 17, "spruce_planks");
        fill(94, y + 1, 19, 94, y + 3, 21, "barrel[facing=west,open=false]");
        sofa(82, 20, 82, 21, y + 1, "west");
        smallTable(83, y + 1, 18);
        painting(81, y + 2, 14, 81, y + 4, 16);
        potted(93, y + 1, 22);
        lights(81, 13, 94, 22, y + 6, 6);
    }

    /** Cave de la villa x66..90 z13..26 (sol y=9), sous le salon de musique et le billard. */
    private void cellar() {
        int f = TOP - 7;
        fill(65, f - 1, 12, 91, TOP - 1, 27, "deepslate_tiles");
        air(66, f + 1, 13, 90, f + 5, 26);
        fill(66, f, 13, 90, f, 26, "polished_deepslate");
        fill(66, f + 6, 13, 90, f + 6, 26, "dark_oak_planks");
        // Porte de la cave, au bas de l'escalier du hall
        fill(78, f, 27, 79, f + 1, 28, "stone_bricks");
        fill(78, f + 2, 28, 79, f + 2, 28, st("stone_brick", "south"));
        air(78, f + 3, 28, 79, f + 6, 28);
        fill(78, f + 1, 27, 79, f + 1, 27, st("stone_brick", "south"));
        air(78, f + 2, 27, 79, f + 5, 27);
        // Piliers et arcs
        for (int x : new int[]{72, 78, 84}) {
            for (int z : new int[]{17, 22}) {
                fill(x, f + 1, z, x, f + 5, z, "stone_bricks");
                set(x + 1, f + 5, z, stTop("stone_brick", "west"));
                set(x - 1, f + 5, z, stTop("stone_brick", "east"));
            }
        }
        // Tonneaux contre les murs
        fill(67, f + 1, 13, 89, f + 3, 13, "barrel[facing=south,open=false]");
        fill(66, f + 1, 14, 66, f + 3, 25, "barrel[facing=east,open=false]");
        fill(90, f + 1, 22, 90, f + 3, 25, "barrel[facing=west,open=false]");
        fill(90, f + 1, 15, 90, f + 3, 18, "barrel[facing=west,open=false]");
        set(90, f + 1, 13, "barrel[facing=west,open=false]");
        set(90, f + 2, 13, "candle[candles=3,lit=true]");
        // Rangs de fûts
        for (int x = 69; x <= 87; x++) {
            if (x == 72 || x == 78 || x == 79 || x == 84) {
                continue;
            }
            fill(x, f + 1, 19, x, f + 2, 19, "barrel[facing=north,open=false]");
            set(x, f + 1, 24, "barrel[facing=north,open=false]");
        }
        // Table de dégustation et tableau électrique (coupure de courant)
        table(68, 16, 70, 16, f + 1, "spruce", false);
        set(69, f + 2, 16, "brewing_stand");
        fill(66, f + 1, 20, 66, f + 3, 21, "iron_block");
        set(67, f + 3, 20, "redstone_lamp[lit=false]");
        set(67, f + 2, 21, "lever[face=wall,facing=east,powered=false]");
        lights(66, 13, 90, 26, f + 5, 6);
        camera(89, f + 5, 26, "north");
    }

    /**
     * Prison du sous-sol, à l'ouest de la cave (x52..64 z13..26) : quatre cellules fermées par des portes en fer
     * (on n'en sort pas à la main) et un couloir de garde. On y est envoyé par le plugin, jamais à pied :
     * depuis la cave, une grille dans le mur ouest laisse voir le couloir.
     */
    private void prison() {
        int f = TOP - 7;
        fill(51, f - 1, 12, 65, f + 5, 27, "deepslate_bricks");
        air(52, f + 1, 13, 64, f + 4, 26);
        for (int x = 52; x <= 64; x++) {
            for (int z = 13; z <= 26; z++) {
                set(x, f, z, (x + z) % 2 == 0 ? "polished_blackstone_bricks" : "cracked_polished_blackstone_bricks");
            }
        }
        // Murs entre les cellules (x54, x57, x60, x63) et grilles côté couloir (z20)
        for (int x : new int[]{54, 57, 60, 63}) {
            fill(x, f + 1, 13, x, f + 4, 20, "deepslate_bricks");
        }
        for (int cell = 0; cell < 4; cell++) {
            int x = 52 + cell * 3;
            fill(x, f + 1, 20, x, f + 4, 20, "iron_bars");
            fill(x + 1, f + 3, 20, x + 1, f + 4, 20, "iron_bars");
            door(x + 1, f + 1, 20, "iron", "south", "left");
            // Couchette, seau et chaîne au mur
            set(x, f + 1, 13, slab("spruce", true));
            set(x, f + 1, 14, slab("spruce", true));
            set(x + 1, f + 1, 13, "cauldron");
            set(x, f + 3, 16, "chain[axis=y]");
            set(x + 1, f + 4, 16, HANG);
        }
        fill(64, f + 1, 13, 64, f + 4, 20, "deepslate_bricks");
        // Couloir de garde : bureau, chaise, trousseau de clés, tableau des détenus
        set(64, f + 1, 25, "dark_oak_planks");
        set(64, f + 2, 25, "tripwire_hook[facing=west,attached=false,powered=false]");
        set(63, f + 1, 24, slab("dark_oak", true));
        set(63, f + 1, 23, st("dark_oak", "north"));
        set(63, f + 2, 24, "candle[candles=2,lit=true]");
        fill(52, f + 2, 26, 56, f + 3, 26, "black_concrete");
        set(54, f + 2, 26, "white_concrete");
        set(52, f + 1, 22, "barrel[facing=up,open=false]");
        set(52, f + 1, 23, "barrel[facing=up,open=false]");
        for (int x = 53; x <= 63; x += 5) {
            set(x, f + 4, 23, HANG);
        }
        // Grille dans le mur de la cave : on voit le couloir depuis la cave
        fill(65, f + 1, 26, 65, f + 3, 26, "iron_bars");
        camera(64, f + 4, 21, "west");
    }

    /** Terrasse et jardin : asado, piscine, pergola, bar de la piscine, grotte. */
    private void terrace() {
        int y = TOP;
        for (int x = 8; x <= 50; x++) {
            for (int z = 4; z <= 40; z++) {
                boolean border = x == 8 || x == 50 || z == 4 || z == 40;
                set(x, y, z, border ? "polished_granite" : ((x + z) % 2 == 0 ? "smooth_sandstone" : "cut_sandstone"));
            }
        }
        // Piscine
        fill(20, y - 2, 7, 36, y, 16, "smooth_quartz");
        fill(21, y - 2, 8, 35, y - 2, 15, "light_blue_terracotta");
        fill(21, y - 1, 8, 35, y, 15, "water[level=0]");
        for (int x = 22; x <= 34; x += 3) {
            set(x, y + 1, 18, "white_carpet");
            set(x, y + 1, 19, "white_carpet");
        }
        // Asado : grils et longues tables sous la pergola
        for (int z : new int[]{26, 30}) {
            fill(10, y + 1, z, 12, y + 1, z, "bricks");
            set(11, y + 1, z, "campfire[lit=true,facing=east,signal_fire=false,waterlogged=false]");
            set(11, y + 2, z, "iron_bars");
        }
        set(10, y + 1, 28, "barrel[facing=up,open=false]");
        set(12, y + 1, 28, "smoker[facing=east,lit=true]");
        table(18, 25, 30, 25, y + 1, "spruce", true);
        table(18, 31, 30, 31, y + 1, "spruce", true);
        for (int x = 18; x <= 30; x += 4) {
            set(x, y + 2, 25, "white_candle[candles=2,lit=true]");
            set(x, y + 2, 31, "red_candle[candles=2,lit=true]");
        }
        for (int x : new int[]{16, 24, 32}) {
            for (int z : new int[]{22, 34}) {
                fill(x, y + 1, z, x, y + 4, z, log("dark_oak_log", 'y'));
            }
        }
        fill(16, y + 5, 22, 32, y + 5, 22, "dark_oak_planks");
        fill(16, y + 5, 34, 32, y + 5, 34, "dark_oak_planks");
        for (int x = 16; x <= 32; x += 2) {
            fill(x, y + 5, 23, x, y + 5, 33, slab("dark_oak", false));
            set(x, y + 4, 28, "chain[axis=y]");
            set(x, y + 3, 28, HANG);
        }
        for (int i = 0; i < 14; i++) {
            set(16 + random.nextInt(17), y + 6, 23 + random.nextInt(11), "flowering_azalea_leaves[persistent=true]");
        }
        // Bar de la piscine (décor)
        fill(40, y + 1, 8, 46, y + 1, 8, "dark_oak_planks");
        fill(40, y + 2, 8, 46, y + 2, 8, slab("smooth_quartz", false));
        set(42, y + 3, 8, "brewing_stand");
        for (int x = 40; x <= 46; x += 2) {
            set(x, y + 1, 10, "dark_oak_fence");
        }
        for (int[] c : new int[][]{{39, 6}, {45, 6}, {39, 11}, {45, 11}}) {
            fill(c[0], y + 1, c[1], c[0], y + 3, c[1], log("dark_oak_log", 'y'));
        }
        fill(38, y + 4, 5, 45, y + 4, 12, slab("spruce", false));
        set(43, y + 3, 9, HANG);
        // Grotte (sortie du tunnel du fumoir)
        fill(8, y + 1, 36, 15, y + 5, 40, "mossy_cobblestone");
        air(10, y + 1, 36, 13, y + 3, 38);
        set(11, y + 1, 38, "chiseled_stone_bricks");
        set(12, y + 1, 38, "chiseled_stone_bricks");
        set(11, y + 2, 38, "decorated_pot");
        set(12, y + 2, 38, "candle[candles=4,lit=true]");
        set(10, y + 1, 37, "candle[candles=2,lit=true]");
        set(13, y + 1, 37, "moss_carpet");
        set(11, y + 3, 37, "soul_lantern[hanging=true]");
        for (int x = 8; x <= 15; x++) {
            if (random.nextBoolean()) {
                set(x, y + 6, 37 + random.nextInt(3), "azalea_leaves[persistent=true]");
            }
        }
        for (int x = 9; x <= 37; x += 7) {
            lampPost(x, y + 1, 5);
        }
        for (int x = 19; x <= 49; x += 10) {
            lampPost(x, y + 1, 41);
        }
        olive(44, y + 1, 30);
        olive(10, y + 1, 14);
        olive(44, y + 1, 18);
        camera(51, y + 6, 33, "west");
    }

    // ==================================================================
    // Tunnels des passages secrets
    // ==================================================================

    /** Tunnel fait de segments droits : tous les murs d'abord, puis tous les vides. */
    private void tunnel(int y, int[][] segments) {
        for (int[] s : segments) {
            fill(Math.min(s[0], s[2]) - 1, y - 1, Math.min(s[1], s[3]) - 1, Math.max(s[0], s[2]) + 1, y + 2, Math.max(s[1], s[3]) + 1, "stone_bricks");
        }
        for (int[] s : segments) {
            air(s[0], y, s[1], s[2], y + 1, s[3]);
            fill(s[0], y - 1, s[1], s[2], y - 1, s[3], "cobblestone");
        }
    }

    private void tunnels() {
        // Cave de la villa → garage de la bodega (tunnel des contrebandiers)
        int f = TOP - 7;
        tunnel(2, new int[][]{{100, 29, 100, 66}, {90, 66, 100, 66}});
        tunnel(f + 1, new int[][]{{92, 20, 100, 20}});
        for (int i = 1; i <= 8; i++) {
            int z = 20 + i;
            int top = f - i;
            fill(99, top - 1, z, 101, top + 4, z, "stone_bricks");
            set(100, top, z, st("stone_brick", "north"));
            air(100, top + 1, z, 100, top + 3, z);
        }
        for (int z = 32; z <= 64; z += 8) {
            set(101, 3, z, "shroomlight");
        }
        set(95, 3, 67, "shroomlight");
        set(98, f + 2, 19, "shroomlight");
        // Fût secret dans le mur est de la cave
        fill(91, f + 1, 20, 91, f + 2, 20, "barrel[facing=west,open=false]");
        // Fumoir de la casona → grotte de la terrasse (long tunnel sinueux)
        int t = -4;
        // Tunnel droit : il doit rester plus court que le trajet par les escaliers (~110 blocs).
        tunnel(t, new int[][]{{4, 123, 7, 123}, {4, 40, 4, 123}, {4, 40, 11, 40}});
        for (int z = 44; z <= 120; z += 9) {
            set(3, t + 1, z, "shroomlight");
        }
        set(12, t, 40, "chiseled_stone_bricks");
        set(8, t, 123, "chiseled_stone_bricks");
        riddleRooms(t);
        passageMarkers();
    }

    /** Une petite salle à énigme au milieu de chacun des deux tunnels. */
    private void riddleRooms(int t) {
        // La planque des contrebandiers, à l'ouest du tunnel cave ↔ garage (x=100)
        fill(94, 1, 44, 99, 5, 50, "stone_bricks");
        air(95, 2, 45, 98, 4, 49);
        fill(95, 1, 45, 98, 1, 49, "spruce_planks");
        air(99, 2, 47, 99, 3, 47);
        set(95, 2, 47, "lectern[facing=east,has_book=false,powered=false]");
        fill(95, 2, 45, 96, 2, 45, "barrel[facing=up,open=false]");
        set(95, 3, 45, "barrel[facing=up,open=false]");
        fill(95, 2, 49, 97, 2, 49, "barrel[facing=up,open=false]");
        set(96, 3, 49, "red_candle[candles=3,lit=true]");
        set(98, 2, 45, "gold_block");
        set(97, 4, 47, HANG);
        // La grotte des cristaux, à l'est du tunnel de la colline (x=4)
        fill(5, t - 1, 78, 10, t + 3, 84, "mossy_stone_bricks");
        air(6, t, 79, 9, t + 2, 83);
        fill(6, t - 1, 79, 9, t - 1, 83, "moss_block");
        air(5, t, 81, 5, t + 1, 81);
        set(9, t, 81, "lectern[facing=west,has_book=false,powered=false]");
        for (int[] c : new int[][]{{6, 79}, {9, 79}, {6, 83}, {9, 83}}) {
            set(c[0], t, c[1], "amethyst_block");
            set(c[0], t + 1, c[1], "amethyst_cluster[facing=up,waterlogged=false]");
        }
        set(10, t + 1, 80, "sea_lantern");
        set(10, t + 1, 82, "sea_lantern");
        set(7, t + 2, 81, "spore_blossom");
        set(8, t, 79, "flowering_azalea");
        set(7, t, 83, "fern");
    }

    /** Une plante posée si la case est vide. */
    private boolean plant(int x, int y, int z, String block) {
        if (!isAir(x, y, z)) {
            return false;
        }
        set(x, y, z, block);
        extras.add(new Extra(x, y, z));
        return true;
    }

    boolean onGrass(int x, int z, int y) {
        return get(x, y, z).startsWith("grass_block") && isAir(x, y + 1, z) && isAir(x, y + 2, z) && !inStairAxis(x, z);
    }

    /** Fleurs au bord des chemins, massifs et haies devant les façades, vigne vierge sur les murs. Rien sur les passages. */
    private void embellish() {
        Random r = new Random(1931);
        String[] small = {"poppy", "oxeye_daisy", "cornflower", "azure_bluet", "allium", "white_tulip", "lily_of_the_valley"};
        String[] tall = {"rose_bush", "peony", "lilac"};
        // Massifs : le long de l'allée du manoir, des façades et autour de la fontaine
        for (int z = 38; z <= 45; z++) {
            for (int x : new int[]{68, 77}) {
                bush(x, groundAt(x, z), z, tall[r.nextInt(tall.length)]);
            }
            for (int x : new int[]{67, 78}) {
                if (onGrass(x, z, TOP)) {
                    plant(x, TOP + 1, z, "flowering_azalea_leaves[persistent=true]");
                }
            }
        }
        int[][] fronts = {{53, 37, 64, 37, TOP}, {81, 28, 94, 28, TOP}, {12, 60, 38, 60, MID}, {39, 63, 39, 76, MID}, {51, 13, 51, 23, TOP}};
        for (int[] f : fronts) {
            for (int x = f[0]; x <= f[2]; x++) {
                for (int z = f[1]; z <= f[3]; z++) {
                    // Pas devant une porte
                    boolean door = false;
                    for (int d = -3; d <= 3; d++) {
                        door |= get(x + d, f[4] + 1, z - 1).contains("_door[") || get(x + d, f[4] + 1, z + 2).contains("_door[")
                                || get(x - 1, f[4] + 1, z + d).contains("_door[") || get(x + 1, f[4] + 1, z + d).contains("_door[");
                    }
                    if (!door) {
                        bush(x, f[4], z, tall[r.nextInt(tall.length)]);
                    }
                }
            }
        }
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -7; dz <= 7; dz++) {
                double d = Math.hypot(dx, dz);
                int x = 49 + dx, z = 74 + dz;
                if (d > 5 && d <= 6.2 && onGrass(x, z, MID)) {
                    plant(x, MID + 1, z, small[r.nextInt(small.length)]);
                } else if (d > 6.2 && d <= 7 && onGrass(x, z, MID)) {
                    plant(x, MID + 1, z, "azalea_leaves[persistent=true]");
                }
            }
        }
        // Fleurs au bord de tous les chemins
        for (int x = v.minX + 1; x < v.maxX(); x++) {
            for (int z = 0; z < v.maxZ(); z++) {
                int h = groundAt(x, z);
                boolean path = false;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    String b = baseOf(get(x + d[0], h, z + d[1]));
                    path |= b.equals("gravel") || b.equals("dirt_path");
                }
                if (path && onGrass(x, z, h) && r.nextInt(3) == 0) {
                    plant(x, h + 1, z, small[r.nextInt(small.length)]);
                }
            }
        }
        // Vigne vierge sur les façades sud et le pignon ouest du manoir
        for (int x = 53; x <= 94; x++) {
            int wall = x <= 64 ? 36 : x <= 80 ? 36 : 27;
            if (r.nextInt(3) == 0) {
                int low = TOP + 2 + r.nextInt(2);
                for (int y = low; y <= low + 2 + r.nextInt(3); y++) {
                    if (get(x, y, wall).equals(VILLA)) {
                        plant(x, y, wall + 1, "vine[north=true]");
                    }
                }
            }
        }
    }

    private void bush(int x, int y, int z, String kind) {
        if (onGrass(x, z, y)) {
            plant(x, y + 1, z, kind + "[half=lower]");
            plant(x, y + 2, z, kind + "[half=upper]");
        }
    }

    /**
     * Repère commun à toutes les entrées cachées : une flamme bleue (lanterne des âmes) posée à côté.
     * Aucune autre lanterne bleue n'est utilisée dans les pièces, donc « flamme bleue = passage secret ».
     * Dans les tunnels, une flamme bleue marque aussi chaque sortie.
     */
    private void passageMarkers() {
        String blue = "soul_lantern[hanging=false]";
        int u = TOP + 8, c = TOP - 6, m = MID + 1, l = LOW + 1, t = TOP + 1;
        set(61, u, 13, blue);       // bibliothèque, au pied du rayonnage pivotant
        set(68, u, 22, blue);       // bureau, à côté du panneau sculpté
        set(90, c, 21, blue);       // cave, à côté du fût secret
        set(91, m, 75, blue);       // garage, à côté de la trappe
        set(10, l, 124, blue);      // fumoir, au pied de la bibliothèque
        set(9, t, 35, blue);        // grotte de la terrasse, de part et d'autre de l'entrée
        set(14, t, 35, blue);
        // Sorties, côté tunnel
        set(96, c, 21, blue);
        set(91, 2, 67, blue);
        set(6, -4, 122, blue);
        set(11, -4, 41, blue);
    }


    // ==================================================================
    // Éclairage : chaque chemin et chaque pièce reçoit assez de lumière
    // ==================================================================

    private static final Set<String> PATH_BLOCKS = Set.of("dirt_path", "gravel", "polished_andesite", "stone_bricks",
            "smooth_stone", "cobblestone", "polished_granite", "cut_sandstone", "smooth_sandstone", "stone_brick_stairs",
            "stone_brick_slab", "polished_andesite_slab", "polished_andesite_stairs", "spruce_planks", "mossy_cobblestone");
    private static final Set<String> SOIL = Set.of("grass_block", "dirt", "coarse_dirt", "moss_block", "podzol");
    /** Lumière minimale visée aux pieds des joueurs (le plugin donne l'Obscurité sous 7). */
    private static final int MIN_LIGHT = 7;

    private byte[] light;
    private boolean[] opaqueById = new boolean[0];

    private int idx(int x, int y, int z) {
        return ((y - v.minY) * v.sizeZ + (z - v.minZ)) * v.sizeX + (x - v.minX);
    }

    private boolean inside(int x, int y, int z) {
        return x >= v.minX && x <= v.maxX() && y >= v.minY && y <= v.maxY() && z >= v.minZ && z <= v.maxZ();
    }

    private static String baseOf(String block) {
        int i = block.indexOf('[');
        return i < 0 ? block : block.substring(0, i);
    }

    private static int emission(String block) {
        String b = baseOf(block);
        switch (b) {
            case "lantern", "shroomlight", "glowstone", "sea_lantern", "jack_o_lantern":
                return 15;
            case "torch", "wall_torch", "end_rod":
                return 14;
            case "soul_lantern":
                return 10;
            case "campfire":
                return block.contains("lit=false") ? 0 : 15;
            case "redstone_lamp":
                return block.contains("lit=true") ? 15 : 0;
            default:
                break;
        }
        if (b.endsWith("candle") && block.contains("lit=true")) {
            int i = block.indexOf("candles=");
            return 3 * (i < 0 ? 1 : block.charAt(i + 8) - '0');
        }
        return 0;
    }

    private boolean opaque(int i) {
        List<String> pal = v.palette();
        if (opaqueById.length < pal.size()) {
            boolean[] n = new boolean[pal.size()];
            for (int k = 0; k < pal.size(); k++) {
                n[k] = Voxels.isFull(pal.get(k));
            }
            opaqueById = n;
        }
        return opaqueById[v.raw(i)];
    }

    /** Propage la lumière d'une source (algorithme de remplissage, comme le jeu, sans le ciel). */
    private void spread(ArrayDeque<int[]> queue) {
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            int level = light[idx(c[0], c[1], c[2])] - 1;
            if (level <= 0) {
                continue;
            }
            for (int[] d : dirs) {
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                if (!inside(x, y, z)) {
                    continue;
                }
                int i = idx(x, y, z);
                if (light[i] < level && !opaque(i)) {
                    light[i] = (byte) level;
                    queue.add(new int[]{x, y, z});
                }
            }
        }
    }

    private void addLight(int x, int y, int z, String block) {
        set(x, y, z, block);
        int i = idx(x, y, z);
        light[i] = (byte) Math.max(light[i], emission(block));
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{x, y, z});
        spread(q);
    }

    private int lightAt(int x, int y, int z) {
        return inside(x, y, z) ? light[idx(x, y, z)] : 0;
    }

    private int topAt(int x, int z) {
        for (int y = v.maxY(); y > v.minY; y--) {
            if (!get(x, y, z).equals("air")) {
                return y;
            }
        }
        return v.minY;
    }

    private boolean isAir(int x, int y, int z) {
        return inside(x, y, z) && get(x, y, z).equals("air");
    }

    private boolean inRoom(String room, int x, int z) {
        int[] r = rooms.get(room);
        return r != null && x >= r[0] && x <= r[3] && z >= r[2] && z <= r[5];
    }

    private void lighting() {
        light = new byte[v.volume()];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int y = v.minY; y <= v.maxY(); y++) {
            for (int z = v.minZ; z <= v.maxZ(); z++) {
                for (int x = v.minX; x <= v.maxX(); x++) {
                    int e = emission(get(x, y, z));
                    if (e > 0) {
                        light[idx(x, y, z)] = (byte) e;
                        q.add(new int[]{x, y, z});
                    }
                }
            }
        }
        spread(q);
        lightPaths();
        lightRooms();
        light = null;
    }

    /** Réverbères le long des chemins dehors : posés là où ils éclairent le plus de chemin encore sombre. */
    private void lightPaths() {
        int w = v.sizeX;
        int[] pathTop = new int[w * v.sizeZ];
        Arrays.fill(pathTop, Integer.MIN_VALUE);
        for (int z = v.minZ + 1; z < v.maxZ(); z++) {
            for (int x = v.minX + 1; x < v.maxX(); x++) {
                int t = groundAt(x, z) + 3;
                while (t > v.minY && isAir(x, t, z)) {
                    t--;
                }
                if (PATH_BLOCKS.contains(baseOf(get(x, t, z))) && Math.abs(t - groundAt(x, z)) <= 2
                        && isAir(x, t + 1, z) && isAir(x, t + 2, z)) {
                    pathTop[(z - v.minZ) * w + (x - v.minX)] = t;
                }
            }
        }
        for (int z = v.minZ + 1; z < v.maxZ(); z++) {
            for (int x = v.minX + 1; x < v.maxX(); x++) {
                int t = pathTop[(z - v.minZ) * w + (x - v.minX)];
                if (t == Integer.MIN_VALUE || lightAt(x, t + 1, z) >= MIN_LIGHT) {
                    continue;
                }
                boolean paving = inRoom("terrasse", x, z);
                int bestScore = 0, bx = 0, bz = 0, bt = 0;
                for (int px = x - 2; px <= x + 6; px++) {
                    for (int pz = z - 2; pz <= z + 6; pz++) {
                        if (px <= v.minX || px >= v.maxX() || pz <= v.minZ || pz >= v.maxZ()) {
                            continue;
                        }
                        int pt = topAt(px, pz);
                        boolean onPath = pathTop[(pz - v.minZ) * w + (px - v.minX)] != Integer.MIN_VALUE;
                        boolean ok = onPath ? paving && Voxels.isFull(get(px, pt, pz))
                                : SOIL.contains(baseOf(get(px, pt, pz))) && besidePath(pathTop, px, pz);
                        if (!ok || inStairAxis(px, pz) || Math.abs(pt - t) > 2 || !isAir(px, pt + 1, pz) || !isAir(px, pt + 2, pz) || !isAir(px, pt + 3, pz)) {
                            continue;
                        }
                        int own = Math.abs(x - px) + Math.abs(z - pz) + Math.abs(pt + 3 - (t + 1));
                        if (15 - own < MIN_LIGHT) {
                            continue;
                        }
                        int score = 0;
                        for (int qx = Math.max(px - 8, v.minX + 1); qx <= Math.min(px + 8, v.maxX() - 1); qx++) {
                            for (int qz = Math.max(pz - 8, v.minZ + 1); qz <= Math.min(pz + 8, v.maxZ() - 1); qz++) {
                                int qt = pathTop[(qz - v.minZ) * w + (qx - v.minX)];
                                if (qt == Integer.MIN_VALUE || lightAt(qx, qt + 1, qz) >= MIN_LIGHT) {
                                    continue;
                                }
                                int dist = Math.abs(qx - px) + Math.abs(qz - pz) + Math.abs(pt + 3 - (qt + 1));
                                if (15 - dist >= MIN_LIGHT) {
                                    score++;
                                }
                            }
                        }
                        if (score > bestScore) {
                            bestScore = score;
                            bx = px;
                            bz = pz;
                            bt = pt;
                        }
                    }
                }
                if (bestScore > 0) {
                    fill(bx, bt + 1, bz, bx, bt + 2, bz, "dark_oak_fence");
                    addLight(bx, bt + 3, bz, STAND);
                } else if (Voxels.isFull(get(x, t, z))) {
                    // Pas de place à côté : spot encastré dans le sol du chemin
                    addLight(x, t, z, "shroomlight");
                }
            }
        }
    }

    /** Dans l'axe d'un grand escalier, juste devant : un réverbère y boucherait le passage. */
    private static boolean inStairAxis(int x, int z) {
        int[][] axes = {{20, 23, 40, 62}, {70, 75, 40, 60}, {38, 42, 92, 118}, {140, 143, 92, 118}, {60, 84, 55, 60}};
        for (int[] a : axes) {
            if (x >= a[0] && x <= a[1] && z >= a[2] && z <= a[3]) {
                return true;
            }
        }
        return false;
    }

    private boolean besidePath(int[] pathTop, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int nx = x + dx, nz = z + dz;
                if (nx > v.minX && nx < v.maxX() && nz > v.minZ && nz < v.maxZ()
                        && pathTop[(nz - v.minZ) * v.sizeX + (nx - v.minX)] != Integer.MIN_VALUE) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Lanternes suspendues sous tous les plafonds (pièces, couloirs, salles de décor, porches) là où le sol
     * reste trop sombre. Les tunnels secrets gardent leur pénombre.
     */
    private void lightRooms() {
        for (int y = v.minY + 1; y < v.maxY() - 2; y++) {
            for (int z = v.minZ + 1; z < v.maxZ(); z++) {
                for (int x = v.minX + 1; x < v.maxX(); x++) {
                    if (!isAir(x, y, z) || !isAir(x, y + 1, z) || isAir(x, y - 1, z)
                            || get(x, y - 1, z).startsWith("water") || lightAt(x, y, z) >= MIN_LIGHT || inPassage(x, y, z)) {
                        continue;
                    }
                    int c = y + 2;
                    while (c <= y + 12 && isAir(x, c, z)) {
                        c++;
                    }
                    String ceiling = c > y + 12 ? "air" : get(x, c, z);
                    String cb = baseOf(ceiling);
                    boolean hangable = Voxels.isFull(ceiling) || cb.endsWith("_stairs") || cb.endsWith("_slab")
                            || cb.contains("fence") || cb.contains("chain");
                    String floor = baseOf(get(x, y - 1, z));
                    boolean steps = floor.endsWith("_stairs") || floor.endsWith("_slab");
                    if (c > y + 12 || c < (steps ? y + 4 : y + 3) || !hangable) {
                        continue;
                    }
                    int lamp = Math.min(c - 1, y + 3);
                    for (int k = lamp + 1; k < c; k++) {
                        set(x, k, z, "chain[axis=y]");
                    }
                    addLight(x, lamp, z, HANG);
                }
            }
        }
    }

    private boolean inPassage(int x, int y, int z) {
        for (PassageSpec p : passages.values()) {
            int[] r = p.zone();
            if (x >= r[0] - 1 && x <= r[3] + 1 && y >= r[1] - 1 && y <= r[4] + 2 && z >= r[2] - 1 && z <= r[5] + 1) {
                return true;
            }
        }
        return false;
    }

    // ==================================================================
    // Zones de jeu (arena.yml)
    // ==================================================================

    private void layout() {
        int[][] lampSpots = {
                {10, 17, 38},   // fond de la grotte de la terrasse
                {44, 17, 7},    // derrière le bar de la piscine
                {93, 17, 24},   // coin de la salle de billard
                {93, 24, 21},   // chambre du Parrain
                {67, 10, 25},   // fond de la cave
                {36, 9, 74},    // garde-manger du pavillon
                {103, 9, 88},   // chai à barriques
                {124, 9, 88},   // poste de garde du milieu
                {113, 1, 135},  // cabane de vendange
                {22, 1, 120},   // vestibule de la casona
                {164, 1, 121},  // pied du mirador est
                {33, 1, 149},   // guérite de l'entrée
                {140, 17, 22},  // allée des oliviers du plateau
        };
        for (int[] l : lampSpots) {
            lamps.add(new double[]{l[0] + 0.5, l[1], l[2] + 0.5});
        }
        int t = TOP + 1, u = TOP + 8, m = MID + 1, l = LOW + 1;
        rooms.put("hall", new int[]{66, t, 25, 79, t + 5, 35});
        rooms.put("salon", new int[]{53, t, 23, 64, t + 5, 35});
        rooms.put("salle-a-manger", new int[]{13, m, 63, 26, m + 4, 75});
        rooms.put("cuisine", new int[]{28, m, 63, 37, m + 4, 70});
        rooms.put("bar", new int[]{13, m, 77, 26, m + 4, 87});
        rooms.put("cave", new int[]{66, TOP - 6, 13, 90, TOP - 2, 26});
        rooms.put("bureau", new int[]{68, u, 13, 79, u + 5, 22});
        rooms.put("bibliotheque", new int[]{53, u, 13, 61, u + 5, 22});
        rooms.put("fumoir", new int[]{9, l, 119, 19, l + 4, 127});
        rooms.put("terrasse", new int[]{6, t, 2, 50, t + 9, 41});
        rooms.put("garage", new int[]{86, m, 60, 104, m + 6, 76});
        rooms.put("salle-de-bain", new int[]{53, t, 13, 60, t + 5, 21});
        rooms.put("vignoble", new int[]{105, l, 129, 114, l + 4, 136});
        rooms.put("production", new int[]{63, m, 60, 84, m + 9, 74});
        rooms.put("securite", new int[]{46, l, 145, 55, l + 3, 154});
        rooms.put("chambre", new int[]{81, u, 13, 94, u + 5, 22});

        points.put("lobby", new double[]{39.5, l, 140.5, 180});
        points.put("accueil", new double[]{58.5, t, 31.5, 180});
        points.put("hall", new double[]{72.5, t, 33.5, 180});
        // Le Marchand, au fond de l'allée du chai à barriques (bodega), tourné vers l'entrée
        points.put("marchand", new double[]{91.0, m, 88.5, 180});
        points.put("voiture", new double[]{97.5, m, 70.5, 180});
        points.put("coffre", new double[]{79.5, u, 13.5, -90});
        points.put("registre", new double[]{64.5, u, 18.5, 180});
        points.put("code-tableau", new double[]{55.5, u, 22.5, 0});
        points.put("code-cave", new double[]{89.5, TOP - 6, 14.5, -90});
        points.put("code-voiture", new double[]{99.5, m, 70.5, 90});

        // Casino et énigmes
        points.put("casino-roulette", new double[]{87.0, t, 20.0, 0});
        points.put("casino-machine", new double[]{93.5, t, 20.5, -90});
        points.put("casino-barillet", new double[]{91.5, t, 15.5, 0});
        points.put("enigme-garage", new double[]{96.5, 2, 47.5, 90});
        points.put("enigme-jardin", new double[]{7.5, -4, 81.5, -90});

        // Écrans des caméras (poste de sécurité) et caméras consultables : œil de la caméra, orientation au repos.
        // Pas de caméra dans les pièces fermées, les étages, la cuisine, le bar, la salle à manger, les vignes
        // ni les passages secrets : ce sont les angles morts.
        points.put("ecrans", new double[]{53.5, l, 149.5, -90});
        points.put("camera-portail", new double[]{43.4, 3.6, 150.5, 135});
        points.put("camera-parking", new double[]{33.5, 3.6, 146.4, 95});
        points.put("camera-jardin", new double[]{40.4, 13.6, 70.5, -90});
        points.put("camera-chai", new double[]{77.4, 12.6, 89.5, -90});
        points.put("camera-escalier", new double[]{84.5, 19.6, 43.4, 0});
        points.put("camera-hall", new double[]{72.5, 28.6, 34.4, 180});
        points.put("camera-terrasse", new double[]{44.4, 27.6, 9.5, 45});
        // Cellules de la prison du sous-sol (on y regarde vers la grille)
        for (int cell = 0; cell < 4; cell++) {
            points.put("prison-" + (cell + 1), new double[]{53.0 + cell * 3, TOP - 6, 16.5, 0});
        }

        passages.put("bibliotheque-bureau", new PassageSpec(
                new int[]{63, u, 13, 66, u + 5, 22},
                new double[]{61.5, u, 14.5, -90}, new double[]{68.5, u, 21.5, 90},
                new double[]{64.5, u, 13.5, 0}, new double[]{65.5, u, 22.5, 180}));
        passages.put("cave-garage", new PassageSpec(
                new int[]{90, 2, 29, 100, 3, 66},
                new double[]{90.5, TOP - 6, 20.5, -90}, new double[]{90.5, m, 74.5, 0},
                new double[]{95.5, TOP - 6, 20.5, -90}, new double[]{90.5, 2, 66.5, 90}));
        passages.put("fumoir-terrasse", new PassageSpec(
                new int[]{4, -4, 40, 11, -3, 123},
                new double[]{10.5, l, 123.5, 90}, new double[]{11.5, t, 35.5, 180},
                new double[]{6.5, -4, 123.5, 90}, new double[]{11.5, -4, 40.5, 0}));
    }

    /** Distances à vol d'oiseau entre les lieux des events obligatoires (pour vérifier le plan). */
    public List<String> travelReport() {
        List<String> out = new ArrayList<>();
        String[] keys = {"salon", "salle-a-manger", "cave", "fumoir", "hall"};
        for (int i = 0; i + 1 < keys.length; i++) {
            int[] a = rooms.get(keys[i]);
            int[] b = rooms.get(keys[i + 1]);
            double d = Math.hypot((a[0] + a[3]) / 2.0 - (b[0] + b[3]) / 2.0, (a[2] + a[5]) / 2.0 - (b[2] + b[5]) / 2.0);
            out.add(keys[i] + " -> " + keys[i + 1] + " : " + Math.round(d) + " blocs");
        }
        return out;
    }
}
