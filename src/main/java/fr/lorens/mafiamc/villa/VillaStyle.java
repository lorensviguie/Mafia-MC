package fr.lorens.mafiamc.villa;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * L'habillage du domaine, posé par-dessus {@link VillaPlan} : façades, toits, parquets, poutres, rideaux, tableaux,
 * cerisiers et jardins. Rien ici ne doit gêner un passage : à hauteur de joueur on ne pose presque que des fleurs et des tapis.
 * /mafia admin villa reparer pose dans le monde tout ce qui change entre le plan nu et le plan habillé.
 */
final class VillaStyle {

    private static final int T = VillaPlan.TOP, M = VillaPlan.MID, UP = T + 7;
    private static final String QUARTZ = "smooth_quartz";
    private static final String HANG = "lantern[hanging=true]";
    private static final String STAND = "lantern[hanging=false]";
    private static final String ROSES = "flowering_azalea_leaves[persistent=true]";
    private static final String LEAVES = "azalea_leaves[persistent=true]";
    private static final String CHERRY = "cherry_leaves[persistent=true]";

    /** Un vrai tableau de 3 sur 3 : la case devant le centre de son panneau, et le côté vers lequel il regarde. */
    record Painting(int x, int y, int z, String facing) {
    }

    private final VillaPlan plan;
    private final Voxels v;
    private final Random random = new Random(1954);

    VillaStyle(VillaPlan plan) {
        this.plan = plan;
        this.v = plan.voxels();
    }

    private boolean air(int x, int y, int z) {
        return y <= v.maxY() && v.get(x, y, z).equals("air");
    }

    /** Pose un bloc, seulement dans le vide. */
    private boolean put(int x, int y, int z, String block) {
        if (!air(x, y, z)) {
            return false;
        }
        v.set(x, y, z, block);
        return true;
    }

    private static String stairs(String mat, String facing, boolean top) {
        return mat + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + ",shape=straight,waterlogged=false]";
    }

    // ------------------------------------------------------------------
    // Avant l'éclairage : tout ce qui est en dur
    // ------------------------------------------------------------------

    void structure() {
        panels();
        plinths();
        innerWalls();
        hideRoof();
        cornices();
        portico();
        pavilionRoof();
        flowerBoxes();
        floors();
        allBeams();
        chandeliers();
        hall();
        bedroom();
        allCurtains();
        pool();
        arches();
        estateWall();
        cherries();
        mountainTrees();
    }

    /** Les tableaux en blocs deviennent des panneaux de bois, sur lesquels on accroche de vrais tableaux. */
    private void panels() {
        for (int[] p : plan.frames) {
            for (int x = p[0]; x <= p[3]; x++) {
                for (int y = p[1]; y <= p[4]; y++) {
                    for (int z = p[2]; z <= p[5]; z++) {
                        if (v.get(x, y, z).endsWith("_terracotta")) {
                            v.set(x, y, z, "stripped_dark_oak_wood[axis=y]");
                        }
                    }
                }
            }
        }
    }

    /** Soubassement de pierre sous les murs clairs, et enduit crème pour le pavillon. */
    private void plinths() {
        v.replace(45, T + 1, 4, 96, T + 1, 37, "calcite", "stone_bricks");
        v.replace(12, M + 1, 62, 38, M + 1, 88, QUARTZ, "mud_bricks");
        v.replace(12, M + 2, 62, 38, M + 4, 88, QUARTZ, "smooth_sandstone");
        v.replace(12, M + 5, 62, 38, M + 5, 88, QUARTZ, "stripped_spruce_wood[axis=y]");
    }

    /** Les murs entre deux pièces du manoir : lambris sombre, enduit chaud, moulure. */
    private void innerWalls() {
        int[][] low = {{61, 13, 61, 21}, {65, 13, 65, 35}, {53, 22, 64, 22}, {66, 24, 79, 24}, {80, 13, 80, 26}};
        int[][] high = {{53, 23, 94, 23}, {62, 13, 62, 22}, {67, 13, 67, 22}, {80, 13, 80, 22}};
        for (int[] w : low) {
            panelling(w, T);
        }
        for (int[] w : high) {
            panelling(w, UP);
        }
    }

