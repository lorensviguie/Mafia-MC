package fr.lorens.mafiamc.shop;

import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

/**
 * Le Marchand : un PNJ caché dans la villa. Les missions rapportent de l'or,
 * qu'on dépense chez lui. Tous les prix sont dans la section « marchand » de config.yml.
 */
public class Merchant {

    /** Un objet en vente. La clé est celle de marchand.objets dans config.yml. */
    public enum Offer {
        REVOLVER("revolver", Material.IRON_NUGGET, "Revolver",
                "Une seule balle. Clic droit sur un joueur proche et en vue.",
                "Le coup de feu s'entend partout, et le tireur brille."),
        DEUXIEME_USAGE("deuxieme-usage", Material.EXPERIENCE_BOTTLE, "Deuxième usage",
                "Recharge ton pouvoir à usage unique",
                "(poison, coupure, piège, antidote, masque, menottes…)."),
        LAMPE("lampe-torche", Material.LANTERN, "Lampe torche",
                "Tiens-la en main pour éclairer", "autour de toi dans le noir."),
        GILET("gilet", Material.LEATHER_CHESTPLATE, "Gilet pare-balles",
                "Tu survis à une balle.", "Personne ne sait que tu le portes."),
        POT_DE_VIN("pot-de-vin", Material.GOLD_INGOT, "Pot-de-vin",
                "Efface un avertissement", "de mission ratée."),
        PASSE_CAVE("passe-cave", Material.TRIPWIRE_HOOK, "Passe pour la cave",
                "Clic droit : la cave s'ouvre", "pour toi seul quelques instants."),
        TELEPHONE("telephone", Material.CLOCK, "Jeton de téléphone",
                "Au bureau, seul : un appel anonyme", "pour glisser une rumeur à tout le monde."),
        CLOCHE("cloche", Material.BELL, "Cloche d'alarme",
                "Clic droit : tous les invités", "sont téléportés dans le hall."),
        INDICE_REVOLVER("indice-revolver", Material.CROSSBOW, "Indice : le revolver des vignes",
                "Le Marchand te dit où chercher", "le revolver, si personne ne l'a trouvé."),
        INDICE_PELLE("indice-pelle", Material.IRON_SHOVEL, "Indice : la pelle",
                "Le Marchand te dit où chercher", "la pelle, si personne ne l'a trouvée."),
        INDICE_CARTE("indice-carte", Material.MAP, "Indice : la carte au trésor",
                "Le Marchand te dit où chercher", "la carte au trésor, si personne ne l'a trouvée.");

        private final String key;
        private final Material icon;
        private final String label;
        private final String line1;
        private final String line2;

        Offer(String key, Material icon, String label, String line1, String line2) {
            this.key = key;
            this.icon = icon;
            this.label = label;
            this.line1 = line1;
            this.line2 = line2;
        }

        public String key() { return key; }
        public Material icon() { return icon; }
        public String label() { return label; }
        public String line1() { return line1; }
        public String line2() { return line2; }
    }

    /** Rôles dont le pouvoir s'utilise une fois, et qu'on peut recharger. */
    private static final List<Role> RECHARGEABLE = List.of(Role.FEMME, Role.CUISINIER, Role.NEVEU, Role.CHAUFFEUR,
            Role.GARDE, Role.MEDECIN, Role.AGENT, Role.JARDINIER, Role.USURPATEUR, Role.BRIGADIER);

    /** Rôles qui tuent déjà (option « tueurs » du revolver). */
    private static final List<Role> KILLERS = List.of(Role.FEMME, Role.CUISINIER, Role.NEVEU, Role.CHAUFFEUR,
            Role.GARDE, Role.JARDINIER);

    private final Game game;
    private Villager npc;
    /** Ventes de la soirée, tous joueurs confondus (pour le stock). */
    private final java.util.Map<Offer, Integer> sold = new java.util.EnumMap<>(Offer.class);
    /** Joueurs au téléphone : seconde de la partie jusqu'à laquelle ils peuvent écrire leur rumeur. */
    private final java.util.Map<java.util.UUID, Integer> rumorUntil = new java.util.concurrent.ConcurrentHashMap<>();

    public Merchant(Game game) {
        this.game = game;
    }

    // ------------------------------------------------------------------
    // Le PNJ
    // ------------------------------------------------------------------

    public boolean enabled() {
        return game.cfg().getBoolean("marchand.actif", true);
    }

