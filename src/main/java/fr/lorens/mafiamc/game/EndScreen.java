package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Écran de fin de soirée : rôles, morts, camps gagnants et récap. */
public final class EndScreen {

    private EndScreen() {
    }

    public record Result(List<Camp> winners, String summary, List<Role> neutralWinners) {
    }

    public static Result compute(Game game) {
        List<Camp> winners = new ArrayList<>();
        List<Role> neutralWinners = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        GamePlayer parrain = game.byRole(Role.PARRAIN);
        GamePlayer.Status status = parrain == null ? GamePlayer.Status.DEAD : parrain.status();

        boolean traitorsAllDead = true;
        for (GamePlayer t : game.byCamp(Camp.TRAITRES)) {
            if (t.isAlive()) {
                traitorsAllDead = false;
            }
        }
        boolean mafiaNeedsKills = game.cfg().getBoolean("regles.mafia-doit-tuer-tous-les-traitres");

        boolean toastMissing = status == GamePlayer.Status.ALIVE && game.cfg().getBoolean("toast-final.actif", true)
                && game.cfg().getBoolean("toast-final.obligatoire", true) && !game.toastRaised();

        switch (status) {
            case ALIVE -> {
                if (toastMissing) {
                    lines.add("La Mafia perd : le Parrain n'a pas porté le toast final dans " + game.toastRoom().displayName() + ".");
                } else if (!mafiaNeedsKills || traitorsAllDead) {
                    winners.add(Camp.MAFIA);
                    lines.add(traitorsAllDead
                            ? "La Mafia gagne avec une <b>victoire totale</b> : le Parrain est sain et sauf et tous les Traîtres sont morts."
                            : "La Mafia gagne : le Parrain est vivant et libre.");
                } else {
                    lines.add("La Mafia perd : le Parrain est vivant, mais des Traîtres ont survécu.");
                }
                lines.add("Les Traîtres perdent, ils n'ont pas tué le Parrain.");
            }
            case DEAD, LEFT -> {
                winners.add(Camp.TRAITRES);
                lines.add("Les Traîtres gagnent : le Parrain est mort.");
            }
            case ARRESTED -> {
                lines.add("La Mafia perd, son Parrain est arrêté. Les Traîtres perdent aussi, ils ne l'ont pas tué.");
            }
        }

        boolean hasPolice = !game.byCamp(Camp.POLICE).isEmpty();
        if (hasPolice) {
            if (status == GamePlayer.Status.ARRESTED && !game.policeFailed()) {
                winners.add(Camp.POLICE);
                lines.add("La Police gagne : le Parrain est arrêté.");
            } else if (game.policeFailed()) {
                lines.add("La Police perd : elle a arrêté la mauvaise personne.");
            } else {
                lines.add("La Police perd : le Parrain n'a pas été arrêté.");
            }
        }

        GamePlayer burglar = game.byRole(Role.CAMBRIOLEUR);
        if (burglar != null) {
            boolean hallOk = !game.cfg().getBoolean("regles.cambrioleur-doit-etre-au-hall") || game.inHall(burglar);
            if (game.safeOpened() && burglar.isAlive() && hallOk) {
                winners.add(Camp.NEUTRE);
                neutralWinners.add(Role.CAMBRIOLEUR);
                lines.add("Le Cambrioleur gagne : il repart avec le contenu du coffre.");
            } else {
                lines.add("Le Cambrioleur perd : il ne repart pas avec le butin.");
            }
        }
        GamePlayer paparazzi = game.byRole(Role.PAPARAZZI);
        if (paparazzi != null) {
            int needed = game.t("roles.paparazzi.photos");
            if (paparazzi.isAlive() && paparazzi.photos() >= needed) {
                if (!winners.contains(Camp.NEUTRE)) {
                    winners.add(Camp.NEUTRE);
                }
                neutralWinners.add(Role.PAPARAZZI);
                lines.add("Le Paparazzi gagne : il repart avec la photo du crime.");
            } else {
                lines.add("Le Paparazzi perd : " + (paparazzi.isAlive() ? "pas assez de photos (" + paparazzi.photos() + "/" + needed + ")." : "il n'a pas survécu."));
            }
        }
        for (GamePlayer lover : game.players()) {
            if (lover.role() != Role.AMANT) {
                continue;
            }
            GamePlayer mate = lover.soulmate() == null ? null : game.get(lover.soulmate());
            boolean survived = mate != null && (mate.status() == GamePlayer.Status.ALIVE || mate.status() == GamePlayer.Status.ARRESTED);
            if (survived) {
                if (!winners.contains(Camp.NEUTRE)) {
                    winners.add(Camp.NEUTRE);
                }
                if (!neutralWinners.contains(Role.AMANT)) {
                    neutralWinners.add(Role.AMANT);
                }
                lines.add("L'Amant gagne : son âme sœur, " + mate.name() + ", a survécu.");
            } else {
                lines.add("L'Amant perd : son âme sœur" + (mate == null ? "" : ", " + mate.name() + ",") + " n'a pas survécu.");
            }
        }
        for (GamePlayer portier : game.players()) {
            if (portier.role() != Role.PORTIER || portier.camp() != Camp.NEUTRE) {
                continue; // resté dans la famille : il gagne ou perd avec la Mafia
            }
            GamePlayer model = portier.model() == null ? null : game.get(portier.model());
            String who = model == null ? "son modèle" : model.name();
            if (portier.avenged()) {
                if (!winners.contains(Camp.NEUTRE)) {
                    winners.add(Camp.NEUTRE);
                }
                if (!neutralWinners.contains(Role.PORTIER)) {
                    neutralWinners.add(Role.PORTIER);
                }
                lines.add("Le Portier gagne : il a vengé " + who + ".");
            } else {
                lines.add("Le Portier perd : il n'a pas vengé " + who + ".");
            }
        }
        return new Result(winners, String.join("\n", lines), neutralWinners);
    }

