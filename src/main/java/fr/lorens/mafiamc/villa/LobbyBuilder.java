package fr.lorens.mafiamc.villa;

import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

/** Pose la salle d'attente de {@link LobbyPlan} (petite : tout est posé d'un coup). */
public final class LobbyBuilder {

    private LobbyBuilder() {
    }

    /** Écart entre la salle d'attente et le bord ouest du domaine (blocs). */
    private static final int GAP = 40;
    /** Hauteur de la salle au-dessus du sol du domaine (elle flotte, hors de vue la nuit). */
    private static final int HEIGHT = 30;

    /** Coin nord-ouest de la salle, posée à l'ouest du domaine, en hauteur, loin de tout ce qui est construit. */
    public static Location besideVilla(Location villaOrigin) {
        return villaOrigin.clone().add(VillaPlan.MIN_X - GAP - (LobbyPlan.MAX_X + 1), HEIGHT, 60);
    }

    /** Vrai si la salle posée à ce coin toucherait le domaine de la villa (avec une marge de 8 blocs). */
    public static boolean overlapsVilla(Location origin, Location villaOrigin) {
        if (origin.getWorld() == null || !origin.getWorld().equals(villaOrigin.getWorld())) {
            return false;
        }
        int m = 8;
        int x = origin.getBlockX(), y = origin.getBlockY(), z = origin.getBlockZ();
        int vx = villaOrigin.getBlockX(), vy = villaOrigin.getBlockY(), vz = villaOrigin.getBlockZ();
        return x + LobbyPlan.MAX_X >= vx + VillaPlan.MIN_X - m && x <= vx + VillaPlan.MAX_X + m
                && y + LobbyPlan.MAX_Y >= vy + VillaPlan.MIN_Y - m && y <= vy + VillaPlan.MAX_Y + m
                && z + LobbyPlan.MAX_Z >= vz + VillaPlan.MIN_Z - m && z <= vz + VillaPlan.MAX_Z + m;
    }

    /** Explique où la salle va être posée (coin nord-ouest = sous les pieds du joueur). */
    public static String describe(Location origin) {
        int x = origin.getBlockX(), y = origin.getBlockY(), z = origin.getBlockZ();
        return "La salle d'attente occupe de <yellow>" + x + " " + y + " " + z + "</yellow> à <yellow>"
                + (x + LobbyPlan.MAX_X) + " " + (y + LobbyPlan.MAX_Y) + " " + (z + LobbyPlan.MAX_Z)
                + "</yellow> : " + (LobbyPlan.MAX_X + 1) + " blocs vers l'est sur " + (LobbyPlan.MAX_Z + 1)
                + " vers le sud, " + (LobbyPlan.MAX_Y + 1) + " de haut. Tout ce qui s'y trouve sera remplacé.";
    }

    public static String check(Location origin) {
        World w = origin.getWorld();
        if (w == null) {
            return "Monde introuvable.";
        }
        if (origin.getBlockY() < w.getMinHeight() || origin.getBlockY() + LobbyPlan.MAX_Y >= w.getMaxHeight()) {
            return "Pas assez de hauteur ici.";
        }
        return null;
    }

    /** Construit la salle et enregistre le point lobby dans arena.yml. */
    public static void build(JavaPlugin plugin, Arena arena, Player admin, Location origin, int police, int neutres) {
        LobbyPlan plan = LobbyPlan.create(police, neutres);
        Voxels v = plan.voxels();
        BlockData[] palette = VillaBuilder.resolve(plugin, v.palette());
        World world = origin.getWorld();
        int ox = origin.getBlockX(), oy = origin.getBlockY(), oz = origin.getBlockZ();

        BoundingBox box = new BoundingBox(ox, oy, oz, ox + v.maxX() + 1, oy + v.maxY() + 1, oz + v.maxZ() + 1);
        for (Entity e : world.getNearbyEntities(box)) {
            if (!(e instanceof Player)) {
                e.remove();
            }
        }
        for (int i = 0; i < v.volume(); i++) {
            int x = i % v.sizeX;
            int z = (i / v.sizeX) % v.sizeZ;
            int y = i / (v.sizeX * v.sizeZ);
            world.getBlockAt(ox + v.minX + x, oy + v.minY + y, oz + v.minZ + z).setBlockData(palette[v.raw(i)], false);
        }
        for (LobbyPlan.SignSpec spec : plan.signs) {
            Block block = world.getBlockAt(ox + spec.x(), oy + spec.y(), oz + spec.z());
            block.setBlockData(org.bukkit.Bukkit.createBlockData(
                    "minecraft:dark_oak_wall_sign[facing=" + spec.facing() + ",waterlogged=false]"), false);
            if (block.getState() instanceof Sign sign) {
                SignSide front = sign.getSide(Side.FRONT);
                for (int i = 0; i < 4; i++) {
                    String line = spec.lines()[i];
                    front.line(i, Msg.mm(i == 0 && !line.isEmpty()
                            ? "<b><" + spec.color() + ">" + line : "<white>" + line));
                }
                front.setGlowingText(true);
                sign.setWaxed(true);
                sign.update(true, false);
            }
        }
        double[] s = LobbyPlan.SPAWN;
        Location spawn = new Location(world, ox + s[0], oy + s[1], oz + s[2], (float) s[3], 0f);
        arena.setLobbyRoom(new Location(world, ox, oy, oz), spawn);
        Msg.send(admin, "<green>Salle d'attente construite.</green> <gray>Les joueurs y arrivent à la connexion et après chaque partie.");
        admin.teleport(spawn);
    }
}