    /** Le toit du salon dépassait dans le hall et dans le plafond du salon. */
    private void hideRoof() {
        for (int z = 28; z <= 36; z++) {
            for (int y = UP; y <= UP + 6; y++) {
                if (v.get(65, y, z).startsWith("smooth_red_sandstone")) {
                    v.set(65, y, z, "calcite");
                }
            }
        }
        for (int x = 53; x <= 64; x++) {
            if (v.get(x, UP, 28).startsWith("smooth_red_sandstone")) {
                v.set(x, UP, 28, "spruce_planks");
            }
        }
    }

    private void panelling(int[] w, int floor) {
        for (int y = floor + 1; y <= floor + 6; y++) {
            String mat = y <= floor + 2 ? "dark_oak_planks" : y == floor + 6 ? "stripped_dark_oak_wood[axis=y]" : "white_terracotta";
            v.replace(w[0], y, w[1], w[2], y, w[3], "calcite", mat);
            v.replace(w[0], y, w[1], w[2], y, w[3], "stone_bricks", mat);
        }
    }

    private void corniceX(int x1, int x2, int y, int z, String facing) {
        for (int x = x1; x <= x2; x++) {
            put(x, y, z, stairs(QUARTZ, facing, true));
        }
    }

    private void corniceZ(int x, int y, int z1, int z2, String facing) {
        for (int z = z1; z <= z2; z++) {
            put(x, y, z, stairs(QUARTZ, facing, true));
        }
    }

    /** Corniches de quartz sous l'avancée des toits, pilastres sur la façade du hall. */
    private void cornices() {
        corniceX(52, 95, T + 13, 11, "south");
        corniceX(82, 95, T + 13, 28, "north");
        corniceX(53, 63, T + 13, 28, "north");
        corniceZ(51, T + 13, 12, 27, "east");
        corniceZ(96, T + 13, 12, 27, "west");
        corniceX(65, 80, T + 13, 37, "north");
        corniceZ(64, T + 13, 29, 36, "east");
        corniceZ(81, T + 13, 29, 36, "west");
        corniceX(52, 64, T + 6, 37, "north");
        corniceZ(51, T + 6, 28, 36, "east");
        for (int x : new int[]{66, 79}) {
            for (int y = T + 1; y <= T + 12; y++) {
                put(x, y, 37, "quartz_pillar[axis=y]");
            }
        }
    }

    /** Le portique : colonnes, fronton doré, tapis rouge. */
    private void portico() {
        for (int x : new int[]{69, 76}) {
            v.set(x, T + 1, 40, "chiseled_quartz_block");
            v.set(x, T + 5, 40, "chiseled_quartz_block");
            for (int y = T + 1; y <= T + 5; y++) {
                v.set(x, y, 37, y == T + 1 || y == T + 5 ? "chiseled_quartz_block" : "quartz_pillar[axis=y]");
            }
        }
        v.fill(68, T + 6, 41, 77, T + 6, 41, "chiseled_quartz_block");
        for (int k = 0; k < 5; k++) {
            int y = T + 7 + k;
            if (k < 4) {
                v.fill(69 + k, y, 41, 76 - k, y, 41, QUARTZ);
            }
            v.set(68 + k, y, 41, stairs(QUARTZ, "east", false));
            v.set(77 - k, y, 41, stairs(QUARTZ, "west", false));
        }
        v.fill(72, T + 8, 41, 73, T + 9, 41, "gold_block");
        for (int z = 37; z <= 40; z++) {
            put(68, T + 7, z, ROSES);
            put(77, T + 7, z, ROSES);
        }
        for (int z = 37; z <= 44; z++) {
            put(72, T + 1, z, "red_carpet");
            put(73, T + 1, z, "red_carpet");
        }
        for (int x : new int[]{67, 78}) {
            v.set(x, T + 1, 43, "chiseled_quartz_block");
            v.set(x, T + 2, 43, "flowering_azalea");
        }
    }

