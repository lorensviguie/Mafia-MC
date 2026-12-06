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
 *   <li>une musique par moment du repas (lounge jazz à l'apéritif, valse sicilienne au dîner,
 *       battements de cœur au départ et pendant la coupure de courant) ;</li>
 *   <li>un fond sonore par pièce (brouhaha des invités, pendule du hall, friture en cuisine, gouttes dans la cave,
 *       grillons et vent dehors, feu dans le fumoir) ;</li>
 *   <li>des particules discrètes (lucioles dans les vignes, fumée de cigare, vapeur en cuisine, gouttes dans la cave) ;</li>
 *   <li>la mise en scène des events : cloche du dîner, verres qui trinquent, coup de théâtre à chaque mort,
 *       courant qui saute, sirènes de la descente de police, orage qui éclate à la fin du repas, musique de révélation.</li>
 * </ul>
 * Sans le resource pack, seuls l'orage et les particules restent.
 */
public final class Ambiance {

    private static final String NS = "mafia";
    /** Durée de chaque boucle, en secondes (voir tools/pack/sounds.py). */
    private static final Map<String, Integer> LENGTH = Map.of(
            "musique.aperitif", 38, "musique.diner", 51, "musique.tension", 45,
            "ambiance.foule", 14, "ambiance.grillons", 12, "ambiance.horloge", 8, "ambiance.cuisine", 10,
            "ambiance.cave", 12, "ambiance.vent", 14, "ambiance.cheminee", 10);

    private final Game game;
    private final Random random = new Random();

    private String music;
    private int musicStart;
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
        music = null;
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
        music = null;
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
        if (sounds()) {
            updateMusic(now);
            for (GamePlayer gp : game.players()) {
                Player p = gp.player();
                if (p != null) {
                    updateRoomSound(p, now);
                }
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

    private String wantedMusic() {
        if (game.blackout() || game.course() == Course.DEPART) {
            return "musique.tension";
        }
        return switch (game.course()) {
            case ENTREE, PLAT -> "musique.diner";
            default -> "musique.aperitif";
        };
    }

    private void updateMusic(int now) {
        String wanted = wantedMusic();
        boolean loop = music != null && now - musicStart >= LENGTH.getOrDefault(music, 40);
        if (wanted.equals(music) && !loop) {
            return;
        }
        music = wanted;
        musicStart = now;
        float volume = (float) cfg().getDouble("volume-musique", 0.5);
        for (Player p : online()) {
            p.stopSound(SoundStop.source(Sound.Source.RECORD));
            p.stopSound(SoundStop.source(Sound.Source.MUSIC)); // coupe la musique de Minecraft
            p.playSound(sound(wanted, Sound.Source.RECORD, volume), Sound.Emitter.self());
        }
    }

    // ------------------------------------------------------------------
    // Fond sonore des pièces
    // ------------------------------------------------------------------

    private static String roomAmbience(Room room) {
        if (room == null) {
            return null;
        }
        return switch (room) {
            case SALON, SALLE_A_MANGER, BAR -> "ambiance.foule";
            case HALL -> "ambiance.horloge";
            case CUISINE -> "ambiance.cuisine";
            case CAVE -> "ambiance.cave";
            case TERRASSE -> "ambiance.grillons";
            case VIGNOBLE -> "ambiance.vent";
            case FUMOIR, BIBLIOTHEQUE, BUREAU -> "ambiance.cheminee";
            default -> null;
        };
    }

    private void updateRoomSound(Player p, int now) {
        Location here = p.getLocation();
        Room room = game.arena().roomAt(here);
        String wanted = roomAmbience(room);
        Location source;
        if (wanted == null && room == null && here.getBlock().getLightFromSky() >= 12) {
            wanted = "ambiance.grillons"; // dehors, entre deux pièces : la nuit et ses grillons
            source = here;
        } else {
            Cuboid c = room == null ? null : game.arena().cuboid(room);
            source = c == null ? here : c.floorCenter(here.getWorld()).add(0, 1.5, 0);
        }
        UUID id = p.getUniqueId();
        String current = roomSound.get(id);
        if (current != null && !current.equals(wanted)) {
            p.stopSound(SoundStop.named(Key.key(NS, current)));
            roomSound.remove(id);
            current = null;
        }
        if (wanted == null) {
            return;
        }
        if (current == null || now - roomSoundStart.getOrDefault(id, 0) >= LENGTH.getOrDefault(wanted, 10)) {
            roomSound.put(id, wanted);
            roomSoundStart.put(id, now);
            float volume = (float) cfg().getDouble("volume-ambiance", 0.6);
            p.playSound(sound(wanted, Sound.Source.AMBIENT, volume), source.getX(), source.getY(), source.getZ());
        }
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
        music = "fin";
        musicStart = Integer.MAX_VALUE / 2;
        playAll("musique.revelation", 1f);
    }

    /** Pour un joueur qui se reconnecte en cours de partie : la musique reprend au prochain tour de boucle. */
    public void rejoin(Player p) {
        roomSound.remove(p.getUniqueId());
        roomSoundStart.remove(p.getUniqueId());
        if (music != null && sounds() && LENGTH.containsKey(music)) {
            p.playSound(sound(music, Sound.Source.RECORD, (float) cfg().getDouble("volume-musique", 0.5)), Sound.Emitter.self());
        }
    }
}
