package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Les pouvoirs des rôles et les interactions avec la villa. */
public class Powers {

    private final Game game;

    public Powers(Game game) {
        this.game = game;
    }

    private Arena arena() {
        return game.arena();
    }

    // ------------------------------------------------------------------
    // Objets de rôle (clic droit)
    // ------------------------------------------------------------------

    public void useItem(GamePlayer gp, String item) {
        Player p = gp.player();
        if (game.channeling(gp)) {
            Msg.send(p, "<gray>Tu es déjà occupé.");
            return;
        }
        switch (item) {
            case Items.POISON_VERRE -> poisonGlass(gp);
            case Items.POISON_ASSIETTE -> poisonPlate(gp);
            case Items.PISTOLET -> blackout(gp);
            case Items.PIEGE -> trapCar(gp);
            case Items.PASSE_PARTOUT -> openPassages(gp);
            case Items.CLE_CAVE -> openCave(gp);
            case Items.INSIGNE -> policeRaid(gp);
            case Items.CARNET -> phoneCall(gp);
            case Items.CORDE -> Msg.send(p, "<gray>Dans un passage secret, fais un clic droit sur ta cible.");
            case Items.CLE_ANCIENNE -> Msg.send(p, "<gray>Fais un clic droit près d'une entrée cachée de passage secret.");
            case Items.ANTIDOTE -> antidote(gp);
            case Items.TALKIE -> watchCameras(gp);
            case Items.APPAREIL_PHOTO -> takePhoto(gp);
            case Items.REVOLVER -> Msg.send(p, "<gray>Clic droit sur un joueur proche, en vue, pour tirer ta balle.");
            case Items.PASSE_CAVE -> game.merchant().useCavePass(gp);
            case Items.JETON_TELEPHONE -> anonymousCall(gp);
            case Items.SECATEUR -> Msg.send(p, "<gray>Dans les vignes, sans témoin : clic droit sur un invité qui n'a pas de lampe.");
            case Items.MASQUE -> Msg.send(p, "<gray>Fais un clic droit sur un cadavre avec le masque pour apprendre son rôle.");
            case Items.TROUSSE -> Msg.send(p, "<gray>Fais un clic droit sur un cadavre avec ta trousse.");
            case Items.MENOTTES -> Msg.send(p, "<gray>Fais un clic droit sur un invité tout proche pour le menotter.");
            case Items.GANTS -> Msg.send(p, "<gray>Fais un clic droit sur un invité qui te tourne le dos.");
            case Items.LETTRE -> game.finds().readLetter(gp);
            case Items.EXPOSE -> game.finds().readExpose(gp);
            case Items.FAUX_PAPIERS -> forgeParrain(gp);
            case Items.LISTE_INVITES -> readGuestList(gp);
            case Items.DAGUE -> Msg.send(p, "<gray>Approche-toi de l'assassin de ton modèle et fais un clic droit sur lui.");
            case Items.PLAN -> game.manorMap().next(gp);
            case Items.PELLE -> game.finds().dig(gp);
            case Items.CARTE -> Msg.send(p, "<gray>Garde la carte en main : la flèche te mène à la croix, dans les vignes.");
            case Items.CLE_COFFRE -> Msg.send(p, "<gray>Cette clé ouvre le vieux coffre de la cave.");
            case Items.BOUTEILLE -> Msg.send(p, "<gray>Garde-la jusqu'au toast final, dans " + game.toastRoom().displayName() + ".");
            case Items.MEDAILLON -> Msg.send(p, "<gray>Garde-le sur toi : il te sauvera de ta prochaine mort.");
            case Items.SILENCIEUX -> Msg.send(p, "<gray>Clic droit sur un joueur proche, en vue, pour tirer sans bruit.");
            case Items.FIOLE -> Msg.send(p, "<gray>Fais un clic droit sur un cadavre avec la fiole.");
            case Items.MIROIR -> Msg.send(p, "<gray>Fais un clic droit sur un cadavre avec le miroir : son camp sera révélé à tous.");
            case Items.CLOCHE -> game.ringBell(gp);
            case Items.ROSE -> Msg.send(p, "<gray>Approche-toi de ton âme sœur et fais un clic droit sur elle avec la rose.");
            case Items.VERRE_TOAST -> game.raiseToast(gp);
            case Items.DERNIERE_BALLE -> Msg.send(p, "<gray>Pendant le toast final : clic droit sur le Parrain.");
            default -> {
                if (item.startsWith(Items.COCKTAIL)) {
                    game.bar().drink(gp, item);
                } else if (item.equals(Items.CIGARE)) {
                    game.bar().smoke(gp);
                } else if (item.startsWith(Items.CLE_PASSAGE)) {
                    Msg.send(p, "<gray>Garde cette clé sur toi et fais un clic droit près de l'entrée de son passage.");
                }
            }
        }
    }

    /** Les heures d'un pouvoir (section de config.yml) et la pièce où l'utiliser. */
    record Window(String path, Room room) {
    }

    static Window window(Role role) {
        return switch (role) {
            case FEMME -> new Window("roles.femme", Room.BAR);
            case CUISINIER -> new Window("roles.cuisinier", Room.CUISINE);
            case NEVEU -> new Window("roles.neveu", Room.CAVE);
            case CHAUFFEUR -> new Window("roles.chauffeur", Room.GARAGE);
            case AGENT -> new Window("roles.agent", Room.BUREAU);
            case JARDINIER -> new Window("roles.jardinier", Room.VIGNOBLE);
            default -> null;
        };
    }

    /** Chaque seconde : prévient un joueur quand son pouvoir commence à marcher, et 30 s avant la fin. */
    void tickWindows() {
        for (GamePlayer gp : game.alive()) {
            Window w = window(gp.role());
            if (w == null || game.merchant().powerSpent(gp)) {
                continue;
            }
            int end = game.t(w.path() + ".fenetre-fin");
            String text = game.second() == game.t(w.path() + ".fenetre-debut")
                    ? "<green><b>Ton pouvoir est prêt</b></green> : dans " + w.room().displayName() + ", jusqu'à <white>" + Msg.time(end) + "</white>."
                    : game.second() == end - 30 ? "<red>Plus que 30 s</red> pour utiliser ton pouvoir (" + w.room().displayName() + ")." : null;
            if (text != null) {
                Msg.send(gp.player(), text);
                gp.player().playSound(gp.player().getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 0.8f);
            }
        }
    }

