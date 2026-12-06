package fr.lorens.mafiamc.villa;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Plan de la villa « Finca Don Vittorio » : un domaine viticole au pied des Andes.
 * Tout est en coordonnées relatives : x vers l'est, z vers le sud, y = 0 au niveau du sol.
 * Le coin nord-ouest du domaine est en (0, 0, 0) ; les montagnes décoratives sont au nord (z < 0).
 *
 * Plan général (vu de dessus) :
 * <pre>
 *  z -40..-6  montagnes (décor, hors du domaine)
 *  z   0      mur d'enceinte nord
 *  z   1..12  vignes + puits (sortie du passage du fumoir)        ┐ pièce « terrasse »
 *  z  13..21  terrasse : pergola, piscine, pavillon de dégustation ┘
 *  z  22..57  maison (x 20..99), deux étages au nord, un étage au sud
 *  z  58..98  cour d'honneur : allée, fontaine, cyprès, lobby
 *  z  99      mur d'enceinte sud et portail
 * </pre>
 * Rez-de-chaussée (sol y=0, plafond y=7) :
 * <pre>
 *  z 23..36 : salon x21..44 | salle à manger x46..67 | cuisine x69..83 | bar x85..98
 *  z 38..40 : couloir
 *  z 42..56 : fumoir x21..33 | salle de bain x35..44 | hall x46..61 | escalier de la cave x63..72 | garage x74..98
 * </pre>
 * Étage (sol y=7, plafond y=13) :
 * <pre>
 *  z 23..36 : bibliothèque x21..40 | salle secrète x42..46 | bureau x48..67 | chambre du Parrain x69..98
 *  z 38..40 : couloir et galerie au-dessus du hall
 * </pre>
 * Sous-sol : cave x73..98 z23..47 (sol y=-7), tunnels des passages secrets à y=-6.
 */
public final class VillaPlan {

    public static final int MIN_X = 0, MAX_X = 119;
    public static final int MIN_Y = -10, MAX_Y = 44;
    public static final int MIN_Z = -40, MAX_Z = 99;

    /** Pièce : x1, y1, z1, x2, y2, z2 (bornes incluses, y = hauteur des pieds). */
    public final Map<String, int[]> rooms = new LinkedHashMap<>();
    /** Point : x, y, z, yaw. */
    public final Map<String, double[]> points = new LinkedHashMap<>();
    public final Map<String, PassageSpec> passages = new LinkedHashMap<>();

    public record PassageSpec(int[] zone, double[] doorA, double[] doorB, double[] insideA, double[] insideB) {
    }

    private static final String EXT = "calcite";
    private static final String INT = "smooth_sandstone";
    private static final String CEIL = "spruce_planks";
    private static final String BEAM = "stripped_dark_oak_log[axis=y]";
    private static final String HANG = "lantern[hanging=true]";

    private final Voxels v = new Voxels(MIN_X, MIN_Y, MIN_Z, MAX_X, MAX_Y, MAX_Z);
    private final Random random = new Random(1987);

    public static VillaPlan create() {
        VillaPlan plan = new VillaPlan();
        plan.build();
        return plan;
    }

    public Voxels voxels() {
        return v;
    }

    private void build() {
        terrain();
        mountains();
        estateWall();
        vineyard();
        terrace();
        forecourt();
        sideGardens();
        houseShell();
        groundFloor();
        upperFloor();
        underground();
        v.connect();
        layout();
    }

    // ------------------------------------------------------------------
    // Petits outils
    // ------------------------------------------------------------------

