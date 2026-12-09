package fr.lorens.mafiamc.villa;

import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Pose la villa de {@link VillaPlan} dans le monde, petit à petit (pour ne pas geler le serveur),
 * puis écrit toutes les pièces, points, passages et cachettes de lampes dans arena.yml.
 */
public final class VillaBuilder {

    /** Blocs posés par tick. */
    private static final int BLOCKS_PER_TICK = 40_000;

    private final JavaPlugin plugin;
    private final Arena arena;
    private boolean busy;

    public VillaBuilder(JavaPlugin plugin, Arena arena) {
        this.plugin = plugin;
        this.arena = arena;
    }

    public boolean busy() {
        return busy;
    }

    /** Coin nord-ouest du domaine, au niveau du sol, pour un joueur debout à cet endroit. */
    public static Location originFor(Location feet) {
        return new Location(feet.getWorld(), feet.getBlockX(), feet.getBlockY() - 1, feet.getBlockZ());
    }

    /** Explique où la villa va être posée. */
    public static String describe(Location origin) {
        int x = origin.getBlockX(), y = origin.getBlockY(), z = origin.getBlockZ();
        return "La villa occupe de <yellow>" + (x + VillaPlan.MIN_X) + " " + (y + VillaPlan.MIN_Y) + " " + (z + VillaPlan.MIN_Z)
                + "</yellow> à <yellow>" + (x + VillaPlan.MAX_X) + " " + (y + VillaPlan.MAX_Y) + " " + (z + VillaPlan.MAX_Z)
                + "</yellow> : un domaine de 180 blocs vers l'est sur 160 vers le sud, à flanc de colline (8 blocs sous tes pieds jusqu'à 64 au-dessus), avec les montagnes 40 blocs au nord. "
                + "Tout ce qui s'y trouve sera remplacé.";
    }

    /** Vérifie que la villa tient en hauteur dans le monde ; renvoie un message d'erreur ou null. */
    public static String check(Location origin) {
        World w = origin.getWorld();
        if (w == null) {
            return "Monde introuvable.";
        }
        int low = origin.getBlockY() + VillaPlan.MIN_Y;
        int high = origin.getBlockY() + VillaPlan.MAX_Y;
        if (low < w.getMinHeight() || high >= w.getMaxHeight()) {
            return "Pas assez de hauteur ici : il faut de la place de y=" + low + " à y=" + high + ".";
        }
        return null;
    }