    public void spawn() {
        remove();
        sold.clear();
        rumorUntil.clear();
        if (!enabled()) {
            return;
        }
        Location at = game.arena().point("marchand");
        if (at == null) {
            at = fromVillaPlan();
        }
        if (at == null) {
            at = game.arena().point("accueil");
        }
        if (at == null) {
            return;
        }
        npc = at.getWorld().spawn(at, Villager.class, v -> {
            v.customName(Msg.mm("<gold>Le Marchand"));
            v.setCustomNameVisible(true);
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setCollidable(false);
            v.setPersistent(false);
            v.setProfession(Villager.Profession.CLERIC);
            v.setVillagerType(Villager.Type.SAVANNA);
        });
    }

    /** Dit à tout le monde qu'un Marchand est dans la villa, sans dire où. */
    public void announce() {
        if (npc == null) {
            return;
        }
        game.broadcast("<gold>On murmure qu'un Marchand s'est glissé dans le domaine.</gold> <gray>Chaque mission réussie "
                + "te rapporte de l'or : trouve-le pour le dépenser.");
    }

    /**
     * Villa construite avant l'arrivée du Marchand : sa place (chai de la bodega) se déduit du hall,
     * si le bloc y est libre. Sur une autre carte, on renvoie null (il s'installe alors à l'accueil).
     */
    private Location fromVillaPlan() {
        Location hall = game.arena().point("hall");
        if (hall == null || hall.getWorld() == null) {
            return null;
        }
        Location at = new Location(hall.getWorld(), hall.getX() + 18.5, hall.getY() - 8, hall.getZ() + 55, 180f, 0f);
        if (at.getBlock().isPassable() && at.clone().add(0, 1, 0).getBlock().isPassable()
                && at.clone().add(0, -1, 0).getBlock().getType().isSolid()) {
            return at;
        }
        return null;
    }

    public void remove() {
        if (npc != null) {
            npc.remove();
            npc = null;
        }
    }

    public boolean is(Entity entity) {
        return npc != null && npc.equals(entity);
    }

    public Location location() {
        return npc == null ? null : npc.getLocation();
    }

