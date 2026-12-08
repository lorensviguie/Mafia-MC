package fr.lorens.mafiamc.hud;

import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapCursor;
import org.bukkit.map.MapCursorCollection;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.map.MinecraftFont;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Le plan du domaine, dans l'inventaire : une vue d'ensemble et une vue par niveau, avec le nom des pièces,
 * la position du joueur et sa mission. La vue suit le joueur ; clic droit pour en changer.
 * Les passages secrets n'y sont pas : on ne dessine que ce qu'on atteint à pied depuis les pièces.
 */
public final class ManorMap {

    /** Emplacement de la barre où l'on range le plan (juste avant la fiche de rôle). */
    private static final int SLOT = 7;
    private static final int SIZE = 128;
    /** Hauteur du bandeau de titre. */
    private static final int TOP = 11;

    private static final byte PAPER = color(222, 205, 160);
    private static final byte GROUND = color(196, 178, 130);
    private static final byte WALL = color(84, 60, 40);
    private static final byte ROOM = color(240, 230, 200);
    private static final byte TARGET = color(250, 210, 60);
    private static final byte BAND = color(60, 40, 30);

    /** Une vue : son titre, ses pièces, le coin nord-ouest et le nombre de blocs affichés. */
    private record Page(String title, World world, List<Room> rooms, int baseY, double minX, double minZ, double span, byte[] pixels) {

        int px(double x) {
            return (int) Math.floor((x - minX) * SIZE / span);
        }

        int py(double z) {
            return TOP + (int) Math.floor((z - minZ) * SIZE / span);
        }

        boolean contains(Location at) {
            int x = px(at.getX());
            int y = py(at.getZ());
            return at.getWorld() == world && x >= 0 && x < SIZE && y >= TOP && y < SIZE;
        }
    }

    private final Game game;
    private final List<Page> pages = new ArrayList<>();
    private MapView view;
    /** Vue choisie à la main (clic droit) ; absente : automatique. */
    private final Map<UUID, Integer> chosen = new HashMap<>();
    /** Ce qui est déjà dessiné pour chaque joueur, pour ne redessiner que si ça change. */
    private final Map<UUID, String> drawn = new HashMap<>();

    public ManorMap(Game game) {
        this.game = game;
    }

    private static byte color(int r, int g, int b) {
        return MapPalette.matchColor(new Color(r, g, b));
    }

    private boolean enabled() {
        return game.cfg().getBoolean("plan-du-domaine", true);
    }

    /** Début de partie : les vues sont dessinées d'après les pièces d'arena.yml. */
    public void start() {
        pages.clear();
        chosen.clear();
        drawn.clear();
        if (!enabled()) {
            return;
        }
        try {
            buildPages();
            if (!pages.isEmpty()) {
                prepareView(pages.get(0).world());
            }
        } catch (RuntimeException e) {
            pages.clear();
            game.plugin().getLogger().warning("Plan du domaine impossible à dessiner : " + e);
        }
    }

    public void give(GamePlayer gp) {
        Player p = gp.player();
        if (p == null || pages.isEmpty() || view == null) {
            return;
        }
        ItemStack stack = Items.create(Items.PLAN);
        stack.editMeta(MapMeta.class, meta -> meta.setMapView(view));
        if (p.getInventory().getItem(SLOT) == null) {
            p.getInventory().setItem(SLOT, stack);
        } else {
            p.getInventory().addItem(stack);
        }
    }

    /** Clic droit : vue suivante, puis retour à la vue automatique. */
    public void next(GamePlayer gp) {
        if (pages.isEmpty()) {
            return;
        }
        int i = chosen.getOrDefault(gp.uuid(), -1) + 1;
        if (i >= pages.size()) {
            chosen.remove(gp.uuid());
        } else {
            chosen.put(gp.uuid(), i);
        }
        Msg.send(gp.player(), i >= pages.size() ? "<gray>Plan : <white>suit ta position" : "<gray>Plan : <white>" + pages.get(i).title());
    }

    // ------------------------------------------------------------------
    // Dessin des vues
    // ------------------------------------------------------------------

    private void buildPages() {
        Map<Room, Cuboid> all = new EnumMap<>(Room.class);
        TreeMap<Integer, List<Room>> floors = new TreeMap<>();
        World world = null;
        for (Room room : Room.values()) {
            Cuboid c = game.arena().cuboid(room);
            World w = c == null ? null : Bukkit.getWorld(c.world());
            if (w == null || (world != null && w != world)) {
                continue;
            }
            world = w;
            all.put(room, c);
            floors.computeIfAbsent(c.minY(), y -> new ArrayList<>()).add(room);
        }
        if (world == null) {
            return;
        }
        pages.add(page("Le domaine", world, new ArrayList<>(all.keySet()), all, Integer.MIN_VALUE, 8, 0));
        for (Map.Entry<Integer, List<Room>> e : floors.descendingMap().entrySet()) {
            pages.add(page(title(e.getValue()), world, e.getValue(), all, e.getKey(), 10, 46));
        }
    }