    private void poisonGlass(GamePlayer gp) {
        if (!check(gp, Role.FEMME, "roles.femme", Room.BAR)) {
            return;
        }
        chooseTarget(gp, "Empoisonner le verre de…", target -> channel(gp, "Empoisonnement du verre", () -> {
            gp.powerUsed(true);
            target.poisonedGlass(true);
            target.poisonedBy(gp.uuid());
            int delay = game.t("roles.femme.toast-apres");
            game.scheduleDrink(game.second() + delay, "le toast à la famille");
            game.broadcast("<gold>Toast à la famille !</gold> On lève les verres dans " + delay + " s.");
            game.log().add(game.second(), "La Femme du Parrain (" + gp.name() + ") empoisonne le verre de <b>" + target.name() + "</b>.");
            Msg.send(gp.player(), "<green>Le verre de " + target.name() + " est empoisonné.");
        }));
    }

    private void poisonPlate(GamePlayer gp) {
        if (!check(gp, Role.CUISINIER, "roles.cuisinier", Room.CUISINE)) {
            return;
        }
        chooseTarget(gp, "Empoisonner l'assiette de…", target -> channel(gp, "Empoisonnement de l'assiette", () -> {
            gp.powerUsed(true);
            target.poisonedPlate(true);
            target.poisonedBy(gp.uuid());
            game.log().add(game.second(), "Le Cuisinier (" + gp.name() + ") empoisonne l'assiette de <b>" + target.name() + "</b>.");
            Msg.send(gp.player(), "<green>L'assiette de " + target.name() + " sera servie au plat principal.");
        }));
    }

    private void blackout(GamePlayer gp) {
        if (game.blackout()) {
            Msg.send(gp.player(), "<gray>Clic droit sur un joueur dans la même pièce pour tirer.");
            return;
        }
        if (gp.role() != Role.NEVEU) {
            return;
        }
        if (gp.powerUsed()) {
            Msg.send(gp.player(), "<red>Tu as déjà coupé le courant.</red> <gray>Le Marchand peut te rendre un usage (Deuxième usage).");
            return;
        }
        // Toutes les conditions d'un coup, pour savoir laquelle manque.
        int start = game.t("roles.neveu.fenetre-debut");
        int end = game.t("roles.neveu.fenetre-fin");
        boolean time = game.second() >= start && game.second() < end;
        boolean inCave = Room.CAVE.key().equals(arena().zoneAt(gp.player().getLocation()));
        boolean alone = inCave && game.aloneInZone(gp, Room.CAVE.key(), null);
        if (!time || !alone) {
            Msg.send(gp.player(), "<gold>Pour couper le courant :");
            Msg.raw(gp.player(), condition(time) + "entre " + Msg.time(start) + " et " + Msg.time(end)
                    + " <gray>(il est " + Msg.time(game.second()) + ")");
            Msg.raw(gp.player(), condition(inCave) + "être dans la cave"
                    + (inCave || game.canEnter(gp, Room.CAVE) ? "" : " <gray>(fermée à clé jusqu'à " + Msg.time(game.t("deroule.livraison-vin")) + ")"));
            Msg.raw(gp.player(), condition(alone) + "y être seul, et y rester " + game.t("actions.canalisation") + " s");
            return;
        }
        channel(gp, "Sabotage du tableau électrique", () -> {
            gp.powerUsed(true);
            int seconds = game.t("roles.neveu.coupure");
            game.blackout(seconds);
            game.night().onBlackout(gp, seconds);
            game.playAll(Sound.BLOCK_LEVER_CLICK, 1f, 0.5f);
            game.ambiance().blackoutStart();
            game.broadcast("<dark_gray>Coupure de courant !</dark_gray> Toutes les lumières s'éteignent pendant " + seconds
                    + " s… <gray>Seules les lampes torches éclairent encore.");
            game.log().add(game.second(), "Le Neveu (" + gp.name() + ") coupe le courant.");
            Msg.send(gp.player(), "<gold>Le courant est coupé.</gold> Rejoins ta cible et fais un clic droit sur elle avec le pistolet.");
        });
    }

    private static String condition(boolean ok) {
        return ok ? "<green> ✔ </green><white>" : "<red> ✘ </red><white>";
    }

    private void trapCar(GamePlayer gp) {
        if (!check(gp, Role.CHAUFFEUR, "roles.chauffeur", Room.GARAGE)) {
            return;
        }
        channel(gp, "Piégeage de la Ferrari", () -> {
            gp.powerUsed(true);
            game.trapCar(gp);
            game.log().add(game.second(), "Le Garagiste (" + gp.name() + ") piège la Ferrari.");
            Items.give(gp.player(), Items.create(Items.CLES_FERRARI));
            Msg.send(gp.player(), "<green>La Ferrari est piégée.</green> Donne maintenant les clés à ta cible "
                    + "<gray>(clic droit sur elle avec les clés)</gray> : elle sera obligée d'aller déplacer la voiture.");
        });
    }

    /** Le Garagiste tend les clés de la Ferrari piégée à un invité : il doit aller la déplacer. */
    private void giveCarKeys(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        if (!game.carTrapped()) {
            Msg.send(p, "<red>La Ferrari n'est plus piégée.");
            return;
        }
        if (target == gp) {
            return;
        }
        Mission current = target.mission();
        if (current != null && !current.done() && current.carMission()) {
            Msg.send(p, "<red>Cet invité doit déjà déplacer la Ferrari.");
            return;
        }
        removeOne(p, Items.CLES_FERRARI);
        int deadline = game.second() + game.t("roles.chauffeur.mission-cible");
        target.mission(new Mission("Déplacer la Ferrari (monter dedans, au garage)", Room.GARAGE, deadline, false).carMission(true));
        target.player().playSound(target.player().getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 1.2f);
        Msg.send(target.player(), "<gold>On te met les clés de la Ferrari dans la main.</gold> Nouvelle mission obligatoire : "
                + "<yellow>déplacer la Ferrari</yellow> <gray>(monte dedans, au garage, avant " + Msg.time(deadline) + ")");
        Msg.send(p, "<green>" + target.name() + " a les clés.</green> <gray>Il doit aller déplacer la Ferrari…");
        game.log().add(game.second(), "Le Garagiste (" + gp.name() + ") donne les clés de la Ferrari piégée à " + target.name() + ".");
    }