    public void open(GamePlayer gp) {
        Player p = gp.player();
        if (game.cfg().getBoolean("marchand.ferme-pendant-events") && game.activeGathering() != null) {
            Msg.send(p, "<gray>Le Marchand range ses affaires : <i>« Pas pendant le service. Reviens après. »");
            return;
        }
        p.openInventory(new ShopMenu(this, gp).getInventory());
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_TRADE, 0.8f, 0.9f);
    }

    // ------------------------------------------------------------------
    // L'or
    // ------------------------------------------------------------------

    public void giveStartingGold(GamePlayer gp) {
        gp.addGold(game.t("marchand.or-de-depart"));
    }

    public void reward(GamePlayer gp, boolean gathering) {
        pay(gp, game.t(gathering ? "marchand.or-par-event" : "marchand.or-par-mission"), gathering);
    }

    /** Or gagné en dehors des missions habituelles. */
    public void pay(GamePlayer gp, int amount) {
        pay(gp, amount, false);
    }

    private void pay(GamePlayer gp, int amount, boolean quiet) {
        if (!enabled() || amount <= 0) {
            return;
        }
        gp.addGold(amount);
        Player p = gp.player();
        if (p != null && !quiet) {
            Msg.send(p, "<gold>+" + amount + " or</gold> <gray>(" + gp.gold() + " en poche)");
        }
    }

    // ------------------------------------------------------------------
    // La boutique
    // ------------------------------------------------------------------

    public int price(Offer o) {
        return game.cfg().getInt("marchand.objets." + o.key() + ".prix");
    }

    public int max(Offer o) {
        return game.cfg().getInt("marchand.objets." + o.key() + ".max");
    }

    /** Stock de la soirée (0 = illimité). */
    public int stock(Offer o) {
        return game.cfg().getInt("marchand.objets." + o.key() + ".stock");
    }

    public int left(Offer o) {
        return Math.max(0, stock(o) - sold.getOrDefault(o, 0));
    }

    /** Raison pour laquelle le joueur ne peut pas acheter l'objet, ou null s'il peut. */
    public String refusal(GamePlayer gp, Offer o) {
        if (max(o) <= 0) {
            return "Plus en vente";
        }
        if (gp.purchases(o.key()) >= max(o)) {
            return "Tu en as déjà acheté le maximum";
        }
        if (stock(o) > 0 && left(o) <= 0) {
            return "Rupture de stock";
        }
        switch (o) {
            case REVOLVER -> {
                if (!canBuyRevolver(gp)) {
                    return "Le Marchand ne te le vend pas";
                }
            }
            case DEUXIEME_USAGE -> {
                if (!RECHARGEABLE.contains(gp.role())) {
                    return "Ton rôle n'a pas de pouvoir à usage unique";
                }
                if (!powerSpent(gp)) {
                    return "Ton pouvoir est encore prêt";
                }
            }
            case GILET -> {
                if (gp.vest()) {
                    return "Tu portes déjà un gilet";
                }
            }
            case PASSE_CAVE -> {
                if (game.caveOpen()) {
                    return "La cave est déjà ouverte à tous";
                }
            }
            case INDICE_REVOLVER, INDICE_PELLE, INDICE_CARTE -> {
                if (hidden(o) == null) {
                    return o == Offer.INDICE_REVOLVER && game.second() < game.t("revolver-vignes.seconde")
                            ? "Pas encore : reviens quand le revolver sera caché" : "Trop tard : quelqu'un l'a déjà, ou il n'y en a pas";
                }
            }
            case POT_DE_VIN -> {
                if (gp.warnings() == 0) {
                    return "Tu n'as aucun avertissement";
                }
            }
            default -> {
            }
        }
        if (gp.gold() < price(o)) {
            return "Pas assez d'or";
        }
        return null;
    }

    /** L'endroit de ce dont parle cet indice, ou null si ce n'est plus (ou pas encore) caché. */
    private Location hidden(Offer o) {
        return switch (o) {
            case INDICE_REVOLVER -> game.vineyardRevolver().location();
            case INDICE_PELLE -> game.finds().hidden(fr.lorens.mafiamc.game.Finds.Kind.PELLE);
            case INDICE_CARTE -> game.finds().hidden(fr.lorens.mafiamc.game.Finds.Kind.CARTE);
            default -> null;
        };
    }

    private void tellHint(GamePlayer gp, Offer o) {
        String where = game.finds().describe(hidden(o));
        String what = o == Offer.INDICE_REVOLVER ? "le revolver" : o == Offer.INDICE_PELLE ? "la pelle" : "la carte au trésor";
        Msg.send(gp.player(), "<gold>Le Marchand te souffle :</gold> <yellow>« Cherche " + what + " " + where + ". »");
        gp.player().getInventory().addItem(Items.clue(Material.PAPER, o.label(), Game.capitalize(where) + ".", "Noté à " + Msg.time(game.second()) + "."));
    }

    private boolean canBuyRevolver(GamePlayer gp) {
        String who = game.cfg().getString("marchand.revolver.acheteurs", "tous");
        return switch (who) {
            case "traitres-police" -> gp.camp() == Camp.TRAITRES || gp.camp() == Camp.POLICE;
            case "tueurs" -> KILLERS.contains(gp.role());
            default -> true;
        };
    }

    /** Vrai si le pouvoir à usage unique du joueur a déjà servi. */
    public boolean powerSpent(GamePlayer gp) {
        return switch (gp.role()) {
            case JARDINIER -> gp.kills() >= 1 + gp.bonusUses();
            case NEVEU -> gp.powerUsed() && gp.kills() >= 1 + gp.bonusUses();
            case GARDE -> gp.powerUsed() || gp.kills() >= game.t("roles.garde.etranglements-max") + gp.bonusUses();
            default -> gp.powerUsed();
        };
    }

    public void buy(GamePlayer gp, Offer o) {
        Player p = gp.player();
        String why = refusal(gp, o);
        if (why != null) {
            Msg.send(p, "<red>" + why + ".");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
            return;
        }
        int cost = price(o);
        gp.addGold(-cost);
        gp.addPurchase(o.key());
        sold.merge(o, 1, Integer::sum);
        switch (o) {
            case REVOLVER -> p.getInventory().addItem(Items.create(Items.REVOLVER));
            case DEUXIEME_USAGE -> recharge(gp);
            case LAMPE -> p.getInventory().addItem(Items.create(Items.LAMPE_TORCHE));
            case GILET -> gp.vest(true);
            case POT_DE_VIN -> {
                gp.removeWarning();
                p.removePotionEffect(PotionEffectType.GLOWING);
                p.removePotionEffect(PotionEffectType.SLOWNESS);
            }
            case PASSE_CAVE -> p.getInventory().addItem(Items.create(Items.PASSE_CAVE));
            case INDICE_REVOLVER, INDICE_PELLE, INDICE_CARTE -> tellHint(gp, o);
            case CLOCHE -> p.getInventory().addItem(Items.create(Items.CLOCHE));
            case TELEPHONE -> p.getInventory().addItem(Items.create(Items.JETON_TELEPHONE));
        }
        game.log().add(game.second(), gp.name() + " achète « " + o.label() + " » au Marchand (" + cost + " or).");
        Msg.send(p, "<gold>Le Marchand :</gold> <i>« Affaire conclue. »</i> <gray>Tu achètes " + o.label().toLowerCase()
                + " pour " + cost + " or (il t'en reste " + gp.gold() + ").");
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1f);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.4f);
    }

    private void recharge(GamePlayer gp) {
        Player p = gp.player();
        switch (gp.role()) {
            case JARDINIER -> gp.addBonusUse();
            case NEVEU -> {
                gp.powerUsed(false);
                gp.addBonusUse();
            }
            case GARDE -> {
                gp.powerUsed(false);
                gp.addBonusUse();
            }
            default -> gp.powerUsed(false);
        }
        Msg.send(p, "<green>Ton pouvoir est rechargé.</green> <gray>Les mêmes règles s'appliquent (pièce, horaires, seul).");
    }

    // ------------------------------------------------------------------
    // Effets des objets achetés
    // ------------------------------------------------------------------

    /** Une balle touche la cible : le gilet l'arrête une fois. Renvoie vrai si la cible survit. */
    public boolean stopBullet(GamePlayer target) {
        if (!target.vest()) {
            return false;
        }
        target.vest(false);
        Player p = target.player();
        if (p != null) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 5 * 20, 2, false, false, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 6 * 20, 0, false, false, true));
            p.showTitle(net.kyori.adventure.title.Title.title(Msg.mm("<gold>Touché !"),
                    Msg.mm("<gray>Ton gilet pare-balles t'a sauvé la vie")));
            p.getWorld().spawnParticle(Particle.CRIT, p.getLocation().add(0, 1.2, 0), 20, 0.2, 0.3, 0.2, 0.1);
        }
        game.log().add(game.second(), "Le gilet pare-balles de <b>" + target.name() + "</b> arrête une balle.");
        return true;
    }

    // ------------------------------------------------------------------
    // Téléphone de la villa : la rumeur anonyme
    // ------------------------------------------------------------------

    public boolean awaitingRumor(GamePlayer gp) {
        Integer until = rumorUntil.get(gp.uuid());
        return until != null && until > game.second() && gp.isAlive();
    }

    /** L'appel est passé : le joueur a quelques secondes pour écrire sa rumeur dans le chat. */
    public void startRumor(GamePlayer gp) {
        Player p = gp.player();
        int seconds = game.t("marchand.telephone.temps-pour-ecrire");
        rumorUntil.put(gp.uuid(), game.second() + seconds);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 0.7f);
        Msg.send(p, "<gold>Une voix grésille au bout du fil…</gold> Écris ta rumeur dans le chat (" + seconds
                + " s). <gray>Personne ne saura qu'elle vient de toi, et ton message ne s'affichera pas.");
    }

    /** Message de chat du joueur au téléphone : il devient la rumeur, envoyée à tous sans le nom. */
    public void spreadRumor(GamePlayer gp, String text) {
        if (!awaitingRumor(gp)) {
            return;
        }
        rumorUntil.remove(gp.uuid());
        int maxLength = Math.max(10, game.t("marchand.telephone.longueur-max"));
        String rumor = text.strip();
        if (rumor.length() > maxLength) {
            rumor = rumor.substring(0, maxLength) + "…";
        }
        Player p = gp.player();
        if (p != null) {
            p.getInventory().removeItem(Items.create(Items.JETON_TELEPHONE));
        }
        String safe = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(rumor);
        game.playAll(Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);
        game.broadcast("<gold>☎ Un appel anonyme résonne dans la villa :</gold> <yellow><i>« " + safe + " »");
        game.log().add(game.second(), gp.name() + " passe un appel anonyme : « " + safe + " ».");
    }

    public void useCavePass(GamePlayer gp) {
        Player p = gp.player();
        int seconds = game.t("marchand.passe-cave.duree");
        gp.caveAccessUntil(game.second() + seconds);
        p.getInventory().removeItem(Items.create(Items.PASSE_CAVE));
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 0.8f, 1.2f);
        Msg.send(p, "<gold>La porte de la cave t'est ouverte</gold> pendant " + seconds + " s.");
    }
}