    private static String title(List<Room> rooms) {
        if (rooms.contains(Room.HALL)) {
            return "Rez-de-chaussée";
        }
        if (rooms.contains(Room.BUREAU)) {
            return "Manoir : étage";
        }
        if (rooms.contains(Room.CAVE)) {
            return "Manoir : sous-sol";
        }
        if (rooms.contains(Room.CUISINE)) {
            return "Pavillon et bodega";
        }
        return rooms.contains(Room.SECURITE) ? "Bas du domaine" : Game.capitalize(shortName(rooms.get(0)));
    }

    private Page page(String title, World world, List<Room> rooms, Map<Room, Cuboid> all, int baseY, int margin, int minSpan) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Room room : rooms) {
            Cuboid c = all.get(room);
            minX = Math.min(minX, c.minX());
            minZ = Math.min(minZ, c.minZ());
            maxX = Math.max(maxX, c.maxX() + 1);
            maxZ = Math.max(maxZ, c.maxZ() + 1);
        }
        // Le bandeau de titre mange un peu de hauteur : il faut plus de blocs dans ce sens-là.
        double useful = (SIZE - TOP) / (double) SIZE;
        double span = Math.max(minSpan, Math.max(maxX - minX + 2 * margin, (maxZ - minZ + 2 * margin) / useful));
        double left = (minX + maxX) / 2.0 - span / 2;
        double north = (minZ + maxZ) / 2.0 - span * useful / 2;
        Page page = new Page(title, world, rooms, baseY, left, north, span, new byte[SIZE * SIZE]);
        java.util.Arrays.fill(page.pixels(), PAPER);
        if (baseY == Integer.MIN_VALUE) {
            paintTerrain(page);
        } else {
            paintFloor(page, all);
        }
        return page;
    }

    /** Vue d'ensemble : le domaine vu du ciel. */
    @SuppressWarnings("deprecation")
    private void paintTerrain(Page page) {
        Map<org.bukkit.Color, Byte> cache = new HashMap<>();
        for (int y = TOP; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int bx = (int) Math.floor(page.minX() + (x + 0.5) * page.span() / SIZE);
                int bz = (int) Math.floor(page.minZ() + (y - TOP + 0.5) * page.span() / SIZE);
                org.bukkit.Color c = page.world().getHighestBlockAt(bx, bz).getBlockData().getMapColor();
                page.pixels()[y * SIZE + x] = c.asRGB() == 0 ? PAPER : cache.computeIfAbsent(c, k -> MapPalette.matchColor(new Color(k.asRGB())));
            }
        }
    }

    /** Un niveau : le sol qu'on atteint à pied depuis les pièces, et les murs autour. */
    private void paintFloor(Page page, Map<Room, Cuboid> all) {
        Map<Long, Byte> cells = new HashMap<>();
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        for (Room room : page.rooms()) {
            Cuboid c = all.get(room);
            for (int x = c.minX(); x <= c.maxX(); x++) {
                for (int z = c.minZ(); z <= c.maxZ(); z++) {
                    if (open(page.world(), x, c.minY(), z)) {
                        cells.put(key(x, z), ROOM);
                        todo.add(new int[]{x, c.minY(), z});
                    }
                }
            }
        }
        while (!todo.isEmpty()) {
            int[] at = todo.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = at[0] + d[0];
                int z = at[2] + d[1];
                Byte known = cells.get(key(x, z));
                if ((known != null && known != WALL) || x < page.minX() || x >= page.minX() + page.span()
                        || z < page.minZ() || z >= page.minZ() + page.span()) {
                    continue;
                }
                int y = Integer.MIN_VALUE;
                for (int dy : new int[]{0, 1, -1}) {
                    if (Math.abs(at[1] + dy - page.baseY()) <= 2 && open(page.world(), x, at[1] + dy, z)
                            && !page.world().getBlockAt(x, at[1] + dy - 1, z).isPassable()) {
                        y = at[1] + dy;
                        break;
                    }
                }
                if (y == Integer.MIN_VALUE || secret(page.world(), x, y, z)) {
                    cells.put(key(x, z), WALL);
                } else {
                    cells.put(key(x, z), GROUND);
                    todo.add(new int[]{x, y, z});
                }
            }
        }
        for (int y = TOP; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int bx = (int) Math.floor(page.minX() + (x + 0.5) * page.span() / SIZE);
                int bz = (int) Math.floor(page.minZ() + (y - TOP + 0.5) * page.span() / SIZE);
                page.pixels()[y * SIZE + x] = cells.getOrDefault(key(bx, bz), PAPER);
            }
        }
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static boolean open(World w, int x, int y, int z) {
        return free(w.getBlockAt(x, y, z)) && free(w.getBlockAt(x, y + 1, z));
    }

    private static boolean free(Block b) {
        String name = b.getType().name();
        return b.isPassable() || name.endsWith("_DOOR") || name.endsWith("_GATE") || name.endsWith("_CARPET");
    }

    private boolean secret(World w, int x, int y, int z) {
        Location at = new Location(w, x, y, z);
        for (Passage p : game.arena().passages().values()) {
            if (p.region() != null && p.region().contains(at)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // La carte
    // ------------------------------------------------------------------

    /** Une seule carte pour tout le serveur, réutilisée d'une partie à l'autre. */
    @SuppressWarnings("deprecation")
    private void prepareView(World world) {
        if (view == null) {
            File file = new File(game.plugin().getDataFolder(), "plan.yml");
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            view = yaml.contains("carte") ? Bukkit.getMap(yaml.getInt("carte")) : null;
            if (view == null) {
                view = Bukkit.createMap(world);
                yaml.set("carte", view.getId());
                try {
                    yaml.save(file);
                } catch (IOException e) {
                    game.plugin().getLogger().warning("plan.yml : " + e.getMessage());
                }
            }
        }
        for (MapRenderer r : new ArrayList<>(view.getRenderers())) {
            view.removeRenderer(r);
        }
        view.setTrackingPosition(false);
        view.setUnlimitedTracking(false);
        view.addRenderer(new Renderer());
    }

    private Page pageFor(GamePlayer gp, Location here) {
        Integer hand = chosen.get(gp.uuid());
        if (hand != null && hand < pages.size()) {
            return pages.get(hand);
        }
        Room room = game.arena().roomAt(here);
        Page best = pages.get(0);
        for (Page page : pages.subList(1, pages.size())) {
            if (room != null ? page.rooms().contains(room)
                    : Math.abs(here.getY() - page.baseY()) <= 2.5 && page.contains(here)) {
                best = page;
                break;
            }
        }
        return best;
    }

    private final class Renderer extends MapRenderer {

        Renderer() {
            super(true); // un dessin par joueur
        }

        @Override
        @SuppressWarnings("deprecation")
        public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player p) {
            GamePlayer gp = game.get(p);
            if (gp == null || pages.isEmpty()) {
                return;
            }
            Location here = game.where(gp);
            Page page = pageFor(gp, here);
            Mission m = gp.mission();
            Room target = m == null || m.done() ? null : m.room();
            String state = pages.indexOf(page) + "/" + (page.rooms().contains(target) ? target : null);
            if (!state.equals(drawn.put(p.getUniqueId(), state))) {
                paint(canvas, page, target);
            }
            MapCursorCollection cursors = new MapCursorCollection();
            for (Room room : page.rooms()) {
                Cuboid c = game.arena().cuboid(room);
                if (c != null) {
                    cursor(cursors, page, (c.minX() + c.maxX() + 1) / 2.0, (c.minZ() + c.maxZ() + 1) / 2.0, (byte) 8,
                            room == target ? MapCursor.Type.BANNER_RED : MapCursor.Type.BANNER_WHITE, shortName(room));
                }
            }
            byte yaw = (byte) Math.floorMod(Math.round(here.getYaw() / 22.5f), 16);
            cursor(cursors, page, here.getX(), here.getZ(), yaw,
                    page.contains(here) ? MapCursor.Type.PLAYER : MapCursor.Type.PLAYER_OFF_MAP, null);
            canvas.setCursors(cursors);
        }

        @SuppressWarnings("deprecation")
        private void paint(MapCanvas canvas, Page page, Room target) {
            Cuboid c = target == null || !page.rooms().contains(target) ? null : game.arena().cuboid(target);
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    byte pixel = y < TOP ? BAND : page.pixels()[y * SIZE + x];
                    if (c != null && y >= TOP && x >= page.px(c.minX()) && x < page.px(c.maxX() + 1)
                            && y >= page.py(c.minZ()) && y < page.py(c.maxZ() + 1) && pixel != WALL) {
                        pixel = TARGET;
                    }
                    canvas.setPixel(x, y, pixel);
                }
            }
            // La police des cartes n'a pas les bons accents.
            String title = java.text.Normalizer.normalize(page.title(), java.text.Normalizer.Form.NFD).replaceAll("[^ -~]", "");
            if (MinecraftFont.Font.isValid(title)) {
                int width = MinecraftFont.Font.getWidth(title);
                canvas.drawText(Math.max(1, (SIZE - width) / 2), 2, MinecraftFont.Font, "§" + ROOM + ";" + title);
            }
        }

        private void cursor(MapCursorCollection cursors, Page page, double x, double z, byte direction, MapCursor.Type type, String caption) {
            int cx = Math.max(-127, Math.min(127, page.px(x) * 2 - 128));
            int cy = Math.max(TOP * 2 - 128, Math.min(127, page.py(z) * 2 - 128));
            cursors.addCursor(new MapCursor((byte) cx, (byte) cy, direction, type, true,
                    caption == null ? null : net.kyori.adventure.text.Component.text(caption)));
        }
    }

    private static String shortName(Room room) {
        return switch (room) {
            case HALL -> "Hall";
            case TERRASSE -> "Terrasse";
            case PRODUCTION -> "Cuves";
            case SECURITE -> "Sécurité";
            case CHAMBRE -> "Chambre";
            case SALLE_A_MANGER -> "Salle à manger";
            case SALLE_DE_BAIN -> "Salle de bain";
            default -> {
                String name = room.displayName().replaceFirst("^(le |la |les |l')", "");
                yield Game.capitalize(name);
            }
        };
    }
}
