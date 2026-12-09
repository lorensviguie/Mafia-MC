package fr.lorens.mafiamc.night;

import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Random;

/**
 * Météo de la soirée, tirée au hasard au début de chaque partie. Elle ne change la vue que dehors
 * (sous le ciel), par-dessus la nuit simplifiée :
 * <ul>
 *   <li><b>orage</b> : pluie et tonnerre ; dehors, chaque éclair enlève l'Obscurité
 *       un court instant si {@code meteo.enleve-obscurite} ;</li>
 *   <li><b>brouillard</b> : dehors, plus de vision nocturne : on ne voit que ce qui est éclairé, dans la brume ;</li>
 *   <li><b>pleine lune</b> : belle lune ; dehors, plus d'Obscurité si {@code meteo.enleve-obscurite}.</li>
 * </ul>
 * Dans la villa et les bâtiments, rien ne change.
 */
public class Weather {

    public enum Kind {
        ORAGE("orage", "Orage", "<dark_aqua>Un orage gronde sur les Andes.</dark_aqua> <gray>Les éclairs tombent au loin."),
        BROUILLARD("brouillard", "Brouillard", "<gray>Un épais brouillard monte des vignes.</gray> <dark_gray>Dehors, on ne voit que ce qui est éclairé."),
        PLEINE_LUNE("pleine-lune", "Pleine lune", "<white>C'est la pleine lune.</white> <gray>Elle éclaire tout le domaine.");

        private final String key;
        private final String label;
        private final String announce;

        Kind(String key, String label, String announce) {
            this.key = key;
            this.label = label;
            this.announce = announce;
        }

        public String key() { return key; }
        public String label() { return label; }

        public static Kind fromKey(String key) {
            String k = key == null ? "" : key.toLowerCase(Locale.ROOT).trim();
            for (Kind kind : values()) {
                if (kind.key.equals(k)) {
                    return kind;
                }
            }
            return null;
        }
    }

    /** Ce que la météo fait à la vue d'un joueur à un instant donné. */
    public enum Vision {
        /** La nuit habituelle (Obscurité + vision nocturne). */
        NORMAL,
        /** On voit loin : pas d'Obscurité. */
        CLEAR,
        /** On ne voit que ce qui est éclairé : Obscurité sans vision nocturne. */
        DARK
    }

    private final Game game;
    private final Random random = new Random();
    private Kind kind;
    private World world;
    private int flashUntil;
    private int nextFlash;

    public Weather(Game game) {
        this.game = game;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = game.cfg().getConfigurationSection("meteo");
        return s != null ? s : game.cfg().createSection("meteo");
    }

    /** La météo de la partie en cours, ou null si la météo est désactivée. */
    public Kind kind() {
        return kind;
    }

    public boolean active() {
        return kind != null;
    }

    // ------------------------------------------------------------------
    // Début et fin
    // ------------------------------------------------------------------

    public void start() {
        kind = null;
        flashUntil = 0;
        places.clear();
        Location welcome = game.arena().point("accueil");
        world = welcome == null ? null : welcome.getWorld();
        if (world == null || !cfg().getBoolean("active", true)) {
            return;
        }
        kind = Kind.fromKey(cfg().getString("forcee", ""));
        if (kind == null) {
            kind = pick();
        }
        if (kind == null) {
            return;
        }
        // Phase de la lune : pleine lune (jour 0 du cycle de 8) ou nouvelle lune (jour 4)
        long day = world.getFullTime() / 24000L;
        long target = day - Math.floorMod(day, 8) + 8 + (kind == Kind.PLEINE_LUNE ? 0 : 4);
        world.setFullTime(target * 24000L + world.getTime());
        boolean storm = kind == Kind.ORAGE;
        world.setStorm(storm);
        world.setThundering(storm);
        world.setWeatherDuration(20 * 60 * 30);
        if (storm) {
            world.setThunderDuration(20 * 60 * 30);
        }
        nextFlash = 10 + random.nextInt(10);
        game.broadcast("<gray>Météo de la soirée : <white>" + kind.label() + "</white>. " + kind.announce);
        game.log().add(0, "Météo de la soirée : " + kind.label().toLowerCase(Locale.ROOT) + ".");
    }

