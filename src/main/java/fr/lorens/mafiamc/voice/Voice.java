package fr.lorens.mafiamc.voice;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chat vocal de proximité, via le plugin Simple Voice Chat (si présent sur le serveur).
 *
 * <p>Les paquets audio sont traités par Simple Voice Chat sur son propre thread : cette classe
 * prépare donc, sur le thread principal, une photo de l'état de chaque joueur (vivant, fantôme,
 * prisonnier, position) que {@link VoiceBridge} lit sans toucher à l'API Bukkit.</p>
 *
 * <p>Règles pendant une partie :</p>
 * <ul>
 *   <li>les vivants s'entendent jusqu'à {@code vocal.distance} blocs ({@code vocal.distance-coupure} pendant la coupure) ;</li>
 *   <li>les morts et les arrêtés (fantômes) ne sont entendus que des autres fantômes, partout dans la villa ;</li>
 *   <li>les prisonniers ne s'entendent qu'entre eux et n'entendent plus les vivants ;</li>
 *   <li>les groupes de Simple Voice Chat sont bloqués (pas de canal privé pour tricher).</li>
 * </ul>
 * Hors partie (salle d'attente, fin), Simple Voice Chat marche normalement.
 */
public class Voice implements Listener {

    /** Ce qu'un joueur peut dire et entendre en ce moment. */
    public enum Mode { FREE, ALIVE, GHOST, JAILED }

    /** Photo d'un joueur, lue par le thread audio. */
    public record Snapshot(Mode mode, UUID world, double x, double y, double z) {
        double distanceSquared(Snapshot o) {
            if (!world.equals(o.world)) {
                return Double.MAX_VALUE;
            }
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private final MafiaPlugin plugin;
    private final Game game;
    private final Map<UUID, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Set<UUID> jailed = ConcurrentHashMap.newKeySet();
    private final Set<UUID> warned = ConcurrentHashMap.newKeySet();
    private BukkitTask task;
    private VoiceBridge bridge;

    // Réglages et état de la partie, recopiés pour le thread audio.
    private volatile boolean enabled;
    private volatile boolean running;
    private volatile boolean blackout;
    private volatile double distance;
    private volatile double blackoutDistance;
    private volatile double whisperDistance;
    private volatile boolean ghostsHearLiving;

    public Voice(MafiaPlugin plugin, Game game) {
        this.plugin = plugin;
        this.game = game;
    }

    public void start() {
        reload();
        if (Bukkit.getPluginManager().getPlugin("voicechat") == null) {
            plugin.getLogger().info("Simple Voice Chat absent : pas de chat vocal de proximité.");
            return;
        }
        try {
            bridge = new VoiceBridge(this);
            if (!bridge.register(plugin)) {
                bridge = null;
                plugin.getLogger().warning("Simple Voice Chat est présent mais son service est introuvable : chat vocal désactivé.");
                return;
            }
        } catch (LinkageError e) {
            bridge = null;
            plugin.getLogger().warning("Version de Simple Voice Chat incompatible : chat vocal désactivé (" + e + ").");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 5L, 5L);
        plugin.getLogger().info("Chat vocal de proximité branché sur Simple Voice Chat.");
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        snapshots.clear();
        jailed.clear();
    }

    /** Relit la section vocal de config.yml. */
    public void reload() {
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("vocal");
        enabled = c == null || c.getBoolean("actif", true);
        distance = c == null ? 20 : c.getDouble("distance", 20);
        blackoutDistance = c == null ? 6 : c.getDouble("distance-coupure", 6);
        whisperDistance = c == null ? 4 : c.getDouble("distance-chuchotement", 4);
        ghostsHearLiving = c == null || c.getBoolean("morts-entendent-vivants", true);
    }

    /** Vrai si Simple Voice Chat est branché. */
    public boolean available() {
        return bridge != null;
    }

    /** Vrai si le joueur a le mod Simple Voice Chat (faux si le vocal n'est pas branché). */
    public boolean hasMod(Player p) {
        return bridge != null && bridge.hasMod(p.getUniqueId());
    }

    // ------------------------------------------------------------------
    // Prison (appelé par le système d'avertissements)
    // ------------------------------------------------------------------

    /** Met un joueur en prison : il n'entend plus que les autres prisonniers. */
    public void jail(UUID uuid) {
        jailed.add(uuid);
    }

    /** Sort un joueur de prison. */
    public void release(UUID uuid) {
        jailed.remove(uuid);
    }

    // ------------------------------------------------------------------
    // Photo de l'état, sur le thread principal
    // ------------------------------------------------------------------

    private void refresh() {
        reload();
        running = enabled && game.running();
        blackout = running && game.blackout();
        if (!running) {
            snapshots.clear();
            jailed.clear();
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location seat = game.cameras().seat(p.getUniqueId());
            Location l = seat != null ? seat : p.getLocation();
            snapshots.put(p.getUniqueId(), new Snapshot(modeOf(p), l.getWorld().getUID(), l.getX(), l.getY(), l.getZ()));
        }
        snapshots.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    private Mode modeOf(Player p) {
        GamePlayer gp = game.get(p);
        if (gp == null || !gp.isAlive()) {
            return Mode.GHOST; // mort, arrêté, ou simple spectateur de la partie
        }
        return jailed.contains(p.getUniqueId()) ? Mode.JAILED : Mode.ALIVE;
    }

    // ------------------------------------------------------------------
    // Règles, lues par le thread audio
    // ------------------------------------------------------------------

    boolean running() {
        return running;
    }

    Mode mode(UUID uuid) {
        if (!running || uuid == null) {
            return Mode.FREE;
        }
        Snapshot s = snapshots.get(uuid);
        return s == null ? Mode.FREE : s.mode();
    }

    /** Joueurs dans un mode donné (pour relayer la voix des fantômes et des prisonniers). */
    Iterable<UUID> inMode(Mode mode) {
        return snapshots.entrySet().stream()
                .filter(e -> e.getValue().mode() == mode)
                .map(Map.Entry::getKey)
                .toList();
    }

    /** Le joueur {@code listener} peut-il entendre la voix de proximité de {@code speaker} ? */
    boolean canHearProximity(UUID speaker, UUID listener, boolean whispering) {
        if (!running) {
            return true;
        }
        Snapshot from = snapshots.get(speaker);
        Snapshot to = snapshots.get(listener);
        if (from == null || to == null) {
            return true; // pas encore dans la photo : on ne bloque pas
        }
        return switch (from.mode()) {
            case FREE -> true;
            case GHOST, JAILED -> false; // relayé à part, en voix globale
            case ALIVE -> switch (to.mode()) {
                case FREE -> true;
                case JAILED -> false;
                case GHOST -> ghostsHearLiving;
                case ALIVE -> {
                    double max = blackout ? blackoutDistance : distance;
                    if (whispering) {
                        max = Math.min(max, whisperDistance);
                    }
                    yield from.distanceSquared(to) <= max * max;
                }
            };
        };
    }

    // ------------------------------------------------------------------
    // Rappel pour ceux qui n'ont pas le mod
    // ------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> remind(p), 15 * 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        warned.remove(event.getPlayer().getUniqueId());
    }

    private void remind(Player p) {
        if (!p.isOnline() || !enabled || bridge == null || hasMod(p) || !warned.add(p.getUniqueId())) {
            return;
        }
        if (!plugin.getConfig().getBoolean("vocal.rappel-sans-mod", true)) {
            return;
        }
        Msg.send(p, "<yellow>Le jeu se joue à la voix :</yellow> installe le mod <gold>Simple Voice Chat</gold> "
                + "(Fabric) pour entendre les invités autour de toi. "
                + "<click:open_url:'https://modrinth.com/plugin/simple-voice-chat'><aqua><u>Télécharger</u></aqua></click>");
    }
}