    private void set(int x, int y, int z, String b) { v.set(x, y, z, b); }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String b) { v.fill(x1, y1, z1, x2, y2, z2, b); }

    private void air(int x1, int y1, int z1, int x2, int y2, int z2) { v.fill(x1, y1, z1, x2, y2, z2, "air"); }

    private static String stairs(String mat, String facing) {
        return mat + "_stairs[facing=" + facing + ",half=bottom,shape=straight,waterlogged=false]";
    }

    private static String topStairs(String mat, String facing) {
        return mat + "_stairs[facing=" + facing + ",half=top,shape=straight,waterlogged=false]";
    }

    private void door(int x, int y, int z, String mat, String facing, String hinge) {
        set(x, y, z, mat + "_door[facing=" + facing + ",half=lower,hinge=" + hinge + ",open=false,powered=false]");
        set(x, y + 1, z, mat + "_door[facing=" + facing + ",half=upper,hinge=" + hinge + ",open=false,powered=false]");
    }

    /** Lanternes suspendues sous un plafond, en grille. */
    private void lights(int x1, int z1, int x2, int z2, int y, int step) {
        for (int x = x1 + step / 2; x <= x2; x += step) {
            for (int z = z1 + step / 2; z <= z2; z += step) {
                if (v.get(x, y, z).equals("air")) {
                    set(x, y, z, HANG);
                }
            }
        }
    }

    private void chandelier(int x, int z, int top, int bottom) {
        fill(x, bottom + 1, z, x, top, z, "chain[axis=y]");
        set(x, bottom, z, HANG);
    }

    private void lampPost(int x, int z) {
        set(x, 1, z, "dark_oak_fence");
        set(x, 2, z, "dark_oak_fence");
        set(x, 3, z, "lantern[hanging=false]");
    }

    private void cypress(int x, int z, int h) {
        set(x, 1, z, "spruce_log[axis=y]");
        fill(x, 2, z, x, h, z, "spruce_leaves[persistent=true]");
        for (int y = 3; y <= h - 2; y++) {
            set(x + 1, y, z, "spruce_leaves[persistent=true]");
            set(x - 1, y, z, "spruce_leaves[persistent=true]");
            set(x, y, z + 1, "spruce_leaves[persistent=true]");
            set(x, y, z - 1, "spruce_leaves[persistent=true]");
        }
    }

    private void olive(int x, int z) {
        fill(x, 1, z, x, 2, z, "oak_log[axis=y]");
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = 3; y <= 4; y++) {
                    int d = Math.abs(dx) + Math.abs(dz);
                    if (d <= (y == 3 ? 3 : 2) && random.nextInt(6) > 0) {
                        set(x + dx, y, z + dz, random.nextBoolean() ? "azalea_leaves[persistent=true]" : "oak_leaves[persistent=true]");
                    }
                }
            }
        }
        set(x, 3, z, "oak_log[axis=y]");
        set(x, 5, z, "azalea_leaves[persistent=true]");
    }

    /** Toit à quatre pans en escaliers (un rang de débord inclus dans le rectangle). */
    private void hipRoof(int x1, int z1, int x2, int z2, int y, String mat) {
        for (int k = 0; ; k++) {
            int ax = x1 + k, bx = x2 - k, az = z1 + k, bz = z2 - k, yy = y + k;
            if (bx < ax || bz < az) {
                break;
            }
            if (bx - ax <= 1 || bz - az <= 1) {
                fill(ax, yy, az, bx, yy, bz, mat + "s");
                break;
            }
            for (int x = ax; x <= bx; x++) {
                set(x, yy, az, stairs(mat, "south"));
                set(x, yy, bz, stairs(mat, "north"));
            }
            for (int z = az; z <= bz; z++) {
                set(ax, yy, z, stairs(mat, "east"));
                set(bx, yy, z, stairs(mat, "west"));
            }
            set(ax, yy, az, mat + "s");
            set(bx, yy, az, mat + "s");
            set(ax, yy, bz, mat + "s");
            set(bx, yy, bz, mat + "s");
        }
    }

    /** Fenêtres de 2 de large tous les 5 blocs dans un mur parallèle à l'axe x. */
    private void windowsX(int z, int xa, int xb, int y1, int y2, int... skip) {
        for (int x = xa; x <= xb; x++) {
            int m = (x - xa) % 5;
            if ((m == 1 || m == 2) && !near(x, skip)) {
                fill(x, y1, z, x, y2, z, "glass_pane");
            }
        }
    }

    private void windowsZ(int x, int za, int zb, int y1, int y2, int... skip) {
        for (int z = za; z <= zb; z++) {
            int m = (z - za) % 5;
            if ((m == 1 || m == 2) && !near(z, skip)) {
                fill(x, y1, z, x, y2, z, "glass_pane");
            }
        }
    }

    private static boolean near(int t, int[] skip) {
        for (int s : skip) {
            if (Math.abs(t - s) <= 1) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Extérieur
    // ------------------------------------------------------------------

    private void terrain() {
        fill(MIN_X, MIN_Y, MIN_Z, MAX_X, -3, MAX_Z, "stone");
        fill(MIN_X, -2, MIN_Z, MAX_X, -1, MAX_Z, "dirt");
        fill(MIN_X, 0, MIN_Z, MAX_X, 0, MAX_Z, "grass_block[snowy=false]");
    }

    /** Une petite chaîne de montagnes enneigées en toile de fond, au nord du domaine. */
    private void mountains() {
        int[][] peaks = {{12, -24, 26, 18}, {40, -30, 38, 24}, {70, -26, 30, 20}, {100, -32, 40, 24}, {118, -20, 22, 14}};
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= -6; z++) {
                double h = 0;
                for (int[] p : peaks) {
                    double d = Math.hypot(x - p[0], z - p[1]);
                    h = Math.max(h, p[2] * (1 - d / p[3]));
                }
                int top = (int) Math.round(h + Math.sin(x * 0.7) * 0.8 + Math.cos(z * 0.9) * 0.8);
                if (top < 1) {
                    continue;
                }
                top = Math.min(top, MAX_Y);
                for (int y = 1; y <= top; y++) {
                    String b = ((x * 7 + y * 3 + z * 5) % 11 == 0) ? "andesite" : "stone";
                    if (y == top) {
                        int n = Math.floorMod(x * 31 + z * 17, 7);
                        if (top >= 24) {
                            b = "snow_block";
                        } else if (top >= 16) {
                            b = n < 4 ? "stone" : n < 6 ? "andesite" : "coarse_dirt";
                        } else if (top >= 9) {
                            b = n < 4 ? "grass_block[snowy=false]" : n < 6 ? "coarse_dirt" : "stone";
                        } else {
                            b = "grass_block[snowy=false]";
                        }
                    } else if (top >= 24 && y >= top - 2) {
                        b = "snow_block";
                    }
                    set(x, y, z, b);
                }
            }
        }
    }

    private void estateWall() {
        v.walls(0, 1, 0, 119, 3, 99, "stone_bricks");
        for (int x = 0; x <= 119; x++) {
            for (int z : new int[]{0, 99}) {
                mossy(x, z);
            }
        }
        for (int z = 0; z <= 99; z++) {
            mossy(0, z);
            mossy(119, z);
        }
        v.walls(0, 4, 0, 119, 4, 99, "stone_brick_slab[type=bottom]");
        // Portail sud
        air(52, 1, 99, 57, 4, 99);
        fill(52, 1, 99, 57, 3, 99, "iron_bars");
        fill(51, 1, 99, 51, 5, 99, "stone_bricks");
        fill(58, 1, 99, 58, 5, 99, "stone_bricks");
        set(51, 6, 99, "lantern[hanging=false]");
        set(58, 6, 99, "lantern[hanging=false]");
    }

    private void mossy(int x, int z) {
        for (int y = 1; y <= 3; y++) {
            int r = random.nextInt(10);
            if (r == 0) {
                set(x, y, z, "mossy_stone_bricks");
            } else if (r == 1) {
                set(x, y, z, "cracked_stone_bricks");
            }
        }
    }

    /** Les vignes : rangs de piquets et de feuillage, avec des allées pour traverser. */
    private void vineyard() {
        for (int z : new int[]{3, 6, 9}) {
            for (int x = 3; x <= 116; x++) {
                boolean lane = (x >= 30 && x <= 31) || (x >= 59 && x <= 60) || (x >= 88 && x <= 89);
                boolean well = z == 9 && x >= 20 && x <= 28;
                if (lane || well) {
                    continue;
                }
                set(x, 0, z, "coarse_dirt");
                boolean post = x == 3 || x == 116 || x == 29 || x == 32 || x == 58 || x == 61 || x == 87 || x == 90
                        || (z == 9 && (x == 19 || x == 29));
                if (post) {
                    fill(x, 1, z, x, 2, z, "stripped_oak_log[axis=y]");
                } else {
                    set(x, 1, z, "oak_fence");
                    set(x, 2, z, random.nextInt(4) == 0 ? "flowering_azalea_leaves[persistent=true]" : "oak_leaves[persistent=true]");
                }
            }
        }
        // Le vieux puits (sortie secrète du fumoir)
        fill(23, 1, 9, 25, 1, 11, "mossy_cobblestone");
        set(24, 1, 10, "air");
        fill(24, -1, 10, 24, 0, 10, "water[level=0]");
        for (int[] c : new int[][]{{23, 9}, {25, 9}, {23, 11}, {25, 11}}) {
            fill(c[0], 2, c[1], c[0], 3, c[1], "spruce_fence");
        }
        fill(23, 4, 9, 25, 4, 11, "spruce_slab[type=bottom]");
        set(24, 3, 10, "chain[axis=y]");
        set(24, 2, 10, HANG);
        set(24, 0, 12, "cobblestone");
        // Cabane à outils au bout des vignes
        fill(108, 0, 12, 114, 0, 13, "coarse_dirt");
    }

    private void terrace() {
        // Dallage
        for (int x = 18; x <= 101; x++) {
            for (int z = 13; z <= 21; z++) {
                boolean border = x == 18 || x == 101 || z == 13;
                set(x, 0, z, border ? "polished_granite" : ((x + z) % 2 == 0 ? "smooth_sandstone" : "cut_sandstone"));
            }
        }
        // Pergola et table d'été devant le salon
        for (int x : new int[]{22, 32, 42}) {
            for (int z : new int[]{14, 20}) {
                fill(x, 1, z, x, 3, z, "dark_oak_log[axis=y]");
            }
        }
        fill(22, 4, 14, 42, 4, 14, "dark_oak_planks");
        fill(22, 4, 20, 42, 4, 20, "dark_oak_planks");
        for (int x = 22; x <= 42; x += 2) {
            fill(x, 4, 15, x, 4, 19, "dark_oak_slab[type=bottom]");
            if (random.nextInt(3) == 0) {
                fill(x, 5, 15 + random.nextInt(3), x, 5, 17 + random.nextInt(3), "flowering_azalea_leaves[persistent=true]");
            }
        }
        fill(27, 1, 17, 37, 1, 17, "dark_oak_slab[type=top]");
        for (int x = 27; x <= 37; x += 2) {
            set(x, 1, 16, stairs("spruce", "north"));
            set(x, 1, 18, stairs("spruce", "south"));
        }
        set(26, 1, 17, stairs("spruce", "west"));
        set(38, 1, 17, stairs("spruce", "east"));
        for (int x : new int[]{27, 32, 37}) {
            set(x, 3, 17, "chain[axis=y]");
            set(x, 2, 17, HANG);
        }
        // Piscine
        fill(66, -2, 14, 86, 0, 19, "smooth_quartz");
        fill(67, -2, 15, 85, -2, 18, "light_blue_terracotta");
        fill(67, -1, 15, 85, 0, 18, "water[level=0]");
        for (int x = 68; x <= 84; x += 4) {
            set(x, 1, 20, "white_carpet");
            set(x + 1, 1, 20, "white_carpet");
        }
        set(65, 1, 14, "potted_azalea_bush");
        set(87, 1, 14, "potted_azalea_bush");
        // Pavillon de dégustation à l'est
        fill(104, 0, 14, 114, 0, 19, "spruce_planks");
        for (int x : new int[]{104, 114}) {
            for (int z : new int[]{14, 19}) {
                fill(x, 1, z, x, 3, z, "dark_oak_log[axis=y]");
            }
        }
        fill(103, 4, 13, 115, 4, 20, "spruce_slab[type=bottom]");
        fill(106, 1, 16, 112, 1, 17, "barrel[facing=up]");
        set(109, 2, 16, "brewing_stand");
        set(108, 2, 17, "brewing_stand");
        set(109, 3, 17, HANG);
        fill(105, 1, 19, 113, 1, 19, "barrel[facing=north]");
        fill(105, 2, 19, 113, 2, 19, "barrel[facing=north]");
        // Lanternes sur la terrasse
        for (int x = 47; x <= 99; x += 13) {
            lampPost(x, 13);
        }
        lampPost(19, 13);
    }

    private void forecourt() {
        // Allée de gravier jusqu'au portail
        fill(51, 0, 58, 58, 0, 98, "gravel");
        // Accès au garage
        fill(58, 0, 63, 93, 0, 66, "gravel");
        fill(79, 0, 58, 93, 0, 62, "gravel");
        // Fontaine
        int cx = 54, cz = 76;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                double d = Math.hypot(dx, dz);
                int x = cx + dx, z = cz + dz;
                if (d <= 3.5) {
                    set(x, -1, z, "stone_bricks");
                    set(x, 0, z, "water[level=0]");
                } else if (d <= 4.5) {
                    set(x, -1, z, "stone_bricks");
                    set(x, 0, z, "stone_bricks");
                    set(x, 1, z, "stone_brick_slab[type=bottom]");
                } else if (d <= 8.2) {
                    set(x, 0, z, "gravel");
                }
            }
        }
        fill(cx, 0, cz, cx, 2, cz, "chiseled_stone_bricks");
        set(cx, 3, cz, "stone_brick_wall");
        set(cx, 4, cz, "lantern[hanging=false]");
        // Cyprès le long de l'allée
        for (int z = 62; z <= 96; z += 5) {
            if (z >= 66 && z <= 86) {
                continue;
            }
            cypress(49, z, 7);
            cypress(60, z, 7);
        }
        for (int z = 60; z <= 96; z += 9) {
            lampPost(50, z + 2);
            lampPost(59, z + 2);
        }
        olive(30, 72);
        olive(18, 88);
        olive(38, 90);
        olive(76, 80);
        olive(98, 76);
        olive(104, 90);
        // Portique d'entrée
        fill(50, 0, 58, 57, 0, 60, "polished_andesite");
        for (int x : new int[]{50, 57}) {
            fill(x, 1, 60, x, 5, 60, "quartz_pillar[axis=y]");
        }
        fill(49, 6, 58, 58, 6, 61, "smooth_quartz_slab[type=bottom]");
        set(53, 5, 59, HANG);
        set(54, 5, 59, HANG);
        set(51, 1, 61, "potted_azalea_bush");
        set(56, 1, 61, "potted_azalea_bush");
    }

    private void sideGardens() {
        for (int z = 24; z <= 96; z += 6) {
            cypress(3, z, 6 + random.nextInt(2));
            cypress(116, z, 6 + random.nextInt(2));
        }
        olive(11, 30);
        olive(11, 48);
        olive(108, 30);
        olive(108, 48);
        // Chemins depuis les portes du couloir
        fill(6, 0, 38, 19, 0, 40, "dirt_path");
        fill(6, 0, 14, 8, 0, 97, "dirt_path");
        fill(100, 0, 38, 113, 0, 40, "dirt_path");
        fill(111, 0, 14, 113, 0, 97, "dirt_path");
        fill(9, 0, 95, 110, 0, 97, "dirt_path");
        fill(9, 0, 14, 17, 0, 15, "dirt_path");
        fill(102, 0, 14, 110, 0, 15, "dirt_path");
        // Bancs
        set(10, 1, 60, stairs("spruce", "west"));
        set(10, 1, 61, stairs("spruce", "west"));
        set(109, 1, 60, stairs("spruce", "east"));
        set(109, 1, 61, stairs("spruce", "east"));
        for (int z = 20; z <= 92; z += 12) {
            lampPost(5, z);
            lampPost(114, z);
        }
    }

    // ------------------------------------------------------------------
    // La maison
    // ------------------------------------------------------------------

    private void houseShell() {
        fill(20, 0, 22, 99, 0, 57, "polished_andesite");
        // Rez-de-chaussée
        v.walls(20, 1, 22, 99, 6, 57, EXT);
        fill(20, 7, 22, 99, 7, 57, CEIL);
        // Étage (moitié nord)
        v.walls(20, 8, 22, 99, 12, 41, EXT);
        fill(20, 13, 22, 99, 13, 41, CEIL);
        // Bandeau en bois entre les étages
        fill(20, 7, 22, 99, 7, 22, "stripped_dark_oak_log[axis=x]");
        fill(20, 7, 57, 99, 7, 57, "stripped_dark_oak_log[axis=x]");
        fill(20, 7, 22, 20, 7, 57, "stripped_dark_oak_log[axis=z]");
        fill(99, 7, 22, 99, 7, 57, "stripped_dark_oak_log[axis=z]");
        fill(20, 13, 22, 99, 13, 22, "stripped_dark_oak_log[axis=x]");
        fill(20, 13, 41, 99, 13, 41, "stripped_dark_oak_log[axis=x]");

        // Murs intérieurs du rez-de-chaussée
        fill(21, 1, 37, 98, 6, 37, INT);
        fill(21, 1, 41, 98, 6, 41, INT);
        for (int x : new int[]{45, 68, 84}) {
            fill(x, 1, 23, x, 6, 36, INT);
        }
        for (int x : new int[]{34, 45, 62, 73}) {
            fill(x, 1, 42, x, 6, 56, INT);
        }
        // Murs intérieurs de l'étage
        fill(21, 8, 37, 98, 12, 37, INT);
        for (int x : new int[]{41, 47, 68}) {
            fill(x, 8, 23, x, 12, 36, INT);
        }

        // Le hall monte sur deux niveaux
        fill(45, 8, 42, 45, 12, 57, EXT);
        fill(62, 8, 42, 62, 12, 57, EXT);
        fill(46, 8, 57, 61, 12, 57, EXT);
        air(46, 7, 42, 61, 7, 56);
        fill(45, 13, 42, 62, 13, 57, CEIL);
        fill(46, 14, 43, 61, 14, 56, "smooth_stone_slab[type=bottom]");
        fill(45, 14, 42, 45, 14, 57, EXT);
        fill(62, 14, 42, 62, 14, 57, EXT);
        fill(45, 14, 57, 62, 14, 57, EXT);

        // Toits plats des ailes basses (au sud) avec parapet
        fill(21, 8, 42, 44, 8, 56, "smooth_stone_slab[type=bottom]");
        fill(63, 8, 42, 98, 8, 56, "smooth_stone_slab[type=bottom]");
        fill(20, 8, 42, 20, 8, 57, EXT);
        fill(99, 8, 42, 99, 8, 57, EXT);
        fill(20, 8, 57, 44, 8, 57, EXT);
        fill(63, 8, 57, 99, 8, 57, EXT);

        // Grand toit de tuiles sur le corps principal
        hipRoof(19, 21, 100, 42, 14, "brick");
        fill(19, 13, 21, 100, 13, 21, "brick_slab[type=top]");
        fill(19, 13, 21, 19, 13, 42, "brick_slab[type=top]");
        fill(100, 13, 21, 100, 13, 42, "brick_slab[type=top]");

        // Poutres d'angle en bois sombre
        for (int x : new int[]{20, 45, 68, 84, 99}) {
            fill(x, 1, 22, x, 12, 22, BEAM);
        }
        for (int x : new int[]{20, 34, 73, 99}) {
            fill(x, 1, 57, x, 6, 57, BEAM);
        }
        for (int x : new int[]{45, 62}) {
            fill(x, 1, 57, x, 13, 57, BEAM);
        }
        for (int z : new int[]{37, 41}) {
            fill(20, 1, z, 20, 12, z, BEAM);
            fill(99, 1, z, 99, 12, z, BEAM);
        }

        // Fenêtres
        windowsX(22, 21, 98, 2, 4, 45, 68, 84);
        windowsX(57, 21, 98, 2, 4, 34, 45, 62, 73);
        windowsZ(20, 23, 56, 2, 4, 37, 41);
        windowsZ(99, 23, 56, 2, 4, 37, 41);
        windowsX(22, 21, 98, 9, 11, 41, 47, 68);
        windowsX(41, 21, 44, 9, 11);
        windowsX(41, 63, 98, 9, 11);
        windowsZ(20, 23, 40, 9, 11, 37);
        windowsZ(99, 23, 40, 9, 11, 37);
        windowsX(57, 46, 61, 8, 11, 53, 54);
        windowsZ(45, 42, 56, 9, 11);
        windowsZ(62, 42, 56, 9, 11);
        // Grande baie vitrée du salon sur la terrasse
        fill(23, 1, 22, 43, 5, 22, "glass_pane");
        fill(33, 1, 22, 33, 6, 22, BEAM);
    }

    private void groundFloor() {
        // --- Sols ---
        fill(21, 0, 23, 44, 0, 36, "dark_oak_planks");                 // salon
        fill(46, 0, 23, 67, 0, 36, "spruce_planks");                   // salle à manger
        for (int x = 69; x <= 83; x++) {                               // cuisine
            for (int z = 23; z <= 36; z++) {
                set(x, 0, z, (x + z) % 2 == 0 ? "white_terracotta" : "light_gray_terracotta");
            }
        }
        fill(85, 0, 23, 98, 0, 36, "mangrove_planks");                 // bar
        fill(21, 0, 38, 98, 0, 40, "terracotta");                      // couloir
        fill(21, 1, 39, 98, 1, 39, "red_carpet");
        fill(21, 0, 42, 33, 0, 56, "dark_oak_planks");                 // fumoir
        fill(35, 0, 42, 44, 0, 56, "smooth_quartz");                   // salle de bain
        for (int x = 46; x <= 61; x++) {                               // hall
            for (int z = 42; z <= 56; z++) {
                set(x, 0, z, (x + z) % 2 == 0 ? "polished_diorite" : "polished_deepslate");
            }
        }
        fill(63, 0, 42, 72, 0, 56, "terracotta");                      // escalier de la cave
        fill(74, 0, 42, 98, 0, 56, "polished_andesite");               // garage

        // --- Portes et passages ---
        door(53, 1, 57, "dark_oak", "south", "left");
        door(54, 1, 57, "dark_oak", "south", "right");
        air(48, 1, 41, 49, 3, 41);
        air(58, 1, 41, 59, 3, 41);
        air(32, 1, 37, 33, 3, 37);
        air(56, 1, 37, 57, 3, 37);
        air(75, 1, 37, 76, 3, 37);
        air(91, 1, 37, 92, 3, 37);
        door(27, 1, 41, "dark_oak", "north", "left");
        door(39, 1, 41, "birch", "north", "left");
        air(66, 1, 41, 68, 3, 41);
        door(80, 1, 41, "spruce", "north", "left");
        air(45, 1, 28, 45, 3, 30);
        door(68, 1, 33, "spruce", "east", "left");
        door(84, 1, 26, "spruce", "east", "left");
        air(27, 1, 22, 28, 3, 22);
        air(37, 1, 22, 38, 3, 22);
        air(56, 1, 22, 57, 3, 22);
        air(90, 1, 22, 91, 3, 22);
        door(20, 1, 39, "spruce", "west", "left");
        door(99, 1, 39, "spruce", "east", "left");
        air(80, 1, 57, 90, 4, 57);
        fill(79, 5, 57, 91, 5, 57, "stripped_dark_oak_log[axis=x]");

        salon();
        diningRoom();
        kitchen();
        bar();
        smokingRoom();
        bathroom();
        hall();
        cellarStairs();
        garage();

        // Couloir
        lights(21, 38, 98, 40, 6, 6);
        set(21, 1, 38, "potted_fern");
        set(98, 1, 40, "potted_fern");
    }

    private void salon() {
        // Cheminée
        fill(21, 1, 28, 21, 4, 32, "bricks");
        air(21, 1, 29, 21, 2, 31);
        set(21, 1, 30, "campfire[lit=true,facing=east,signal_fire=false]");
        set(21, 0, 30, "bricks");
        fill(22, 1, 28, 24, 1, 32, "red_carpet");
        // Canapés face au feu
        for (int z = 28; z <= 32; z++) {
            set(26, 1, z, stairs("dark_oak", "east"));
        }
        set(23, 1, 26, stairs("spruce", "north"));
        set(23, 1, 34, stairs("spruce", "south"));
        // Billard
        fill(35, 1, 27, 37, 1, 31, "dark_oak_planks");
        fill(35, 2, 27, 37, 2, 31, "green_carpet");
        chandelier(36, 29, 6, 3);
        // Buffet et plantes
        fill(39, 1, 36, 43, 1, 36, topStairs("spruce", "south"));
        set(40, 2, 36, "potted_fern");
        set(42, 2, 36, "potted_red_tulip");
        set(21, 1, 23, "potted_azalea_bush");
        set(44, 1, 23, "potted_azalea_bush");
        set(30, 1, 23, "jukebox[has_record=false]");
        lights(21, 23, 44, 36, 6, 6);
    }

    private void diningRoom() {
        fill(49, 1, 28, 64, 1, 30, "dark_oak_slab[type=top]");
        for (int x = 49; x <= 64; x += 2) {
            set(x, 1, 27, stairs("dark_oak", "north"));
            set(x, 1, 31, stairs("dark_oak", "south"));
        }
        set(47, 1, 29, stairs("dark_oak", "west"));
        set(66, 1, 29, stairs("dark_oak", "east"));
        for (int x : new int[]{52, 57, 62}) {
            set(x, 2, 29, "white_candle[candles=3,lit=true]");
            chandelier(x, 29, 6, 4);
        }
        fill(48, 1, 36, 53, 1, 36, topStairs("spruce", "south"));
        fill(60, 1, 36, 66, 1, 36, topStairs("spruce", "south"));
        set(50, 2, 36, "potted_fern");
        set(63, 2, 36, "potted_fern");
        set(46, 1, 23, "potted_azalea_bush");
        set(67, 1, 23, "potted_azalea_bush");
        lights(46, 23, 67, 26, 6, 7);
        lights(46, 33, 67, 36, 6, 7);
    }

    private void kitchen() {
        String[] counter = {"smoker[facing=south,lit=false]", "furnace[facing=south,lit=false]", "smoker[facing=south,lit=false]",
                "polished_andesite", "polished_andesite", "polished_andesite", "water_cauldron[level=3]",
                "barrel[facing=up,open=false]", "barrel[facing=up,open=false]", "barrel[facing=up,open=false]",
                "polished_andesite", "crafting_table", "polished_andesite"};
        for (int i = 0; i < counter.length; i++) {
            set(70 + i, 1, 23, counter[i]);
        }
        fill(83, 1, 28, 83, 1, 35, "barrel[facing=west,open=false]");
        fill(73, 1, 29, 79, 1, 30, "polished_andesite");
        set(75, 2, 29, "decorated_pot");
        set(77, 2, 30, "cake");
        set(73, 1, 33, "cauldron");
        set(73, 0, 33, "magma_block");
        for (int x : new int[]{74, 78}) {
            chandelier(x, 29, 6, 4);
        }
        lights(69, 23, 83, 36, 6, 6);
    }

    private void bar() {
        fill(88, 1, 30, 95, 1, 30, "dark_oak_planks");
        fill(95, 1, 25, 95, 1, 29, "dark_oak_planks");
        fill(88, 2, 30, 95, 2, 30, "smooth_quartz_slab[type=bottom]");
        fill(95, 2, 25, 95, 2, 29, "smooth_quartz_slab[type=bottom]");
        set(90, 2, 30, "brewing_stand");
        set(93, 2, 30, "brewing_stand");
        for (int x = 88; x <= 94; x += 2) {
            set(x, 1, 31, "dark_oak_fence");
        }
        for (int z = 24; z <= 29; z++) {
            set(98, 1, z, "barrel[facing=west,open=false]");
            set(98, 2, z, "barrel[facing=west,open=false]");
        }
        fill(98, 1, 31, 98, 3, 35, "bookshelf");
        for (int[] t : new int[][]{{87, 34}, {92, 34}}) {
            set(t[0], 1, t[1], "dark_oak_fence");
            set(t[0], 2, t[1], "dark_oak_pressure_plate");
            set(t[0] + 1, 1, t[1], stairs("spruce", "east"));
            set(t[0] - 1, 1, t[1], stairs("spruce", "west"));
        }
        set(97, 1, 36, "jukebox[has_record=false]");
        lights(85, 23, 98, 36, 6, 5);
    }

    private void smokingRoom() {
        fill(24, 1, 44, 30, 1, 54, "red_carpet");
        // Bibliothèque murale, dont le meuble à cigares qui cache le passage
        fill(21, 1, 43, 21, 3, 55, "bookshelf");
        set(21, 1, 50, "chiseled_bookshelf[facing=east]");
        set(21, 2, 50, "chiseled_bookshelf[facing=east]");
        // Table de cartes
        fill(26, 1, 47, 28, 1, 49, "dark_oak_planks");
        fill(26, 2, 47, 28, 2, 49, "green_carpet");
        set(25, 1, 48, stairs("spruce", "west"));
        set(29, 1, 48, stairs("spruce", "east"));
        set(27, 1, 46, stairs("spruce", "north"));
        set(27, 1, 50, stairs("spruce", "south"));
        // Cheminée
        fill(25, 1, 56, 29, 4, 56, "bricks");
        air(26, 1, 56, 28, 2, 56);
        set(27, 1, 56, "campfire[lit=true,facing=north,signal_fire=false]");
        // Cave à cigares
        fill(33, 1, 44, 33, 2, 46, "chiseled_bookshelf[facing=west]");
        set(31, 1, 53, stairs("spruce", "east"));
        set(31, 1, 54, stairs("spruce", "east"));
        set(33, 1, 55, "potted_dead_bush");
        lights(21, 42, 33, 56, 6, 6);
    }

    private void bathroom() {
        fill(36, 1, 53, 40, 1, 56, "smooth_quartz");
        fill(37, 1, 54, 39, 1, 55, "water_cauldron[level=3]");
        fill(44, 1, 44, 44, 1, 48, "smooth_quartz");
        set(44, 1, 45, "water_cauldron[level=3]");
        set(44, 1, 47, "water_cauldron[level=3]");
        // Le miroir sans tain : on voit le hall à travers
        fill(45, 2, 45, 45, 4, 47, "light_blue_stained_glass");
        set(35, 1, 42, "potted_fern");
        set(35, 1, 56, "potted_fern");
        fill(42, 1, 55, 43, 1, 55, "white_carpet");
        lights(35, 42, 44, 56, 6, 5);
    }

    private void hall() {
        // Escalier d'honneur vers la galerie
        for (int i = 0; i <= 6; i++) {
            int z = 48 - i;
            if (i > 0) {
                fill(52, 1, z, 55, i, z, "dark_oak_planks");
            }
            fill(52, 1 + i, z, 55, 1 + i, z, stairs("dark_oak", "north"));
            fill(51, 1, z, 51, 1 + i, z, "dark_oak_planks");
            fill(56, 1, z, 56, 1 + i, z, "dark_oak_planks");
            set(51, 2 + i, z, "dark_oak_fence");
            set(56, 2 + i, z, "dark_oak_fence");
        }
        // Colonnes
        for (int[] c : new int[][]{{47, 43}, {60, 43}, {47, 55}, {60, 55}}) {
            fill(c[0], 1, c[1], c[0], 12, c[1], "quartz_pillar[axis=y]");
        }
        // Tapis rouge de la porte à l'escalier
        fill(53, 1, 49, 54, 1, 56, "red_carpet");
        // Miroir doré
        fill(62, 1, 48, 62, 5, 52, "gold_block");
        fill(62, 2, 49, 62, 4, 51, "white_stained_glass");
        // Lustres
        for (int[] c : new int[][]{{49, 46}, {58, 46}, {49, 53}, {58, 53}}) {
            chandelier(c[0], c[1], 12, 8);
        }
        set(46, 1, 56, "potted_azalea_bush");
        set(61, 1, 56, "potted_azalea_bush");
        set(46, 1, 42, "potted_fern");
        set(61, 1, 42, "potted_fern");
    }

    private void cellarStairs() {
        // La trémie au rez-de-chaussée, avec sa rambarde
        fill(64, 1, 43, 71, 1, 43, "dark_oak_fence");
        fill(64, 1, 47, 71, 1, 47, "dark_oak_fence");
        fill(72, 1, 43, 72, 1, 47, "dark_oak_fence");
        set(63, 1, 42, "barrel[facing=up,open=false]");
        set(63, 1, 56, "barrel[facing=up,open=false]");
        set(64, 1, 56, "barrel[facing=up,open=false]");
        lights(63, 48, 72, 56, 6, 4);
        set(67, 6, 45, HANG);
    }

    private void garage() {
        // Établi
        set(74, 1, 43, "crafting_table");
        set(74, 1, 44, "smithing_table");
        set(74, 1, 45, "anvil[facing=north]");
        set(74, 1, 46, "barrel[facing=east,open=false]");
        set(74, 1, 47, "grindstone[face=floor,facing=east]");
        fill(74, 3, 43, 74, 4, 47, "chain[axis=y]");
        // Voiture de collection (décor)
        fill(93, 1, 44, 95, 1, 50, "black_concrete");
        fill(93, 2, 46, 95, 2, 48, "black_stained_glass");
        fill(93, 2, 44, 95, 2, 45, "blackstone_slab[type=bottom]");
        fill(93, 2, 49, 95, 2, 50, "blackstone_slab[type=bottom]");
        for (int[] w : new int[][]{{92, 45}, {96, 45}, {92, 49}, {96, 49}}) {
            set(w[0], 1, w[1], "coal_block");
        }
        // Place de la Ferrari et tache d'huile
        set(86, 1, 50, "black_carpet");
        fill(84, 0, 45, 89, 0, 52, "gray_concrete");
        // Trappe du passage secret vers la cave
        set(76, 1, 54, "iron_trapdoor[facing=north,half=bottom,open=false]");
        fill(97, 1, 53, 98, 2, 56, "barrel[facing=up,open=false]");
        lights(74, 42, 98, 56, 6, 6);
    }

    private void upperFloor() {
        // --- Sols ---
        fill(21, 7, 38, 98, 7, 40, "spruce_planks");
        fill(21, 8, 39, 98, 8, 39, "red_carpet");
        fill(21, 7, 23, 40, 7, 36, "dark_oak_planks");
        fill(42, 7, 23, 46, 7, 36, "stone_bricks");
        fill(48, 7, 23, 67, 7, 36, "dark_oak_planks");
        fill(69, 7, 23, 98, 7, 36, "spruce_planks");

        // --- Galerie au-dessus du hall ---
        air(46, 8, 41, 61, 12, 41);
        fill(46, 7, 41, 61, 7, 41, "dark_oak_planks");
        fill(46, 8, 41, 51, 8, 41, "dark_oak_fence");
        fill(56, 8, 41, 61, 8, 41, "dark_oak_fence");
        air(52, 8, 39, 55, 8, 39);
        fill(46, 8, 39, 61, 8, 39, "red_carpet");

        // --- Portes ---
        air(30, 8, 37, 31, 10, 37);
        door(57, 8, 37, "dark_oak", "north", "left");
        air(83, 8, 37, 84, 10, 37);

        library();
        secretRoom();
        office();
        bedroom();
        lights(21, 38, 98, 40, 12, 6);
    }

    private void library() {
        // Mur de livres côté salle secrète : un des meubles est la porte
        fill(41, 8, 23, 41, 11, 36, "bookshelf");
        set(41, 8, 25, "chiseled_bookshelf[facing=west]");
        set(41, 9, 25, "chiseled_bookshelf[facing=west]");
        fill(21, 8, 23, 21, 11, 36, "bookshelf");
        fill(24, 8, 27, 34, 10, 27, "bookshelf");
        fill(24, 8, 32, 34, 10, 32, "bookshelf");
        // Le tableau (cache une partie du code du coffre)
        fill(23, 8, 37, 27, 11, 37, "stripped_dark_oak_wood[axis=y]");
        fill(24, 9, 37, 26, 9, 37, "green_terracotta");
        fill(24, 10, 37, 26, 10, 37, "light_blue_terracotta");
        set(25, 10, 37, "white_terracotta");
        // Coin lecture
        set(37, 8, 29, stairs("spruce", "east"));
        set(37, 8, 31, stairs("spruce", "east"));
        set(38, 8, 30, "dark_oak_fence");
        set(38, 9, 30, "dark_oak_pressure_plate");
        set(36, 8, 34, "lectern[facing=south,has_book=false]");
        set(23, 8, 30, "potted_fern");
        lights(21, 23, 40, 36, 12, 5);
    }

    private void secretRoom() {
        fill(47, 8, 23, 47, 11, 36, "dark_oak_planks");
        set(44, 8, 30, "lectern[facing=south,has_book=false]");
        fill(42, 8, 28, 42, 10, 33, "chiseled_bookshelf[facing=east]");
        fill(46, 8, 28, 46, 10, 33, "chiseled_bookshelf[facing=west]");
        set(43, 8, 29, "white_candle[candles=2,lit=true]");
        set(45, 8, 31, "white_candle[candles=1,lit=true]");
        set(44, 12, 30, HANG);
        set(44, 12, 24, "soul_lantern[hanging=true]");
        set(44, 12, 35, "soul_lantern[hanging=true]");
        for (int[] c : new int[][]{{42, 23}, {46, 23}, {42, 36}, {46, 36}}) {
            set(c[0], 12, c[1], "cobweb");
        }
        // Côté bureau : un panneau sculpté
        fill(47, 8, 33, 47, 10, 35, "stripped_dark_oak_wood[axis=y]");
        set(47, 9, 34, "chiseled_bookshelf[facing=east]");
    }

    private void office() {
        fill(51, 8, 25, 64, 8, 33, "red_carpet");
        // Bureau du Parrain
        fill(55, 8, 27, 59, 8, 27, "dark_oak_planks");
        set(55, 9, 27, "lantern[hanging=false]");
        set(59, 9, 27, "potted_dead_bush");
        set(57, 8, 25, stairs("dark_oak", "north"));
        set(57, 9, 24, "dark_oak_trapdoor[facing=south,half=bottom,open=true]");
        set(56, 8, 29, stairs("spruce", "south"));
        set(58, 8, 29, stairs("spruce", "south"));
        // Coffre-fort dans l'angle
        set(67, 8, 23, "vault[facing=west]");
        set(67, 9, 23, "iron_block");
        set(66, 9, 23, "iron_block");
        set(66, 8, 23, "iron_block");
        fill(67, 8, 25, 67, 10, 34, "bookshelf");
        // Panneau côté salle secrète (la porte)
        fill(48, 8, 23, 48, 10, 31, "bookshelf");
        set(48, 8, 36, "potted_fern");
        set(67, 8, 36, "potted_fern");
        lights(48, 23, 67, 36, 12, 6);
    }

    private void bedroom() {
        fill(80, 8, 25, 87, 8, 30, "white_carpet");
        set(83, 8, 25, "red_bed[facing=north,part=head,occupied=false]");
        set(83, 8, 26, "red_bed[facing=north,part=foot,occupied=false]");
        set(84, 8, 25, "red_bed[facing=north,part=head,occupied=false]");
        set(84, 8, 26, "red_bed[facing=north,part=foot,occupied=false]");
        set(82, 8, 24, "barrel[facing=up,open=false]");
        set(85, 8, 24, "barrel[facing=up,open=false]");
        set(82, 9, 24, "lantern[hanging=false]");
        set(85, 9, 24, "lantern[hanging=false]");
        fill(70, 8, 23, 70, 10, 27, "spruce_planks");
        fill(97, 8, 30, 98, 9, 35, "barrel[facing=up,open=false]");
        set(69, 8, 36, "potted_azalea_bush");
        lights(69, 23, 98, 36, 12, 7);
    }

    // ------------------------------------------------------------------
    // Sous-sol : cave et tunnels
    // ------------------------------------------------------------------

    private void underground() {
        // Cave
        fill(72, -8, 22, 99, -1, 48, "deepslate_tiles");
        air(73, -6, 23, 98, -2, 47);
        fill(73, -7, 23, 98, -7, 47, "polished_deepslate");
        fill(73, -1, 23, 98, -1, 47, "dark_oak_planks");
        for (int x : new int[]{79, 86, 92}) {
            for (int z : new int[]{28, 35, 42}) {
                fill(x, -6, z, x, -2, z, "stone_bricks");
                set(x, -2, z, "chiseled_stone_bricks");
            }
        }
        // Tonneaux contre les murs
        fill(74, -6, 23, 97, -4, 23, "barrel[facing=south,open=false]");
        fill(98, -6, 25, 98, -4, 45, "barrel[facing=west,open=false]");
        set(98, -6, 24, "barrel[facing=west,open=false]");
        set(98, -5, 24, "candle[candles=3,lit=true]");
        // Rangs de fûts
        for (int z : new int[]{31, 38}) {
            for (int x = 75; x <= 96; x++) {
                if ((x >= 84 && x <= 86) || x == 79 || x == 92) {
                    continue;
                }
                fill(x, -6, z, x, -5, z, "barrel[facing=east,open=false]");
            }
        }
        // Table de dégustation
        fill(80, -6, 44, 84, -6, 45, "spruce_planks");
        set(81, -5, 44, "brewing_stand");
        set(83, -5, 45, "candle[candles=2,lit=true]");
        // Tableau électrique (coupure de courant)
        set(72, -5, 25, "iron_block");
        set(72, -5, 26, "redstone_lamp[lit=false]");
        set(72, -5, 27, "iron_block");
        set(73, -5, 26, "lever[face=wall,facing=east,powered=false]");
        set(72, -4, 26, "iron_block");
        // Fût secret qui mène au garage
        set(96, -6, 48, "barrel[facing=north,open=false]");
        set(96, -5, 48, "barrel[facing=north,open=false]");
        lights(73, 23, 98, 47, -2, 6);

        // Escalier de la cave
        fill(63, -8, 43, 72, -1, 47, "stone_bricks");
        for (int i = 1; i <= 7; i++) {
            int x = 63 + i;
            fill(x, -i, 44, x, -i, 46, stairs("stone_brick", "west"));
            air(x, -i + 1, 44, x, 0, 46);
        }
        air(71, -6, 44, 71, 0, 46);
        air(72, -6, 44, 72, -4, 46);

        // Tunnel cave → garage
        fill(75, -8, 49, 97, -3, 55, "stone_bricks");
        air(96, -6, 49, 96, -5, 54);
        air(76, -6, 54, 96, -5, 54);
        fill(76, -7, 54, 96, -7, 54, "cobblestone");
        fill(96, -7, 49, 96, -7, 54, "cobblestone");
        set(97, -5, 51, "shroomlight");
        set(86, -5, 55, "shroomlight");
        set(77, -5, 55, "shroomlight");
        set(75, -6, 54, "chiseled_stone_bricks");

        // Tunnel fumoir → puits
        fill(22, -8, 9, 24, -3, 51, "stone_bricks");
        air(23, -6, 10, 23, -5, 50);
        fill(23, -7, 10, 23, -7, 50, "cobblestone");
        for (int z = 14; z <= 46; z += 8) {
            set(22, -5, z, "shroomlight");
        }
        for (int z = 12; z <= 48; z += 3) {
            if (random.nextInt(3) == 0) {
                set(24, -6 + random.nextInt(2), z, "mossy_stone_bricks");
            }
        }
    }

    // ------------------------------------------------------------------
    // Zones de jeu (arena.yml)
    // ------------------------------------------------------------------

    private void layout() {
        rooms.put("hall", new int[]{46, 1, 42, 61, 12, 56});
        rooms.put("salon", new int[]{21, 1, 23, 44, 6, 36});
        rooms.put("salle-a-manger", new int[]{46, 1, 23, 67, 6, 36});
        rooms.put("cuisine", new int[]{69, 1, 23, 83, 6, 36});
        rooms.put("bar", new int[]{85, 1, 23, 98, 6, 36});
        rooms.put("cave", new int[]{73, -6, 23, 98, -2, 47});
        rooms.put("bureau", new int[]{48, 8, 23, 67, 12, 36});
        rooms.put("bibliotheque", new int[]{21, 8, 23, 40, 12, 36});
        rooms.put("fumoir", new int[]{21, 1, 42, 33, 6, 56});
        rooms.put("terrasse", new int[]{1, 1, 1, 118, 10, 21});
        rooms.put("garage", new int[]{74, 1, 42, 98, 6, 56});
        rooms.put("salle-de-bain", new int[]{35, 1, 42, 44, 6, 56});

        points.put("lobby", new double[]{54.5, 1, 92.5, 180});
        points.put("accueil", new double[]{30.5, 1, 33.5, 180});
        points.put("hall", new double[]{53.5, 1, 53.5, 180});
        points.put("voiture", new double[]{86.5, 1, 48.5, 180});
        points.put("coffre", new double[]{67.5, 8, 23.5, -90});
        points.put("registre", new double[]{44.5, 8, 30.5, 180});
        points.put("code-tableau", new double[]{25.5, 8, 35.5, 0});
        points.put("code-cave", new double[]{97.5, -6, 24.5, -90});
        points.put("code-voiture", new double[]{88.5, 1, 48.5, 90});

        passages.put("bibliotheque-bureau", new PassageSpec(
                new int[]{42, 8, 23, 46, 12, 36},
                new double[]{40.5, 8, 25.5, -90}, new double[]{48.5, 8, 34.5, 90},
                new double[]{44.5, 8, 25.5, 0}, new double[]{44.5, 8, 34.5, 180}));
        passages.put("cave-garage", new PassageSpec(
                new int[]{76, -6, 49, 96, -5, 54},
                new double[]{96.5, -6, 46.5, 0}, new double[]{76.5, 1, 54.5, 0},
                new double[]{96.5, -6, 51.5, 0}, new double[]{76.5, -6, 54.5, -90}));
        passages.put("fumoir-terrasse", new PassageSpec(
                new int[]{22, -6, 10, 24, -5, 50},
                new double[]{22.5, 1, 50.5, 90}, new double[]{24.5, 1, 12.5, 180},
                new double[]{23.5, -6, 49.5, 180}, new double[]{23.5, -6, 10.5, 0}));
    }
}
