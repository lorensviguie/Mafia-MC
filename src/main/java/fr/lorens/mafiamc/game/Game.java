package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.Course;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Une partie du Repas de la Mafia. */
public class Game {

    public enum State { LOBBY, RUNNING, ENDING }

    private final MafiaPlugin plugin;
    private final Arena arena;
    private final Random random = new Random();
    private final Powers powers;

    private State state = State.LOBBY;
    private final Set<UUID> lobby = new LinkedHashSet<>();
    private final Map<UUID, GamePlayer> players = new LinkedHashMap<>();
    private GameLog log = new GameLog();
    private BukkitTask task;
    private int second;
    private Course course = Course.APERITIF;
    private BossBar bossBar;

    // Ouvertures temporaires (seconde de fin)
    private int caveOpenUntil;
    private int fumoirOpenUntil;
    private int passagesOpenUntil;

    // Toasts à venir : seconde -> nom du toast
    private final Map<Integer, String> drinks = new HashMap<>();
    private int platePoisonSecond;

    // Événements de rôle
    private int blackoutUntil;
    private boolean carTrapped;
    private UUID carTrapper;
    private Minecart car;
    private boolean safeOpened;
    private boolean ancientKeyFound;
    private boolean cardsBonusGiven;
    private boolean policeFailed;
    private UUID descentAgent;
    private int descentDeadline;

    private final Map<UUID, ActionChannel> channels = new HashMap<>();

    public Game(MafiaPlugin plugin, Arena arena) {
        this.plugin = plugin;
        this.arena = arena;
        this.powers = new Powers(this);
    }

    // ------------------------------------------------------------------
    // Accès
    // ------------------------------------------------------------------

    public MafiaPlugin plugin() { return plugin; }
    public Arena arena() { return arena; }
    public FileConfiguration cfg() { return plugin.getConfig(); }
    public Powers powers() { return powers; }
    public State state() { return state; }
    public boolean running() { return state == State.RUNNING; }
    public int second() { return second; }
    public Course course() { return course; }
    public GameLog log() { return log; }
    public Random random() { return random; }
    public Set<UUID> lobby() { return lobby; }

    public GamePlayer get(Player p) {
        return p == null ? null : players.get(p.getUniqueId());
    }

    public GamePlayer get(UUID uuid) {
        return players.get(uuid);
    }

    public Collection<GamePlayer> players() {
        return players.values();
    }

