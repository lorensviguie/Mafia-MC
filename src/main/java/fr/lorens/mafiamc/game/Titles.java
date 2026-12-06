package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Les titres décernés à la fin d'une soirée (« Meilleur menteur », « Empoisonneur »…). */
public final class Titles {

    public static final String EMPOISONNEUR = "Empoisonneur";
    public static final String GACHETTE = "Gâchette facile";
    public static final String MENTEUR = "Meilleur menteur";
    public static final String REGICIDE = "Régicide";
    public static final String INTOUCHABLE = "Don intouchable";
    public static final String FIN_LIMIER = "Fin limier";
    public static final String FOUINEUR = "Fouineur";
    public static final String COEUR_FIDELE = "Cœur fidèle";
    public static final String PREMIERE_VICTIME = "Première victime";

    private Titles() {
    }

    public static Map<UUID, List<String>> award(Game game, EndScreen.Result result) {
        Map<UUID, List<String>> out = new LinkedHashMap<>();
        List<GameLog.Kill> kills = game.log().kills();

        // Celui qui a empoisonné / tiré le plus (au moins une fois)
        give(out, best(kills, "empoisonn"), EMPOISONNEUR);
        give(out, best(kills, "balle"), GACHETTE);

        // Celui qui a tué le Parrain
        GamePlayer parrain = game.byRole(Role.PARRAIN);
        for (GameLog.Kill k : kills) {
            if (parrain != null && k.victim().equals(parrain.uuid()) && k.killer() != null) {
                give(out, k.killer(), REGICIDE);
            }
        }
        // Le Parrain vivant, libre, qui a porté son toast
        if (parrain != null && parrain.isAlive() && game.toastRaised()) {
            give(out, parrain.uuid(), INTOUCHABLE);
        }

        // Meilleur menteur : le Traître resté en vie jusqu'au bout sans se faire prendre
        // (le plus de meurtres, puis le moins d'avertissements).
        GamePlayer liar = null;
        for (GamePlayer t : game.byCamp(Camp.TRAITRES)) {
            if (!t.isAlive()) {
                continue;
            }
            if (liar == null || t.kills() > liar.kills()
                    || (t.kills() == liar.kills() && t.warnings() < liar.warnings())) {
                liar = t;
            }
        }
        if (liar != null) {
            give(out, liar.uuid(), MENTEUR);
        }

        // La Police qui arrête le bon Parrain
        if (result.winners().contains(Camp.POLICE)) {
            GamePlayer agent = game.byRole(Role.AGENT);
            if (agent != null) {
                give(out, agent.uuid(), FIN_LIMIER);
            }
        }

        // Le plus d'indices trouvés sur les cadavres
        GamePlayer digger = null;
        for (GamePlayer gp : game.players()) {
            if (gp.cluesFound() > 0 && (digger == null || gp.cluesFound() > digger.cluesFound())) {
                digger = gp;
            }
        }
        if (digger != null) {
            give(out, digger.uuid(), FOUINEUR);
        }

        // L'Amant dont l'âme sœur a survécu
        for (GamePlayer gp : game.players()) {
            if (gp.role() == Role.AMANT && result.neutralWinners().contains(Role.AMANT)) {
                give(out, gp.uuid(), COEUR_FIDELE);
            }
        }

        // Le premier mort de la soirée
        if (!kills.isEmpty()) {
            give(out, kills.get(0).victim(), PREMIERE_VICTIME);
        }
        return out;
    }

    /** Le tueur qui a le plus de morts dont la cause contient ce mot, ou null. */
    private static UUID best(List<GameLog.Kill> kills, String causeWord) {
        Map<UUID, Integer> count = new HashMap<>();
        for (GameLog.Kill k : kills) {
            if (k.killer() != null && k.cause() != null && k.cause().contains(causeWord)) {
                count.merge(k.killer(), 1, Integer::sum);
            }
        }
        UUID best = null;
        for (Map.Entry<UUID, Integer> e : count.entrySet()) {
            if (best == null || e.getValue() > count.get(best)) {
                best = e.getKey();
            }
        }
        return best;
    }

    private static void give(Map<UUID, List<String>> out, UUID who, String title) {
        if (who == null) {
            return;
        }
        List<String> list = out.computeIfAbsent(who, k -> new ArrayList<>());
        if (!list.contains(title)) {
            list.add(title);
        }
    }
}
