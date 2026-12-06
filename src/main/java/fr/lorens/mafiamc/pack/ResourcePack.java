package fr.lorens.mafiamc.pack;

import com.sun.net.httpserver.HttpServer;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Le resource pack du jeu (décor, cadavres, icônes, menus).
 * Il est rangé dans le jar (mafia-pack.zip, fabriqué par Gradle depuis src/main/pack),
 * servi par un petit serveur HTTP intégré au plugin, et envoyé à chaque joueur qui se connecte.
 * Les joueurs n'ont rien à installer : Minecraft le télécharge et l'applique tout seul.
 */
public final class ResourcePack implements Listener {

    private static final String ZIP = "mafia-pack.zip";

    private final JavaPlugin plugin;
    private byte[] zip;
    private byte[] sha1;
    private String hash;
    private UUID packId;
    private HttpServer server;

    public ResourcePack(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("resource-pack");
        return s != null ? s : plugin.getConfig().createSection("resource-pack");
    }

    public void start() {
        if (!cfg().getBoolean("actif", true)) {
            plugin.getLogger().info("Resource pack désactivé (resource-pack.actif = false).");
            return;
        }
        try (InputStream in = plugin.getResource(ZIP)) {
            if (in == null) {
                plugin.getLogger().warning("Resource pack introuvable dans le jar (" + ZIP + ").");
                return;
            }
            zip = in.readAllBytes();
            sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
            hash = HexFormat.of().formatHex(sha1);
            packId = UUID.nameUUIDFromBytes(("mafia-mc:" + hash).getBytes());
        } catch (IOException | NoSuchAlgorithmException e) {
            plugin.getLogger().warning("Impossible de lire le resource pack : " + e.getMessage());
            return;
        }
        if (cfg().getString("url-publique", "").isBlank()) {
            int port = cfg().getInt("port", 8165);
            try {
                server = HttpServer.create(new InetSocketAddress(port), 0);
                server.createContext("/", exchange -> {
                    try {
                        if (!exchange.getRequestURI().getPath().endsWith(".zip")) {
                            exchange.sendResponseHeaders(404, -1);
                            return;
                        }
                        exchange.getResponseHeaders().add("Content-Type", "application/zip");
                        exchange.sendResponseHeaders(200, zip.length);
                        try (OutputStream out = exchange.getResponseBody()) {
                            out.write(zip);
                        }
                    } finally {
                        exchange.close();
                    }
                });
                server.setExecutor(Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "mafia-pack-http");
                    t.setDaemon(true);
                    return t;
                }));
                server.start();
                plugin.getLogger().info("Resource pack servi sur le port " + port + " (" + zip.length / 1024 + " Ko).");
            } catch (IOException e) {
                plugin.getLogger().warning("Impossible d'ouvrir le port " + port + " pour le resource pack : " + e.getMessage()
                        + ". Change resource-pack.port ou renseigne resource-pack.url-publique.");
                return;
            }
        }
        Glyphs.enable(true);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player p : Bukkit.getOnlinePlayers()) {
            send(p);
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    public boolean active() {
        return Glyphs.enabled();
    }

    /** Adresse du pack telle que le joueur doit la voir. */
    private String url(Player p) {
        String pub = cfg().getString("url-publique", "");
        if (!pub.isBlank()) {
            return pub;
        }
        String host = cfg().getString("hote", "");
        if (host.isBlank()) {
            // L'adresse que le joueur a tapée pour rejoindre le serveur (ex. localhost, 192.168.1.20, mon-serveur.fr)
            InetSocketAddress virtual = p.getVirtualHost();
            host = virtual != null ? virtual.getHostString() : Bukkit.getIp();
            if (host == null || host.isBlank()) {
                host = "localhost";
            }
        }
        return "http://" + host + ":" + cfg().getInt("port", 8165) + "/mafia-pack-" + hash.substring(0, 12) + ".zip";
    }

    public void send(Player p) {
        if (zip == null) {
            return;
        }
        p.setResourcePack(packId, url(p), sha1,
                Msg.mm("<gold>Le Repas de la Mafia</gold> <gray>a besoin de son pack : décor, cadavres et interface."),
                cfg().getBoolean("obligatoire", true));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                send(p);
            }
        }, 20L);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        switch (e.getStatus()) {
            case DECLINED -> Msg.send(e.getPlayer(), "<red>Sans le pack, tu verras des carrés à la place des icônes et des objets.");
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD, DISCARDED -> {
                plugin.getLogger().warning("Resource pack non chargé par " + e.getPlayer().getName() + " : " + e.getStatus()
                        + " (adresse : " + url(e.getPlayer()) + "). Vérifie que le port est ouvert.");
                Msg.send(e.getPlayer(), "<red>Le pack du jeu n'a pas pu être téléchargé.");
            }
            default -> {
            }
        }
    }
}