    public List<GamePlayer> alive() {
        List<GamePlayer> list = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.isAlive() && gp.player() != null) {
                list.add(gp);
            }
        }
        return list;
    }

    public GamePlayer byRole(Role role) {
        for (GamePlayer gp : players.values()) {
            if (gp.role() == role) {
                return gp;
            }
        }
        return null;
    }

    public List<GamePlayer> byCamp(Camp camp) {
        List<GamePlayer> list = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.camp() == camp) {
                list.add(gp);
            }
        }
        return list;
    }

    public int t(String path) {
        return cfg().getInt(path);
    }

    // ------------------------------------------------------------------
    // Lobby
    // ------------------------------------------------------------------

    public void join(Player p) {
        if (state != State.LOBBY) {
            Msg.send(p, "<red>Une partie est déjà en cours.");
            return;
        }
        if (lobby.size() >= t("joueurs.maximum")) {
            Msg.send(p, "<red>La table est complète.");
            return;
        }
        if (lobby.add(p.getUniqueId())) {
            Location l = arena.point("lobby");
            if (l != null) {
                p.teleport(l);
            }
            broadcastLobby("<yellow>" + p.getName() + "</yellow> s'installe à table (" + lobby.size() + "/" + t("joueurs.maximum") + ").");
        }
    }

    public void leave(Player p) {
        if (lobby.remove(p.getUniqueId())) {
            Msg.send(p, "Tu as quitté la file d'attente.");
        }
    }

    private void broadcastLobby(String text) {
        for (UUID uuid : lobby) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                Msg.send(p, text);
            }
        }
    }

    // ------------------------------------------------------------------
    // Début de partie
    // ------------------------------------------------------------------

    public String start(boolean force) {
        if (state != State.LOBBY) {
            return "Une partie est déjà en cours.";
        }
        List<String> missing = arena.missing();
        if (!missing.isEmpty()) {
            return "La villa n'est pas prête. Il manque : " + String.join(", ", missing);
        }
        List<Player> online = new ArrayList<>();
        for (UUID uuid : lobby) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                online.add(p);
            }
        }
        int min = force ? 2 : t("joueurs.minimum");
        if (online.size() < min) {
            return "Il faut au moins " + min + " joueurs (" + online.size() + " inscrits).";
        }

        List<Role> roles = RoleAssigner.composition(online.size(), cfg());
        Collections.shuffle(roles, random);
        Collections.shuffle(online, random);
        players.clear();
        for (int i = 0; i < online.size(); i++) {
            Player p = online.get(i);
            players.put(p.getUniqueId(), new GamePlayer(p.getUniqueId(), p.getName(), roles.get(i)));
        }
        lobby.clear();
        resetState();
        state = State.RUNNING;

        distributeKnowledge();
        spawnCar();

        bossBar = BossBar.bossBar(Component.text("Le Repas de la Mafia"), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        Location welcome = arena.point("accueil");
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            preparePlayer(p);
            p.teleport(welcome);
            p.showBossBar(bossBar);
            giveRoleItems(gp);
            revealRole(gp);
        }
        broadcast("<gold>Accueil des invités.</gold> Le Parrain vous reçoit pour le dîner. Bonne soirée…");
        log.add(0, "Accueil des invités : " + players.size() + " convives à table.");

        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        return null;
    }

    private void resetState() {
        log = new GameLog();
        second = 0;
        course = Course.APERITIF;
        caveOpenUntil = 0;
        fumoirOpenUntil = 0;
        passagesOpenUntil = 0;
        drinks.clear();
        platePoisonSecond = t("deroule.service-plat") + t("deroule.rassemblement");
        blackoutUntil = 0;
        carTrapped = false;
        carTrapper = null;
        safeOpened = false;
        ancientKeyFound = false;
        cardsBonusGiven = false;
        policeFailed = false;
        descentAgent = null;
        channels.clear();
        drinks.put(t("deroule.toast-ouverture") + t("deroule.rassemblement"), "le toast d'ouverture");
        drinks.put(t("deroule.service-dessert") + t("deroule.dernier-toast-apres") + t("deroule.rassemblement"), "le dernier toast");
    }

    private void preparePlayer(Player p) {
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }
        var maxHealth = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setGlowing(false);
    }

    /** Ce que chaque rôle sait au début. */
    private void distributeKnowledge() {
        GamePlayer parrain = byRole(Role.PARRAIN);
        GamePlayer femme = byRole(Role.FEMME);
        if (parrain != null && femme != null) {
            parrain.known().add(femme.uuid());
            femme.known().add(parrain.uuid());
        }
        GamePlayer comptable = byRole(Role.COMPTABLE);
        if (comptable != null) {
            for (GamePlayer t : byCamp(Camp.TRAITRES)) {
                if (t != comptable) {
                    comptable.known().add(t.uuid());
                }
            }
        }
    }

    private void giveRoleItems(GamePlayer gp) {
        var inv = gp.player().getInventory();
        switch (gp.role()) {
            case FEMME -> inv.addItem(Items.create(Items.POISON_VERRE));
            case CUISINIER -> inv.addItem(Items.create(Items.POISON_ASSIETTE));
            case NEVEU -> inv.addItem(Items.create(Items.PISTOLET));
            case CHAUFFEUR -> inv.addItem(Items.create(Items.PIEGE));
            case GARDE -> {
                inv.addItem(Items.create(Items.CORDE));
                inv.addItem(Items.create(Items.PASSE_PARTOUT));
            }
            case SOLDAT -> inv.addItem(Items.create(Items.CLE_CAVE));
            case AGENT -> inv.addItem(Items.create(Items.INSIGNE));
            case INSPECTEUR -> inv.addItem(Items.create(Items.CARNET));
            default -> {
            }
        }
    }

    public void revealRole(GamePlayer gp) {
        Player p = gp.player();
        if (p == null) {
            return;
        }
        Role r = gp.role();
        String color = gp.camp().colorTag();
        p.showTitle(Title.title(
                Msg.mm("<" + color + ">" + capitalize(r.displayName())),
                Msg.mm("<gray>Camp : " + gp.camp().displayName()),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofMillis(500))));
        Msg.raw(p, "<dark_gray>――――――――――――――――――――――");
        Msg.raw(p, "<gray>Tu es <" + color + "><b>" + r.displayName() + "</b></" + color + ">, camp <" + color + ">" + gp.camp().displayName() + "</" + color + ">.");
        Msg.raw(p, "<white>" + r.description());
        Msg.raw(p, "<gray>Objectif : <white>" + objective(gp.camp()));
        if (!gp.known().isEmpty()) {
            Msg.raw(p, "<gray>Tu connais :");
            for (UUID uuid : gp.known()) {
                GamePlayer other = players.get(uuid);
                if (other != null) {
                    Msg.raw(p, "<gray> • <yellow>" + other.name() + "</yellow> : " + other.role().displayName());
                }
            }
        }
        Msg.raw(p, "<dark_gray>――――――――――――――――――――――");
    }

    private String objective(Camp camp) {
        return switch (camp) {
            case MAFIA -> cfg().getBoolean("regles.mafia-doit-tuer-tous-les-traitres")
                    ? "garder le Parrain vivant et libre, et tuer tous les Traîtres."
                    : "garder le Parrain vivant et libre jusqu'au départ de la soirée.";
            case TRAITRES -> "tuer le Parrain avant la fin de la soirée.";
            case POLICE -> "arrêter le Parrain pendant la descente de police.";
            case NEUTRE -> "ouvrir le coffre-fort et repartir avec le butin.";
        };
    }

    private void spawnCar() {
        Location l = arena.point("voiture");
        car = l.getWorld().spawn(l, Minecart.class, m -> {
            m.customName(Component.text("Ferrari"));
            m.setCustomNameVisible(true);
            m.setPersistent(false);
        });
    }

    // ------------------------------------------------------------------
    // Boucle principale (une fois par seconde)
    // ------------------------------------------------------------------

    private void tick() {
        if (state != State.RUNNING) {
            return;
        }
        second++;
        updateCourse();
        runTimeline();
        tickMissions();
        tickChannels();
        tickDrinks();
        tickSpecial();
        updateHud();
        if (second >= t("deroule.fin")) {
            end();
        }
    }

    private void updateCourse() {
        Course next;
        if (second >= t("deroule.depart")) {
            next = Course.DEPART;
        } else if (second >= t("deroule.service-dessert")) {
            next = Course.DESSERT;
        } else if (second >= t("deroule.service-plat")) {
            next = Course.PLAT;
        } else if (second >= t("deroule.service-entree")) {
            next = Course.ENTREE;
        } else {
            next = Course.APERITIF;
        }
        if (next != course) {
            course = next;
            if (course == Course.ENTREE || course == Course.PLAT || course == Course.DESSERT) {
                consigliereReveal();
            }
        }
    }

    private void runTimeline() {
        int gather = t("deroule.rassemblement");
        if (second == t("deroule.toast-ouverture")) {
            broadcast("<gold>Toast d'ouverture !</gold> Tout le monde au salon pour lever son verre.");
            gather(Room.SALON, "Rejoindre le toast au salon", second + gather);
        }
        if (second == t("deroule.service-entree")) {
            broadcast("<gold>Service de l'entrée.</gold> À table, dans la salle à manger !");
            gather(Room.SALLE_A_MANGER, "Passer à table (entrée)", second + gather);
        }
        if (second == t("deroule.livraison-vin")) {
            caveOpenUntil = second + t("deroule.cave-ouverte-livraison");
            broadcast("<gold>Livraison du vin.</gold> La cave est ouverte pour tout le monde pendant " + t("deroule.cave-ouverte-livraison") + " s.");
            log.add(second, "Livraison du vin : la cave est ouverte.");
        }
        if (second == t("deroule.service-plat")) {
            broadcast("<gold>Service du plat principal.</gold> À table, dans la salle à manger !");
            gather(Room.SALLE_A_MANGER, "Passer à table (plat)", second + gather);
        }
        if (second == platePoisonSecond) {
            servePlates();
        }
        if (second == t("deroule.partie-de-cartes")) {
            fumoirOpenUntil = second + t("deroule.fumoir-ouvert-cartes");
            broadcast("<gold>Partie de cartes.</gold> Le fumoir est ouvert. Le premier arrivé gagne un petit quelque chose…");
        }
        if (second == t("deroule.service-dessert")) {
            broadcast("<gold>Service du dessert.</gold> À table, puis dernier toast !");
            gather(Room.SALLE_A_MANGER, "Passer à table (dessert)", second + gather);
        }
        int lastToast = t("deroule.service-dessert") + t("deroule.dernier-toast-apres");
        if (second == lastToast) {
            broadcast("<gold>Dernier toast !</gold> Levez vos verres.");
        }
        if (second == t("deroule.depart")) {
            broadcast("<gold>Départ de la soirée.</gold> Tout le monde doit rejoindre le hall d'entrée avant " + Msg.time(t("deroule.fin")) + ".");
            gather(Room.HALL, "Rejoindre le hall pour partir", t("deroule.fin"));
        }
        // Missions solo, toutes les X secondes tant que la soirée n'est pas finie
        int interval = t("missions.intervalle");
        if (second < t("deroule.depart") && second % interval == 30) {
            assignMissions();
        }
    }

    private void gather(Room room, String label, int deadline) {
        for (GamePlayer gp : alive()) {
            gp.mission(new Mission(label, room, deadline, true));
        }
    }

    private void assignMissions() {
        List<MissionPool.Entry> pool = MissionPool.ENTRIES;
        for (GamePlayer gp : alive()) {
            Mission current = gp.mission();
            if (current != null && !current.done() && (current.gathering() || current.carMission())) {
                continue; // on ne remplace pas un rassemblement ou la mission de la voiture
            }
            List<MissionPool.Entry> options = new ArrayList<>();
            for (MissionPool.Entry e : pool) {
                if (canEnter(gp, e.room()) && arena.roomAt(gp.player().getLocation()) != e.room()) {
                    options.add(e);
                }
            }
            if (options.isEmpty()) {
                continue;
            }
            MissionPool.Entry e = options.get(random.nextInt(options.size()));
            gp.mission(new Mission(e.label(), e.room(), second + t("missions.duree"), false));
            Player p = gp.player();
            Msg.send(p, "Nouvelle mission : <yellow>" + e.label() + "</yellow> <gray>(" + e.room().displayName() + ")");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.4f);
        }
    }

    private void tickMissions() {
        int stay = t("missions.temps-sur-place");
        for (GamePlayer gp : alive()) {
            Mission m = gp.mission();
            if (m == null || m.done()) {
                continue;
            }
            Player p = gp.player();
            if (!m.carMission() && arena.roomAt(p.getLocation()) == m.room()) {
                m.tickInRoom();
                if (m.secondsInRoom() >= stay) {
                    completeMission(gp, m);
                    continue;
                }
            }
            if (second >= m.deadline()) {
                failMission(gp, m);
            }
        }
    }

    public void completeMission(GamePlayer gp, Mission m) {
        m.done(true);
        Player p = gp.player();
        if (m.gathering()) {
            return;
        }
        Msg.send(p, "<green>Mission réussie : " + m.label() + ".");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        if (!ancientKeyFound && random.nextDouble() < cfg().getDouble("missions.chance-cle-ancienne")) {
            giveAncientKey(gp, "en faisant une mission");
        }
    }

    private void failMission(GamePlayer gp, Mission m) {
        m.done(true);
        if (m.room() == Room.HALL && m.gathering()) {
            return; // départ : vérifié à la fin
        }
        Player p = gp.player();
        int glow = t("missions.brillance");
        p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, glow * 20, 0, false, false, true));
        Msg.send(p, "<red>Mission ratée (" + m.label() + ").</red> Tu brilles pendant " + glow + " s, tout le monde te voit…");
    }

    public void giveAncientKey(GamePlayer gp, String how) {
        if (ancientKeyFound) {
            return;
        }
        ancientKeyFound = true;
        gp.hasAncientKey(true);
        gp.player().getInventory().addItem(Items.create(Items.CLE_ANCIENNE));
        Msg.send(gp.player(), "<gold>Tu as trouvé la clé ancienne !</gold> Elle ouvre les passages secrets.");
        log.add(second, gp.name() + " trouve la clé ancienne " + how + ".");
    }

    private void tickChannels() {
        // Copie : une action réussie peut tuer quelqu'un et modifier la liste.
        for (ActionChannel c : new ArrayList<>(channels.values())) {
            if (channels.get(c.actor().uuid()) != c) {
                continue;
            }
            Runnable remove = () -> channels.remove(c.actor().uuid(), c);
            GamePlayer actor = c.actor();
            Player p = actor.player();
            if (!actor.isAlive() || p == null) {
                remove.run();
                continue;
            }
            String zone = arena.zoneAt(p.getLocation());
            if (!c.zone().equals(zone)) {
                Msg.send(p, "<red>Tu as quitté la pièce : action annulée.");
                remove.run();
                continue;
            }
            if (c.companion() != null) {
                Player target = c.companion().player();
                if (!c.companion().isAlive() || target == null || !c.zone().equals(arena.zoneAt(target.getLocation()))) {
                    Msg.send(p, "<red>Ta cible s'est éloignée : action annulée.");
                    remove.run();
                    continue;
                }
            }
            if (!aloneInZone(actor, c.zone(), c.companion())) {
                Msg.send(p, "<red>Quelqu'un arrive ! Action annulée, tu pourras réessayer plus tard.");
                remove.run();
                continue;
            }
            p.sendActionBar(Msg.mm("<gold>" + c.label() + " <gray>" + (c.elapsed() + 1) + "/" + c.duration() + " s"));
            if (c.elapsed() + 1 >= c.duration()) {
                remove.run(); // retirée avant l'effet, pour pouvoir enchaîner une autre action
            }
            c.tick();
        }
    }

    private void tickDrinks() {
        String toast = drinks.remove(second);
        if (toast == null) {
            return;
        }
        for (GamePlayer gp : alive()) {
            if (gp.poisonedGlass()) {
                gp.poisonedGlass(false);
                kill(gp, get(gp.poisonedBy()), "empoisonné(e) pendant " + toast,
                        "a bu un verre empoisonné pendant " + toast);
            }
        }
    }

    private void servePlates() {
        for (GamePlayer gp : alive()) {
            if (gp.poisonedPlate()) {
                gp.poisonedPlate(false);
                kill(gp, get(gp.poisonedBy()), "assiette empoisonnée au plat principal",
                        "a mangé une assiette empoisonnée au plat principal");
            }
        }
    }

    private void tickSpecial() {
        // Fin de la coupure de courant
        if (blackoutUntil > 0 && second >= blackoutUntil) {
            blackoutUntil = 0;
            broadcast("<yellow>La lumière revient.");
        }
        // Bonus de la partie de cartes : la clé ancienne pour le premier arrivé au fumoir
        if (fumoirOpenUntil > second && !cardsBonusGiven) {
            for (GamePlayer gp : alive()) {
                if (arena.roomAt(gp.player().getLocation()) == Room.FUMOIR) {
                    cardsBonusGiven = true;
                    if (!ancientKeyFound) {
                        giveAncientKey(gp, "en gagnant la partie de cartes");
                    } else {
                        Msg.send(gp.player(), "Tu gagnes la partie de cartes, mais la clé ancienne a déjà été trouvée.");
                    }
                    break;
                }
            }
        }
        // Descente de police : temps écoulé
        if (descentAgent != null && second >= descentDeadline) {
            GamePlayer agent = get(descentAgent);
            descentAgent = null;
            if (agent != null && agent.player() != null) {
                agent.player().closeInventory();
            }
            broadcast("<blue>La police repart sans arrêter personne.");
            log.add(second, "La descente de police se termine sans arrestation.");
        }
    }

    private void updateHud() {
        int end = t("deroule.fin");
        int left = Math.max(0, end - second);
        bossBar.name(Msg.mm("<gold>" + course.displayName() + "</gold> <gray>•</gray> <white>" + Msg.time(left)));
        bossBar.progress(Math.max(0f, Math.min(1f, left / (float) end)));
        for (GamePlayer gp : alive()) {
            if (channels.containsKey(gp.uuid())) {
                continue;
            }
            Mission m = gp.mission();
            if (m != null && !m.done()) {
                int remaining = Math.max(0, m.deadline() - second);
                gp.player().sendActionBar(Msg.mm("<yellow>" + m.label() + "</yellow> <gray>(" + m.room().displayName() + ", " + remaining + " s)"));
            }
        }
    }

    private void consigliereReveal() {
        GamePlayer consigliere = byRole(Role.CONSIGLIERE);
        if (consigliere == null || !consigliere.isAlive()) {
            return;
        }
        List<GamePlayer> unknown = new ArrayList<>();
        for (GamePlayer gp : byCamp(Camp.MAFIA)) {
            if (gp != consigliere && !consigliere.known().contains(gp.uuid())) {
                unknown.add(gp);
            }
        }
        if (unknown.isEmpty()) {
            return;
        }
        GamePlayer found = unknown.get(random.nextInt(unknown.size()));
        consigliere.known().add(found.uuid());
        Msg.send(consigliere.player(), "<gold>Le plat est servi, et on te glisse un nom :</gold> <yellow>" + found.name()
                + "</yellow> est " + found.role().displayName() + ".");
        log.add(second, "Le Consigliere apprend que " + found.name() + " est " + found.role().displayName() + ".");
    }

    // ------------------------------------------------------------------
    // Règles partagées
    // ------------------------------------------------------------------

    public boolean isLocked(Room room) {
        return cfg().getStringList("pieces-fermees").contains(room.key());
    }

    public boolean canEnter(GamePlayer gp, Room room) {
        if (room == null || !isLocked(room)) {
            return true;
        }
        if (room == Room.CAVE) {
            return caveOpenUntil > second || gp.role() == Role.SOLDAT;
        }
        if (room == Room.FUMOIR) {
            return fumoirOpenUntil > second;
        }
        return false;
    }

    public boolean canUsePassages(GamePlayer gp) {
        return gp.role() == Role.GARDE || gp.hasAncientKey() || passagesOpenUntil > second;
    }

    /** Vrai si personne d'autre (vivant) que l'acteur et la cible éventuelle n'est dans la zone. */
    public boolean aloneInZone(GamePlayer actor, String zone, GamePlayer companion) {
        if (zone == null) {
            return false;
        }
        for (GamePlayer other : alive()) {
            if (other == actor || other == companion) {
                continue;
            }
            if (zone.equals(arena.zoneAt(other.player().getLocation()))) {
                return false;
            }
        }
        return true;
    }

    public boolean channeling(GamePlayer gp) {
        return channels.containsKey(gp.uuid());
    }

    public void startChannel(ActionChannel channel) {
        channels.put(channel.actor().uuid(), channel);
    }

    public void openCave(int seconds) {
        caveOpenUntil = Math.max(caveOpenUntil, second + seconds);
    }

    public void openPassages(int seconds) {
        passagesOpenUntil = Math.max(passagesOpenUntil, second + seconds);
    }

    public void scheduleDrink(int at, String name) {
        drinks.put(at, name);
    }

    public boolean blackout() { return blackoutUntil > second; }
    public void blackout(int seconds) { blackoutUntil = second + seconds; }

    public boolean carTrapped() { return carTrapped; }
    public void trapCar(GamePlayer chauffeur) { carTrapped = true; carTrapper = chauffeur.uuid(); }
    public Minecart car() { return car; }

    public boolean safeOpened() { return safeOpened; }
    public void safeOpened(boolean v) { safeOpened = v; }

    public boolean policeFailed() { return policeFailed; }
    public void policeFailed(boolean v) { policeFailed = v; }

    public UUID descentAgent() { return descentAgent; }
    public void descent(UUID agent, int deadline) { descentAgent = agent; descentDeadline = deadline; }

    /** Quelqu'un monte dans la Ferrari. */
    public void onCarEnter(GamePlayer gp) {
        if (carTrapped) {
            carTrapped = false;
            Player p = gp.player();
            p.getWorld().createExplosion(p.getLocation(), 0f, false, false);
            p.getWorld().spawnParticle(org.bukkit.Particle.EXPLOSION_EMITTER, p.getLocation(), 1);
            kill(gp, get(carTrapper), "explosion de la Ferrari piégée", "monte dans la Ferrari… qui explose");
            return;
        }
        Mission m = gp.mission();
        if (m != null && m.carMission() && !m.done()) {
            m.done(true);
            Msg.send(gp.player(), "<green>Tu déplaces la voiture. Mission réussie.");
        }
    }

    // ------------------------------------------------------------------
    // Morts, arrestations, départs
    // ------------------------------------------------------------------

    /**
     * Tue un joueur.
     * @param cause   pour l'écran de fin (« qui a tué qui, et comment »)
     * @param recap   phrase pour le récap (« X a bu un verre empoisonné »)
     */
    public void kill(GamePlayer victim, GamePlayer killer, String cause, String recap) {
        if (!victim.isAlive()) {
            return;
        }
        victim.status(GamePlayer.Status.DEAD);
        if (killer != null) {
            killer.addKill();
        }
        log.kill(second, victim.uuid(), killer == null ? null : killer.uuid(), cause);
        String who = killer == null ? "" : " (" + killer.role().displayName() + ", " + killer.name() + ")";
        log.add(second, "<b>" + victim.name() + "</b>, " + victim.role().displayName() + ", " + recap + who + ".");
        Player p = victim.player();
        Room room = p == null ? null : arena.roomAt(p.getLocation());
        channels.remove(victim.uuid());
        if (p != null) {
            p.showTitle(Title.title(Msg.mm("<dark_red>Tu es mort"), Msg.mm("<gray>" + capitalize(cause))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1f, 1f);
            makeGhost(p);
        }
        if (cfg().getBoolean("regles.annoncer-les-morts")) {
            broadcast("<dark_red>☠ " + victim.name() + "</dark_red> a été retrouvé mort"
                    + (room == null ? "." : " dans " + room.displayName() + "."));
        }
    }

    public void arrest(GamePlayer target, GamePlayer agent) {
        target.status(GamePlayer.Status.ARRESTED);
        channels.remove(target.uuid());
        Player p = target.player();
        if (p != null) {
            p.showTitle(Title.title(Msg.mm("<blue>Tu es arrêté"), Msg.mm("<gray>Les menottes claquent…")));
            makeGhost(p);
        }
        if (target.role() == Role.PARRAIN) {
            broadcast("<blue>La police arrête <b>" + target.name() + "</b> !");
            log.add(second, "L'Agent infiltré (" + agent.name() + ") lance la descente de police et arrête <b>"
                    + target.name() + "</b>, le Parrain.");
        } else {
            broadcast("<blue>La police arrête <b>" + target.name() + "</b>… mais ce n'est pas le Parrain ! "
                    + "<yellow>" + agent.name() + "</yellow> était l'Agent infiltré.");
            log.add(second, "L'Agent infiltré (" + agent.name() + ") arrête <b>" + target.name() + "</b>, "
                    + target.role().displayName() + ". Raté !");
            if (cfg().getBoolean("regles.police-perd-si-mauvaise-arrestation")) {
                policeFailed = true;
            }
        }
    }

    private void makeGhost(Player p) {
        p.getInventory().clear();
        p.setGlowing(false);
        for (PotionEffect effect : p.getActivePotionEffects()) {
            p.removePotionEffect(effect.getType());
        }
        if (cfg().getBoolean("regles.fantomes-spectateurs")) {
            p.setGameMode(GameMode.SPECTATOR);
            Msg.send(p, "<gray>Tu es maintenant un fantôme. Tu ne peux parler qu'aux autres fantômes.");
        } else {
            Location l = arena.point("lobby");
            if (l != null) {
                p.teleport(l);
            }
        }
    }

    public void onQuit(Player p) {
        lobby.remove(p.getUniqueId());
        GamePlayer gp = get(p);
        if (gp != null && running() && gp.isAlive()) {
            gp.status(GamePlayer.Status.LEFT);
            channels.remove(gp.uuid());
            log.add(second, gp.name() + " quitte la soirée en douce (déconnexion).");
            broadcast("<gray>" + gp.name() + " a quitté la soirée.");
        }
    }

    public void onJoin(Player p) {
        GamePlayer gp = get(p);
        if (gp != null && state != State.LOBBY) {
            p.setGameMode(GameMode.SPECTATOR);
            if (bossBar != null) {
                p.showBossBar(bossBar);
            }
        }
    }

    // ------------------------------------------------------------------
    // Fin
    // ------------------------------------------------------------------

    public void end() {
        if (state != State.RUNNING) {
            return;
        }
        state = State.ENDING;
        channels.clear();
        descentAgent = null;
        EndScreen.reveal(this);
        int delay = t("fin-retour-lobby");
        Bukkit.getScheduler().runTaskLater(plugin, this::reset, delay * 20L);
    }

    public boolean inHall(GamePlayer gp) {
        Player p = gp.player();
        return p != null && arena.roomAt(p.getLocation()) == Room.HALL;
    }

    /** Arrêt immédiat, sans écran de fin. */
    public void stop() {
        if (state == State.LOBBY) {
            return;
        }
        broadcast("<red>La partie a été arrêtée.");
        reset();
    }

    private void reset() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (car != null) {
            car.remove();
            car = null;
        }
        Location lobbyPoint = arena.point("lobby");
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            if (p == null) {
                continue;
            }
            preparePlayer(p);
            if (bossBar != null) {
                p.hideBossBar(bossBar);
            }
            if (lobbyPoint != null) {
                p.teleport(lobbyPoint);
            }
        }
        players.clear();
        channels.clear();
        state = State.LOBBY;
    }

    // ------------------------------------------------------------------
    // Messages
    // ------------------------------------------------------------------

    public void broadcast(String text) {
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            if (p != null) {
                Msg.send(p, text);
            }
        }
    }

    public void playAll(Sound sound, float volume, float pitch) {
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            if (p != null) {
                p.playSound(p.getLocation(), sound, volume, pitch);
            }
        }
    }

    public static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
