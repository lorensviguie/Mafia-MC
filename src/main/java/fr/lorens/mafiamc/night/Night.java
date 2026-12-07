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
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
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

    /** Les luminaires de la villa, que l'on peut allumer et éteindre. */
    private final Lights lights;
    private boolean lightsOff;
    /** Luminaires allumés au moment de la coupure, à rallumer ensuite. */
    private final List<Lights.Fixture> beforeBlackout = new ArrayList<>();
    private final Map<UUID, Long> lastToggle = new HashMap<>();

    /** Lampes torches posées au sol au début de la partie. */
    private final List<Item> droppedLamps = new ArrayList<>();

    /** Lumière fictive (bloc LIGHT envoyé aux joueurs) qui suit chaque porteur de lampe torche. */
    private final Map<UUID, Location> lampLights = new HashMap<>();
    private BukkitTask lampTask;

    private final Set<UUID> darkened = new java.util.HashSet<>();

    public Night(Game game) {
        this.game = game;
        this.lights = new Lights(game.plugin());
    }

    public Lights lights() {
        return lights;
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
        lights.restoreAll();
        if (world != null) {
            scanLights();
        }
        lampTask = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::updateLamps, 2L, 2L);
        if (!active) {
            return;
        }
        previousTime = world.getTime();
        previousDaylightCycle = world.getGameRuleValue(GameRule.DO_DAYLIGHT_CYCLE);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setTime(game.cfg().getLong("nuit.heure-debut"));
        dropLamps();
    }

    public void stop() {
        if (lampTask != null) {
            lampTask.cancel();
            lampTask = null;
        }
        lightsOff = false;
        beforeBlackout.clear();
        lights.restoreAll();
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
                p.removePotionEffect(PotionEffectType.BLINDNESS);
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
        if (!active && !blackout && darkened.isEmpty()) {
            return;
        }
        if (active) {
            long start = game.cfg().getLong("nuit.heure-debut");
            long end = game.cfg().getLong("nuit.heure-fin");
            int fin = Math.max(1, game.t("deroule.fin"));
            world.setTime(start + (end - start) * Math.min(game.second(), fin) / fin);
        }
        applyVision(blackout);
    }

    /**
     * La vue, simple et lisible :
     * <ul>
     *   <li>la nuit, tout le monde voit bien jusqu'à une dizaine de blocs, puis plus rien
     *       (effet Obscurité = brouillard à ~15 blocs, plus Vision nocturne pour bien voir de près) ;</li>
     *   <li>pendant la coupure, tout le monde a l'effet Cécité, sauf le Neveu qui garde la vue de nuit ;</li>
     *   <li>dehors, la météo de la soirée change la vue (voir {@link Weather}) ;</li>
     *   <li>devant les caméras de sécurité, on voit tout le champ de la caméra.</li>
     * </ul>
     * Les effets sont infinis : ils ne clignotent pas et ne repartent pas de zéro.
     */
    private void applyVision(boolean blackout) {
        for (GamePlayer gp : game.players()) {
            applyVision(gp, blackout);
        }
    }

    /** Remet tout de suite la bonne vue à un joueur (quand il regarde une caméra ou en revient). */
    public void refresh(GamePlayer gp) {
        boolean blackout = game.blackout();
        if (active || blackout) {
            applyVision(gp, blackout);
        }
    }

    /** Enlève les effets de vue : fin de soirée, ou joueur qui se déconnecte (sinon ils lui restent). */
    public void clearVision(Player p) {
        darkened.remove(p.getUniqueId());
        p.removePotionEffect(PotionEffectType.DARKNESS);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
    }

    private void applyVision(GamePlayer gp, boolean blackout) {
        boolean nightVision = game.cfg().getBoolean("nuit.vision-nocturne", true);
        Player p = gp.player();
        if (p != null) {
            // Un admin passé à la main en spectateur ou en créatif voit tout.
            boolean alive = gp.isAlive() && (game.cameras().watching(gp.uuid())
                    || (p.getGameMode() != GameMode.SPECTATOR && p.getGameMode() != GameMode.CREATIVE));
            boolean blind = alive && blackout && gp.role() != Role.NEVEU;
            boolean fog = alive && active && !blind;
            boolean seeClose = (fog || (alive && blackout && !blind)) && nightVision;
            if (alive && !blind && game.cameras().watching(gp.uuid())) {
                // Caméras de sécurité : image infrarouge, on voit tout le champ de la caméra
                fog = false;
                seeClose = true;
            } else if (fog) {
                // Météo : seulement dehors (pleine lune = on voit loin, brouillard = seulement ce qui est éclairé)
                switch (game.weather().vision(p)) {
                    case CLEAR -> {
                        fog = false;
                        seeClose = true;
                    }
                    case DARK -> seeClose = false;
                    default -> {
                    }
                }
            }
            setEffect(p, PotionEffectType.BLINDNESS, blind);
            setEffect(p, PotionEffectType.DARKNESS, fog);
            setEffect(p, PotionEffectType.NIGHT_VISION, seeClose);
            if (blind || fog) {
                darkened.add(gp.uuid());
            } else {
                darkened.remove(gp.uuid());
            }
        }
    }

    private static void setEffect(Player p, PotionEffectType type, boolean on) {
        PotionEffect current = p.getPotionEffect(type);
        if (on && (current == null || !current.isInfinite())) {
            p.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        } else if (!on && current != null && current.isInfinite()) {
            p.removePotionEffect(type);
        }
    }

    public static boolean holdsLamp(Player p) {
        return Items.LAMPE_TORCHE.equals(Items.idOf(p.getInventory().getItemInMainHand()))
                || Items.LAMPE_TORCHE.equals(Items.idOf(p.getInventory().getItemInOffHand()));
    }

    // ------------------------------------------------------------------
    // Interrupteurs
    // ------------------------------------------------------------------

    /** Un invité allume ou éteint un luminaire. @return true si c'était un luminaire. */
    public boolean toggle(GamePlayer gp, Lights.Fixture fixture) {
        if (fixture == null) {
            return false;
        }
        Player p = gp.player();
        long now = System.currentTimeMillis();
        Long last = lastToggle.get(gp.uuid());
        if (last != null && now - last < 400) {
            return true;
        }
        lastToggle.put(gp.uuid(), now);
        if (lightsOff) {
            p.sendActionBar(fr.lorens.mafiamc.util.Msg.mm("<gray>Le courant est coupé, rien ne s'allume."));
            p.playSound(fixture.center(), org.bukkit.Sound.BLOCK_LEVER_CLICK, 0.4f, 0.5f);
            return true;
        }
        lights.toggleByHand(fixture);
        return true;
    }

    // ------------------------------------------------------------------
    // Coupure de courant
    // ------------------------------------------------------------------

    /** Appelé quand le Neveu coupe le courant. */
    public void onBlackout(GamePlayer neveu, int seconds) {
        switchLightsOff();
        secondTick();
    }

    private void switchLightsOff() {
        lightsOff = true;
        beforeBlackout.clear();
        for (Lights.Fixture f : lights.all()) {
            if (f.on()) {
                beforeBlackout.add(f);
            }
        }
        // Un dernier vacillement, puis le noir.
        lights.batch(() -> beforeBlackout.forEach(lights::turnOff));
        Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
            if (lightsOff) {
                lights.batch(() -> beforeBlackout.stream().filter(f -> game.random().nextInt(4) == 0).forEach(lights::turnOn));
            }
        }, 3L);
        Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
            if (lightsOff) {
                lights.batch(() -> beforeBlackout.forEach(lights::turnOff));
            }
        }, 7L);
        game.playAll(org.bukkit.Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.6f);
    }

    /** Le courant revient : les lumières se rallument par vagues, certaines en vacillant. */
    private void restoreLights() {
        lightsOff = false;
        List<Lights.Fixture> toRestore = new ArrayList<>(beforeBlackout);
        beforeBlackout.clear();
        game.playAll(org.bukkit.Sound.BLOCK_BEACON_ACTIVATE, 1f, 0.8f);
        Map<Long, List<Lights.Fixture>> on = new HashMap<>();
        Map<Long, List<Lights.Fixture>> off = new HashMap<>();
        for (Lights.Fixture f : toRestore) {
            long delay = game.random().nextInt(40);
            on.computeIfAbsent(delay, k -> new ArrayList<>()).add(f);
            if (game.random().nextInt(5) == 0) {
                off.computeIfAbsent(delay + 3, k -> new ArrayList<>()).add(f);
                on.computeIfAbsent(delay + 8, k -> new ArrayList<>()).add(f);
            }
        }
        schedule(off, false);
        schedule(on, true);
    }

    private void schedule(Map<Long, List<Lights.Fixture>> waves, boolean turnOn) {
        for (Map.Entry<Long, List<Lights.Fixture>> wave : waves.entrySet()) {
            Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
                if (!lightsOff && game.running()) {
                    lights.batch(() -> wave.getValue().forEach(turnOn ? lights::turnOn : lights::turnOff));
                }
            }, wave.getKey());
        }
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
        int lampLevel = game.t("nuit.lampe-lumiere");
        int nephewLevel = game.t("nuit.neveu-lumiere");
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            boolean lamp = p != null && gp.isAlive() && holdsLamp(p) && !game.cameras().watching(gp.uuid());
            // Pendant la coupure, le Neveu voit un peu mieux que les autres : une faible lumière que lui seul voit.
            boolean nephew = !lamp && p != null && gp.isAlive() && lightsOff && gp.role() == Role.NEVEU && nephewLevel > 0;
            if (!lamp && !nephew) {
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
            int level = lamp ? lampLevel : nephewLevel;
            BlockData light = Material.LIGHT.createBlockData(d -> ((Levelled) d).setLevel(Math.max(1, Math.min(15, level))));
            if (nephew) {
                p.sendBlockChange(eye, light);
            } else {
                for (Player viewer : eye.getWorld().getPlayers()) {
                    if (viewer.getLocation().distanceSquared(eye) < 64 * 64) {
                        viewer.sendBlockChange(eye, light);
                    }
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
