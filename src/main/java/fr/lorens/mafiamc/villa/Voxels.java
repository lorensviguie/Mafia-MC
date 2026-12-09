package fr.lorens.mafiamc.villa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Une grille de blocs en mémoire (coordonnées relatives), indépendante de Bukkit.
 * Chaque case contient un état de bloc au format des commandes Minecraft,
 * par exemple "oak_stairs[facing=north,half=bottom]".
 */
public final class Voxels {

    public final int minX, minY, minZ, sizeX, sizeY, sizeZ;
    private final short[] cells;
    private final List<String> palette = new ArrayList<>();
    private final Map<String, Short> index = new HashMap<>();

    public Voxels(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = maxX - minX + 1;
        this.sizeY = maxY - minY + 1;
        this.sizeZ = maxZ - minZ + 1;
        this.cells = new short[sizeX * sizeY * sizeZ];
        id("air");
    }

    public int maxX() { return minX + sizeX - 1; }
    public int maxY() { return minY + sizeY - 1; }
    public int maxZ() { return minZ + sizeZ - 1; }

    public int volume() { return cells.length; }

    public List<String> palette() { return palette; }

    private short id(String block) {
        Short id = index.get(block);
        if (id == null) {
            id = (short) palette.size();
            palette.add(block);
            index.put(block, id);
        }
        return id;
    }

    private int offset(int x, int y, int z) {
        if (x < minX || y < minY || z < minZ || x > maxX() || y > maxY() || z > maxZ()) {
            return -1;
        }
        return ((y - minY) * sizeZ + (z - minZ)) * sizeX + (x - minX);
    }

    /** Index brut d'une case (ordre : x, puis z, puis y). */
    public short raw(int i) { return cells[i]; }

    public void set(int x, int y, int z, String block) {
        int o = offset(x, y, z);
        if (o >= 0) {
            cells[o] = id(block);
        }
    }

    public String get(int x, int y, int z) {
        int o = offset(x, y, z);
        return o < 0 ? "air" : palette.get(cells[o]);
    }

    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        short id = id(block);
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                    int o = offset(x, y, z);
                    if (o >= 0) {
                        cells[o] = id;
                    }
                }
            }
        }
    }

    /** Remplace uniquement les cases qui contiennent {@code from}. */
    public void replace(int x1, int y1, int z1, int x2, int y2, int z2, String from, String to) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                    if (get(x, y, z).equals(from)) {
                        set(x, y, z, to);
                    }
                }
            }
        }
    }

    /** Les quatre murs d'une boîte (sans sol ni plafond). */
    public void walls(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        fill(x1, y1, z1, x2, y2, z1, block);
        fill(x1, y1, z2, x2, y2, z2, block);
        fill(x1, y1, z1, x1, y2, z2, block);
        fill(x2, y1, z1, x2, y2, z2, block);
    }

    // ------------------------------------------------------------------
    // Connexions des vitres, barreaux, barrières et murets
    // ------------------------------------------------------------------

    private static String base(String block) {
        int i = block.indexOf('[');
        return i < 0 ? block : block.substring(0, i);
    }

    private static boolean isPane(String b) {
        return b.endsWith("glass_pane") || b.equals("iron_bars");
    }

    private static boolean isFence(String b) {
        return b.endsWith("_fence") && !b.contains("gate");
    }

    private static boolean isWallBlock(String b) {
        return b.endsWith("_wall") && !b.contains("sign") && !b.contains("banner") && !b.contains("torch") && !b.contains("head");
    }

    /** Vrai pour un bloc plein, auquel vitres et barrières peuvent s'accrocher. */
    static boolean isFull(String block) {
        String b = base(block);
        if (b.equals("air") || b.equals("water") || b.equals("lava")) {
            return false;
        }
        String[] partial = {"stairs", "slab", "pane", "fence", "_wall", "door", "lantern", "torch", "carpet", "rail",
                "sign", "banner", "pot", "candle", "chain", "button", "lever", "ladder", "iron_bars", "flower", "sapling",
                "short_grass", "tall_grass", "fern", "bush", "vine", "campfire", "_bed", "lectern", "cauldron",
                "anvil", "brewing_stand", "hopper", "grindstone", "bell", "head", "skull", "cobweb", "tripwire",
                "pressure_plate", "azalea", "dirt_path", "farmland", "snow", "vault", "chest", "end_rod", "rod", "leaves",
                "glass", "dripleaf", "lily", "frame", "poppy", "daisy", "cornflower", "bluet", "allium", "tulip", "peony",
                "lilac", "blossom", "cluster"};
        for (String p : partial) {
            if (b.contains(p)) {
                return false;
            }
        }
        return true;
    }

    /** Calcule les connexions des vitres, barreaux, barrières et murets (fait par la physique en jeu normalement). */
    public void connect() {
        int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // nord, est, sud, ouest
        String[] names = {"north", "east", "south", "west"};
        for (int y = minY; y <= maxY(); y++) {
            for (int z = minZ; z <= maxZ(); z++) {
                for (int x = minX; x <= maxX(); x++) {
                    String b = base(get(x, y, z));
                    boolean pane = isPane(b);
                    boolean fence = isFence(b);
                    boolean wall = isWallBlock(b);
                    if (!pane && !fence && !wall) {
                        continue;
                    }
                    boolean[] link = new boolean[4];
                    for (int d = 0; d < 4; d++) {
                        String n = base(get(x + dirs[d][0], y, z + dirs[d][1]));
                        if (pane) {
                            link[d] = isPane(n) || isFull(n) || isWallBlock(n);
                        } else if (fence) {
                            link[d] = isFence(n) || isFull(n) || n.contains("fence_gate");
                        } else {
                            link[d] = isWallBlock(n) || isFull(n) || isPane(n) || n.contains("fence_gate");
                        }
                    }
                    StringBuilder sb = new StringBuilder(b).append('[');
                    for (int d = 0; d < 4; d++) {
                        if (d > 0) {
                            sb.append(',');
                        }
                        if (wall) {
                            sb.append(names[d]).append('=').append(link[d] ? "low" : "none");
                        } else {
                            sb.append(names[d]).append('=').append(link[d]);
                        }
                    }
                    if (wall) {
                        boolean straightNS = link[0] && link[2] && !link[1] && !link[3];
                        boolean straightEW = link[1] && link[3] && !link[0] && !link[2];
                        boolean up = !(straightNS || straightEW) || !base(get(x, y + 1, z)).equals("air");
                        sb.append(",up=").append(up);
                    }
                    sb.append(",waterlogged=false]");
                    set(x, y, z, sb.toString());
                }
            }
        }
    }
}
