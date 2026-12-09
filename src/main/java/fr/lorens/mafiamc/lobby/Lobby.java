package fr.lorens.mafiamc.lobby;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.ambiance.Tracks;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.util.Msg;
import fr.lorens.mafiamc.pack.Glyphs;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * La salle d'attente : arrivée des joueurs, inscription à la table, objets du lobby,
 * barre d'info et compte à rebours avant la soirée.
 */
public class Lobby {

    public static final String ITEM_TABLE = "table";
    public static final String ITEM_ROLES = "roles";
    public static final String ITEM_START = "lancer";

    private final MafiaPlugin plugin;
    private final Game game;
    private final NamespacedKey key;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
    private final Set<UUID> viewers = new HashSet<>();
    /** Secondes de silence entre deux morceaux. */
    private static final int MUSIC_PAUSE = 5;
    /** Pour chaque joueur qui entend la musique : le morceau en cours et le tick où le suivant commence. */
    private final Map<UUID, String> music = new HashMap<>();
    private final Map<UUID, Integer> musicNext = new HashMap<>();
    private final java.util.Random random = new java.util.Random();
    private BukkitTask task;

    /** Secondes restantes avant le lancement, ou -1 s'il n'y a pas de compte à rebours. */
    private int countdown = -1;
    private int countdownTotal;
    private boolean forced;