    private static void removeOne(Player p, String id) {
        for (org.bukkit.inventory.ItemStack stack : p.getInventory().getContents()) {
            if (stack != null && id.equals(Items.idOf(stack))) {
                stack.setAmount(stack.getAmount() - 1);
                return;
            }
        }
    }

    private void openPassages(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.GARDE) {
            return;
        }
        if (gp.powerUsed()) {
            Msg.send(p, "<red>Tu as déjà ouvert les passages pour tout le monde.");
            return;
        }
        if (nearPassage(p.getLocation()) == null) {
            Msg.send(p, "<red>Place-toi près d'un passage secret.");
            return;
        }
        gp.powerUsed(true);
        int seconds = game.t("roles.garde.passages-ouverts");
        game.openPassages(seconds);
        game.playAll(Sound.BLOCK_PISTON_EXTEND, 0.6f, 0.6f);
        List<String> names = new ArrayList<>();
        for (Passage passage : arena().passages().values()) {
            names.add(passage.displayName());
        }
        game.broadcast("<gold>Des mécanismes grincent dans les murs…</gold> Les passages secrets sont ouverts à tous pendant "
                + seconds + " s : <light_purple>" + String.join(", ", names)
                + "</light_purple>. <gray>Leurs entrées sont marquées en violet.");
        game.log().add(game.second(), "Le Garde du corps (" + gp.name() + ") ouvre les passages secrets à tout le monde.");
    }

    private void openCave(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.SOLDAT) {
            return;
        }
        if (game.caveOpen()) {
            Msg.send(p, "<gray>La cave est déjà ouverte.");
            return;
        }
        game.openCave();
        game.broadcast("<gold>La porte de la cave est ouverte</gold> pour le reste de la soirée.");
        game.log().add(game.second(), "Le Soldat (" + gp.name() + ") ouvre la cave.");
    }

    private void policeRaid(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.AGENT) {
            return;
        }
        if (game.descentAgent() != null && game.descentAgent().equals(gp.uuid())) {
            openArrestMenu(gp);
            return;
        }
        if (!check(gp, Role.AGENT, "roles.agent", Room.BUREAU)) {
            return;
        }
        channel(gp, "Appel au commissariat", () -> {
            gp.powerUsed(true);
            int choose = game.t("roles.agent.temps-pour-choisir");
            game.descent(gp.uuid(), game.second() + choose);
            game.playAll(Sound.EVENT_RAID_HORN, 0.8f, 1.2f);
            game.ambiance().policeRaid();
            game.broadcast("<blue><b>Descente de police !</b></blue> Tout le monde dans le hall d'entrée.");
            Location hall = arena().point("hall");
            for (GamePlayer other : game.alive()) {
                game.cameras().leave(other.uuid(), null);
                other.player().teleport(hall);
            }
            game.log().add(game.second(), "L'Agent infiltré (" + gp.name() + ") lance la descente de police.");
            Msg.send(p, "<blue>Tu as " + choose + " s pour désigner qui arrêter.");
            openArrestMenu(gp);
        });
    }

    private void openArrestMenu(GamePlayer agent) {
        List<GamePlayer> targets = others(agent);
        TargetMenu menu = new TargetMenu("Arrêter…", targets, target -> {
            if (game.descentAgent() == null || !target.isAlive()) {
                return;
            }
            game.descent(null, 0);
            agent.player().closeInventory();
            game.arrest(target, agent);
        });
        agent.player().openInventory(menu.getInventory());
    }

    /** Téléphone de la villa (acheté au Marchand) : appel anonyme depuis le bureau, puis la rumeur s'écrit dans le chat. */
    private void anonymousCall(GamePlayer gp) {
        if (game.merchant().awaitingRumor(gp)) {
            Msg.send(gp.player(), "<gray>Le téléphone est décroché : écris ta rumeur dans le chat.");
            return;
        }
        if (!inRoomAlone(gp, Room.BUREAU)) {
            return;
        }
        channel(gp, "Appel anonyme", () -> game.merchant().startRumor(gp));
    }

    private void phoneCall(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.INSPECTEUR) {
            return;
        }
        if (gp.calls() >= 2) {
            Msg.send(p, "<gray>Le commissariat t'a déjà tout dit. Utilise /mafia indic <joueur> pour prévenir l'Agent.");
            return;
        }
        long cooldown = game.t("roles.inspecteur.delai-entre-appels") * 1000L;
        long since = System.currentTimeMillis() - gp.lastCallMillis();
        if (gp.calls() > 0 && since < cooldown) {
            Msg.send(p, "<red>Le commissariat rappellera dans " + ((cooldown - since) / 1000 + 1) + " s.");
            return;
        }
        if (!inRoomAlone(gp, Room.BUREAU)) {
            return;
        }
        channel(gp, "Appel au commissariat", () -> {
            gp.addCall();
            GamePlayer agent = game.byRole(Role.AGENT);
            if (agent == null) {
                Msg.send(p, "<gray>Le commissariat ne répond pas.");
                return;
            }
            if (gp.calls() == 1) {
                List<GamePlayer> pool = others(gp);
                pool.remove(agent);
                Collections.shuffle(pool, game.random());
                List<String> names = new ArrayList<>();
                names.add(agent.name());
                for (int i = 0; i < 2 && i < pool.size(); i++) {
                    names.add(pool.get(i).name());
                }
                Collections.shuffle(names, game.random());
                Msg.send(p, "<blue>Le commissariat :</blue> l'Agent infiltré est l'un de ces invités : <yellow>" + String.join(", ", names));
                game.log().add(game.second(), "L'Inspecteur (" + gp.name() + ") reçoit 3 noms au téléphone.");
            } else {
                gp.known().add(agent.uuid());
                Msg.send(p, "<blue>Le commissariat :</blue> l'Agent infiltré est <yellow>" + agent.name() + "</yellow>. Préviens-le avec /mafia indic <joueur>.");
                game.log().add(game.second(), "L'Inspecteur (" + gp.name() + ") découvre que " + agent.name() + " est l'Agent infiltré.");
            }
        });
    }

    /**
     * Le Médecin, au bar ou en cuisine (là où l'on empoisonne), immunise un invité contre le poison.
     * Il peut changer d'invité tant qu'il n'a sauvé personne : le premier sauvetage lui fait perdre son pouvoir.
     */
    private void antidote(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.MEDECIN) {
            return;
        }
        if (gp.powerUsed()) {
            Msg.send(p, "<red>Tu as déjà sauvé quelqu'un : ton antidote est épuisé.</red> <gray>Le Marchand peut le recharger.");
            return;
        }
        Room here = arena().roomAt(p.getLocation());
        if (here != Room.BAR && here != Room.CUISINE) {
            Msg.send(p, "<red>Va là où l'on empoisonne :</red> <yellow>" + Room.BAR.displayName() + "</yellow> ou <yellow>"
                    + Room.CUISINE.displayName() + "</yellow>.");
            return;
        }
        List<GamePlayer> targets = new ArrayList<>(game.alive()); // il peut se protéger lui-même
        TargetMenu menu = new TargetMenu("Immuniser contre le poison…", targets, target -> {
            p.closeInventory();
            if (!target.isAlive() || gp.powerUsed() || !game.running()) {
                return;
            }
            GamePlayer before = gp.protege() == null ? null : game.get(gp.protege());
            if (before != null && before != target) {
                before.antidote(false);
            }
            gp.protege(target.uuid());
            target.antidote(true);
            Msg.send(p, "<green>" + (target == gp ? "Tu es immunisé(e) contre le poison." : target.name() + " est immunisé(e) contre le poison.")
                    + "</green> <gray>Tu peux changer d'avis tant que personne n'a été sauvé.");
            game.log().add(game.second(), "Le Médecin (" + gp.name() + ") immunise " + target.name() + " contre le poison.");
        });
        p.openInventory(menu.getInventory());
    }

    /** Le Faussaire fait passer un invité pour le Parrain, une fois. */
    private void forgeParrain(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.FAUSSAIRE) {
            return;
        }
        if (gp.powerUsed() || game.fakeParrain() != null) {
            Msg.send(p, "<red>Les faux papiers sont déjà faits.");
            return;
        }
        GamePlayer parrain = game.byRole(Role.PARRAIN);
        List<GamePlayer> targets = others(gp);
        targets.remove(parrain);
        TargetMenu menu = new TargetMenu("Faire passer pour le Parrain…", targets, target -> {
            p.closeInventory();
            if (!target.isAlive() || gp.powerUsed() || !game.running() || !Finds.removeOne(p, Items.FAUX_PAPIERS)) {
                return;
            }
            gp.powerUsed(true);
            game.fakeParrain(target.uuid());
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.6f);
            Msg.send(p, "<gold>Les papiers sont faits :</gold> pour le registre et les exposés, <yellow>" + target.name()
                    + "</yellow> est maintenant le Parrain.");
            game.log().add(game.second(), "Le Faussaire (" + gp.name() + ") fait passer <b>" + target.name() + "</b> pour le Parrain.");
        });
        p.openInventory(menu.getInventory());
    }

    /** Le Portier lit sa liste : combien de meurtres un invité a commis. */
    private void readGuestList(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.PORTIER) {
            return;
        }
        TargetMenu menu = new TargetMenu("Combien de meurtres pour…", others(gp), target -> {
            p.closeInventory();
            if (!game.running() || !gp.isAlive() || !Finds.removeOne(p, Items.LISTE_INVITES)) {
                return;
            }
            int murders = game.murders(target);
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
            Msg.send(p, "<gold>Ta liste des invités :</gold> <yellow>" + target.name() + "</yellow> a commis <white><b>"
                    + murders + "</b></white> meurtre" + (murders > 1 ? "s" : "") + " ce soir.");
            game.log().add(game.second(), "Le Portier (" + gp.name() + ") apprend que " + target.name() + " a commis "
                    + murders + " meurtre" + (murders > 1 ? "s" : "") + ".");
        });
        p.openInventory(menu.getInventory());
    }

    /** La dague du Portier devenu neutre : un seul coup, mortel seulement pour l'assassin de son modèle. */
    private void stab(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        Player victim = target.player();
        if (gp.vengeance() == null || gp.avenged()) {
            return;
        }
        if (victim == null || game.cameras().watching(target.uuid()) || !arena().near(p.getLocation(), victim.getLocation(), 3)) {
            Msg.send(p, "<red>Approche-toi de ta cible.");
            return;
        }
        if (game.prison().jailed(gp)) {
            Msg.send(p, "<red>Pas depuis la prison.");
            return;
        }
        if (!Finds.removeOne(p, Items.DAGUE)) {
            return;
        }
        GamePlayer model = game.get(gp.model());
        String modelName = model == null ? "ton modèle" : model.name();
        if (!target.uuid().equals(gp.vengeance())) {
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 0.8f);
            Msg.send(p, "<red>La dague se brise :</red> " + target.name() + " n'a pas tué " + modelName + ". <gray>Ta vengeance t'échappe.");
            game.log().add(game.second(), "Le Portier (" + gp.name() + ") brandit sa dague contre " + target.name() + ", qui n'est pas l'assassin de " + modelName + ".");
            return;
        }
        game.kill(target, gp, "poignardé(e) par le Portier, qui vengeait " + modelName,
                "est poignardé(e) par le Portier, qui vengeait " + modelName);
    }

    private void watchCameras(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.VEILLEUR) {
            return;
        }
        Room room = Room.fromKey(game.cfg().getString("roles.veilleur.piece", "securite"));
        if (room == null || game.arena().cuboid(room) == null) {
            room = Room.BUREAU;
        }
        if (game.arena().roomAt(p.getLocation()) != room) {
            Msg.send(p, "<red>Les écrans des caméras sont dans " + room.displayName() + ".");
            return;
        }
        long cooldown = game.t("roles.veilleur.recharge") * 1000L;
        long since = System.currentTimeMillis() - gp.lastRadioMillis();
        if (gp.lastRadioMillis() > 0 && since < cooldown) {
            Msg.send(p, "<red>Les caméras se recalibrent : encore " + ((cooldown - since) / 1000 + 1) + " s.");
            return;
        }
        gp.lastRadioMillis(System.currentTimeMillis());
        GamePlayer parrain = game.byRole(Role.PARRAIN);
        if (parrain == null || !parrain.isAlive() || parrain.player() == null) {
            Msg.send(p, "<gray>Les caméras ne trouvent plus le Parrain nulle part…");
            return;
        }
        Room where = arena().roomAt(game.where(parrain));
        Msg.send(p, "<gold>Caméras :</gold> le Parrain est " + (where == null ? "dehors, hors des pièces surveillées" : "dans " + where.displayName()) + ".");
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.6f);
    }

    private void takePhoto(GamePlayer gp) {
        Player p = gp.player();
        if (gp.role() != Role.PAPARAZZI) {
            return;
        }
        int window = game.t("roles.paparazzi.delai-photo");
        double range = game.cfg().getDouble("roles.paparazzi.distance-photo");
        for (GameLog.Kill k : game.log().kills()) {
            if (k.where() == null || game.second() - k.second() > window || game.photographed().contains(k)) {
                continue;
            }
            if (arena().near(p.getLocation(), k.where(), range)) {
                game.photographed().add(k);
                gp.addPhoto();
                GamePlayer victim = game.get(k.victim());
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_SNARE, 1f, 2f);
                Msg.send(p, "<gold>Clic-clac !</gold> Tu as la photo du crime (" + gp.photos() + "/" + game.t("roles.paparazzi.photos") + ").");
                game.log().add(game.second(), "Le Paparazzi (" + gp.name() + ") photographie la scène du crime"
                        + (victim == null ? "" : " de " + victim.name()) + ".");
                return;
            }
        }
        Msg.send(p, "<gray>Rien à photographier ici. Il faut un mort de moins de " + window + " s, à moins de " + (int) range + " blocs.");
    }

    // ------------------------------------------------------------------
    // Clic droit sur un joueur (pistolet, corde)
    // ------------------------------------------------------------------

    public void useOnPlayer(GamePlayer gp, String item, GamePlayer target) {
        Player p = gp.player();
        if (!target.isAlive() || game.channeling(gp)) {
            return;
        }
        if (Items.CLES_FERRARI.equals(item) && gp.role() == Role.CHAUFFEUR) {
            giveCarKeys(gp, target);
            return;
        }
        if (Items.PISTOLET.equals(item) && gp.role() == Role.NEVEU) {
            if (!game.blackout()) {
                Msg.send(p, "<red>Tu ne peux tirer que pendant la coupure de courant.");
                return;
            }
            if (gp.kills() >= 1 + gp.bonusUses()) {
                Msg.send(p, "<red>Ton chargeur est vide.");
                return;
            }
            String zone = arena().zoneAt(p.getLocation());
            if (zone == null || !zone.equals(arena().zoneAt(target.player().getLocation()))) {
                Msg.send(p, "<red>Ta cible doit être dans la même pièce que toi.");
                return;
            }
            game.playAll(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.6f);
            if (game.merchant().stopBullet(target)) {
                gp.addKill(); // la balle est tirée quand même
                Msg.send(p, "<red>Ta cible se relève : elle portait un gilet pare-balles !");
                return;
            }
            game.kill(target, gp, "abattu(e) d'une balle pendant la coupure de courant",
                    "est abattu(e) d'une balle pendant la coupure de courant");
            return;
        }
        if (Items.REVOLVER.equals(item)) {
            shootRevolver(gp, target);
            return;
        }
        if (Items.SILENCIEUX.equals(item)) {
            shootSilenced(gp, target);
            return;
        }
        if (Items.MENOTTES.equals(item) && gp.role() == Role.BRIGADIER) {
            handcuff(gp, target);
            return;
        }
        if (Items.GANTS.equals(item) && gp.role() == Role.PICKPOCKET) {
            steal(gp, target);
            return;
        }
        if (Items.DERNIERE_BALLE.equals(item)) {
            game.fireLastBullet(gp, target);
            return;
        }
        if (Items.DAGUE.equals(item) && gp.role() == Role.PORTIER) {
            stab(gp, target);
            return;
        }
        if (Items.ROSE.equals(item) && gp.role() == Role.AMANT) {
            giveRose(gp, target);
            return;
        }
        if (Items.SECATEUR.equals(item) && gp.role() == Role.JARDINIER) {
            prune(gp, target);
            return;
        }
        if (Items.CORDE.equals(item) && gp.role() == Role.GARDE) {
            if (gp.kills() >= game.t("roles.garde.etranglements-max") + gp.bonusUses()) {
                Msg.send(p, "<red>Tu ne peux plus étrangler personne.");
                return;
            }
            Passage passage = arena().passageAt(p.getLocation());
            if (passage == null || passage != arena().passageAt(target.player().getLocation())) {
                Msg.send(p, "<red>Tu ne peux étrangler que dans un passage secret, avec ta cible.");
                return;
            }
            String zone = "passage:" + passage.id();
            if (!game.aloneInZone(gp, zone, target)) {
                Msg.send(p, "<red>Il y a du monde dans le passage.");
                return;
            }
            game.startChannel(new ActionChannel(gp, zone, target, "Étranglement", game.t("actions.canalisation"), () ->
                    game.kill(target, gp, "étranglé(e) dans " + passage.displayName(),
                            "est étranglé(e) dans " + passage.displayName())));
        }
    }

    /** Le revolver du Marchand : une balle, la cible doit être proche et en vue. Tout le monde entend le tir. */
    private void shootRevolver(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        Player victim = target.player();
        double range = game.cfg().getDouble("marchand.revolver.portee", 8);
        if (victim == null || !victim.getWorld().equals(p.getWorld())
                || victim.getLocation().distance(p.getLocation()) > range || !p.hasLineOfSight(victim)) {
            Msg.send(p, "<red>Trop loin : il faut être à moins de " + (int) range + " blocs, ta cible en vue.");
            return;
        }
        p.getInventory().removeItem(Items.create(Items.REVOLVER));
        game.playAll(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.5f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.8f);
        p.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.6)),
                12, 0.05, 0.05, 0.05, 0.02);
        int glow = game.t("marchand.revolver.brillance-tireur");
        if (glow > 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, glow * 20, 0, false, false, true));
        }
        Room room = arena().roomAt(p.getLocation());
        game.broadcast("<dark_red>Un coup de feu retentit" + (room == null ? " dans la nuit" : " dans " + room.displayName()) + " !");
        if (game.merchant().stopBullet(target)) {
            game.log().add(game.second(), gp.name() + " (" + gp.role().displayName() + ") tire au revolver sur "
                    + target.name() + ", qui survit grâce à son gilet.");
            Msg.send(p, "<red>Ta cible se relève : elle portait un gilet pare-balles !");
            return;
        }
        game.kill(target, gp, "abattu(e) d'une balle de revolver", "est abattu(e) d'une balle de revolver");
        if (gp.role() == Role.NEVEU || gp.role() == Role.JARDINIER || gp.role() == Role.GARDE) {
            gp.addBonusUse(); // ce meurtre au revolver ne consomme pas l'arme de son rôle
        }
    }

    /** Le pistolet à silencieux du trésor : une balle, sans bruit, et la mort n'est pas annoncée. */
    private void shootSilenced(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        Player victim = target.player();
        double range = game.cfg().getDouble("marchand.revolver.portee", 8);
        if (victim == null || !victim.getWorld().equals(p.getWorld())
                || victim.getLocation().distance(p.getLocation()) > range || !p.hasLineOfSight(victim)) {
            Msg.send(p, "<red>Trop loin : il faut être à moins de " + (int) range + " blocs, ta cible en vue.");
            return;
        }
        Finds.removeOne(p, Items.SILENCIEUX);
        p.playSound(p.getLocation(), Sound.ENTITY_SHULKER_SHOOT, 0.4f, 1.8f);
        if (game.merchant().stopBullet(target)) {
            game.log().add(game.second(), gp.name() + " (" + gp.role().displayName() + ") tire au silencieux sur "
                    + target.name() + ", qui survit grâce à son gilet.");
            Msg.send(p, "<red>Ta cible se relève : elle portait un gilet pare-balles !");
            return;
        }
        game.kill(target, gp, "abattu(e) d'une balle silencieuse", "est abattu(e) d'une balle silencieuse", true);
        if (gp.role() == Role.NEVEU || gp.role() == Role.JARDINIER || gp.role() == Role.GARDE) {
            gp.addBonusUse(); // ce meurtre ne consomme pas l'arme de son rôle
        }
    }

    /** Le Brigadier passe les menottes à un invité : direction la prison. */
    private void handcuff(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        Player victim = target.player();
        if (gp.powerUsed()) {
            Msg.send(p, "<red>Tu as déjà utilisé tes menottes.</red> <gray>Le Marchand peut t'en redonner (Deuxième usage).");
            return;
        }
        if (game.second() >= game.t("deroule.depart") || game.descentAgent() != null) {
            Msg.send(p, "<red>Trop tard : plus personne ne va en prison maintenant.");
            return;
        }
        if (victim == null || game.cameras().watching(target.uuid()) || !arena().near(p.getLocation(), victim.getLocation(), 4)) {
            Msg.send(p, "<red>Approche-toi de ta cible.");
            return;
        }
        if (!game.prison().enabled() || game.prison().jailed(gp) || !game.prison().jail(target, "On te passe les menottes :")) {
            Msg.send(p, "<red>Impossible de l'envoyer en prison.");
            return;
        }
        gp.powerUsed(true);
        Msg.send(p, "<blue>Tu passes les menottes à " + target.name() + ".</blue> <gray>Direction la prison.");
        game.log().add(game.second(), "Le Brigadier (" + gp.name() + ") menotte " + target.name() + ".");
    }

    /** Le Pickpocket vole de l'or dans le dos d'un invité. */
    private void steal(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        Player victim = target.player();
        int wait = gp.nextSteal() - game.second();
        if (wait > 0) {
            Msg.send(p, "<red>Fais-toi oublier encore " + wait + " s.");
            return;
        }
        if (victim == null || game.cameras().watching(target.uuid()) || !arena().near(p.getLocation(), victim.getLocation(), 4)) {
            Msg.send(p, "<red>Approche-toi de ta cible.");
            return;
        }
        org.bukkit.util.Vector look = victim.getLocation().getDirection().setY(0);
        org.bukkit.util.Vector toThief = p.getLocation().toVector().subtract(victim.getLocation().toVector()).setY(0);
        if (look.dot(toThief) > 0) {
            Msg.send(p, "<red>Il te verrait faire : passe dans son dos.");
            return;
        }
        gp.nextSteal(game.second() + game.t("roles.pickpocket.recharge"));
        int amount = Math.min(target.gold(), Math.max(1, game.t("roles.pickpocket.or-vole")));
        if (amount <= 0) {
            Msg.send(p, "<gray>Les poches de " + target.name() + " sont vides.");
            return;
        }
        target.addGold(-amount);
        gp.addGold(amount);
        p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.3f, 1.8f);
        Msg.send(p, "<gold>Tu voles " + amount + " or à " + target.name() + "</gold> <gray>(" + gp.gold() + " en poche).");
        game.log().add(game.second(), "Le Pickpocket (" + gp.name() + ") vole " + amount + " or à " + target.name() + ".");
    }

    /** L'Amant offre sa rose à son âme sœur : elle échappera à la prochaine mort. */
    private void giveRose(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        if (gp.powerUsed()) {
            return;
        }
        if (!target.uuid().equals(gp.soulmate())) {
            Msg.send(p, "<gray>Cette rose est pour ton âme sœur, pas pour " + target.name() + ".");
            return;
        }
        gp.powerUsed(true);
        target.roseShield(true);
        p.getInventory().removeItem(Items.create(Items.ROSE));
        Player t = target.player();
        if (t != null) {
            Msg.send(t, "<light_purple>Un invité te glisse discrètement une rose rouge…</light_purple> <gray>Tu te sens protégé(e).");
            t.playSound(t.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.6f);
            t.getWorld().spawnParticle(org.bukkit.Particle.HEART, t.getLocation().add(0, 2.1, 0), 3, 0.3, 0.2, 0.3, 0);
        }
        Msg.send(p, "<light_purple>❤ Tu offres ta rose à " + target.name() + "</light_purple> : elle échappera à la prochaine mort.");
        game.log().add(game.second(), "L'Amant (" + gp.name() + ") offre sa rose à " + target.name() + ".");
    }

    private void prune(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        if (gp.kills() >= 1 + gp.bonusUses()) {
            Msg.send(p, "<red>Ton sécateur a déjà servi.");
            return;
        }
        int start = game.t("roles.jardinier.fenetre-debut");
        int end = game.t("roles.jardinier.fenetre-fin");
        if (game.second() < start || game.second() >= end) {
            Msg.send(p, "<red>Pas maintenant : possible entre " + Msg.time(start) + " et " + Msg.time(end) + ".");
            return;
        }
        Room room = Room.fromKey(game.cfg().getString("roles.jardinier.piece", "vignoble"));
        if (room == null || game.arena().cuboid(room) == null) {
            room = Room.TERRASSE;
        }
        Player victim = target.player();
        if (arena().roomAt(p.getLocation()) != room || arena().roomAt(victim.getLocation()) != room) {
            Msg.send(p, "<red>Vous devez être tous les deux dans " + room.displayName() + ".");
            return;
        }
        if (fr.lorens.mafiamc.night.Night.holdsLamp(victim)) {
            Msg.send(p, "<red>Ta cible a une lampe : elle te verrait venir.");
            return;
        }
        double radius = game.cfg().getDouble("roles.jardinier.rayon-temoins");
        for (GamePlayer other : game.alive()) {
            if (other != gp && other != target && other.player().getWorld().equals(p.getWorld())
                    && other.player().getLocation().distanceSquared(p.getLocation()) < radius * radius) {
                Msg.send(p, "<red>Quelqu'un est trop près, il y aurait un témoin.");
                return;
            }
        }
        p.playSound(p.getLocation(), Sound.ENTITY_SHEEP_SHEAR, 1f, 0.6f);
        game.kill(target, gp, "tué(e) au sécateur dans " + room.displayName(),
                "est tué(e) au sécateur dans " + room.displayName());
    }

    // ------------------------------------------------------------------
    // Clic droit dans la villa (passages, code, coffre, registre)
    // ------------------------------------------------------------------

    /** @return true si l'interaction a été prise en charge. */
    public boolean interactWorld(GamePlayer gp) {
        Player p = gp.player();
        Location loc = p.getLocation();
        double r = game.cfg().getDouble("actions.rayon-interaction");

        // Passages secrets
        Arena.Crossing crossing = arena().crossing(loc, r);
        if (crossing != null) {
            Passage passage = crossing.passage();
            Location dest = crossing.dest();
            // De l'intérieur, tout le monde peut ressortir, même sans accès.
            if (crossing.leaving() || game.canUsePassage(gp, passage)) {
                // Le mécanisme grince des deux côtés : ceux qui sont dans la pièce l'entendent.
                if (game.cfg().getBoolean("passages.bruit", true)) {
                    loc.getWorld().playSound(loc, Sound.BLOCK_GRINDSTONE_USE, 0.7f, 0.5f);
                    dest.getWorld().playSound(dest, Sound.BLOCK_GRINDSTONE_USE, 0.7f, 0.5f);
                }
                p.teleport(dest);
                p.playSound(dest, Sound.BLOCK_WOODEN_DOOR_OPEN, 0.6f, 0.5f);
                game.passageUsed(gp, passage);
            } else {
                Msg.send(p, "<gray>Ce mur sonne creux… C'est " + passage.displayName()
                        + ". Il faudrait sa clé, la clé ancienne, ou suivre quelqu'un qui connaît la maison.");
            }
            return true;
        }

        // Prison : la grille de la cave et le couloir (Soldat)
        if (game.prison().interact(gp, r)) {
            return true;
        }

        // Cambrioleur : parties du code et coffre
        if (gp.role() == Role.CAMBRIOLEUR) {
            for (String part : new String[]{"code-tableau", "code-cave", "code-voiture"}) {
                if (arena().near(loc, arena().point(part), r) && !gp.codeParts().contains(part)) {
                    String zone = arena().zoneAt(loc);
                    if (zone == null || !game.aloneInZone(gp, zone, null)) {
                        Msg.send(p, "<red>Tu dois être seul dans la pièce.");
                        return true;
                    }
                    channel(gp, "Fouille", () -> {
                        gp.codeParts().add(part);
                        int code = 10 + game.random().nextInt(90);
                        Msg.send(p, "<green>Partie du code trouvée : <yellow>" + code + "</yellow> (" + gp.codeParts().size() + "/3)");
                        game.log().add(game.second(), "Le Cambrioleur (" + gp.name() + ") trouve une partie du code (" + gp.codeParts().size() + "/3).");
                    });
                    return true;
                }
            }
            if (arena().near(loc, arena().point("coffre"), r)) {
                openSafe(gp);
                return true;
            }
        }

        // Police et Traîtres : registre de la famille
        if (Finds.races(gp.camp()) && arena().near(loc, arena().point("registre"), r)) {
            readRegister(gp);
            return true;
        }
        return false;
    }

    private void openSafe(GamePlayer gp) {
        Player p = gp.player();
        if (game.safeOpened()) {
            Msg.send(p, "<gray>Le coffre est vide.");
            return;
        }
        if (gp.codeParts().size() < 3) {
            Msg.send(p, "<red>Il te manque des parties du code (" + gp.codeParts().size() + "/3).");
            return;
        }
        String zone = arena().zoneAt(p.getLocation());
        if (zone == null || !game.aloneInZone(gp, zone, null)) {
            Msg.send(p, "<red>Tu dois être seul dans la pièce.");
            return;
        }
        game.startChannel(new ActionChannel(gp, zone, null, "Ouverture du coffre", game.t("actions.canalisation-coffre"), () -> {
            game.safeOpened(true);
            // Petite alarme dans tout le bureau
            for (GamePlayer other : game.players()) {
                Player o = other.player();
                if (o != null && arena().roomAt(o.getLocation()) == Room.BUREAU) {
                    o.playSound(o.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1.6f);
                    Msg.send(o, "<red>Une petite alarme sonne dans le bureau !");
                }
            }
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1.6f);
            Msg.send(p, "<gold>Le coffre est ouvert, le butin est à toi.</gold> Sois au hall au départ de la soirée.");
            game.log().add(game.second(), "Le Cambrioleur (" + gp.name() + ") ouvre le coffre.");
        }));
    }

    private void readRegister(GamePlayer gp) {
        Player p = gp.player();
        Finds finds = game.finds();
        if (!finds.canReadRegister(gp)) {
            Msg.send(p, finds.registerRead() ? "<gray>Le registre a déjà été déchiffré : il n'y a plus rien à en tirer."
                    : finds.registerWinner() != null ? "<gray>L'autre camp a percé le code avant vous : tu n'y comprends rien."
                    : finds.pagesNeeded() <= 0 ? "<gray>Tu n'y comprends rien."
                    : "<gray>Le registre est chiffré. Ton camp a <white>" + finds.pages(gp.camp()) + "/" + finds.pagesNeeded()
                    + "</white> pages : cherche les autres dans les pièces du domaine.");
            return;
        }
        String zone = arena().zoneAt(p.getLocation());
        if (zone == null || !game.aloneInZone(gp, zone, null)) {
            Msg.send(p, "<red>Tu dois être seul pour lire le registre.");
            return;
        }
        if (!game.riddles().registerOpen(gp.camp())) {
            game.riddles().registerCode(gp);
            return;
        }
        channel(gp, "Lecture du registre", () -> {
            if (!finds.canReadRegister(gp)) {
                return;
            }
            finds.registerRead(true);
            gp.readRegister(true);
            GamePlayer parrain = game.byRole(Role.PARRAIN);
            if (parrain == null) {
                return;
            }
            // Le Faussaire a pu faire passer un autre invité pour le Parrain.
            GamePlayer shown = game.fakeParrain() != null && game.get(game.fakeParrain()) != null ? game.get(game.fakeParrain()) : parrain;
            // Assez de pages corrompues par le Faussaire : plus de noms, et aucun Traître parmi eux.
            boolean corrupted = finds.corrupted(gp.camp());
            int count = corrupted ? game.t("roles.faussaire.noms-si-corrompu") : game.t("registre.noms");
            List<GamePlayer> pool = others(gp);
            pool.removeIf(other -> other == parrain || other == shown || other.camp() == gp.camp()
                    || (corrupted && other.camp() == Camp.TRAITRES));
            Collections.shuffle(pool, game.random());
            List<String> names = new ArrayList<>();
            names.add(shown.name());
            for (int i = 0; i < pool.size() && names.size() < count; i++) {
                names.add(pool.get(i).name());
            }
            Collections.shuffle(names, game.random());
            finds.tellCamp(gp.camp(), "<aqua><b>Le registre est déchiffré !</b></aqua> Le Parrain est parmi : <yellow>" + String.join(", ", names));
            game.log().add(game.second(), gp.role().displayName() + " (" + gp.name() + ") déchiffre le registre de la famille"
                    + (shown != parrain ? ", falsifié par le Faussaire" : "") + (corrupted ? ", aux pages corrompues" : "") + ".");
        });
    }

    // ------------------------------------------------------------------
    // Outils
    // ------------------------------------------------------------------

    /** Vérifie le rôle, l'usage unique, la fenêtre de temps et la pièce (seul). */
    private boolean check(GamePlayer gp, Role role, String cfgPath, Room room) {
        Player p = gp.player();
        if (gp.role() != role) {
            return false;
        }
        if (gp.powerUsed()) {
            Msg.send(p, "<red>Tu as déjà utilisé ton pouvoir.");
            return false;
        }
        int start = game.t(cfgPath + ".fenetre-debut");
        int end = game.t(cfgPath + ".fenetre-fin");
        if (game.second() < start || game.second() >= end) {
            Msg.send(p, "<red>Pas maintenant : possible entre " + Msg.time(start) + " et " + Msg.time(end) + ".");
            return false;
        }
        return inRoomAlone(gp, room);
    }

    private boolean inRoomAlone(GamePlayer gp, Room room) {
        Player p = gp.player();
        String zone = arena().zoneAt(p.getLocation());
        if (!room.key().equals(zone)) {
            Msg.send(p, "<red>Tu dois être dans " + room.displayName() + ".");
            return false;
        }
        if (!game.aloneInZone(gp, zone, null)) {
            Msg.send(p, "<red>Tu dois être seul dans la pièce.");
            return false;
        }
        return true;
    }

    private void channel(GamePlayer gp, String label, Runnable onSuccess) {
        String zone = arena().zoneAt(gp.player().getLocation());
        if (zone == null) {
            return;
        }
        game.startChannel(new ActionChannel(gp, zone, null, label, game.t("actions.canalisation"), onSuccess));
    }

    private void chooseTarget(GamePlayer gp, String title, Consumer<GamePlayer> onPick) {
        TargetMenu menu = new TargetMenu(title, others(gp), target -> {
            gp.player().closeInventory();
            if (target.isAlive() && !game.channeling(gp)) {
                onPick.accept(target);
            }
        });
        gp.player().openInventory(menu.getInventory());
    }

    private List<GamePlayer> others(GamePlayer gp) {
        List<GamePlayer> list = new ArrayList<>(game.alive());
        list.remove(gp);
        return list;
    }

    private Passage nearPassage(Location loc) {
        double r = game.cfg().getDouble("actions.rayon-interaction") * 2;
        for (Passage passage : arena().passages().values()) {
            if (arena().near(loc, passage.doorA(), r) || arena().near(loc, passage.doorB(), r)
                    || arena().near(loc, passage.insideA(), r) || arena().near(loc, passage.insideB(), r)
                    || (passage.region() != null && passage.region().contains(loc))) {
                return passage;
            }
        }
        return null;
    }
}
