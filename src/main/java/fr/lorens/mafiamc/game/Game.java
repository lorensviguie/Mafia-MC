package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.ambiance.Ambiance;
import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.hud.GhostVision;
import fr.lorens.mafiamc.hud.Hud;
import fr.lorens.mafiamc.hud.ManorMap;
import fr.lorens.mafiamc.night.Night;
import fr.lorens.mafiamc.night.Weather;
import fr.lorens.mafiamc.surveillance.Cameras;
import fr.lorens.mafiamc.shop.Merchant;
import fr.lorens.mafiamc.pack.Corpses;
import fr.lorens.mafiamc.pack.Glyphs;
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
    /** Un mort que personne, à part son tueur, n'a encore vu. */
    private record HiddenBody(GamePlayer victim, UUID killer, Location at, Room room) {
    }

    private final Map<UUID, HiddenBody> hiddenBodies = new HashMap<>();
    private boolean caveOpen;    // une fois ouverts, la cave et le fumoir le restent
    private boolean fumoirOpen;
    private int passagesOpenUntil;
    /** Passages laissés ouverts par quelqu'un qui vient de les prendre : id → tick de fermeture. */
    private final Map<String, Integer> passagesLeftOpen = new HashMap<>();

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

    // Toast final du Parrain dans le hall
    private boolean toastRaised;
    private int toastEndAt;
    private boolean lastBulletFired;
    /** Faussaire : l'invité qui passe pour le Parrain, ou null. */
    private UUID fakeParrain;
    /** Premier invité présent à chaque event obligatoire : seconde où il a été validé (pour le Portier). */
    private final Map<String, Integer> firstAtGathering = new HashMap<>();

    private final Map<UUID, ActionChannel> channels = new HashMap<>();

    // Déroulé et missions
    private List<TimedEvent> schedule = new ArrayList<>();
    private List<MissionPool.Entry> missionPool = new ArrayList<>();
    private TimedEvent activeGathering;
    private int gatheringDeadline;
    private final List<String> absentees = new ArrayList<>();
    private Hud hud;
    private final Set<GameLog.Kill> photographed = new java.util.HashSet<>();
    private final Night night;
    private final Merchant merchant = new Merchant(this);
    private final Corpses corpses = new Corpses();
    private final Ambiance ambiance = new Ambiance(this);
    private final Weather weather = new Weather(this);
    private final Prison prison = new Prison(this);
    private final VineyardRevolver vineyardRevolver = new VineyardRevolver(this);
    private final Finds finds = new Finds(this);
    private final Bar bar = new Bar(this);
    private final fr.lorens.mafiamc.villa.VillaPaintings paintings = new fr.lorens.mafiamc.villa.VillaPaintings();
    private final Casino casino = new Casino(this);
    private final Riddles riddles = new Riddles(this);
    private final Cameras cameras;
    private final SecretChat secretChat = new SecretChat(this);
    private final DuoMissions duoMissions = new DuoMissions(this);
    private final ManorMap manorMap = new ManorMap(this);
    private final GhostVision ghostVision = new GhostVision(this);

    public Game(MafiaPlugin plugin, Arena arena) {
        this.plugin = plugin;
        this.arena = arena;
        this.night = new Night(this);
        this.powers = new Powers(this);
        this.cameras = new Cameras(this);
    }

    // ------------------------------------------------------------------
    // Accès
    // ------------------------------------------------------------------

    public MafiaPlugin plugin() { return plugin; }
    public Arena arena() { return arena; }
    public FileConfiguration cfg() { return plugin.getConfig(); }
    public Powers powers() { return powers; }
    public Night night() { return night; }
    public Merchant merchant() { return merchant; }
    public Ambiance ambiance() { return ambiance; }
    public Weather weather() { return weather; }
    public Prison prison() { return prison; }
    public Cameras cameras() { return cameras; }
    public Finds finds() { return finds; }
    public Bar bar() { return bar; }
    public Casino casino() { return casino; }
    public Riddles riddles() { return riddles; }
    public SecretChat secretChat() { return secretChat; }
    public DuoMissions duoMissions() { return duoMissions; }
    public ManorMap manorMap() { return manorMap; }
    /** Le programme de la soirée, dans l'ordre. */
    public List<TimedEvent> schedule() { return schedule; }
    public VineyardRevolver vineyardRevolver() { return vineyardRevolver; }

    /** Où est vraiment ce joueur : devant les écrans s'il regarde une caméra, pas là où elle filme. */
    public Location where(GamePlayer gp) {
        Location seat = cameras.seat(gp.uuid());
        return seat != null ? seat : gp.player().getLocation();
    }
    public Set<GameLog.Kill> photographed() { return photographed; }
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
        if (state != State.LOBBY && get(p) != null) {
            Msg.send(p, "<red>Tu es déjà à table pour cette soirée.");
            return;
        }
        if (lobby.contains(p.getUniqueId())) {
            return;
        }
        if (lobby.size() >= t("joueurs.maximum")) {
            Msg.send(p, "<red>La table est complète.");
            return;
        }
        lobby.add(p.getUniqueId());
        if (state != State.LOBBY) {
            Msg.send(p, "<gray>Une soirée est en cours : tu es inscrit(e) pour la suivante.");
        } else {
            Location l = arena.point("lobby");
            if (l != null && !arena.near(p.getLocation(), l, 40)) {
                p.teleport(l);
            }
            String title = plugin.stats() == null ? null : plugin.stats().favoriteTitle(p.getUniqueId());
            broadcastLobby("<yellow>" + p.getName() + "</yellow>" + (title == null ? "" : " <light_purple>« " + title + " »</light_purple>")
                    + " s'installe à table (" + lobby.size() + "/" + t("joueurs.maximum") + ").");
        }
        if (plugin.lobbyRoom() != null) {
            plugin.lobbyRoom().refresh(p);
        }
    }

    public void leave(Player p) {
        if (lobby.remove(p.getUniqueId())) {
            Msg.send(p, "Tu t'es levé(e) de table : tu ne joueras pas la prochaine soirée.");
            if (plugin.lobbyRoom() != null) {
                plugin.lobbyRoom().refresh(p);
            }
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

    private List<Player> seatedOnline() {
        List<Player> online = new ArrayList<>();
        for (UUID uuid : lobby) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                online.add(p);
            }
        }
        return online;
    }

    /** Vérifie qu'une soirée peut commencer ; renvoie la raison sinon, ou null. */
    public String precheck(boolean force) {
        if (state != State.LOBBY) {
            return "Une partie est déjà en cours.";
        }
        List<String> missing = arena.missing();
        if (!missing.isEmpty()) {
            return "La villa n'est pas prête. Il manque : " + String.join(", ", missing);
        }
        int count = seatedOnline().size();
        int min = force ? 2 : t("joueurs.minimum");
        if (count < min) {
            return "Il faut au moins " + min + " joueurs (" + count + " inscrits).";
        }
        int roles = RoleAssigner.composition(count, cfg()).size();
        if (roles != count) {
            return "La composition manuelle compte " + roles + " rôles pour " + count
                    + " joueurs. Ajuste-la avec /mafia config.";
        }
        return null;
    }

    public String start(boolean force) {
        String error = precheck(force);
        if (error != null) {
            return error;
        }
        List<Player> online = seatedOnline();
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
        merchant.spawn();
        finds.start();
        bar.clear();
        riddles.clear();
        casino.start();
        paintings.hang(plugin, arena);
        manorMap.start();

        bossBar = BossBar.bossBar(Component.text("Le Repas de la Mafia"), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        Location welcome = arena.point("accueil");
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            preparePlayer(p);
            p.teleport(welcome);
            p.showBossBar(bossBar);
            giveRoleItems(gp);
            merchant.giveStartingGold(gp);
            revealRole(gp);
            if (cfg().getBoolean("fiche-role.active")) {
                RoleSheet.give(this, gp);
            }
            manorMap.give(gp);
        }
        if (cfg().getBoolean("fiche-role.active") && cfg().getBoolean("fiche-role.ouvrir-au-debut")) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (state != State.RUNNING) {
                    return;
                }
                for (GamePlayer gp : players.values()) {
                    if (gp.isAlive()) {
                        RoleSheet.open(this, gp);
                    }
                }
            }, Math.max(0, t("fiche-role.delai")) * 20L);
        }
        broadcast("<gold>Accueil des invités.</gold> Le Parrain vous reçoit pour le dîner. Bonne soirée…");
        merchant.announce();
        finds.announce();
        casino.announce();
        log.add(0, "Accueil des invités : " + players.size() + " convives à table.");

        hud = new Hud(this);
        hud.start();
        hud.secondTick();
        night.start();
        ambiance.start();
        weather.start();
        cameras.start();
        ghostVision.start();
        prison.clear();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        return null;
    }

    private void resetState() {
        log = new GameLog();
        second = 0;
        course = Course.APERITIF;
        caveOpen = false;
        fumoirOpen = false;
        passagesOpenUntil = 0;
        passagesLeftOpen.clear();
        hiddenBodies.clear();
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
        toastRaised = false;
        toastEndAt = 0;
        lastBulletFired = false;
        channels.clear();
        fakeParrain = null;
        firstAtGathering.clear();
        duoMissions.clear();
        photographed.clear();
        schedule = buildSchedule();
        missionPool = MissionPool.load(cfg(), plugin.getLogger());
        activeGathering = null;
        absentees.clear();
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
        // L'Amant : une âme sœur tirée au hasard parmi les autres invités (elle ne le sait pas).
        for (GamePlayer lover : players.values()) {
            if (lover.role() != Role.AMANT) {
                continue;
            }
            List<GamePlayer> others = new ArrayList<>();
            for (GamePlayer gp : players.values()) {
                if (gp != lover && gp.role() != Role.AMANT) {
                    others.add(gp);
                }
            }
            if (!others.isEmpty()) {
                lover.soulmate(others.get(random.nextInt(others.size())).uuid());
            }
        }
        // Le Portier : un modèle dans la famille (de préférence pas le Parrain), dont il connaît le rôle.
        for (GamePlayer portier : players.values()) {
            if (portier.role() != Role.PORTIER) {
                continue;
            }
            List<GamePlayer> family = new ArrayList<>();
            for (GamePlayer gp : byCamp(Camp.MAFIA)) {
                if (gp != portier && gp.role() != Role.PORTIER && gp.role() != Role.PARRAIN) {
                    family.add(gp);
                }
            }
            if (family.isEmpty() && parrain != null) {
                family.add(parrain);
            }
            if (!family.isEmpty()) {
                GamePlayer model = family.get(random.nextInt(family.size()));
                portier.model(model.uuid());
                portier.known().add(model.uuid());
            }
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
            case MEDECIN -> inv.addItem(Items.create(Items.ANTIDOTE));
            case FAUSSAIRE -> inv.addItem(Items.create(Items.FAUX_PAPIERS));
            case JARDINIER -> inv.addItem(Items.create(Items.SECATEUR));
            case VEILLEUR -> {
                inv.addItem(Items.create(Items.TALKIE));
                inv.addItem(Items.create(Items.LAMPE_TORCHE));
            }
            case PAPARAZZI -> inv.addItem(Items.create(Items.APPAREIL_PHOTO));
            case AMANT -> inv.addItem(Items.create(Items.ROSE));
            case USURPATEUR -> inv.addItem(Items.create(Items.MASQUE));
            case LEGISTE -> inv.addItem(Items.create(Items.TROUSSE));
            case BRIGADIER -> inv.addItem(Items.create(Items.MENOTTES));
            case PICKPOCKET -> inv.addItem(Items.create(Items.GANTS));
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
        Component card = Glyphs.card(gp.camp());
        p.showTitle(Title.title(
                card != null ? card : Msg.mm("<" + color + ">" + capitalize(r.displayName())),
                card != null ? Msg.mm("<" + color + "><b>" + capitalize(r.displayName()) + "</b></" + color + "> <gray>• " + gp.camp().displayName())
                        : Msg.mm("<gray>Camp : " + gp.camp().displayName()),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofMillis(500))));
        Msg.raw(p, "<dark_gray>――――――――――――――――――――――");
        Msg.raw(p, "<gray>Tu es <" + color + "><b>" + r.displayName() + "</b></" + color + ">, camp <" + color + ">" + gp.camp().displayName() + "</" + color + ">.");
        Msg.raw(p, "<white>" + r.description());
        Msg.raw(p, "<gray>Objectif : <white>" + objective(gp));
        GamePlayer soulmate = gp.soulmate() == null ? null : players.get(gp.soulmate());
        if (soulmate != null) {
            Msg.raw(p, "<light_purple>❤ Ton âme sœur :</light_purple> <yellow>" + soulmate.name()
                    + "</yellow> <gray>(elle ne le sait pas, et tu ne connais pas son rôle).");
        }
        if (!gp.known().isEmpty()) {
            Msg.raw(p, "<gray>Tu connais :");
            for (UUID uuid : gp.known()) {
                GamePlayer other = players.get(uuid);
                if (other != null) {
                    Msg.raw(p, "<gray> • <yellow>" + other.name() + "</yellow> : " + other.role().displayName());
                }
            }
        }
        List<String> known = new ArrayList<>();
        for (Passage passage : arena.passages().values()) {
            if (knowsPassage(gp, passage)) {
                known.add(passage.displayName());
            }
        }
        if (!known.isEmpty()) {
            Msg.raw(p, "<light_purple>✦ Tu connais " + (known.size() > 1 ? "ces passages secrets" : "ce passage secret")
                    + " :</light_purple> <white>" + String.join(", ", known)
                    + ". <gray>Clic droit près de l'entrée ; on y court plus vite.");
        }
        Msg.raw(p, "<gray>Une <aqua>flamme bleue</aqua> marque l'entrée d'un passage secret.");
        String secret = secretChat.help(gp);
        if (secret != null) {
            Msg.raw(p, "<dark_red>✉ Chat secret :</dark_red> <white>" + secret);
        } else if (secretChat.muted()) {
            Msg.raw(p, "<gray>Le chat écrit est coupé pendant la soirée.");
        }
        Msg.raw(p, "<gray>Tous les horaires se lisent sur l'<white>heure de la soirée</white>, en haut et à droite (de 0:00 à " + Msg.time(t("deroule.fin")) + ").");
        Msg.raw(p, "<gray>Missions : suis la <gold>flèche</gold> en bas de l'écran et le <yellow>faisceau</yellow> au-dessus de la pièce.");
        int max = t("sanctions.expulsion-a");
        Msg.raw(p, "<gray>Chaque mission ou event raté = un avertissement"
                + (max > 0 ? " ; au " + max + "e, tu es expulsé(e) de la soirée." : "."));
        Msg.raw(p, "<dark_gray>――――――――――――――――――――――");
    }

    public String objective(Camp camp) {
        return switch (camp) {
            case MAFIA -> cfg().getBoolean("regles.mafia-doit-tuer-tous-les-traitres")
                    ? "garder le Parrain vivant et libre, et tuer tous les Traîtres."
                    : "garder le Parrain vivant et libre jusqu'au départ de la soirée.";
            case TRAITRES -> "tuer le Parrain avant la fin de la soirée.";
            case POLICE -> "arrêter le Parrain pendant la descente de police.";
            case NEUTRE -> "chacun son objectif secret : ouvrir le coffre, photographier un crime ou sauver son âme sœur.";
        };
    }

    /** L'objectif d'un joueur : celui de son camp, ou le sien pour les neutres. */
    public String objective(GamePlayer gp) {
        return switch (gp.role()) {
            case CAMBRIOLEUR -> "ouvrir le coffre-fort et repartir avec le butin.";
            case PAPARAZZI -> "photographier un meurtre et survivre.";
            case AMANT -> {
                GamePlayer mate = gp.soulmate() == null ? null : players.get(gp.soulmate());
                yield "que ton âme sœur" + (mate == null ? "" : ", " + mate.name() + ",") + " survive à la soirée.";
            }
            case PORTIER -> {
                GamePlayer model = gp.model() == null ? null : players.get(gp.model());
                yield gp.camp() == Camp.NEUTRE ? "tuer l'assassin de ton modèle" + (model == null ? "" : ", " + model.name()) + "."
                        : objective(gp.camp()) + (model == null ? "" : " Veille sur ton modèle, " + model.name() + ".");
            }
            default -> objective(gp.camp());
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
        duoMissions.secondTick();
        tickChannels();
        tickDrinks();
        tickSpecial();

        vineyardRevolver.secondTick();
        powers.tickWindows();
        prison.secondTick();
        weather.secondTick();
        cameras.secondTick();
        updateHud();
        if (toastEndAt > 0 ? second >= toastEndAt : second >= t("deroule.fin")) {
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
        }
    }

    // ------------------------------------------------------------------
    // Déroulé : events génériques
    // ------------------------------------------------------------------

    /** Un event du déroulé. room != null : event obligatoire (tout le monde doit s'y rendre). */
    public record TimedEvent(String key, int second, String name, Room room) {
    }

    private List<TimedEvent> buildSchedule() {
        List<TimedEvent> list = new ArrayList<>();
        list.add(new TimedEvent("toast-ouverture", t("deroule.toast-ouverture"), "Toast d'ouverture", gatherRoom("toast-ouverture", Room.SALON)));
        list.add(new TimedEvent("service-entree", t("deroule.service-entree"), "Service de l'entrée", gatherRoom("service-entree", Room.SALLE_A_MANGER)));
        list.add(new TimedEvent("livraison-vin", t("deroule.livraison-vin"), "Livraison du vin (cave ouverte)", null));
        list.add(new TimedEvent("service-plat", t("deroule.service-plat"), "Service du plat principal", gatherRoom("service-plat", Room.SALLE_A_MANGER)));
        list.add(new TimedEvent("partie-de-cartes", t("deroule.partie-de-cartes"), "Partie de cartes (fumoir ouvert)", null));
        list.add(new TimedEvent("service-dessert", t("deroule.service-dessert"), "Service du dessert", gatherRoom("service-dessert", Room.SALLE_A_MANGER)));
        list.add(new TimedEvent("dernier-toast", t("deroule.service-dessert") + t("deroule.dernier-toast-apres"), "Dernier toast", null));
        list.add(new TimedEvent("depart", t("deroule.depart"), "Départ de la soirée", gatherRoom("depart", Room.HALL)));
        list.add(new TimedEvent("fin", t("deroule.fin"), "Fin et révélations", null));
        if (cfg().getBoolean("revolver-vignes.actif", true) && vineyardRevolver.possible()) {
            list.add(new TimedEvent("revolver-vignes", t("revolver-vignes.seconde"), "Un revolver caché dans les vignes", null));
        }
        list.sort((a, b) -> Integer.compare(a.second(), b.second()));
        // Deux events obligatoires ne se marchent pas dessus : le second attend la fin du premier.
        int free = 0;
        for (int i = 0; i < list.size(); i++) {
            TimedEvent e = list.get(i);
            if (e.room() == null || e.key().equals("depart")) {
                continue;
            }
            int start = e.second() > free ? e.second() : (free / 5 + 1) * 5;
            list.set(i, new TimedEvent(e.key(), start, e.name(), e.room()));
            free = start + t("deroule.rassemblement");
        }
        list.sort((a, b) -> Integer.compare(a.second(), b.second()));
        return list;
    }

    /** La seconde de la prochaine distribution de missions solo, ou -1. */
    public int nextMissionAt() {
        int interval = Math.max(1, t("missions.intervalle"));
        int duo = duoMissions.plannedAt();
        for (int s = t("missions.premiere"); s < t("deroule.depart"); s += interval) {
            if (s > second && !gatheringSoon(s)) {
                return duo > second ? Math.min(s, duo) : s;
            }
        }
        return duo > second ? duo : -1;
    }

    /** Vrai si un event obligatoire commence entre maintenant et cette seconde. */
    boolean gatheringBefore(int until) {
        for (TimedEvent e : schedule) {
            if (e.room() != null && e.second() > second && e.second() <= until) {
                return true;
            }
        }
        return false;
    }

    private Room gatherRoom(String key, Room fallback) {
        String value = cfg().getString("rassemblements." + key);
        Room room = value == null ? null : Room.fromKey(value);
        if (room == null) {
            plugin.getLogger().warning("rassemblements." + key + " : pièce inconnue, " + fallback.key() + " utilisée.");
            return fallback;
        }
        return room;
    }

    /** Le prochain event du déroulé, ou null. */
    public TimedEvent nextEvent() {
        for (TimedEvent e : schedule) {
            if (e.second() > second) {
                return e;
            }
        }
        return null;
    }

    /** L'event obligatoire en cours (avant son échéance), ou null. */
    public TimedEvent activeGathering() {
        return activeGathering;
    }

    public int gatheringDeadline() {
        return gatheringDeadline;
    }

    private void runTimeline() {
        if (activeGathering != null && activeGathering.key().equals("toast-ouverture") && second == gatheringDeadline) {
            ambiance.toast();
        }
        int before = t("deroule.annonce-avant");
        for (TimedEvent e : schedule) {
            if (before > 0 && second == e.second() - before && !e.key().equals("fin")) {
                String where = e.room() == null ? "" : " <gray>→ rendez-vous dans <yellow>" + e.room().displayName() + "</yellow>";
                broadcast("<gold>Dans " + before + " s :</gold> " + e.name() + where);
                playAll(Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.0f);
            }
            if (second == e.second()) {
                startEvent(e);
            }
        }
        if (second == platePoisonSecond) {
            servePlates();
        }
        // Missions solo, toutes les X secondes tant que la soirée n'est pas finie
        int interval = Math.max(1, t("missions.intervalle"));
        int first = t("missions.premiere");
        if (!duoMissions.tryStart() && second >= first && second < t("deroule.depart") && (second - first) % interval == 0 && !gatheringSoon(second)) {
            assignMissions();
        }
    }

    /** Vrai si un event obligatoire commence bientôt : inutile de donner une mission qu'il remplacera. */
    private boolean gatheringSoon(int at) {
        int margin = t("missions.pas-avant-event");
        for (TimedEvent e : schedule) {
            if (e.room() != null && e.second() > at && e.second() - at < margin) {
                return true;
            }
        }
        return false;
    }

    private void startEvent(TimedEvent e) {
        switch (e.key()) {
            case "livraison-vin" -> {
                caveOpen = true;
                announce(e.name(), "La cave est ouverte à tous, pour le reste de la soirée");
                log.add(second, "Livraison du vin : la cave est ouverte.");
            }
            case "partie-de-cartes" -> {
                fumoirOpen = true;
                announce(e.name(), "Le fumoir reste ouvert. Le premier arrivé au fumoir gagne un petit quelque chose…");
            }
            case "revolver-vignes" -> vineyardRevolver.hide();
            case "dernier-toast" -> {
                announce("Dernier toast !", "Levez vos verres");
                ambiance.toast();
            }
            case "fin" -> {
            }
            default -> {
                if (e.room() != null) {
                    int deadline = e.key().equals("depart") ? t("deroule.fin") : second + t("deroule.rassemblement");
                    startGathering(e, deadline);
                    if (e.key().equals("depart")) {
                        prepareFinalToast();
                    }
                }
            }
        }
    }

    private void startGathering(TimedEvent e, int deadline) {
        if (e.key().equals("depart")) {
            prison.releaseAll(true); // tout le monde sort de prison pour le départ
        }
        activeGathering = e;
        gatheringDeadline = deadline;
        absentees.clear();
        int seconds = deadline - second;
        for (GamePlayer gp : alive()) {
            if (prison.jailed(gp)) {
                continue; // en prison : excusé
            }
            Player p = gp.player();
            Mission before = gp.mission();
            if (before != null && !before.done() && !before.gathering()) {
                Msg.send(p, "<gray>Ta mission « " + before.label() + " » est annulée par l'event, sans avertissement.");
            }
            gp.mission(new Mission(e.name(), e.room(), deadline, true));
            p.showTitle(Title.title(
                    Msg.mm("<gold>" + e.name()),
                    Msg.mm("<yellow>Tout le monde dans " + e.room().displayName() + " <gray>(" + seconds + " s)"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
        }
        if (!ambiance.gathering()) {
            playAll(Sound.BLOCK_BELL_USE, 1f, 0.8f);
        }
        String penalty = e.key().equals("depart") ? "" : " Les absents recevront un avertissement.";
        broadcast("<gold><b>" + e.name() + "</b></gold> : tout le monde dans <yellow>" + e.room().displayName()
                + "</yellow> avant " + Msg.time(deadline) + "." + penalty);
    }

    private void announce(String title, String subtitle) {
        for (GamePlayer gp : players.values()) {
            Player p = gp.player();
            if (p != null) {
                p.showTitle(Title.title(Msg.mm("<gold>" + title), Msg.mm("<gray>" + subtitle),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
            }
        }
        playAll(Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1f);
        broadcast("<gold>" + title + ".</gold> " + subtitle + ".");
    }

    // ------------------------------------------------------------------
    // Missions et sanctions
    // ------------------------------------------------------------------

    private void assignMissions() {
        for (GamePlayer gp : alive()) {
            if (prison.jailed(gp)) {
                continue;
            }
            Mission current = gp.mission();
            if (current != null && !current.done() && (current.gathering() || current.carMission() || current.duo())) {
                continue; // on ne remplace pas un rassemblement, la mission de la voiture ou une mission à deux
            }
            List<MissionPool.Entry> options = new ArrayList<>();
            for (MissionPool.Entry e : missionPool) {
                if (arena.cuboid(e.room()) != null && canEnter(gp, e.room()) && arena.roomAt(where(gp)) != e.room()) {
                    options.add(e);
                }
            }
            if (options.isEmpty()) {
                continue;
            }
            MissionPool.Entry e = options.get(random.nextInt(options.size()));
            int duration = t("missions.duree");
            gp.mission(new Mission(e.label(), e.room(), second + duration, false));
            Player p = gp.player();
            p.showTitle(Title.title(Msg.mm(""), Msg.mm("<yellow>Mission : " + e.label() + " <gray>(" + e.room().displayName() + ")"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))));
            Msg.send(p, "Nouvelle mission : <yellow>" + e.label() + "</yellow> dans <yellow>" + e.room().displayName()
                    + "</yellow>. <white>Tu as " + Msg.time(duration) + "</white> <gray>(jusqu'à " + Msg.time(second + duration)
                    + ") : vas-y en suivant la flèche, et restes-y " + t("missions.temps-sur-place") + " s.");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.4f);
        }
    }

    private void tickMissions() {
        int stay = t("missions.temps-sur-place");
        for (GamePlayer gp : alive()) {
            Mission m = gp.mission();
            if (m == null || m.done() || prison.jailed(gp)) {
                continue;
            }
            Player p = gp.player();
            if (!m.carMission() && !m.duo() && arena.roomAt(where(gp)) == m.room()) {
                m.tickInRoom();
                if (m.secondsInRoom() >= stay) {
                    completeMission(gp, m);
                    continue;
                }
            }
            int left = m.deadline() - second;
            if (left == 30 && !(m.gathering() && m.room() == Room.HALL)) {
                p.showTitle(Title.title(Msg.mm(""), Msg.mm("<gold>Plus que 30 s</gold> <gray>→</gray> <yellow>" + m.room().displayName()),
                        Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 1f);
            }
            if (left == 10 && !(m.gathering() && m.room() == Room.HALL)) {
                Msg.send(p, "<red>Plus que 10 s</red> pour : " + m.label() + " (" + m.room().displayName() + ").");
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            }
            if (second >= m.deadline() && !m.duo()) {
                failMission(gp, m);
            }
        }
        if (activeGathering != null && second >= gatheringDeadline) {
            if (!activeGathering.key().equals("depart") && cfg().getBoolean("sanctions.annoncer-absents")) {
                broadcast(absentees.isEmpty()
                        ? "<green>Tout le monde était là pour : " + activeGathering.name() + "."
                        : "<red>Absents à " + activeGathering.name().toLowerCase() + " :</red> <yellow>" + String.join(", ", absentees)
                        + "</yellow>. <gray>Ils brillent, tout le monde peut les voir.");
            }
            activeGathering = null;
            absentees.clear();
        }
    }

    public void completeMission(GamePlayer gp, Mission m) {
        m.done(true);
        Player p = gp.player();
        if (m.gathering()) {
            if (m.room() != Room.HALL) {
                p.sendActionBar(Msg.mm("<green>Présent : " + m.label()));
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.6f);
                merchant.reward(gp, true);
                grantExpose(gp);
                // Le premier présent ouvre la fenêtre du Portier (quelques secondes après lui).
                int first = firstAtGathering.computeIfAbsent(m.label(), k -> second);
                if (gp.role() == Role.CONSIGLIERE) {
                    consigliereReveal(gp);
                }
                if (gp.role() == Role.PORTIER && second - first <= t("roles.portier.fenetre")) {
                    Items.give(p, Items.create(Items.LISTE_INVITES));
                    p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1.2f);
                    Msg.send(p, "<gold>Tu es parmi les premiers arrivés :</gold> on te tend la liste des invités. "
                            + "<gray>Clic droit avec : choisis un invité, tu sauras combien de meurtres il a commis.");
                }
            }
            return;
        }
        Msg.send(p, "<green>Mission réussie : " + m.label() + ".");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        merchant.reward(gp, false);
        if (!ancientKeyFound && random.nextDouble() < cfg().getDouble("missions.chance-cle-ancienne")) {
            giveAncientKey(gp, "en faisant une mission");
        }
    }

    /** Le Parrain présent à un event obligatoire gagne un exposé : 3 rôles possibles pour un invité. */
    private void grantExpose(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.PARRAIN || gp.exposes() >= t("roles.parrain.exposes")) {
            return;
        }
        gp.addExpose();
        Items.give(p, Items.create(Items.EXPOSE));
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.8f);
        Msg.send(p, "<gold>Un homme à toi te glisse un exposé</gold> (" + gp.exposes() + "/" + t("roles.parrain.exposes")
                + "). <gray>Clic droit avec : choisis un invité, tu liras 3 rôles, dont le sien.");
    }

    private void failMission(GamePlayer gp, Mission m) {
        m.done(true);
        if (m.room() == Room.HALL && m.gathering() && activeGathering != null && activeGathering.key().equals("depart")) {
            return; // départ : vérifié à la fin
        }
        if (m.gathering()) {
            absentees.add(gp.name());
        }
        sanction(gp, m.label());
    }

    /** Avertissement qui monte : brillance, puis prison du sous-sol (ou lenteur sans prison), puis expulsion. */
    void sanction(GamePlayer gp, String missed) {
        gp.addWarning();
        int warnings = gp.warnings();
        int max = t("sanctions.expulsion-a");
        Player p = gp.player();
        log.add(second, gp.name() + " rate « " + missed + " » (avertissement " + warnings + (max > 0 ? "/" + max : "") + ").");
        if (max > 0 && warnings >= max) {
            broadcast("<red>Le Parrain en a assez :</red> <yellow>" + gp.name() + "</yellow> est expulsé(e) de la soirée.");
            kill(gp, null, "expulsé(e) de la soirée après " + warnings + " missions ratées",
                    "est expulsé(e) de la soirée pour comportement suspect");
            return;
        }
        int glow = t("sanctions.brillance");
        p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, glow * 20, 0, false, false, true));
        String extra = "";
        // Prison du sous-sol (2 avertissements par défaut) : 1 min en cellule, puis retour à 1 avertissement
        boolean jailed = prison.enabled() && warnings >= prison.threshold() && prison.jail(gp);
        if (jailed) {
            extra = " et tu pars en prison";
        } else if (warnings >= 2) {
            int slow = t("sanctions.lenteur");
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow * 20, 1, false, false, true));
            extra = " et tu es ralenti(e) " + slow + " s";
        }
        String counter = max > 0 ? warnings + "/" + max : String.valueOf(warnings);
        if (!jailed) { // la prison affiche déjà son propre titre
            p.showTitle(Title.title(Msg.mm("<red>Avertissement " + counter),
                    Msg.mm("<gray>Mission ratée : " + missed),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))));
        }
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 0.8f);
        String next = jailed ? "" : max <= 0 ? "" : (max - warnings == 1
                ? " <dark_red>Au prochain raté, tu es expulsé(e) de la soirée !"
                : " <gray>Au " + max + "e avertissement, tu es expulsé(e).");
        Msg.send(p, "<red>Mission ratée (" + missed + ").</red> Tu brilles " + glow + " s" + extra
                + ", tout le monde te voit à travers les murs." + next);
    }

    public void giveAncientKey(GamePlayer gp, String how) {
        if (ancientKeyFound) {
            return;
        }
        ancientKeyFound = true;
        gp.hasAncientKey(true);
        Items.give(gp.player(), Items.create(Items.CLE_ANCIENNE));
        Msg.send(gp.player(), "<gold>Tu as trouvé la clé ancienne !</gold> Elle ouvre les passages secrets : "
                + "leurs entrées sont maintenant marquées en violet pour toi.");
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
            String zone = arena.zoneAt(where(actor));
            if (!c.zone().equals(zone)) {
                Msg.send(p, "<red>Tu as quitté la pièce : action annulée.");
                remove.run();
                continue;
            }
            if (c.companion() != null) {
                Player target = c.companion().player();
                if (!c.companion().isAlive() || target == null || !c.zone().equals(arena.zoneAt(where(c.companion())))) {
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
                if (saveWithAntidote(gp, "ton verre")) {
                    continue;
                }
                kill(gp, get(gp.poisonedBy()), "empoisonné(e) pendant " + toast,
                        "a bu un verre empoisonné pendant " + toast);
            }
        }
    }

    private void servePlates() {
        for (GamePlayer gp : alive()) {
            if (gp.poisonedPlate()) {
                gp.poisonedPlate(false);
                if (saveWithAntidote(gp, "ton assiette")) {
                    continue;
                }
                kill(gp, get(gp.poisonedBy()), "assiette empoisonnée au plat principal",
                        "a mangé une assiette empoisonnée au plat principal");
            }
        }
    }

    /** L'antidote du Médecin sauve du poison, une fois. */
    private boolean saveWithAntidote(GamePlayer gp, String what) {
        if (!gp.antidote()) {
            return false;
        }
        gp.antidote(false);
        Player p = gp.player();
        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 8 * 20, 0, false, false, true));
        Msg.send(p, "<dark_green>Il y avait du poison dans " + what + "…</dark_green> mais l'antidote qu'on t'a donné t'a sauvé.");
        // Le Médecin qui le protégeait a sauvé quelqu'un : son pouvoir est perdu.
        for (GamePlayer medic : players.values()) {
            if (medic.role() == Role.MEDECIN && gp.uuid().equals(medic.protege())) {
                medic.protege(null);
                medic.powerUsed(true);
                if (medic.player() != null) {
                    Msg.send(medic.player(), "<green>Ton antidote vient de sauver " + gp.name() + " d'un empoisonnement.</green> <gray>Ton pouvoir est épuisé.");
                }
            }
        }
        log.add(second, "L'antidote du Médecin sauve <b>" + gp.name() + "</b> du poison.");
        return true;
    }

    private void tickSpecial() {
        // Fin de la coupure de courant
        if (blackoutUntil > 0 && second >= blackoutUntil) {
            blackoutUntil = 0;
            broadcast("<yellow>La lumière revient.");
            ambiance.blackoutEnd();
        }
        // Bonus de la partie de cartes : la clé ancienne pour le premier arrivé au fumoir
        if (fumoirOpen && !cardsBonusGiven) {
            for (GamePlayer gp : alive()) {
                if (arena.roomAt(where(gp)) == Room.FUMOIR) {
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
        if (activeGathering != null) {
            int total = Math.max(1, t("deroule.rassemblement"));
            int left = Math.max(0, gatheringDeadline - second);
            bossBar.color(BossBar.Color.RED);
            bossBar.name(Msg.mm("<red><b>⚠ " + activeGathering.name() + "</b></red> <gray>→</gray> <yellow>"
                    + activeGathering.room().displayName() + "</yellow> <gray>• reste <white>" + Msg.time(left)));
            bossBar.progress(Math.max(0f, Math.min(1f, left / (float) Math.max(total, gatheringDeadline - activeGathering.second()))));
        } else {
            int end = t("deroule.fin");
            int left = Math.max(0, end - second);
            bossBar.color(BossBar.Color.YELLOW);
            bossBar.name(Msg.mm("<gold>" + course.displayName() + "</gold> <gray>•</gray> <white>" + Msg.time(second)
                    + "</white> <gray>/ " + Msg.time(end)));
            bossBar.progress(Math.max(0f, Math.min(1f, left / (float) end)));
        }
        hud.secondTick();
        night.secondTick();
        ambiance.secondTick();
    }

    /** Le Consigliere présent à un event obligatoire apprend un nom de plus, dans la limite fixée selon la table. */
    private void consigliereReveal(GamePlayer consigliere) {
        if (!consigliere.isAlive() || consigliere.player() == null) {
            return;
        }
        int max = consigliereMax();
        int learned = 0;
        for (UUID id : consigliere.known()) {
            GamePlayer other = players.get(id);
            if (other != null && other.camp() == Camp.MAFIA) {
                learned++;
            }
        }
        if (learned >= max) {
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
        Msg.send(consigliere.player(), "<gold>Pendant l'event, on te glisse un nom :</gold> <yellow>" + found.name()
                + "</yellow> est " + found.role().displayName() + ". <gray>(" + (learned + 1) + "/" + max + ")");
        log.add(second, "Le Consigliere apprend que " + found.name() + " est " + found.role().displayName() + ".");
    }

    /** Nombre de noms que le Consigliere peut apprendre, selon le nombre de joueurs (roles.consigliere.revelations). */
    public int consigliereMax() {
        var section = cfg().getConfigurationSection("roles.consigliere.revelations");
        if (section == null) {
            return 2;
        }
        int best = -1;
        int bestValue = 0;
        int last = 0;
        int lastValue = 0;
        for (String key : section.getKeys(false)) {
            int upTo;
            try {
                upTo = Integer.parseInt(key.trim());
            } catch (NumberFormatException e) {
                continue;
            }
            int value = section.getInt(key);
            if (upTo >= players.size() && (best < 0 || upTo < best)) {
                best = upTo;
                bestValue = value;
            }
            if (upTo > last) {
                last = upTo;
                lastValue = value;
            }
        }
        return best >= 0 ? bestValue : lastValue;
    }

    /** Meurtres vraiment commis par ce joueur ce soir (les tentatives ratées ne comptent pas). */
    public int murders(GamePlayer gp) {
        int n = 0;
        for (GameLog.Kill k : log.kills()) {
            if (gp.uuid().equals(k.killer())) {
                n++;
            }
        }
        return n;
    }

    public UUID fakeParrain() { return fakeParrain; }
    public void fakeParrain(UUID v) { fakeParrain = v; }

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
            return caveOpen || gp.role() == Role.SOLDAT || gp.caveAccessUntil() > second;
        }
        if (room == Room.FUMOIR) {
            return fumoirOpen;
        }
        return false;
    }

    /** Vrai si le joueur peut ouvrir au moins un passage secret. */
    public boolean canUsePassages(GamePlayer gp) {
        for (Passage passage : arena.passages().values()) {
            if (canUsePassage(gp, passage)) {
                return true;
            }
        }
        return false;
    }

    /** Le joueur a son propre accès, ou le passage est ouvert à tous en ce moment. */
    public boolean canUsePassage(GamePlayer gp, Passage passage) {
        return passagesOpenUntil > second || passagesLeftOpen.getOrDefault(passage.id(), 0) > Bukkit.getCurrentTick()
                || ownsPassage(gp, passage);
    }

    /** Accès personnel : rôle qui connaît ce passage (passages.acces), clé ancienne, clé de ce passage, registre percé. */
    private boolean ownsPassage(GamePlayer gp, Passage passage) {
        return gp.hasAncientKey() || knowsPassage(gp, passage) || finds.opensPassage(gp, passage)
                || Finds.carries(gp, Items.passageKeyId(passage));
    }

    /**
     * Un joueur vient de prendre ce passage : s'il y a son propre accès, n'importe qui peut le suivre quelques secondes.
     * Ceux qui en profitent ne prolongent pas l'ouverture.
     */
    void passageUsed(GamePlayer gp, Passage passage) {
        int seconds = cfg().getInt("passages.ouvert-apres-usage", 5);
        if (seconds > 0 && ownsPassage(gp, passage)) {
            passagesLeftOpen.put(passage.id(), Bukkit.getCurrentTick() + seconds * 20);
        }
    }

    /** Le rôle connaît ce passage depuis le début de la partie. */
    public boolean knowsPassage(GamePlayer gp, Passage passage) {
        if (gp.role() == null) {
            return false;
        }
        return gp.role() == Role.GARDE
                || cfg().getStringList("passages.acces." + passage.id()).contains(RoleAssigner.key(gp.role()));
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
            if (zone.equals(arena.zoneAt(where(other)))) {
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

    public boolean caveOpen() { return caveOpen; }
    public void openCave() { caveOpen = true; }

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
    public Corpses corpses() {
        return corpses;
    }

    public void kill(GamePlayer victim, GamePlayer killer, String cause, String recap) {
        kill(victim, killer, cause, recap, false);
    }

    /** @param silent la mort n'est pas annoncée (pistolet à silencieux) */
    public void kill(GamePlayer victim, GamePlayer killer, String cause, String recap, boolean silent) {
        if (!victim.isAlive()) {
            return;
        }
        if (victim.roseShield() && !cause.startsWith("expulsé")) {
            saveWithRose(victim, killer, cause);
            return;
        }
        if (victim.medallion() && !cause.startsWith("expulsé")) {
            saveWithMedallion(victim, killer, cause);
            return;
        }
        cameras.leave(victim.uuid(), null); // revient devant les écrans : le corps tombe là
        victim.status(GamePlayer.Status.DEAD);
        if (killer != null) {
            killer.addKill();
        }
        log.kill(second, victim.uuid(), killer == null ? null : killer.uuid(), cause,
                victim.player() == null ? null : victim.player().getLocation());
        String who = killer == null ? "" : " (" + killer.role().displayName() + ", " + killer.name() + ")";
        log.add(second, "<b>" + victim.name() + "</b>, " + victim.role().displayName() + ", " + recap + who + ".");
        portierOnDeath(victim, killer);
        Player p = victim.player();
        Room room = p == null ? null : arena.roomAt(p.getLocation());
        channels.remove(victim.uuid());
        boolean announce = !silent && cfg().getBoolean("regles.annoncer-les-morts");
        boolean expelled = cause.startsWith("expulsé");
        boolean blood = !cause.contains("empoisonn") && !cause.contains("étrangl");
        // La mort n'est annoncée que quand quelqu'un d'autre que le tueur trouve le corps.
        boolean hidden = announce && p != null && !expelled && cfg().getBoolean("regles.cadavre-a-decouvrir", true);
        if (hidden) {
            hiddenBodies.put(victim.uuid(), new HiddenBody(victim, killer == null ? null : killer.uuid(), p.getLocation(), room));
        }
        if (p != null && !expelled) {
            corpses.spawn(p.getLocation(), victim.uuid(),
                    announce && !hidden ? bodyLabel(victim) : null, blood);
            if (hidden || cfg().getBoolean("indices.actifs", true) || byRole(Role.USURPATEUR) != null || byRole(Role.LEGISTE) != null || finds.treasure()) {
                corpses.makeSearchable(p.getLocation(), victim.uuid());
            }
            ambiance.death(p, announce && !hidden, blood);
        }
        if (p != null) {
            p.showTitle(Title.title(Msg.mm("<dark_red>Tu es mort"), Msg.mm("<gray>" + capitalize(cause))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1f, 1f);
            makeGhost(p);
        }
        if (announce && !hidden) {
            announceDeath(victim, room);
        }
        if (victim.role() == Role.PARRAIN && cfg().getBoolean("regles.fin-si-parrain-meurt", true)) {
            // Au tick suivant : l'action qui vient de le tuer se termine d'abord.
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (running() && victim.status() == GamePlayer.Status.DEAD && get(victim.uuid()) == victim) {
                    broadcast("<dark_red><b>Le Parrain est mort !</b></dark_red> <gray>La soirée s'arrête là.");
                    end();
                }
            });
        }
    }

    // ------------------------------------------------------------------
    // Portier : son modèle, puis la vengeance
    // ------------------------------------------------------------------

    /** Un mort : le Portier venge-t-il son modèle, ou vient-il de le perdre ? */
    private void portierOnDeath(GamePlayer victim, GamePlayer killer) {
        for (GamePlayer portier : players.values()) {
            if (portier.role() != Role.PORTIER || portier == victim) {
                continue;
            }
            Player pp = portier.player();
            // La vengeance : l'assassin de son modèle meurt de sa main (dague, ou toute autre arme).
            if (victim.uuid().equals(portier.vengeance()) && !portier.avenged()) {
                if (killer == portier) {
                    portier.avenged(true);
                    if (pp != null) {
                        pp.showTitle(Title.title(Msg.mm("<gray>Vengeance accomplie"), Msg.mm("<gray>" + victim.name() + " a payé")));
                        Msg.send(pp, "<gold>Ton modèle est vengé.</gold> <gray>Tu as rempli ton objectif.");
                    }
                    log.add(second, "Le Portier (" + portier.name() + ") venge son modèle en tuant <b>" + victim.name() + "</b>.");
                } else if (pp != null) {
                    Msg.send(pp, "<red>L'assassin de ton modèle est mort, mais pas de ta main.</red> <gray>Ta vengeance t'échappe.");
                }
                if (pp != null) {
                    Finds.removeOne(pp, Items.DAGUE);
                }
                continue;
            }
            // Le modèle meurt : le Portier quitte la famille, s'il y a un assassin à venger.
            if (!victim.uuid().equals(portier.model()) || !portier.isAlive() || portier.camp() != Camp.MAFIA) {
                continue;
            }
            if (killer == null || killer == portier) {
                if (pp != null) {
                    Msg.send(pp, "<gray>Ton modèle, " + victim.name() + ", a quitté la soirée sans que personne ne l'ait tué. Tu restes fidèle à la famille.");
                }
                continue;
            }
            portier.camp(Camp.NEUTRE);
            portier.vengeance(killer.uuid());
            if (pp != null) {
                Items.give(pp, Items.create(Items.DAGUE));
                pp.showTitle(Title.title(Msg.mm("<gray>" + victim.name() + " est mort"),
                        Msg.mm("<white>Tu quittes la famille : venge ton modèle"),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(600))));
                pp.playSound(pp.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.6f);
                Msg.send(pp, "<gray>Ton modèle, <yellow>" + victim.name() + "</yellow>, vient d'être tué. Tu deviens <white>neutre</white> : "
                        + "tu gagnes si tu tues son assassin. <gray>Ta dague ne frappe qu'une fois : si tu te trompes de personne, elle se brise. "
                        + "Ta liste des invités t'aide à savoir qui a déjà tué.");
            }
            log.add(second, "Le Portier (" + portier.name() + ") perd son modèle et quitte la famille pour le venger.");
        }
    }

    private static String bodyLabel(GamePlayer victim) {
        return "<dark_red>" + Glyphs.skull() + " " + victim.name();
    }

    private void announceDeath(GamePlayer victim, Room room) {
        broadcast(bodyLabel(victim) + "</dark_red> a été retrouvé mort" + (room == null ? "." : " dans " + room.displayName() + "."));
    }

    /** Cet invité clique sur un corps pas encore découvert (jamais le tueur). @return true si l'alerte est donnée. */
    public boolean discover(GamePlayer gp, UUID victimId) {
        HiddenBody body = hiddenBodies.get(victimId);
        if (body == null || gp.uuid().equals(body.killer())) {
            return false;
        }
        hiddenBodies.remove(victimId);
        corpses.label(body.at(), victimId, bodyLabel(body.victim()));
        ambiance.death(null, true, false);
        announceDeath(body.victim(), body.room());
        log.add(second, gp.name() + " découvre le corps de <b>" + body.victim().name() + "</b>.");
        return true;
    }

    // ------------------------------------------------------------------
    // Amant : la rose
    // ------------------------------------------------------------------

    /** La rose de l'Amant évite une mort, une fois. L'arme du tueur est quand même utilisée. */
    private void saveWithRose(GamePlayer victim, GamePlayer killer, String cause) {
        victim.roseShield(false);
        if (killer != null) {
            killer.addKill();
        }
        Player p = victim.player();
        if (p != null) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 8 * 20, 0, false, false, true));
            p.showTitle(Title.title(Msg.mm("<light_purple>❤"), Msg.mm("<gray>Tu as frôlé la mort… la rose t'a protégé(e)")));
            Msg.send(p, "<light_purple>Tu as frôlé la mort</light_purple> <gray>(" + cause + ")</gray>… mais la rose qu'on t'a offerte t'a protégé(e).");
        }
        if (killer != null && killer.player() != null) {
            Msg.send(killer.player(), "<red>Ta cible a survécu, comme protégée par quelqu'un…");
        }
        for (GamePlayer lover : players.values()) {
            if (lover.role() == Role.AMANT && victim.uuid().equals(lover.soulmate()) && lover.player() != null) {
                Msg.send(lover.player(), "<light_purple>❤ Ta rose vient de sauver " + victim.name() + ".");
            }
        }
        log.add(second, "La rose de l'Amant sauve <b>" + victim.name() + "</b> (" + cause + ")"
                + (killer == null ? "." : ", visé(e) par " + killer.name() + "."));
    }

    // ------------------------------------------------------------------
    // Le trésor : médaillon et fiole de résurrection
    // ------------------------------------------------------------------

    /** Le médaillon de la Madone évite une mort, une fois. L'arme du tueur est quand même utilisée. */
    private void saveWithMedallion(GamePlayer victim, GamePlayer killer, String cause) {
        victim.medallion(false);
        if (killer != null) {
            killer.addKill();
        }
        Player p = victim.player();
        if (p != null) {
            Finds.removeOne(p, Items.MEDAILLON);
            p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 8 * 20, 0, false, false, true));
            p.showTitle(Title.title(Msg.mm("<gold>La Madone veille"), Msg.mm("<gray>Ton médaillon t'a sauvé(e)")));
            p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.6f, 1.2f);
            Msg.send(p, "<gold>Tu aurais dû mourir</gold> <gray>(" + cause + ")</gray>… mais le médaillon de la Madone t'a sauvé(e). Il vient de se briser.");
        }
        if (killer != null && killer.player() != null) {
            Msg.send(killer.player(), "<red>Ta cible a survécu, comme protégée par le ciel…");
        }
        log.add(second, "Le médaillon de la Madone sauve <b>" + victim.name() + "</b> (" + cause + ")"
                + (killer == null ? "." : ", visé(e) par " + killer.name() + "."));
    }

    /** Clic droit sur un cadavre avec la fiole : le mort revient à la vie, avec les objets de son rôle. */
    public void revive(GamePlayer gp, UUID victimId) {
        Player p = gp.player();
        GamePlayer victim = players.get(victimId);
        if (p == null || victim == null || victim == gp) {
            return;
        }
        Player v = victim.player();
        if (victim.status() != GamePlayer.Status.DEAD || v == null) {
            Msg.send(p, "<gray>" + victim.name() + " ne peut plus revenir.");
            return;
        }
        if (!Finds.removeOne(p, Items.FIOLE)) {
            return;
        }
        corpses.remove(victimId);
        hiddenBodies.remove(victimId);
        victim.status(GamePlayer.Status.ALIVE);
        victim.mission(null);
        v.setSpectatorTarget(null);
        preparePlayer(v);
        v.teleport(p.getLocation());
        giveRoleItems(victim);
        if (second >= t("deroule.depart") && victim.role() == Role.PARRAIN && !toastRaised && finalToastEnabled()) {
            Items.give(v, Items.create(Items.VERRE_TOAST));
        }
        if (cfg().getBoolean("fiche-role.active")) {
            RoleSheet.give(this, victim);
        }
        manorMap.give(victim);
        night.refresh(victim);
        v.getWorld().spawnParticle(org.bukkit.Particle.TOTEM_OF_UNDYING, v.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.2);
        v.getWorld().playSound(v.getLocation(), Sound.ITEM_TOTEM_USE, 0.7f, 1f);
        v.showTitle(Title.title(Msg.mm("<green>Tu reviens à la vie"), Msg.mm("<gray>Grâce à " + gp.name())));
        Msg.send(v, "<green>" + gp.name() + " te ramène à la vie !</green> <gray>Tu reprends ton rôle : " + victim.role().displayName() + ".");
        Msg.send(p, "<green>" + victim.name() + " revient à la vie.");
        broadcast("<green>" + victim.name() + " est revenu(e) d'entre les morts !");
        log.add(second, "<b>" + gp.name() + "</b> ramène <b>" + victim.name() + "</b> à la vie avec la fiole de résurrection.");
    }

    /** Clic droit sur un cadavre avec la trousse : le Légiste apprend le camp du tueur. */
    public void autopsy(GamePlayer gp, UUID victimId) {
        Player p = gp.player();
        GamePlayer victim = players.get(victimId);
        if (p == null || victim == null || gp.role() != Role.LEGISTE) {
            return;
        }
        GamePlayer killer = null;
        for (GameLog.Kill k : log.kills()) {
            if (k.victim().equals(victimId)) {
                killer = k.killer() == null ? null : players.get(k.killer());
            }
        }
        p.playSound(p.getLocation(), Sound.ITEM_BRUSH_BRUSHING_GENERIC, 0.8f, 1f);
        if (killer == null) {
            Msg.send(p, "<blue>Autopsie de " + victim.name() + " :</blue> <gray>aucune trace d'un tueur.");
            return;
        }
        Camp camp = killer.camp();
        Msg.send(p, "<blue>Autopsie de " + victim.name() + " :</blue> le tueur est du côté de <" + camp.colorTag() + ">"
                + camp.displayName() + "</" + camp.colorTag() + ">.");
        log.add(second, "Le Légiste (" + gp.name() + ") autopsie " + victim.name() + " : le tueur est du côté de " + camp.displayName() + ".");
    }

    // ------------------------------------------------------------------
    // Indices sur les cadavres
    // ------------------------------------------------------------------

    /** Le miroir de la Madone : tout le monde apprend le camp de ce mort. */
    public void mirror(GamePlayer gp, UUID victimId) {
        Player p = gp.player();
        GamePlayer victim = players.get(victimId);
        if (p == null || victim == null) {
            return;
        }
        if (hiddenBodies.containsKey(victimId)) {
            Msg.send(p, "<red>Le miroir reste noir.</red> <gray>Attends que quelqu'un d'autre découvre ce corps.");
            return;
        }
        if (!Finds.removeOne(p, Items.MIROIR)) {
            return;
        }
        Camp camp = victim.camp();
        String side = "<" + camp.colorTag() + ">" + (camp == Camp.NEUTRE ? "d'aucun camp" : "du côté de " + camp.displayName()) + "</" + camp.colorTag() + ">";
        for (GamePlayer other : players.values()) {
            if (other.player() != null) {
                other.player().showTitle(Title.title(Msg.mm("<gold>Le miroir de la Madone"), Msg.mm("<white>" + victim.name() + " était " + side)));
            }
        }
        playAll(Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 0.8f);
        broadcast("<gold>Le miroir de la Madone a parlé :</gold> <white>" + victim.name() + " était " + side + ".");
        log.add(second, gp.name() + " utilise le miroir de la Madone : <b>" + victim.name() + "</b> était " + side + ".");
    }

    /** La cloche d'alarme : tous les invités se retrouvent dans le hall. */
    void ringBell(GamePlayer gp) {
        Player p = gp.player();
        Location hall = arena.point("hall");
        if (p == null || hall == null || prison.jailed(gp)) {
            return;
        }
        if (activeGathering() != null || descentAgent() != null) {
            Msg.send(p, "<red>Pas maintenant :</red> <gray>la cloche ne sonne pas pendant un event.");
            return;
        }
        if (!Finds.removeOne(p, Items.CLOCHE)) {
            return;
        }
        for (GamePlayer other : alive()) {
            if (!prison.jailed(other)) {
                cameras.leave(other.uuid(), null);
                other.player().closeInventory();
                other.player().leaveVehicle();
                other.player().teleport(hall);
            }
        }
        playAll(Sound.BLOCK_BELL_USE, 1f, 0.7f);
        broadcast("<gold><b>La cloche d'alarme sonne !</b></gold> <gray>Tout le monde se retrouve dans le hall.");
        log.add(second, gp.name() + " sonne la cloche d'alarme : tout le monde est ramené dans le hall.");
    }

    /** Vrai si un corps pas encore découvert est aux pieds de cet invité (jamais pour le tueur). */
    public boolean freshBodyNear(GamePlayer gp, Location here) {
        for (HiddenBody body : hiddenBodies.values()) {
            if (!gp.uuid().equals(body.killer()) && arena.near(here, body.at(), 3)) {
                return true;
            }
        }
        return false;
    }

    /** Un invité fouille un corps : il trouve un indice sur la façon dont la victime est morte. */
    public void searchBody(GamePlayer gp, UUID victimId) {
        Player p = gp.player();
        GamePlayer victim = players.get(victimId);
        if (p == null || victim == null || victim == gp || !cfg().getBoolean("indices.actifs", true)) {
            return;
        }
        GameLog.Kill kill = null;
        for (GameLog.Kill k : log.kills()) {
            if (k.victim().equals(victimId)) {
                kill = k;
            }
        }
        if (kill != null && gp.uuid().equals(kill.killer())) {
            p.sendActionBar(Msg.mm("<gray>Tu sais déjà comment " + victim.name() + " est mort… Éloigne-toi avant qu'on te voie."));
            return;
        }
        if (!gp.searchedBodies().add(victimId)) {
            Msg.send(p, "<gray>Tu as déjà fouillé le corps de " + victim.name() + ".");
            return;
        }
        Clue clue = Clue.fromCause(kill == null ? null : kill.cause());
        gp.addClue();
        Items.give(p, Items.clue(clue.material(), clue.itemName(),
                "Trouvé sur le corps de " + victim.name() + ".", clue.hint(), clue.meaning()));
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 0.8f);
        p.sendActionBar(Msg.mm("<gold>Indice : <white>" + clue.itemName()));
        Msg.send(p, "<gold>Tu fouilles le corps de " + victim.name() + "</gold> et trouves <yellow>" + clue.shortName()
                + "</yellow>. <gray>" + clue.meaning());
        log.add(second, gp.name() + " fouille le corps de " + victim.name() + " et trouve " + clue.shortName() + ".");
    }

    // ------------------------------------------------------------------
    // Usurpateur : apprendre le rôle d'un mort
    // ------------------------------------------------------------------

    /** Clic droit sur un cadavre avec le masque : l'Usurpateur apprend le rôle du mort (une fois, rechargeable au Marchand). */
    public void learnRole(GamePlayer gp, UUID victimId) {
        Player p = gp.player();
        GamePlayer victim = players.get(victimId);
        if (p == null || victim == null || victim == gp || gp.role() != Role.USURPATEUR) {
            return;
        }
        if (gp.known().contains(victimId)) {
            Msg.send(p, "<gray>Tu sais déjà que " + victim.name() + " était " + victim.role().displayName() + ".");
            return;
        }
        if (gp.powerUsed()) {
            Msg.send(p, "<red>Ton masque a déjà servi.</red> <gray>Le Marchand peut le recharger (Deuxième usage).");
            return;
        }
        gp.powerUsed(true);
        gp.known().add(victimId);
        String color = victim.camp().colorTag();
        p.showTitle(Title.title(Msg.mm("<" + color + ">" + capitalize(victim.role().displayName())), Msg.mm("<gray>C'était le rôle de " + victim.name())));
        Msg.send(p, "<gold>Ton masque te révèle que " + victim.name() + " était</gold> <" + color + ">" + victim.role().displayName()
                + "</" + color + "> <gray>(" + victim.camp().displayName() + ").");
        p.playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 0.8f);
        log.add(second, "L'Usurpateur (" + gp.name() + ") apprend le rôle de <b>" + victim.name() + "</b> : " + victim.role().displayName() + ".");
    }

    // ------------------------------------------------------------------
    // Toast final : le Parrain trinque dans le hall, dernière chance des Traîtres
    // ------------------------------------------------------------------

    public boolean toastRaised() { return toastRaised; }

    /** La pièce du toast final : celle du départ (le hall). */
    public Room toastRoom() {
        for (TimedEvent e : schedule) {
            if (e.key().equals("depart") && e.room() != null) {
                return e.room();
            }
        }
        return Room.HALL;
    }

    private boolean finalToastEnabled() {
        return cfg().getBoolean("toast-final.actif", true);
    }

    /** Au départ : le Parrain reçoit le verre du toast, les Traîtres vivants la dernière balle. */
    private void prepareFinalToast() {
        GamePlayer parrain = byRole(Role.PARRAIN);
        if (!finalToastEnabled() || parrain == null || !parrain.isAlive() || parrain.player() == null) {
            return;
        }
        String room = toastRoom().displayName();
        Items.give(parrain.player(), Items.create(Items.VERRE_TOAST));
        Msg.send(parrain.player(), "<gold><b>À toi de porter le toast final !</b></gold> Dans " + room
                + ", fais un clic droit avec ton verre avant " + Msg.time(t("deroule.fin")) + "."
                + (cfg().getBoolean("toast-final.obligatoire", true) ? " <red>Sans toast, la Mafia perd." : ""));
        for (GamePlayer t : byCamp(Camp.TRAITRES)) {
            if (t.isAlive() && t.player() != null) {
                Items.give(t.player(), Items.create(Items.DERNIERE_BALLE));
                Msg.send(t.player(), "<red><b>Dernière chance :</b></red> quand le Parrain lèvera son verre dans " + room
                        + ", vous aurez " + t("toast-final.duree") + " s pour l'abattre. <gray>Une seule balle pour tous les Traîtres : ne vous trompez pas de cible.");
            }
        }
        broadcast("<gold>Le Parrain va porter le toast final dans " + room + ".</gold> <gray>Tout le monde y est attendu.");
    }

    /** Le Parrain lève son verre : la soirée se termine après la dernière chance des Traîtres. */
    public void raiseToast(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.PARRAIN || toastRaised || p == null) {
            return;
        }
        if (second < t("deroule.depart")) {
            Msg.send(p, "<gray>Le toast final se porte au départ de la soirée.");
            return;
        }
        Room room = toastRoom();
        if (arena.roomAt(p.getLocation()) != room) {
            Msg.send(p, "<red>Le toast se porte dans " + room.displayName() + ".");
            return;
        }
        toastRaised = true;
        int window = Math.max(3, t("toast-final.duree"));
        toastEndAt = second + window;
        p.getInventory().removeItem(Items.create(Items.VERRE_TOAST));
        ambiance.toast();
        playAll(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        p.getWorld().spawnParticle(org.bukkit.Particle.NOTE, p.getLocation().add(0, 2.3, 0), 12, 0.4, 0.3, 0.4, 1);
        p.getWorld().spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.2, 0), 25, 0.5, 0.6, 0.5, 0);
        boolean reveal = cfg().getBoolean("toast-final.reveler-parrain", false);
        if (reveal) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, window * 20, 0, false, false, true));
        }
        for (GamePlayer other : players.values()) {
            Player o = other.player();
            if (o != null) {
                o.showTitle(Title.title(Msg.mm("<gold>« À la famille ! »"),
                        Msg.mm(reveal ? "<yellow>Don " + gp.name() + " lève son verre" : "<gray>Le Parrain lève son verre…"),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
            }
        }
        broadcast("<gold><b>Toast final !</b></gold> Le Parrain lève son verre dans " + room.displayName()
                + ". <red>La soirée se termine dans " + window + " s.");
        log.add(second, "Le Parrain (" + gp.name() + ") porte le toast final dans " + room.displayName() + ".");
    }

    /** Un Traître tire la dernière balle pendant le toast final. */
    public void fireLastBullet(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        if (p == null || gp.camp() != Camp.TRAITRES) {
            return;
        }
        if (lastBulletFired) {
            Msg.send(p, "<red>La dernière balle a déjà été tirée.");
            return;
        }
        if (!toastRaised) {
            Msg.send(p, "<gray>Attends que le Parrain lève son verre.");
            return;
        }
        Room room = toastRoom();
        Player victim = target.player();
        double range = cfg().getDouble("toast-final.portee", 10);
        if (victim == null || arena.roomAt(p.getLocation()) != room || arena.roomAt(victim.getLocation()) != room) {
            Msg.send(p, "<red>Toi et ta cible devez être dans " + room.displayName() + ".");
            return;
        }
        if (victim.getLocation().distance(p.getLocation()) > range || !p.hasLineOfSight(victim)) {
            Msg.send(p, "<red>Trop loin : ta cible doit être à moins de " + (int) range + " blocs, en vue.");
            return;
        }
        lastBulletFired = true;
        for (GamePlayer t : byCamp(Camp.TRAITRES)) {
            if (t.player() != null) {
                t.player().getInventory().removeItem(Items.create(Items.DERNIERE_BALLE));
            }
        }
        playAll(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.5f);
        p.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.6)),
                12, 0.05, 0.05, 0.05, 0.02);
        p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 30 * 20, 0, false, false, true));
        broadcast("<dark_red>Un coup de feu interrompt le toast !");
        if (merchant.stopBullet(target)) {
            log.add(second, gp.name() + " (" + gp.role().displayName() + ") tire la dernière balle sur " + target.name()
                    + ", sauvé(e) par son gilet.");
            return;
        }
        kill(target, gp, "abattu(e) d'une balle pendant le toast final", "est abattu(e) d'une balle pendant le toast final");
        if (target.role() == Role.PARRAIN && !target.isAlive()) {
            toastEndAt = Math.min(toastEndAt, second + 3);
        }
    }

    public void arrest(GamePlayer target, GamePlayer agent) {
        cameras.leave(target.uuid(), null);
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
        finds.drop(p); // ses trouvailles restent par terre
        // La lampe torche reste sur place : un autre invité pourra la ramasser.
        for (var stack : p.getInventory().getContents()) {
            if (stack != null && Items.LAMPE_TORCHE.equals(Items.idOf(stack))) {
                p.getWorld().dropItemNaturally(p.getLocation(), stack);
            }
        }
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
        cameras.leave(p.getUniqueId(), null);
        lobby.remove(p.getUniqueId());
        GamePlayer gp = get(p);
        if (gp != null) {
            night.clearVision(p); // sinon l'Obscurité lui reste à sa prochaine connexion
        }
        if (gp != null && running() && gp.isAlive()) {
            finds.drop(p);
            gp.status(GamePlayer.Status.LEFT);
            channels.remove(gp.uuid());
            log.add(second, gp.name() + " quitte la soirée en douce (déconnexion).");
            broadcast("<gray>" + gp.name() + " a quitté la soirée.");
        }
    }

    public void onJoin(Player p) {
        GamePlayer gp = get(p);
        if (gp == null || state == State.LOBBY) {
            if (plugin.lobbyRoom() != null) {
                plugin.lobbyRoom().onJoin(p);
            }
            return;
        }
        if (state != State.LOBBY) {
            p.setGameMode(GameMode.SPECTATOR);
            if (bossBar != null) {
                p.showBossBar(bossBar);
            }
            if (state == State.RUNNING) {
                ambiance.rejoin(p);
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
        finds.scoreBottle();
        state = State.ENDING;
        ghostVision.stop();
        cameras.stop();
        prison.releaseAll(true);
        channels.clear();
        descentAgent = null;
        for (GamePlayer gp : players.values()) {
            if (gp.player() != null) {
                night.clearVision(gp.player());
            }
        }
        ambiance.revelation();
        EndScreen.reveal(this);
        int delay = t("fin-retour-lobby");
        Bukkit.getScheduler().runTaskLater(plugin, this::reset, delay * 20L);
    }

    public boolean inHall(GamePlayer gp) {
        Player p = gp.player();
        return p != null && arena.roomAt(where(gp)) == Room.HALL;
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
        cameras.stop();
        ghostVision.stop();
        prison.clear();
        vineyardRevolver.clear();
        finds.clear();
        casino.clear();
        paintings.clear();
        riddles.clear();
        if (hud != null) {
            hud.stop();
            weather.stop();
            night.stop();
            ambiance.stop();
            hud = null;
        }
        corpses.clear();
        merchant.remove();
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
        List<Player> back = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.player() != null) {
                back.add(gp.player());
            }
        }
        players.clear();
        channels.clear();
        state = State.LOBBY;
        // Retour dans la salle d'attente : objets du lobby, et réinscription pour la prochaine soirée.
        for (Player p : back) {
            if (cfg().getBoolean("lobby.reinscription-auto") && lobby.size() < t("joueurs.maximum")) {
                lobby.add(p.getUniqueId());
            }
            if (plugin.lobbyRoom() != null) {
                plugin.lobbyRoom().prepare(p);
            }
        }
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
