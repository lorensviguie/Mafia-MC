package fr.lorens.mafiamc.ambiance;

import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.Course;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.pack.Glyphs;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * L'ambiance de la soirée, avec les sons du resource pack (tous composés par tools/pack/sounds.py) :
 * <ul>
 *   <li>une musique qui change à chaque moment de la soirée (voir {@link Tracks}) : elle se tait dans les pièces
 *       qui ont leur propre ambiance, et un autre morceau commence quand on en ressort ;</li>
 *   <li>un fond sonore bien présent par lieu (salle à manger, bar, casino, hall, cuisine, cave, terrasse, feu de cheminée…) ;</li>
 *   <li>des particules discrètes (lucioles dans les vignes, fumée de cigare, vapeur en cuisine, gouttes dans la cave) ;</li>
 *   <li>la mise en scène des events : cloche du dîner, verres qui trinquent, coup de théâtre à chaque mort,
 *       courant qui saute, sirènes de la descente de police, orage qui éclate à la fin du repas, musique de révélation.</li>
 * </ul>
 * Sans le resource pack, seuls l'orage et les particules restent.
 */
public final class Ambiance {

    private static final String NS = "mafia";
    /** Toutes les combien de secondes relancer chaque ambiance : le son dure une seconde de plus et se fond dans le suivant. */
    private static final Map<String, Integer> LOOP = Map.ofEntries(
            Map.entry("ambiance.foule", 24), Map.entry("ambiance.bar", 24), Map.entry("ambiance.casino", 24),
            Map.entry("ambiance.grillons", 24), Map.entry("ambiance.terrasse", 24), Map.entry("ambiance.horloge", 20),
            Map.entry("ambiance.cuisine", 20), Map.entry("ambiance.cave", 22), Map.entry("ambiance.vent", 24),
            Map.entry("ambiance.cheminee", 20), Map.entry("ambiance.fumoir", 24), Map.entry("ambiance.bibliotheque", 20),
            Map.entry("ambiance.cuves", 20));
    /** Secondes de silence entre deux morceaux, et après être sorti d'une pièce à ambiance. */
    private static final int PAUSE = 6;
    private static final int BACK = 2;

    /** Ce qu'un joueur entend : le morceau (ou le dernier entendu), sa liste, et quand le prochain commence. */
    private static final class Listening {
        String track;
        List<String> list;
        boolean playing;
        int nextAt;
    }

    private final Game game;
    private final Random random = new Random();

    private final Map<UUID, Listening> music = new HashMap<>();
    /** Écran de révélation : plus de musique ni d'ambiance. */
    private boolean over;
    /** Par joueur : son de pièce en cours et seconde où il a commencé. */
    private final Map<UUID, String> roomSound = new HashMap<>();
    private final Map<UUID, Integer> roomSoundStart = new HashMap<>();

    private World world;
    private boolean storm;
    private boolean previousStorm;
    private boolean previousThunder;
    private int nextLightning;

    public Ambiance(Game game) {
        this.game = game;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = game.cfg().getConfigurationSection("ambiance");
        return s != null ? s : game.cfg().createSection("ambiance");
    }

    private boolean sounds() {
        return Glyphs.enabled() && cfg().getBoolean("sons", true);
    }

    // ------------------------------------------------------------------
    // Début et fin
    // ------------------------------------------------------------------

    public void start() {
        music.clear();
        over = false;
        roomSound.clear();
        roomSoundStart.clear();
        storm = false;
        Location welcome = game.arena().point("accueil");
        world = welcome == null ? null : welcome.getWorld();
        if (world != null) {
            previousStorm = world.hasStorm();
            previousThunder = world.isThundering();
            world.setStorm(false);
            world.setThundering(false);
            world.setWeatherDuration(20 * 60 * 30);
        }
    }

    public void stop() {
        for (Player p : online()) {
            p.stopSound(SoundStop.source(Sound.Source.RECORD));
            p.stopSound(SoundStop.source(Sound.Source.AMBIENT));
        }
        music.clear();
        roomSound.clear();
        roomSoundStart.clear();
        if (world != null) {
            world.setStorm(previousStorm);
            world.setThundering(previousThunder);
        }
        storm = false;
    }

    // ------------------------------------------------------------------
    // Une fois par seconde
    // ------------------------------------------------------------------

    public void secondTick() {
        int now = game.second();
        if (sounds() && !over) {
            for (Player p : online()) {
                updateMusic(p, now, updateRoomSound(p, now));
            }
        }
        if (cfg().getBoolean("particules", true) && now % 2 == 0) {
            for (GamePlayer gp : game.alive()) {
                particles(gp.player());
            }
        }
        updateStorm(now);
    }