    /** Tirage pondéré selon meteo.chances. */
    private Kind pick() {
        double total = 0;
        double[] weights = new double[Kind.values().length];
        for (Kind k : Kind.values()) {
            weights[k.ordinal()] = Math.max(0, cfg().getDouble("chances." + k.key(), 1));
            total += weights[k.ordinal()];
        }
        if (total <= 0) {
            return null;
        }
        double r = random.nextDouble() * total;
        for (Kind k : Kind.values()) {
            r -= weights[k.ordinal()];
            if (r < 0) {
                return k;
            }
        }
        return Kind.ORAGE;
    }

    /** Le temps d'origine du monde est remis par l'ambiance (pluie) et la nuit (heure). */
    public void stop() {
        kind = null;
        world = null;
        flashUntil = 0;
    }

    // ------------------------------------------------------------------
    // Une fois par seconde
    // ------------------------------------------------------------------

    public void secondTick() {
        if (kind == null || world == null) {
            return;
        }
        int now = game.second();
        if (kind == Kind.ORAGE && now >= nextFlash) {
            int min = Math.max(3, cfg().getInt("orage.eclair-min", 15));
            int max = Math.max(min, cfg().getInt("orage.eclair-max", 35));
            nextFlash = now + min + random.nextInt(max - min + 1);
            flashUntil = now + Math.max(1, cfg().getInt("orage.flash", 2));
            strike();
        }
        if (kind == Kind.BROUILLARD && cfg().getBoolean("brouillard.particules", true)) {
            for (GamePlayer gp : game.alive()) {
                Player p = gp.player();
                if (p != null && outside(p)) {
                    p.spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1.2, 0), 14, 6, 1.5, 6, 0.004);
                }
            }
        }
    }

    /** Un éclair (sans dégâts ni feu) tombe au loin sur le domaine. */
    private void strike() {
        Location center = game.arena().point("accueil");
        if (center == null) {
            return;
        }
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = 50 + random.nextDouble() * 70;
        Location at = center.clone().add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
        at.setY(world.getHighestBlockYAt(at) + 1);
        world.strikeLightningEffect(at);
        for (GamePlayer gp : game.alive()) {
            Player p = gp.player();
            if (p != null && outside(p)) {
                p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 0.9f + random.nextFloat() * 0.2f);
            }
        }
    }

    /** Vrai si le joueur est sous le ciel (rien au-dessus de sa tête). */
    public static boolean outside(Player p) {
        Location at = p.getLocation();
        // Les feuilles ne comptent pas : sinon la vue clignote en marchant sous les arbres et dans les vignes.
        // Les colonnes voisines comptent aussi, sinon on passe « à l'intérieur » en frôlant un piquet de vigne.
        // Hauteur exacte des pieds : sur un chemin ou une dalle, ils sont dans le bloc du sol.
        for (int[] d : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int top = at.getWorld().getHighestBlockYAt(at.getBlockX() + d[0], at.getBlockZ() + d[1], org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (at.getY() > top + 0.4) {
                return true;
            }
        }
        return false;
    }

    /** Comme {@link #outside}, mais il faut 3 s de suite du même avis pour changer : la vue ne clignote pas. */
    private boolean steadyOutside(Player p) {
        boolean now = outside(p);
        int second = game.second();
        Place place = places.get(p.getUniqueId());
        if (place == null) {
            places.put(p.getUniqueId(), new Place(now, second));
            return now;
        }
        if (now == place.outside()) {
            places.put(p.getUniqueId(), new Place(now, second));
        } else if (second - place.since() >= 3) {
            places.put(p.getUniqueId(), new Place(now, second));
            return now;
        }
        return place.outside();
    }

    /** Dehors ou dedans, et la dernière seconde où c'était vrai. */
    private record Place(boolean outside, int since) {
    }

    private final java.util.Map<java.util.UUID, Place> places = new java.util.HashMap<>();

    /** Ce que la météo fait à la vue de ce joueur (appelé par la nuit chaque seconde). */
    public Vision vision(Player p) {
        if (kind == null || p == null || !steadyOutside(p)) {
            return Vision.NORMAL;
        }
        // Par défaut, l'Obscurité reste toute la soirée : ni la lune ni les éclairs ne l'enlèvent.
        if (kind != Kind.BROUILLARD && !cfg().getBoolean("enleve-obscurite", false)) {
            return Vision.NORMAL;
        }
        return switch (kind) {
            case PLEINE_LUNE -> Vision.CLEAR;
            case BROUILLARD -> Vision.DARK;
            case ORAGE -> game.second() < flashUntil ? Vision.CLEAR : Vision.NORMAL;
        };
    }
}