    /** Le toit plat du pavillon devient un vrai toit de tuiles, comme au manoir. */
    private void pavilionRoof() {
        for (int x = 14; x <= 36; x += 4) {
            v.set(x, M + 7, 63, "air");
        }
        roof(11, 69, 28, 89);
        roof(11, 61, 39, 77);
        for (int[] c : new int[][]{{11, 61}, {39, 61}, {39, 77}, {11, 89}, {28, 89}, {23, 61}, {35, 61}, {11, 70}, {11, 83}}) {
            put(c[0], M + 5, c[1], HANG);
        }
    }

    private void roof(int x1, int z1, int x2, int z2) {
        String full = "smooth_red_sandstone";
        for (int k = 0; x2 - k >= x1 + k && z2 - k >= z1 + k; k++) {
            int ax = x1 + k, bx = x2 - k, az = z1 + k, bz = z2 - k, y = M + 7 + k;
            if (bx - ax <= 1 || bz - az <= 1) {
                v.fill(ax, y, az, bx, y, bz, full);
                return;
            }
            for (int x = ax; x <= bx; x++) {
                v.set(x, y, az, stairs(full, "south", false));
                v.set(x, y, bz, stairs(full, "north", false));
            }
            for (int z = az; z <= bz; z++) {
                v.set(ax, y, z, stairs(full, "east", false));
                v.set(bx, y, z, stairs(full, "west", false));
            }
            for (int[] c : new int[][]{{ax, az}, {bx, az}, {ax, bz}, {bx, bz}}) {
                v.set(c[0], y, c[1], full);
            }
        }
    }

    /** Jardinières fleuries sous les fenêtres de l'étage. */
    private void flowerBoxes() {
        for (int x = 52; x <= 95; x++) {
            for (int z = 12; z <= 36; z++) {
                for (int y = UP + 1; y <= UP + 2; y++) {
                    if (!v.get(x, y, z).contains("pane") || v.get(x, y - 1, z).contains("pane")) {
                        continue;
                    }
                    if (z == 12) {
                        flowerBox(x, y - 1, 11, "north");
                    } else if (z == 36) {
                        flowerBox(x, y - 1, 37, "south");
                    } else if (x == 52) {
                        flowerBox(51, y - 1, z, "west");
                    } else if (x == 95) {
                        flowerBox(96, y - 1, z, "east");
                    }
                }
            }
        }
    }

    private void flowerBox(int x, int y, int z, String facing) {
        if (put(x, y, z, random.nextInt(3) == 0 ? LEAVES : ROSES)) {
            put(x, y - 1, z, "spruce_trapdoor[facing=" + facing + ",half=top,open=false]");
        }
    }

    // ------------------------------------------------------------------
    // Intérieurs
    // ------------------------------------------------------------------

