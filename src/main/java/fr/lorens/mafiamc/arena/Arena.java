package fr.lorens.mafiamc.arena;

import fr.lorens.mafiamc.model.Room;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * La villa : pièces, points d'intérêt et passages secrets.
 * Tout est stocké dans arena.yml et se règle en jeu avec /mafia admin.
 */
public class Arena {

    /** Points d'intérêt nommés. */
    /** Points facultatifs : la partie se lance sans eux (le Marchand s'installe alors à l'accueil). */
    public static final String[] OPTIONAL_POINTS = {"marchand", "revolver-vignes", "coffre-tresor"};

    public static final String[] POINTS = {
            "lobby",        // où attendent les joueurs avant et après la partie
            "accueil",      // arrivée des invités (salon)
            "hall",         // point de rassemblement (descente de police, départ)
            "voiture",      // la Ferrari, au garage
            "coffre",       // le coffre-fort du bureau
            "registre",     // le registre de la famille (derrière un passage)
            "code-tableau", // partie 1 du code (sous un tableau)
            "code-cave",    // partie 2 du code (cave à vin)
            "code-voiture"  // partie 3 du code (boîte à gants)
    };

    /** Coin de la salle d'attente construite avec /mafia admin lobby (clé de arena.yml). */
    public static final String LOBBY_ROOM_KEY = "salle-attente";

    public static final String[] PASSAGES = {"bibliotheque-bureau", "cave-garage", "fumoir-terrasse"};

    private final JavaPlugin plugin;
    private final File file;
    private final Map<Room, Cuboid> rooms = new EnumMap<>(Room.class);
    private final Map<String, Location> points = new LinkedHashMap<>();
    private final Map<String, Passage> passages = new LinkedHashMap<>();
    private final List<Location> lampSpots = new ArrayList<>();
    private Location lobbyRoom;

    public Arena(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arena.yml");
    }

    public void load() {
        rooms.clear();
        points.clear();
        passages.clear();
        lampSpots.clear();
        lobbyRoom = null;
        for (String id : PASSAGES) {
            passages.put(id, new Passage(id));
        }
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        lobbyRoom = yaml.getLocation(LOBBY_ROOM_KEY);
        ConfigurationSection roomSec = yaml.getConfigurationSection("pieces");
        if (roomSec != null) {
            for (String key : roomSec.getKeys(false)) {
                Room room = Room.fromKey(key);
                Location a = roomSec.getLocation(key + ".pos1");
                Location b = roomSec.getLocation(key + ".pos2");
                if (room != null && a != null && b != null && a.getWorld() != null) {
                    rooms.put(room, Cuboid.of(a, b));
                }
            }
        }
        ConfigurationSection pointSec = yaml.getConfigurationSection("points");
        if (pointSec != null) {
            for (String key : pointSec.getKeys(false)) {
                Location loc = pointSec.getLocation(key);
                if (loc != null) {
                    points.put(key, loc);
                }
            }
        }
        for (Object o : yaml.getList("lampes", List.of())) {
            if (o instanceof Location loc && loc.getWorld() != null) {
                lampSpots.add(loc);
            }
        }
        ConfigurationSection passSec = yaml.getConfigurationSection("passages");
        if (passSec != null) {
            for (String id : passSec.getKeys(false)) {
                Passage p = passages.computeIfAbsent(id, Passage::new);
                Location a = passSec.getLocation(id + ".zone.pos1");
                Location b = passSec.getLocation(id + ".zone.pos2");
                if (a != null && b != null && a.getWorld() != null) {
                    p.region(Cuboid.of(a, b));
                }
                p.doorA(passSec.getLocation(id + ".porte-a"));
                p.doorB(passSec.getLocation(id + ".porte-b"));
                p.insideA(passSec.getLocation(id + ".dedans-a"));
                p.insideB(passSec.getLocation(id + ".dedans-b"));
            }
        }
    }

    // --- Édition (les positions brutes sont gardées dans le fichier) ---

    public void setRoom(Room room, Location pos1, Location pos2) {
        YamlConfiguration yaml = yaml();
        yaml.set("pieces." + room.key() + ".pos1", pos1);
        yaml.set("pieces." + room.key() + ".pos2", pos2);
        save(yaml);
        rooms.put(room, Cuboid.of(pos1, pos2));
    }

    public void setPoint(String name, Location loc) {
        YamlConfiguration yaml = yaml();
        yaml.set("points." + name, loc);
        save(yaml);
        points.put(name, loc);
    }

    public void setPassageRegion(String id, Location pos1, Location pos2) {
        YamlConfiguration yaml = yaml();
        yaml.set("passages." + id + ".zone.pos1", pos1);
        yaml.set("passages." + id + ".zone.pos2", pos2);
        save(yaml);
        passages.computeIfAbsent(id, Passage::new).region(Cuboid.of(pos1, pos2));
    }

    public void setPassagePoint(String id, String part, Location loc) {
        YamlConfiguration yaml = yaml();
        yaml.set("passages." + id + "." + part, loc);
        save(yaml);
        Passage p = passages.computeIfAbsent(id, Passage::new);
        switch (part) {
            case "porte-a" -> p.doorA(loc);
            case "porte-b" -> p.doorB(loc);
            case "dedans-a" -> p.insideA(loc);
            case "dedans-b" -> p.insideB(loc);
            default -> throw new IllegalArgumentException(part);
        }
    }