    public void build(Player admin, Location origin) {
        if (busy) {
            Msg.send(admin, "<red>Une villa est déjà en construction.");
            return;
        }
        String error = check(origin);
        if (error != null) {
            Msg.send(admin, "<red>" + error);
            return;
        }
        busy = true;
        VillaPlan plan = VillaPlan.create();
        Voxels v = plan.voxels();
        BlockData[] palette = resolve(plugin, v.palette());
        World world = origin.getWorld();
        int ox = origin.getBlockX(), oy = origin.getBlockY(), oz = origin.getBlockZ();

        // On retire les objets au sol, minecarts, etc. (pas les joueurs)
        BoundingBox box = new BoundingBox(ox + v.minX, oy + v.minY, oz + v.minZ, ox + v.maxX() + 1, oy + v.maxY() + 1, oz + v.maxZ() + 1);
        for (Entity e : world.getNearbyEntities(box)) {
            if (!(e instanceof Player)) {
                e.remove();
            }
        }

        Msg.send(admin, "<gold>Construction de la villa…</gold> <gray>(" + v.volume() + " blocs)");
        new BukkitRunnable() {
            int i = 0;
            int lastStep = 0;

            @Override
            public void run() {
                int end = Math.min(v.volume(), i + BLOCKS_PER_TICK);
                for (; i < end; i++) {
                    int x = i % v.sizeX;
                    int z = (i / v.sizeX) % v.sizeZ;
                    int y = i / (v.sizeX * v.sizeZ);
                    world.getBlockAt(ox + v.minX + x, oy + v.minY + y, oz + v.minZ + z).setBlockData(palette[v.raw(i)], false);
                }
                int step = (int) (100L * i / v.volume()) / 20;
                if (step > lastStep && i < v.volume()) {
                    lastStep = step;
                    Msg.send(admin, "<gray>Villa : " + step * 20 + " %");
                }
                if (i >= v.volume()) {
                    cancel();
                    writeArena(plan, world, ox, oy, oz);
                    int decor = VillaDecor.place(world, ox, oy, oz);
                    if (decor > 0) {
                        Msg.send(admin, "<gray>" + decor + " objets de décor posés sur les tables.");
                    }
                    busy = false;
                    Location hall = arena.point("hall");
                    Msg.send(admin, "<green>La villa est prête et arena.yml est rempli.</green> <gray>/mafia admin check pour vérifier.");
                    if (hall != null && admin.isOnline()) {
                        admin.teleport(hall);
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Repose seulement les blocs des zones retouchées du plan, sans toucher au reste du domaine ni à arena.yml. Renvoie un message. */
    public String repair() {
        Location origin = busy ? null : originFromArena();
        if (origin == null) {
            return busy ? "<red>Une villa est en construction." : "<red>Aucune villa enregistrée dans arena.yml.";
        }
        VillaPlan plan = VillaPlan.create();
        Voxels v = plan.voxels();
        BlockData[] palette = resolve(plugin, v.palette());
        World world = origin.getWorld();
        int changed = 0;
        for (int[] r : VillaPlan.REPAIRS) {
            for (int y = r[1]; y <= r[4]; y++) {
                for (int z = r[2]; z <= r[5]; z++) {
                    for (int x = r[0]; x <= r[3]; x++) {
                        int i = (x - v.minX) + v.sizeX * ((z - v.minZ) + v.sizeZ * (y - v.minY));
                        Block b = world.getBlockAt(origin.getBlockX() + x, origin.getBlockY() + y, origin.getBlockZ() + z);
                        if (!b.getBlockData().equals(palette[v.raw(i)])) {
                            b.setBlockData(palette[v.raw(i)], false);
                            changed++;
                        }
                    }
                }
            }
        }
        // L'habillage : tout ce qui change entre le plan nu et le plan habillé
        Voxels bare = VillaPlan.create(false).voxels();
        for (int i = 0; i < v.volume(); i++) {
            if (bare.palette().get(bare.raw(i)).equals(v.palette().get(v.raw(i)))) {
                continue;
            }
            Block b = world.getBlockAt(origin.getBlockX() + v.minX + i % v.sizeX, origin.getBlockY() + v.minY + i / (v.sizeX * v.sizeZ),
                    origin.getBlockZ() + v.minZ + (i / v.sizeX) % v.sizeZ);
            if (!b.getBlockData().equals(palette[v.raw(i)])) {
                b.setBlockData(palette[v.raw(i)], false);
                changed++;
            }
        }
        // Fleurs, haies et vigne vierge : seulement là où il n'y a rien
        for (VillaPlan.Extra e : plan.extras) {
            Block b = world.getBlockAt(origin.getBlockX() + e.x(), origin.getBlockY() + e.y(), origin.getBlockZ() + e.z());
            if (b.getType().isAir()) {
                int i = (e.x() - v.minX) + v.sizeX * ((e.z() - v.minZ) + v.sizeZ * (e.y() - v.minY));
                if (!palette[v.raw(i)].getMaterial().isAir()) {
                    b.setBlockData(palette[v.raw(i)], false);
                    changed++;
                }
            }
        }
        // Points de jeu ajoutés depuis la construction (casino, énigmes)
        for (Map.Entry<String, double[]> e : plan.points.entrySet()) {
            if (arena.point(e.getKey()) == null && (e.getKey().startsWith("casino-") || e.getKey().startsWith("enigme-"))) {
                arena.setPoint(e.getKey(), point(world, origin.getBlockX(), origin.getBlockY(), origin.getBlockZ(), e.getValue()));
            }
        }
        return "<green>Villa réparée : " + changed + " blocs changés.";
    }

    /**
     * Retrouve le coin du plan d'une villa déjà construite, grâce aux points enregistrés dans arena.yml.
     * @return {x, y, z} ou null si aucun point de la villa n'est enregistré
     */
    public Location originFromArena() {
        VillaPlan plan = VillaPlan.create();
        for (Map.Entry<String, double[]> e : plan.points.entrySet()) {
            if (e.getKey().equals("lobby")) {
                continue; // le point lobby peut être dans la salle d'attente, hors de la villa
            }
            Location at = arena.point(e.getKey());
            if (at != null && at.getWorld() != null) {
                double[] rel = e.getValue();
                return new Location(at.getWorld(), Math.round(at.getX() - rel[0]), Math.round(at.getY() - rel[1]),
                        Math.round(at.getZ() - rel[2]));
            }
        }
        return null;
    }

    static BlockData[] resolve(JavaPlugin plugin, List<String> names) {
        BlockData[] out = new BlockData[names.size()];
        List<String> fixed = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            BlockData data = tryCreate(name);
            if (data == null) {
                // Noms changés selon la version de Minecraft
                data = tryCreate(name.replace("chain[", "iron_chain["));
            }
            if (data == null) {
                int bracket = name.indexOf('[');
                data = bracket < 0 ? null : tryCreate(name.substring(0, bracket));
            }
            if (data == null) {
                data = Bukkit.createBlockData("minecraft:stone");
            }
            if (!data.getAsString().contains(name.contains("[") ? name.substring(0, name.indexOf('[')) : name)) {
                fixed.add(name);
            }
            out[i] = data;
        }
        if (!fixed.isEmpty()) {
            plugin.getLogger().warning("Blocs de la villa remplacés (version de Minecraft différente) : " + fixed);
        }
        return out;
    }

    private static BlockData tryCreate(String name) {
        try {
            return Bukkit.createBlockData(name.contains(":") ? name : "minecraft:" + name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void writeArena(VillaPlan plan, World w, int ox, int oy, int oz) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, int[]> e : plan.rooms.entrySet()) {
            int[] r = e.getValue();
            yaml.set("pieces." + e.getKey() + ".pos1", new Location(w, ox + r[0], oy + r[1], oz + r[2]));
            yaml.set("pieces." + e.getKey() + ".pos2", new Location(w, ox + r[3], oy + r[4], oz + r[5]));
        }
        for (Map.Entry<String, double[]> e : plan.points.entrySet()) {
            yaml.set("points." + e.getKey(), point(w, ox, oy, oz, e.getValue()));
        }
        for (Map.Entry<String, VillaPlan.PassageSpec> e : plan.passages.entrySet()) {
            String id = "passages." + e.getKey();
            VillaPlan.PassageSpec p = e.getValue();
            int[] r = p.zone();
            yaml.set(id + ".zone.pos1", new Location(w, ox + r[0], oy + r[1], oz + r[2]));
            yaml.set(id + ".zone.pos2", new Location(w, ox + r[3], oy + r[4], oz + r[5]));
            yaml.set(id + ".porte-a", point(w, ox, oy, oz, p.doorA()));
            yaml.set(id + ".porte-b", point(w, ox, oy, oz, p.doorB()));
            yaml.set(id + ".dedans-a", point(w, ox, oy, oz, p.insideA()));
            yaml.set(id + ".dedans-b", point(w, ox, oy, oz, p.insideB()));
        }
        List<Location> lamps = new ArrayList<>();
        for (double[] l : plan.lamps) {
            lamps.add(new Location(w, ox + l[0], oy + l[1], oz + l[2]));
        }
        yaml.set("lampes", lamps);
        // La salle d'attente construite à part reste le point d'arrivée des joueurs.
        Location lobbyRoom = arena.lobbyRoom();
        Location lobbySpawn = arena.point("lobby");
        if (lobbyRoom != null && lobbySpawn != null) {
            yaml.set(Arena.LOBBY_ROOM_KEY, lobbyRoom);
            yaml.set("points.lobby", lobbySpawn);
        }
        arena.replaceAll(yaml);
    }

    private static Location point(World w, int ox, int oy, int oz, double[] p) {
        return new Location(w, ox + p[0], oy + p[1], oz + p[2], (float) p[3], 0f);
    }
}