    /** Parquet à bâtons, avec une bordure sombre. Ne remplace que du plancher. */
    private void parquet(int x1, int z1, int x2, int z2, int y, String wood) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                if (v.get(x, y, z).endsWith("_planks")) {
                    boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                    v.set(x, y, z, edge ? "dark_oak_planks" : "stripped_" + wood + "_wood[axis=" + ((x / 2 + z / 2) % 2 == 0 ? "x" : "z") + "]");
                }
            }
        }
    }

    private void tiles(int x1, int z1, int x2, int z2, int y, String a, String b) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                if (Voxels.isFull(v.get(x, y, z)) && !v.get(x, y, z).equals("magma_block")) {
                    v.set(x, y, z, (x + z) % 2 == 0 ? a : b);
                }
            }
        }
    }

    private void floors() {
        parquet(53, 23, 64, 35, T, "oak");
        parquet(66, 13, 79, 23, T, "oak");
        parquet(62, 13, 64, 21, T, "oak");
        parquet(53, 13, 61, 22, UP, "spruce");
        parquet(68, 13, 79, 22, UP, "mangrove");
        parquet(81, 13, 94, 22, UP, "oak");
        parquet(13, 63, 26, 75, M, "oak");
        parquet(13, 77, 26, 87, M, "mangrove");
        parquet(9, 119, 19, 127, 0, "spruce");
        tiles(28, 63, 37, 70, M, "polished_diorite", "polished_deepslate");
        tiles(53, 13, 60, 21, T, QUARTZ, "prismarine_bricks");
        tiles(93, 66, 100, 73, M, "polished_blackstone", "polished_diorite");
    }

    /** Poutres au plafond, une tous les {@code step} blocs : seulement dans le vide, au-dessus des têtes. */
    private void beams(int x1, int z1, int x2, int z2, int y, int step, boolean alongX, String wood) {
        for (int a = (alongX ? z1 : x1) + step / 2; a <= (alongX ? z2 : x2); a += step) {
            for (int b = alongX ? x1 : z1; b <= (alongX ? x2 : z2); b++) {
                put(alongX ? b : a, y, alongX ? a : b, wood + "[axis=" + (alongX ? "x" : "z") + "]");
            }
        }
    }

    private void allBeams() {
        String dark = "stripped_dark_oak_log";
        beams(53, 24, 64, 35, T + 6, 4, true, dark);
        beams(66, 13, 79, 23, T + 6, 4, false, dark);
        beams(81, 13, 94, 26, T + 6, 5, true, "stripped_crimson_stem");
        beams(53, 13, 61, 22, UP + 6, 3, true, dark);
        beams(68, 13, 79, 22, UP + 6, 4, true, dark);
        beams(81, 13, 94, 22, UP + 6, 4, false, dark);
        beams(66, 25, 79, 35, T + 13, 3, true, dark);
        beams(13, 63, 26, 75, M + 5, 4, false, dark);
        beams(13, 77, 26, 87, M + 5, 4, true, dark);
        beams(9, 119, 19, 127, 5, 4, false, dark);
    }

    /** Les bougies des lustres reposent sur une croix de cuivre au lieu de flotter. */
    private void chandeliers() {
        int[][] cross = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int y = v.minY + 1; y < v.maxY(); y++) {
            for (int z = v.minZ + 1; z < v.maxZ(); z++) {
                for (int x = v.minX + 1; x < v.maxX(); x++) {
                    if (!v.get(x, y, z).equals("iron_block") || !v.get(x, y - 1, z).startsWith("lantern")) {
                        continue;
                    }
                    v.set(x, y, z, "waxed_copper_block");
                    for (int[] d : cross) {
                        if (v.get(x + d[0], y, z + d[1]).startsWith("white_candle")) {
                            put(x + d[0], y - 1, z + d[1], "waxed_cut_copper_slab[type=top,waterlogged=false]");
                        }
                    }
                }
            }
        }
    }

    /** Rideaux : une bannière de chaque côté de chaque fenêtre de la pièce. */
    private void curtains(int x1, int z1, int x2, int z2, int top, String color) {
        for (int x = x1; x <= x2; x++) {
            curtain(x, top, z1, 0, -1, "south", color);
            curtain(x, top, z2, 0, 1, "north", color);
        }
        for (int z = z1; z <= z2; z++) {
            curtain(x1, top, z, -1, 0, "east", color);
            curtain(x2, top, z, 1, 0, "west", color);
        }
    }

    private void curtain(int x, int y, int z, int wx, int wz, String facing, String color) {
        if (!Voxels.isFull(v.get(x + wx, y, z + wz)) || !air(x, y, z) || !air(x, y - 1, z)) {
            return;
        }
        if (v.get(x + wx + wz, y, z + wz + wx).contains("pane") || v.get(x + wx - wz, y, z + wz - wx).contains("pane")) {
            v.set(x, y, z, color + "_wall_banner[facing=" + facing + "]");
        }
    }

    private void allCurtains() {
        curtains(53, 23, 64, 35, T + 4, "brown");
        curtains(53, 13, 60, 21, T + 4, "light_blue");
        curtains(66, 13, 79, 23, T + 4, "blue");
        curtains(81, 13, 94, 26, T + 4, "red");
        curtains(53, 13, 61, 22, UP + 4, "green");
        curtains(68, 13, 79, 22, UP + 4, "red");
        curtains(81, 13, 94, 22, UP + 4, "purple");
        curtains(53, 24, 94, 26, UP + 4, "red");
        curtains(66, 28, 79, 35, UP + 4, "red");
        curtains(13, 63, 26, 75, M + 4, "red");
        curtains(28, 63, 37, 70, M + 4, "white");
        curtains(13, 77, 26, 87, M + 4, "orange");
        curtains(9, 119, 19, 127, 3, "brown");
    }

    /** Le hall : chapiteaux, bannières de la famille, un deuxième cercle de lanternes autour du lustre. */
    private void hall() {
        for (int x : new int[]{70, 75}) {
            v.set(x, T + 1, 28, "chiseled_quartz_block");
            v.set(x, T + 13, 28, "chiseled_quartz_block");
            put(x + 1, T + 12, 28, stairs(QUARTZ, "west", true));
            put(x - 1, T + 12, 28, stairs(QUARTZ, "east", true));
            put(x, T + 12, 29, stairs(QUARTZ, "north", true));
            for (int z : new int[]{30, 33}) {
                put(x, T + 13, z, "stripped_dark_oak_log[axis=x]");
                put(x, T + 12, z, "chain[axis=y]");
                put(x, T + 11, z, "chain[axis=y]");
                put(x, T + 10, z, HANG);
            }
            put(x == 70 ? 69 : 76, T + 1, 25, "potted_flowering_azalea_bush");
        }
        for (int x : new int[]{68, 70, 75, 77}) {
            if (Voxels.isFull(v.get(x, UP + 5, 23))) {
                put(x, UP + 5, 24, "red_wall_banner[facing=south]");
            }
        }
    }

    /** Le lit à baldaquin du Parrain. */
    private void bedroom() {
        for (int x : new int[]{86, 89}) {
            for (int y = UP + 1; y <= UP + 3; y++) {
                put(x, y, 16, "dark_oak_fence");
            }
        }
        for (int x = 86; x <= 89; x++) {
            v.set(x, UP + 4, 13, "dark_oak_planks");
            for (int z = 14; z <= 16; z++) {
                put(x, UP + 4, z, "red_wool");
            }
        }
        put(87, UP + 3, 14, "red_wall_banner[facing=south]");
        put(88, UP + 3, 14, "red_wall_banner[facing=south]");
    }

    // ------------------------------------------------------------------
    // Dehors
    // ------------------------------------------------------------------

    /** La piscine : fond lumineux, guirlandes de lanternes, parasols. */
    private void pool() {
        for (int x = 22; x <= 34; x += 4) {
            v.set(x, T - 2, 9, "sea_lantern");
            v.set(x, T - 2, 14, "sea_lantern");
        }
        for (int z : new int[]{6, 17}) {
            for (int x : new int[]{19, 37}) {
                for (int y = T + 1; y <= T + 5; y++) {
                    put(x, y, z, "dark_oak_fence");
                }
            }
            for (int x = 20; x <= 36; x++) {
                put(x, T + 5, z, "chain[axis=x]");
                if (x % 4 == 2) {
                    put(x, T + 4, z, HANG);
                }
            }
        }
        for (int x : new int[]{23, 29, 35}) {
            for (int y = T + 1; y <= T + 3; y++) {
                put(x, y, 20, "spruce_fence");
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    put(x + dx, T + 4, 20 + dz, (dx + dz) % 2 == 0 ? "red_wool" : "white_wool");
                }
            }
            put(x, T + 5, 20, "red_carpet");
        }
        for (int x = 18; x <= 30; x += 4) {
            for (int z : new int[]{25, 31}) {
                if (v.get(x, T + 5, z).startsWith("dark_oak_slab")) {
                    put(x, T + 4, z, "spore_blossom");
                }
            }
        }
    }

    /** Arches de roses sur les allées du jardin de la fontaine. */
    private void arches() {
        for (int z : new int[]{62, 67, 82, 88}) {
            arch(49, z, true);
        }
        arch(41, 74, false);
        arch(58, 74, false);
    }

    private void arch(int x, int z, boolean alongX) {
        int dx = alongX ? 1 : 0, dz = alongX ? 0 : 1;
        for (int s : new int[]{-2, 2}) {
            put(x + dx * s, M + 1, z + dz * s, "spruce_fence");
            put(x + dx * s, M + 2, z + dz * s, ROSES);
            put(x + dx * s, M + 3, z + dz * s, ROSES);
        }
        for (int s = -2; s <= 2; s++) {
            put(x + dx * s, M + 4, z + dz * s, s % 2 == 0 ? ROSES : LEAVES);
        }
    }

    /** Lanternes sur le mur d'enceinte, portail doré. */
    private void estateWall() {
        for (int z = 0; z <= VillaPlan.MAX_Z; z += 12) {
            pillar(0, z);
            pillar(VillaPlan.MAX_X, z);
        }
        for (int x = 12; x < VillaPlan.MAX_X; x += 12) {
            pillar(x, 0);
            pillar(x, VillaPlan.MAX_Z);
        }
        for (int x : new int[]{35, 44}) {
            v.set(x, 6, VillaPlan.MAX_Z, "chiseled_quartz_block");
            v.set(x, 7, VillaPlan.MAX_Z, "gold_block");
            v.set(x, 8, VillaPlan.MAX_Z, STAND);
            put(x, 5, VillaPlan.MAX_Z - 1, "red_wall_banner[facing=north]");
        }
        for (int x = 36; x <= 43; x++) {
            put(x, 4, VillaPlan.MAX_Z, "iron_bars");
            if (x >= 38 && x <= 41) {
                put(x, 5, VillaPlan.MAX_Z, "iron_bars");
            }
        }
    }

    private void pillar(int x, int z) {
        for (int y = v.maxY() - 4; y > v.minY; y--) {
            String b = v.get(x, y, z);
            if (b.startsWith("stone_brick_slab")) {
                v.set(x, y, z, "chiseled_stone_bricks");
                v.set(x, y + 1, z, STAND);
            }
            if (!b.equals("air")) {
                return;
            }
        }
    }

    /** Tous les oliviers deviennent de grands cerisiers en fleurs. */
    private void cherries() {
        for (int[] o : plan.olives) {
            int x = o[0], y = o[1], z = o[2];
            for (int yy = y + 2; yy <= y + 4; yy++) {
                v.replace(x - 2, yy, z - 2, x + 2, yy, z + 2, LEAVES, CHERRY);
                v.replace(x - 2, yy, z - 2, x + 2, yy, z + 2, "oak_leaves[persistent=true]", CHERRY);
            }
            v.fill(x, y, z, x, y + 4, z, "cherry_log[axis=y]");
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        double d = Math.hypot(dx, dz) / 3.9, h = dy / 2.4;
                        if (d * d + h * h <= 0.75 + random.nextDouble() * 0.25) {
                            put(x + dx, y + 5 + dy, z + dz, CHERRY);
                        }
                    }
                }
            }
        }
    }

    /** Sapins au pied des montagnes. */
    private void mountainTrees() {
        for (int i = 0; i < 110; i++) {
            int x = 4 + random.nextInt(VillaPlan.MAX_X - 8), z = -36 + random.nextInt(32);
            int h = 6 + random.nextInt(4);
            int y = v.maxY() - 12;
            while (y > T && air(x, y, z)) {
                y--;
            }
            if (y > T + 18 || !v.get(x, y, z).startsWith("grass_block")) {
                continue;
            }
            v.fill(x, y + 1, z, x, y + h - 1, z, "spruce_log[axis=y]");
            for (int yy = y + 2; yy <= y + h + 1; yy++) {
                int r = yy >= y + h ? 0 : (yy - y) % 2 == 0 ? Math.min(2, (y + h + 1 - yy) / 2) : 1;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.abs(dx) + Math.abs(dz) <= r + (r > 1 ? 1 : 0)) {
                            put(x + dx, yy, z + dz, "spruce_leaves[persistent=true]");
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Après l'éclairage : ce qui pousse
    // ------------------------------------------------------------------

    void garden() {
        for (int[] o : plan.olives) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (random.nextInt(2) == 0 && plan.onGrass(o[0] + dx, o[2] + dz, o[1] - 1)) {
                        v.set(o[0] + dx, o[1], o[2] + dz, "pink_petals[facing=north,flower_amount=" + (1 + random.nextInt(4)) + "]");
                    }
                }
            }
        }
        String[] flowers = {"red_tulip", "allium", "white_tulip", "orange_tulip", "cornflower", "pink_tulip"};
        String[] tall = {"rose_bush", "lilac", "peony"};
        for (int x = VillaPlan.MIN_X + 1; x < VillaPlan.MAX_X; x++) {
            for (int z = 1; z < VillaPlan.MAX_Z; z++) {
                int h = plan.groundAt(x, z);
                if (v.get(x, h, z).equals("gravel") && random.nextInt(5) == 0) {
                    v.set(x, h, z, random.nextBoolean() ? "andesite" : "cobblestone"); // allées moins uniformes
                }
                if (!plan.onGrass(x, z, h)) {
                    continue;
                }
                // Jardins en terrasses de la pente haute : des bandes de couleur
                if (z >= 43 && z <= 57 && h < T && h > M) {
                    int band = x / 6 + h;
                    if (plan.groundAt(x, z + 1) < h) {
                        v.set(x, h + 1, z, tall[band % tall.length] + "[half=lower]");
                        v.set(x, h + 2, z, tall[band % tall.length] + "[half=upper]");
                    } else if (random.nextInt(5) < 4) {
                        v.set(x, h + 1, z, flowers[band % flowers.length]);
                    }
                    continue;
                }
                int r = random.nextInt(100);
                if (r < 18) {
                    v.set(x, h + 1, z, r < 13 ? "short_grass" : r < 15 ? "fern" : flowers[random.nextInt(flowers.length)]);
                }
            }
        }
        // Lierre sur le mur d'enceinte, côté domaine
        for (int x = 2; x < VillaPlan.MAX_X - 1; x++) {
            ivy(x, 0, 0, 1, "north");
            ivy(x, VillaPlan.MAX_Z, 0, -1, "south");
        }
        for (int z = 2; z < VillaPlan.MAX_Z - 1; z++) {
            ivy(0, z, 1, 0, "west");
            ivy(VillaPlan.MAX_X, z, -1, 0, "east");
        }
    }

    private void ivy(int x, int z, int dx, int dz, String side) {
        if (Math.floorMod(x * 13 + z * 7, 11) > 4) {
            return;
        }
        int h = plan.groundAt(x + dx, z + dz);
        int low = h + 1 + random.nextInt(3);
        for (int y = h + 3; y >= low; y--) {
            if (v.get(x, y, z).contains("stone_bricks")) {
                put(x + dx, y, z + dz, "vine[" + side + "=true]");
            }
        }
    }

    /** Où accrocher les vrais tableaux : devant chaque panneau de 3 sur 3 qui a la place. */
    List<Painting> paintings() {
        List<Painting> out = new ArrayList<>();
        for (int[] p : plan.frames) {
            boolean alongX = p[2] == p[5];
            int cx = (p[0] + p[3]) / 2, cy = (p[1] + p[4]) / 2, cz = (p[2] + p[5]) / 2;
            if ((alongX ? p[3] - p[0] : p[5] - p[2]) != 2 || air(cx, cy, cz)) {
                continue;
            }
            for (int s : new int[]{1, -1}) {
                int fx = alongX ? 0 : s, fz = alongX ? s : 0;
                boolean clear = true;
                for (int y = p[1]; y <= p[4]; y++) {
                    for (int i = -1; i <= 1; i++) {
                        clear &= air(cx + fx + (alongX ? i : 0), y, cz + fz + (alongX ? 0 : i));
                    }
                }
                // La pièce est du côté sans façade : on ne veut pas d'un tableau dehors ni dans un couloir étroit
                if (clear && !(alongX && s > 0)) {
                    out.add(new Painting(cx + fx, cy, cz + fz, alongX ? "north" : s > 0 ? "east" : "west"));
                    break;
                }
            }
        }
        return out;
    }
}