    /** Enregistre la salle d'attente construite (son coin) et son point d'arrivée. */
    public void setLobbyRoom(Location corner, Location spawn) {
        YamlConfiguration yaml = yaml();
        yaml.set(LOBBY_ROOM_KEY, corner);
        yaml.set("points.lobby", spawn);
        save(yaml);
        lobbyRoom = corner;
        points.put("lobby", spawn);
    }

    /** Coin de la salle d'attente construite, ou null si le point lobby a été posé à la main. */
    public Location lobbyRoom() {
        return lobbyRoom;
    }

    /** Remplace tout arena.yml (utilisé par la génération automatique de la villa). */
    public void replaceAll(YamlConfiguration yaml) {
        save(yaml);
        load();
    }

    private YamlConfiguration yaml() {
        return file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    private void save(YamlConfiguration yaml) {
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible d'enregistrer arena.yml : " + e.getMessage());
        }
    }

    // --- Lecture ---

    public Room roomAt(Location loc) {
        for (Map.Entry<Room, Cuboid> e : rooms.entrySet()) {
            if (e.getValue().contains(loc)) {
                return e.getKey();
            }
        }
        return null;
    }

    public Passage passageAt(Location loc) {
        for (Passage p : passages.values()) {
            if (p.region() != null && p.region().contains(loc)) {
                return p;
            }
        }
        return null;
    }

    /** Identifiant de la zone où se trouve la position : une pièce, un passage, ou null. */
    public String zoneAt(Location loc) {
        Passage p = passageAt(loc);
        if (p != null) {
            return "passage:" + p.id();
        }
        Room r = roomAt(loc);
        return r == null ? null : r.key();
    }

    public Location point(String name) {
        return points.get(name);
    }

    public Map<String, Passage> passages() {
        return passages;
    }

    public boolean near(Location player, Location point, double radius) {
        return point != null && player.getWorld() != null && player.getWorld().equals(point.getWorld())
                && player.distanceSquared(point) <= radius * radius;
    }

    /** Une porte de passage à portée : où elle mène, et si on est en train de ressortir du passage. */
    public record Crossing(Passage passage, Location dest, boolean leaving, boolean sideA) {
    }

    /** La porte de passage secret que ce joueur peut toucher (sans regarder s'il y a accès), ou null. */
    public Crossing crossing(Location loc, double radius) {
        for (Passage p : passages.values()) {
            if (!p.complete()) {
                continue;
            }
            boolean a = near(loc, p.doorA(), radius) || near(loc, p.insideA(), radius);
            boolean b = near(loc, p.doorB(), radius) || near(loc, p.insideB(), radius);
            if (!a && !b) {
                continue;
            }
            boolean sideA = a && (!b || nearest(loc, p.doorA(), p.insideA()) <= nearest(loc, p.doorB(), p.insideB()));
            Location door = sideA ? p.doorA() : p.doorB();
            Location inside = sideA ? p.insideA() : p.insideB();
            // À travers un mur mince, on est parfois plus près de la porte que de la sortie : l'intérieur passe d'abord.
            boolean leaving = !near(loc, door, radius) || inside(p, loc, inside);
            return new Crossing(p, leaving ? door : inside, leaving, sideA);
        }
        return null;
    }

    private static double nearest(Location loc, Location one, Location two) {
        return Math.min(loc.distanceSquared(one), loc.distanceSquared(two));
    }

    /** Dans le couloir du passage, ou sans mur entre le joueur et le point d'arrivée de ce côté. */
    private static boolean inside(Passage p, Location loc, Location arrival) {
        if (p.region().contains(loc)) {
            return true;
        }
        Location eye = loc.clone().add(0, 1.5, 0);
        Vector to = arrival.clone().add(0, 1.5, 0).subtract(eye).toVector();
        return to.lengthSquared() < 0.01 || loc.getWorld().rayTraceBlocks(eye, to, to.length(), FluidCollisionMode.NEVER, true) == null;
    }

    /** Liste de ce qui manque pour lancer une partie. */
    public List<String> missing() {
        List<String> missing = new ArrayList<>();
        for (Room room : Room.values()) {
            if (room.required() && !rooms.containsKey(room)) {
                missing.add("pièce " + room.key());
            }
        }
        for (String point : POINTS) {
            if (!points.containsKey(point)) {
                missing.add("point " + point);
            }
        }
        for (Passage p : passages.values()) {
            if (!p.complete()) {
                missing.add("passage " + p.id());
            }
        }
        return missing;
    }

    /** Cachettes possibles des lampes torches. */
    public List<Location> lampSpots() {
        return lampSpots;
    }

    public void addLampSpot(Location loc) {
        YamlConfiguration yaml = yaml();
        List<Object> list = new ArrayList<>(yaml.getList("lampes", List.of()));
        list.add(loc);
        yaml.set("lampes", list);
        save(yaml);
        lampSpots.add(loc);
    }

    public void clearLampSpots() {
        YamlConfiguration yaml = yaml();
        yaml.set("lampes", null);
        save(yaml);
        lampSpots.clear();
    }

    /** La zone d'une pièce, ou null si elle n'est pas réglée. */
    public Cuboid cuboid(Room room) {
        return rooms.get(room);
    }
}
