package fr.lorens.mafiamc.night;

import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * La nuit tombe sur la soirée :
 * l'heure avance du coucher du soleil à minuit, dehors on ne voit rien sans lumière,
 * des lampes torches sont cachées dans la villa, et la coupure du Neveu éteint tous les luminaires.
 */
public class Night {

    private final Game game;
    private World world;
    private Boolean previousDaylightCycle;
    private long previousTime;
    private boolean active;

    /** Les luminaires de la villa (blocs qui éclairent). */
    private final List<Block> lights = new ArrayList<>();
    private boolean lightsOff;

    /** Lampes torches posées au sol au début de la partie. */
    private final List<Item> droppedLamps = new ArrayList<>();

    /** Lumière fictive (bloc LIGHT envoyé aux joueurs) qui suit chaque porteur de lampe torche. */
    private final Map<UUID, Location> lampLights = new HashMap<>();
    private BukkitTask lampTask;

    private final Set<UUID> darkened = new java.util.HashSet<>();

    public Night(Game game) {
        this.game = game;
    }

    public boolean active() {
        return active;
    }

    // ------------------------------------------------------------------
    // Début et fin
    // ------------------------------------------------------------------

    public void start() {
        active = game.cfg().getBoolean("nuit.active");
        Location welcome = game.arena().point("accueil");
        world = welcome == null ? null : welcome.getWorld();
        if (world == null) {
            active = false;
        }
        lights.clear();
        if (world != null) {
            scanLights();
        }
        if (!active) {
            return;
        }
        previousTime = world.getTime();
        previousDaylightCycle = world.getGameRuleValue(GameRule.DO_DAYLIGHT_CYCLE);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setTime(game.cfg().getLong("nuit.heure-debut"));
        dropLamps();
        lampTask = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::updateLamps, 2L, 2L);
    }

    public void stop() {
        if (lampTask != null) {
            lampTask.cancel();
            lampTask = null;
        }
        if (lightsOff) {
            restoreLights();
        }
        for (UUID uuid : new ArrayList<>(lampLights.keySet())) {
            clearLampLight(uuid);
        }
        for (Item item : droppedLamps) {
            item.remove();
        }
        droppedLamps.clear();
        for (UUID uuid : darkened) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.removePotionEffect(PotionEffectType.DARKNESS);
                p.removePotionEffect(PotionEffectType.NIGHT_VISION);
            }
        }
        darkened.clear();
        if (world != null && previousDaylightCycle != null) {
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, previousDaylightCycle);
            world.setTime(previousTime);
        }
        previousDaylightCycle = null;
        active = false;
    }

    // ------------------------------------------------------------------
    // Une fois par seconde
    // ------------------------------------------------------------------

    public void secondTick() {
        boolean blackout = game.blackout();
        if (blackout && !lightsOff) {
            switchLightsOff();
        } else if (!blackout && lightsOff) {
            restoreLights();
        }
        if (!active && !blackout) {
            return;
        }
        if (active) {
            long start = game.cfg().getLong("nuit.heure-debut");
            long end = game.cfg().getLong("nuit.heure-fin");
            int fin = Math.max(1, game.t("deroule.fin"));
            world.setTime(start + (end - start) * Math.min(game.second(), fin) / fin);
        }
        for (GamePlayer gp : game.alive()) {
            Player p = gp.player();
            boolean dark;
            if (blackout) {
                dark = gp.role() != Role.NEVEU && !holdsLamp(p);
            } else {
                dark = isOutside(p) && !holdsLamp(p)
                        && p.getLocation().getBlock().getLightFromBlocks() < game.t("nuit.seuil-lumiere");
            }
            if (dark) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, false, false, false));
                darkened.add(gp.uuid());
            } else if (darkened.remove(gp.uuid())) {
                p.removePotionEffect(PotionEffectType.DARKNESS);
            }
        }
    }

    private boolean isOutside(Player p) {
        Location loc = p.getLocation();
        Room room = game.arena().roomAt(loc);
        if (room != null) {
            return game.cfg().getStringList("nuit.pieces-exterieures").contains(room.key());
        }
        if (game.arena().passageAt(loc) != null) {
            return false;
        }
        return loc.getBlock().getLightFromSky() >= 12;
    }

    public static boolean holdsLamp(Player p) {
        return Items.LAMPE_TORCHE.equals(Items.idOf(p.getInventory().getItemInMainHand()))
                || Items.LAMPE_TORCHE.equals(Items.idOf(p.getInventory().getItemInOffHand()));
    }

    // ------------------------------------------------------------------
    // Coupure de courant
    // ------------------------------------------------------------------

    /** Le Neveu voit dans le noir pendant la coupure. */
    public void onBlackout(GamePlayer neveu, int seconds) {
        Player p = neveu.player();
        if (p != null) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, seconds * 20, 0, false, false, false));
            darkened.add(neveu.uuid());
        }
        switchLightsOff();
        secondTick();
    }

    private void switchLightsOff() {
        lightsOff = true;
        List<BlockState> off = new ArrayList<>();
        for (Block block : lights) {
            BlockState state = block.getState();
            state.setBlockData(offVersion(block.getBlockData()));
            off.add(state);
        }
        sendToAll(off);
    }

    private void restoreLights() {
        lightsOff = false;
        List<BlockState> on = new ArrayList<>();
        for (Block block : lights) {
            on.add(block.getState());
        }
        sendToAll(on);
    }

    private void sendToAll(List<BlockState> states) {
        if (states.isEmpty()) {
            return;
        }
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p != null && p.getWorld().equals(world)) {
                p.sendBlockChanges(states);
            }
        }
    }

    /** Ce que les joueurs voient à la place d'un luminaire pendant la coupure. */
    private static BlockData offVersion(BlockData data) {
        if (data instanceof Lightable lightable) {
            BlockData copy = data.clone();
            ((Lightable) copy).setLit(false);
            return lightable.isLit() ? copy : data;
        }
        Material m = data.getMaterial();
        if (m.isOccluding()) {
            return Material.REDSTONE_LAMP.createBlockData(); // bloc plein : lampe éteinte
        }
        return Material.AIR.createBlockData(); // lanterne, torche, bloc de lumière : disparaît
    }

    /** Repère tous les blocs lumineux autour de la villa. */
    private void scanLights() {
        Set<Material> types = EnumSet.noneOf(Material.class);
        for (String name : game.cfg().getStringList("nuit.blocs-lumineux")) {
            Material m = Material.matchMaterial(name.toUpperCase(Locale.ROOT));
            if (m != null) {
                types.add(m);
            }
        }
        int[] box = playArea();
        if (box == null || types.isEmpty()) {
            return;
        }
        int margin = game.t("nuit.marge-scan");
        int minX = box[0] - margin, minY = Math.max(world.getMinHeight(), box[1] - margin), minZ = box[2] - margin;
        int maxX = box[3] + margin, maxY = Math.min(world.getMaxHeight() - 1, box[4] + margin), maxZ = box[5] + margin;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                ChunkSnapshot snap = world.getChunkAt(cx, cz).getChunkSnapshot();
                for (int x = 0; x < 16; x++) {
                    int wx = (cx << 4) + x;
                    if (wx < minX || wx > maxX) {
                        continue;
                    }
                    for (int z = 0; z < 16; z++) {
                        int wz = (cz << 4) + z;
                        if (wz < minZ || wz > maxZ) {
                            continue;
                        }
                        for (int y = minY; y <= maxY; y++) {
                            Material type = snap.getBlockType(x, y, z);
                            if (!types.contains(type)) {
                                continue;
                            }
                            BlockData data = snap.getBlockData(x, y, z);
                            if (data instanceof Lightable l && !l.isLit()) {
                                continue;
                            }
                            if (data instanceof Levelled lv && type == Material.LIGHT && lv.getLevel() == 0) {
                                continue;
                            }
                            lights.add(world.getBlockAt(wx, y, wz));
                        }
                    }
                }
            }
        }
        game.plugin().getLogger().info(lights.size() + " luminaires trouvés autour de la villa.");
    }

    /** minX, minY, minZ, maxX, maxY, maxZ de toutes les zones et points réglés. */
    private int[] playArea() {
        int[] box = null;
        for (Room room : Room.values()) {
            Cuboid c = game.arena().cuboid(room);
            if (c != null && c.world().equals(world.getName())) {
                box = grow(box, c.minX(), c.minY(), c.minZ());
                box = grow(box, c.maxX(), c.maxY(), c.maxZ());
            }
        }
        for (Passage p : game.arena().passages().values()) {
            Cuboid c = p.region();
            if (c != null && c.world().equals(world.getName())) {
                box = grow(box, c.minX(), c.minY(), c.minZ());
                box = grow(box, c.maxX(), c.maxY(), c.maxZ());
            }
        }
        for (Location l : game.arena().lampSpots()) {
            if (world.equals(l.getWorld())) {
                box = grow(box, l.getBlockX(), l.getBlockY(), l.getBlockZ());
            }
        }
        return box;
    }

    private static int[] grow(int[] box, int x, int y, int z) {
        if (box == null) {
            return new int[]{x, y, z, x, y, z};
        }
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
        return box;
    }

    // ------------------------------------------------------------------
    // Lampes torches
    // ------------------------------------------------------------------

    private void dropLamps() {
        List<Location> spots = new ArrayList<>(game.arena().lampSpots());
        Collections.shuffle(spots, game.random());
        int count = Math.min(spots.size(), game.t("nuit.lampes-torches"));
        for (int i = 0; i < count; i++) {
            Location at = spots.get(i).toBlockLocation().add(0.5, 0.2, 0.5);
            if (at.getWorld() == null) {
                continue;
            }
            Item item = at.getWorld().dropItem(at, Items.create(Items.LAMPE_TORCHE), it -> {
                it.setVelocity(new org.bukkit.util.Vector());
                it.setUnlimitedLifetime(true);
                it.setPersistent(false);
                it.setCanMobPickup(false);
            });
            droppedLamps.add(item);
        }
    }

    /** Donne une lampe torche (Veilleur de nuit). */
    public static ItemStack lamp() {
        return Items.create(Items.LAMPE_TORCHE);
    }

    /** Toutes les 2 ticks : la lumière suit les porteurs de lampe. */
    private void updateLamps() {
        if (!game.running()) {
            return;
        }
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p == null || !gp.isAlive() || !holdsLamp(p)) {
                clearLampLight(gp.uuid());
                continue;
            }
            Location eye = p.getEyeLocation().getBlock().getLocation();
            Location previous = lampLights.get(gp.uuid());
            if (eye.equals(previous)) {
                continue;
            }
            clearLampLight(gp.uuid());
            Block block = eye.getBlock();
            if (!block.getType().isAir()) {
                continue;
            }
            BlockData light = Material.LIGHT.createBlockData(d -> ((Levelled) d).setLevel(14));
            for (Player viewer : eye.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(eye) < 64 * 64) {
                    viewer.sendBlockChange(eye, light);
                }
            }
            lampLights.put(gp.uuid(), eye);
        }
    }

    private void clearLampLight(UUID uuid) {
        Location old = lampLights.remove(uuid);
        if (old == null || old.getWorld() == null) {
            return;
        }
        BlockData real = old.getBlock().getBlockData();
        for (Player viewer : old.getWorld().getPlayers()) {
            viewer.sendBlockChange(old, real);
        }
    }
}