    public static void reveal(Game game) {
        Result result = compute(game);
        List<String> out = new ArrayList<>();
        GamePlayer parrain = game.byRole(Role.PARRAIN);
        String host = parrain == null ? "le Parrain" : "Don " + parrain.name();

        out.add("<dark_gray>═══════════════════════════════");
        out.add("<gold><b>Fin de la soirée chez " + host + "</b>");
        out.add("");
        out.add("<yellow><b>Les rôles</b>");
        for (GamePlayer gp : game.players()) {
            String c = gp.camp().colorTag();
            out.add(" <" + c + ">" + gp.name() + "</" + c + "> <gray>: " + gp.role().displayName() + statusText(gp));
        }
        out.add("");
        out.add("<yellow><b>Qui a tué qui</b>");
        if (game.log().kills().isEmpty()) {
            out.add(" <gray>Personne n'est mort ce soir.");
        }
        for (GameLog.Kill k : game.log().kills()) {
            GamePlayer victim = game.get(k.victim());
            GamePlayer killer = k.killer() == null ? null : game.get(k.killer());
            out.add(" <gray>" + Msg.time(k.second()) + "</gray> <white>" + (killer == null ? "La soirée" : killer.name() + " (" + killer.role().displayName() + ")")
                    + "</white> <gray>→</gray> <red>" + (victim == null ? "?" : victim.name()) + "</red> <gray>: " + k.cause());
        }
        out.add("");
        out.add("<yellow><b>Le récap</b>");
        for (GameLog.Entry e : game.log().entries()) {
            out.add(" <gray>" + Msg.time(e.second()) + "</gray> <white>" + e.text());
        }
        out.add("");
        String winners = result.winners().isEmpty() ? "personne" : String.join(" et ",
                result.winners().stream().map(Camp::displayName).toList());
        out.add("<gold><b>Gagnants : " + winners + ".</b>");
        for (String line : result.summary().split("\n")) {
            out.add(" <gray>" + line);
        }
        java.util.Map<java.util.UUID, List<String>> titles = Titles.award(game, result);
        if (!titles.isEmpty()) {
            out.add("");
            out.add("<yellow><b>Les titres de la soirée</b>");
            for (var e : titles.entrySet()) {
                GamePlayer gp = game.get(e.getKey());
                if (gp != null) {
                    out.add(" <light_purple>" + String.join(", ", e.getValue().stream().map(t -> "« " + t + " »").toList())
                            + "</light_purple> <gray>:</gray> <white>" + gp.name());
                }
            }
        }
        if (game.plugin().stats() != null) {
            game.plugin().stats().record(game, result, titles);
            out.add(" <dark_gray>Classement général : /mafia classement");
        }
        out.add("<dark_gray>═══════════════════════════════");

        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p == null) {
                continue;
            }
            for (String line : out) {
                Msg.raw(p, line);
            }
            boolean won = won(gp, result);
            p.showTitle(Title.title(
                    Msg.mm(won ? "<gold>Victoire !" : "<red>Défaite"),
                    Msg.mm("<gray>Gagnants : " + winners)));
            p.playSound(p.getLocation(), won ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
        game.plugin().getLogger().info("Partie terminée. Gagnants : " + winners);
    }

    /** Vrai si ce joueur a gagné (son camp, ou son propre objectif pour un neutre). */
    public static boolean won(GamePlayer gp, Result result) {
        return gp.camp() == Camp.NEUTRE
                ? result.neutralWinners().contains(gp.role())
                : result.winners().contains(gp.camp());
    }

    private static String statusText(GamePlayer gp) {
        return switch (gp.status()) {
            case ALIVE -> "";
            case DEAD -> " <dark_red>(mort)";
            case ARRESTED -> " <blue>(arrêté)";
            case LEFT -> " <dark_gray>(parti)";
        };
    }
}