    public Lobby(MafiaPlugin plugin, Game game) {
        this.plugin = plugin;
        this.game = game;
        this.key = new NamespacedKey(plugin, "lobby");
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            arrive(p, false);
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID uuid : viewers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.hideBossBar(bar);
            }
        }
        viewers.clear();
        for (UUID uuid : music.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.stopSound(SoundStop.named(Key.key("mafia", music.get(uuid))));
            }
        }
        music.clear();
        musicNext.clear();
    }

    private boolean opt(String path) {
        return plugin.getConfig().getBoolean("lobby." + path);
    }

    private int num(String path) {
        return plugin.getConfig().getInt("lobby." + path);
    }

    /** Joueur qui attend dans la salle (pas en partie, pas en créatif ni spectateur). */
    public boolean isGuest(Player p) {
        if (game.state() != Game.State.LOBBY && game.get(p) != null) {
            return false;
        }
        return p.getGameMode() == GameMode.ADVENTURE || p.getGameMode() == GameMode.SURVIVAL;
    }

    // ------------------------------------------------------------------
    // Arrivée
    // ------------------------------------------------------------------

    /** Connexion d'un joueur qui n'est pas dans la partie en cours. */
    public void onJoin(Player p) {
        if (game.state() != Game.State.LOBBY && game.get(p) != null) {
            return; // il revient dans sa partie
        }
        arrive(p, true);
    }

    private void arrive(Player p, boolean welcome) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return; // un admin qui construit : on ne le déplace pas
        }
        if (game.state() != Game.State.LOBBY && game.get(p) != null) {
            return;
        }
        Location spawn = game.arena().point("lobby");
        if (spawn != null && opt("teleporter-a-la-connexion")) {
            p.teleport(spawn);
        }
        prepare(p);
        if (opt("inscription-auto")) {
            game.join(p);
        }
        refresh(p);
        if (welcome) {
            p.showTitle(Title.title(Msg.mm("<gold>Le Repas de la Mafia"),
                    Msg.mm("<gray>Installe-toi, la soirée va bientôt commencer"),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(600))));
            Msg.send(p, "<gray>Bienvenue dans la salle d'attente. Le <yellow>livre</yellow> de ta barre explique les rôles et les camps.");
        }
    }

    /** Remet un joueur en tenue de salle d'attente. */
    public void prepare(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setGlowing(false);
        refresh(p);
    }

    /** Met à jour les objets de la barre (assis ou non, bouton de l'hôte). */
    public void refresh(Player p) {
        if (!isGuest(p)) {
            return;
        }
        boolean seated = game.lobby().contains(p.getUniqueId());
        var inv = p.getInventory();
        inv.setItem(0, seated
                ? item(ITEM_TABLE, Material.LIME_DYE, "<green>Tu es à table ✔", "<gray>Clic droit : te lever (tu ne joueras pas)")
                : item(ITEM_TABLE, Material.GRAY_DYE, "<yellow>Prendre place à table", "<gray>Clic droit : jouer à la prochaine soirée"));
        inv.setItem(4, item(ITEM_ROLES, Material.BOOK, "<gold>Les rôles et les camps", "<gray>Clic droit : qui joue quoi, et pour qui"));
        if (p.hasPermission("mafia.admin")) {
            inv.setItem(8, item(ITEM_START, Material.CLOCK, "<gold>Lancer la soirée",
                    "<gray>Clic droit : lancer (ou annuler) le compte à rebours", "<gray>Accroupi + clic droit : forcer dès 2 joueurs"));
        }
    }

    private ItemStack item(String id, Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        meta.lore(Arrays.stream(lore).map(l -> Msg.mm(l).decoration(TextDecoration.ITALIC, false)).toList());
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }

    public String idOf(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** Clic droit sur un objet du lobby. */
    public void use(Player p, String id) {
        switch (id) {
            case ITEM_TABLE -> {
                if (game.lobby().contains(p.getUniqueId())) {
                    game.leave(p);
                } else {
                    game.join(p);
                }
                refresh(p);
                p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_TRAPDOOR_CLOSE, 0.6f, 1.2f);
            }
            case ITEM_ROLES -> p.openInventory(new RolesMenu(game, game.lobby().size()).getInventory());
            case ITEM_START -> {
                if (countdown >= 0) {
                    cancel("<gray>" + p.getName() + " a suspendu le lancement.");
                } else {
                    requestStart(p, p.isSneaking());
                }
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------
    // Lancement
    // ------------------------------------------------------------------

    /** Lancement demandé par un admin : vérifie, puis court compte à rebours. */
    public void requestStart(CommandSender sender, boolean force) {
        String error = game.precheck(force);
        if (error != null) {
            Msg.send(sender, "<red>" + error);
            return;
        }
        forced = force;
        int delay = Math.max(0, num("compte-a-rebours-admin"));
        if (delay == 0) {
            launch();
            return;
        }
        if (countdown < 0 || countdown > delay) {
            countdown = delay;
            countdownTotal = delay;
        }
        broadcast("<gold>La soirée commence dans " + countdown + " secondes !");
        if (!(sender instanceof Player player && isGuest(player))) {
            Msg.send(sender, "<green>Compte à rebours lancé (" + countdown + " s).");
        }
    }

    private void cancel(String reason) {
        countdown = -1;
        forced = false;
        broadcast(reason);
    }

    private void launch() {
        countdown = -1;
        boolean force = forced;
        forced = false;
        String error = game.start(force);
        if (error != null) {
            broadcast("<red>Lancement impossible : " + error);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("mafia.admin") && !game.lobby().contains(p.getUniqueId())) {
                    Msg.send(p, "<red>Lancement impossible : " + error);
                }
            }
        }
    }

    private void tick() {
        updateMusic();
        if (game.state() != Game.State.LOBBY) {
            countdown = -1;
            updateBar();
            return;
        }
        int seated = seatedOnline();
        int min = forced ? 2 : game.t("joueurs.minimum");
        int max = game.t("joueurs.maximum");

        if (countdown >= 0 && seated < min) {
            cancel("<yellow>Il manque des invités : le lancement attend.");
        } else if (countdown < 0 && opt("lancement-auto") && seated >= min && game.arena().missing().isEmpty()) {
            countdown = Math.max(1, num("compte-a-rebours"));
            countdownTotal = countdown;
            broadcast("<gold>Assez d'invités ! La soirée commence dans " + countdown + " secondes.");
        }
        if (countdown >= 0 && seated >= max && countdown > num("compte-a-rebours-complet")) {
            countdown = Math.max(1, num("compte-a-rebours-complet"));
            countdownTotal = Math.max(countdownTotal, countdown);
            broadcast("<gold>La table est complète : on commence dans " + countdown + " secondes.");
        }
        if (countdown >= 0) {
            if (countdown == 0) {
                updateBar();
                launch();
                return;
            }
            if (countdown <= 5 || countdown == 10) {
                for (UUID uuid : game.lobby()) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        p.showTitle(Title.title(Msg.mm("<gold>" + countdown), Msg.mm("<gray>La soirée va commencer"),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200))));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, countdown <= 3 ? 1.4f : 1f);
                    }
                }
            }
            countdown--;
        }
        updateBar();
    }

    /** La musique d'attente, jamais deux fois le même morceau de suite, pour ceux qui sont dans la salle et pas en partie. */
    private void updateMusic() {
        Location room = game.arena().point("lobby");
        boolean on = room != null && Glyphs.enabled() && plugin.getConfig().getBoolean("lobby.musique", true)
                && plugin.getConfig().getBoolean("ambiance.sons", true);
        int now = Bukkit.getCurrentTick();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            boolean waiting = on && (game.state() == Game.State.LOBBY || game.get(p) == null)
                    && game.arena().near(p.getLocation(), room, 40) && p.hasResourcePack();
            if (!waiting) {
                String track = music.remove(id);
                musicNext.remove(id);
                if (track != null) {
                    p.stopSound(SoundStop.named(Key.key("mafia", track)));
                }
            } else if (now >= musicNext.getOrDefault(id, 0)) {
                String track = Tracks.next(Tracks.LOBBY, music.get(id), random);
                music.put(id, track);
                musicNext.put(id, now + (Tracks.length(track) + MUSIC_PAUSE) * 20);
                p.stopSound(SoundStop.source(net.kyori.adventure.sound.Sound.Source.MUSIC)); // coupe la musique de Minecraft
                p.playSound(net.kyori.adventure.sound.Sound.sound(Key.key("mafia", track), net.kyori.adventure.sound.Sound.Source.RECORD,
                        (float) plugin.getConfig().getDouble("lobby.volume-musique", 0.4), 1f), net.kyori.adventure.sound.Sound.Emitter.self());
            }
        }
    }

    private int seatedOnline() {
        int n = 0;
        for (UUID uuid : game.lobby()) {
            if (Bukkit.getPlayer(uuid) != null) {
                n++;
            }
        }
        return n;
    }

    private void updateBar() {
        int seated = seatedOnline();
        int min = game.t("joueurs.minimum");
        int max = game.t("joueurs.maximum");
        String text;
        float progress;
        BossBar.Color color = BossBar.Color.YELLOW;
        if (game.state() != Game.State.LOBBY) {
            text = "<gray>Une soirée est en cours • " + seated + " inscrit(s) pour la suivante";
            progress = 1f;
            color = BossBar.Color.WHITE;
        } else if (countdown >= 0) {
            text = "<gold>La soirée commence dans <white>" + (countdown + 1) + " s</white> <gray>• " + seated + "/" + max + " à table";
            progress = countdownTotal <= 0 ? 1f : Math.max(0f, Math.min(1f, (countdown + 1) / (float) countdownTotal));
            color = BossBar.Color.GREEN;
        } else if (!game.arena().missing().isEmpty()) {
            text = "<red>La villa n'est pas prête <gray>(un admin doit la construire)";
            progress = 1f;
            color = BossBar.Color.RED;
        } else if (seated < min) {
            int missing = min - seated;
            text = "<yellow>" + seated + "/" + max + " à table <gray>• encore <white>" + missing + "</white> invité" + (missing > 1 ? "s" : "") + " pour commencer";
            progress = Math.min(1f, seated / (float) Math.max(1, min));
        } else {
            text = "<yellow>" + seated + "/" + max + " à table <gray>• en attente de l'hôte";
            progress = 1f;
            color = BossBar.Color.GREEN;
        }
        bar.name(Msg.mm(text));
        bar.progress(progress);
        bar.color(color);

        Set<UUID> now = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isGuest(p) && (game.state() == Game.State.LOBBY || game.get(p) == null)) {
                now.add(p.getUniqueId());
                if (viewers.add(p.getUniqueId())) {
                    p.showBossBar(bar);
                }
            }
        }
        for (UUID uuid : new HashSet<>(viewers)) {
            if (!now.contains(uuid)) {
                viewers.remove(uuid);
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) {
                    p.hideBossBar(bar);
                }
            }
        }
    }

    /** Message à tous ceux qui attendent dans la salle. */
    private void broadcast(String text) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isGuest(p)) {
                Msg.send(p, text);
            }
        }
    }

    public void forget(Player p) {
        viewers.remove(p.getUniqueId());
        music.remove(p.getUniqueId());
        musicNext.remove(p.getUniqueId());
    }
}