    private List<Player> online() {
        List<Player> list = new ArrayList<>();
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p != null) {
                list.add(p);
            }
        }
        return list;
    }

    // ------------------------------------------------------------------
    // Musique
    // ------------------------------------------------------------------

    private List<String> playlist() {
        if (game.blackout()) {
            return Tracks.TENSION;
        }
        return switch (game.course()) {
            case APERITIF -> Tracks.APERITIF;
            case ENTREE -> Tracks.ENTREE;
            case PLAT -> Tracks.PLAT;
            case DESSERT -> Tracks.DESSERT;
            case DEPART -> Tracks.TENSION;
        };
    }

    /** @param silent le joueur est dans une pièce qui a sa propre ambiance */
    private void updateMusic(Player p, int now, boolean silent) {
        Listening l = music.computeIfAbsent(p.getUniqueId(), k -> new Listening());
        List<String> list = playlist();
        if (silent || l.list != null && l.list != list) {
            if (l.playing) {
                p.stopSound(SoundStop.named(Key.key(NS, l.track)));
                l.playing = false;
            }
            l.list = list;
            l.nextAt = now + (silent ? BACK : 0);
            if (silent) {
                return;
            }
        }
        if (now < l.nextAt) {
            return;
        }
        if (l.playing) {
            l.playing = false; // le morceau vient de finir : un peu de silence avant le suivant
            l.nextAt = now + PAUSE;
            return;
        }
        l.list = list;
        l.track = Tracks.next(list, l.track, random);
        l.playing = true;
        l.nextAt = now + Tracks.length(l.track);
        p.stopSound(SoundStop.source(Sound.Source.MUSIC)); // coupe la musique de Minecraft
        p.playSound(sound(l.track, Sound.Source.RECORD, (float) cfg().getDouble("volume-musique", 0.5)), Sound.Emitter.self());
    }

    // ------------------------------------------------------------------
    // Fond sonore des pièces
    // ------------------------------------------------------------------

    private static String roomAmbience(Room room) {
        return switch (room) {
            case SALLE_A_MANGER -> "ambiance.foule";
            case BAR -> "ambiance.bar";
            case HALL -> "ambiance.horloge";
            case CUISINE -> "ambiance.cuisine";
            case CAVE -> "ambiance.cave";
            case TERRASSE -> "ambiance.terrasse";
            case VIGNOBLE -> "ambiance.vent";
            case SALON, BUREAU -> "ambiance.cheminee";
            case FUMOIR -> "ambiance.fumoir";
            case BIBLIOTHEQUE -> "ambiance.bibliotheque";
            case PRODUCTION -> "ambiance.cuves";
            default -> null;
        };
    }

    /** Le casino : 14 blocs sur 14 autour de la roulette. */
    private static boolean inCasino(Location here, Location roulette) {
        return Math.abs(here.getY() - roulette.getY()) < 5 && Math.abs(here.getX() - roulette.getX()) < 7 && Math.abs(here.getZ() - roulette.getZ()) < 7;
    }

    /** @return true si le joueur est dans une pièce qui a sa propre ambiance */
    private boolean updateRoomSound(Player p, int now) {
        Location here = p.getLocation();
        Room room = game.arena().roomAt(here);
        Location roulette = game.arena().point("casino-roulette");
        String wanted = room != null ? roomAmbience(room)
                : roulette != null && inCasino(here, roulette) ? "ambiance.casino" : null;
        boolean silent = wanted != null && !game.blackout();
        double volume = cfg().getDouble("volume-pieces", 1.0);
        if (wanted == null && room == null && here.getBlock().getLightFromSky() >= 12) {
            wanted = "ambiance.grillons"; // dehors, entre deux pièces : la nuit et ses grillons, sous la musique
            volume *= 0.4;
        }
        UUID id = p.getUniqueId();
        String current = roomSound.get(id);
        if (current != null && !current.equals(wanted)) {
            p.stopSound(SoundStop.named(Key.key(NS, current)));
            roomSound.remove(id);
            current = null;
        }
        if (wanted != null && (current == null || now - roomSoundStart.getOrDefault(id, 0) >= LOOP.getOrDefault(wanted, 20))) {
            roomSound.put(id, wanted);
            roomSoundStart.put(id, now);
            p.playSound(sound(wanted, Sound.Source.AMBIENT, (float) volume), Sound.Emitter.self());
        }
        return silent;
    }

    // ------------------------------------------------------------------
    // Particules
    // ------------------------------------------------------------------

    private void particles(Player p) {
        if (p == null) {
            return;
        }
        Location here = p.getLocation();
        Room room = game.arena().roomAt(here);
        if (room == null || room == Room.TERRASSE || room == Room.VIGNOBLE) {
            if (here.getBlock().getLightFromSky() >= 12 && game.night().active()) {
                // Lucioles
                for (int i = 0; i < 4; i++) {
                    Location at = here.clone().add(random.nextGaussian() * 6, 0.5 + random.nextDouble() * 2.5, random.nextGaussian() * 6);
                    p.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0,
                            new Particle.DustOptions(Color.fromRGB(210, 255, 90), 0.7f));
                }
            }
            return;
        }
        Cuboid c = game.arena().cuboid(room);
        if (c == null) {
            return;
        }
        Location at = new Location(here.getWorld(), c.minX() + random.nextDouble() * (c.maxX() - c.minX() + 1),
                c.minY() + 1, c.minZ() + random.nextDouble() * (c.maxZ() - c.minZ() + 1));
        switch (room) {
            case FUMOIR, SALON, BAR -> p.spawnParticle(Particle.SMOKE, at.add(0, 1.6, 0), 3, 0.15, 0.05, 0.15, 0.003);
            case CUISINE -> p.spawnParticle(Particle.WHITE_SMOKE, at.add(0, 1.4, 0), 2, 0.2, 0.1, 0.2, 0.01);
            case CAVE -> p.spawnParticle(Particle.DRIPPING_WATER, at.add(0, Math.min(4.5, c.maxY() - c.minY() - 0.5), 0), 1);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------
    // Orage de fin de soirée
    // ------------------------------------------------------------------

    private void updateStorm(int now) {
        if (world == null || !cfg().getBoolean("orage", true) || game.weather().active()) {
            return; // avec la météo aléatoire, c'est elle qui décide de l'orage
        }
        int startAt = game.t("deroule.service-dessert");
        if (!storm && now >= startAt) {
            storm = true;
            world.setStorm(true);
            world.setThundering(true);
            world.setWeatherDuration(20 * 60 * 30);
            world.setThunderDuration(20 * 60 * 30);
            game.broadcast("<dark_gray>Un orage éclate au-dessus des Andes…");
            nextLightning = now + 3;
        }
        if (storm && now >= nextLightning) {
            nextLightning = now + 12 + random.nextInt(18);
            Location center = game.arena().point("accueil");
            if (center != null) {
                double angle = random.nextDouble() * Math.PI * 2;
                double dist = 70 + random.nextDouble() * 60;
                Location strike = center.clone().add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
                strike.setY(world.getHighestBlockYAt(strike) + 1);
                world.strikeLightningEffect(strike); // éclair sans dégâts ni feu
            }
        }
    }

    // ------------------------------------------------------------------
    // Mise en scène des events
    // ------------------------------------------------------------------

    private Sound sound(String key, Sound.Source source, float volume) {
        return Sound.sound(Key.key(NS, key), source, volume, 1f);
    }

    private void playAll(String key, float volume) {
        if (!sounds()) {
            return;
        }
        for (Player p : online()) {
            p.playSound(sound(key, Sound.Source.MASTER, volume), Sound.Emitter.self());
        }
    }

    /** Un event obligatoire commence : la cloche du dîner. Renvoie false sans le pack (garder le son vanilla). */
    public boolean gathering() {
        if (!sounds()) {
            return false;
        }
        playAll("event.cloche", 0.9f);
        return true;
    }

    /** On trinque : verres qui s'entrechoquent et étincelles au-dessus des invités. */
    public void toast() {
        playAll("event.toast", 0.9f);
        if (!cfg().getBoolean("particules", true)) {
            return;
        }
        for (GamePlayer gp : game.alive()) {
            Player p = gp.player();
            p.getWorld().spawnParticle(Particle.WAX_ON, p.getLocation().add(0, 2.2, 0), 6, 0.3, 0.2, 0.3, 0.5);
        }
    }

    /** Une mort : coup de théâtre (pour tous si les morts sont annoncées, sinon pour la victime) et éclaboussure. */
    public void death(Player victim, boolean announced, boolean blood) {
        if (sounds()) {
            if (announced) {
                playAll("event.mort", 1f);
            } else if (victim != null) {
                victim.playSound(sound("event.mort", Sound.Source.MASTER, 1f), Sound.Emitter.self());
            }
        }
        if (victim != null && blood && cfg().getBoolean("particules", true)) {
            victim.getWorld().spawnParticle(Particle.BLOCK, victim.getLocation().add(0, 1, 0), 40, 0.3, 0.5, 0.3, 0.1,
                    Material.REDSTONE_BLOCK.createBlockData());
        }
    }

    public void blackoutStart() {
        playAll("event.coupure", 1f);
        if (world != null) {
            for (Player p : online()) {
                p.spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 2.5, 0), 12, 1.5, 0.5, 1.5, 0.2);
            }
        }
    }

    public void blackoutEnd() {
        playAll("event.lumiere", 0.8f);
    }

    public void policeRaid() {
        playAll("event.sirenes", 1f);
    }

    /** Écran de révélation : on coupe tout et on joue le final. */
    public void revelation() {
        if (!sounds()) {
            return;
        }
        for (Player p : online()) {
            p.stopSound(SoundStop.source(Sound.Source.RECORD));
            p.stopSound(SoundStop.source(Sound.Source.AMBIENT));
        }
        over = true;
        music.clear();
        playAll("musique.revelation", 1f);
    }

    /** Pour un joueur qui se reconnecte en cours de partie : la musique et l'ambiance repartent. */
    public void rejoin(Player p) {
        roomSound.remove(p.getUniqueId());
        roomSoundStart.remove(p.getUniqueId());
        music.remove(p.getUniqueId());
    }
}
