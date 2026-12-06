package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * La prison du sous-sol : au bout de quelques avertissements (2 par défaut), le joueur est enfermé
 * dans une cellule pendant une minute, puis il ressort là où il était, avec un avertissement de moins
 * (il redescend à 1). En prison, il n'a pas de mission et ne rate aucun rassemblement.
 * Tout le monde est libéré au départ de la soirée.
 */
public class Prison {

    /** Cellules : points de arena.yml (posés par /mafia admin villa). */
    public static final String[] CELLS = {"prison-1", "prison-2", "prison-3", "prison-4"};

    private record Stay(String cell, Location back, int until) {
    }

    private final Game game;
    private final Map<UUID, Stay> inmates = new LinkedHashMap<>();

    Prison(Game game) {
        this.game = game;
    }

    /** Nombre d'avertissements qui envoie en prison (0 = prison désactivée). */
    public int threshold() {
        return game.cfg().getBoolean("prison.active", true) ? game.t("prison.avertissements") : 0;
    }

    /** Vrai si la prison est active et qu'au moins une cellule existe sur la carte. */
    public boolean enabled() {
        return threshold() > 0 && !cells().isEmpty();
    }

    private List<String> cells() {
        List<String> list = new ArrayList<>();
        for (String cell : CELLS) {
            Location at = game.arena().point(cell);
            if (at != null && at.getWorld() != null) {
                list.add(cell);
            }
        }
        return list;
    }

    public boolean jailed(GamePlayer gp) {
        return gp != null && inmates.containsKey(gp.uuid());
    }

    /** Secondes de prison restantes (0 si libre). */
    public int remaining(GamePlayer gp) {
        Stay s = gp == null ? null : inmates.get(gp.uuid());
        return s == null ? 0 : Math.max(0, s.until() - game.second());
    }

    /** Envoie le joueur en cellule. Renvoie false s'il n'y a pas de prison sur la carte. */
    public boolean jail(GamePlayer gp) {
        Player p = gp.player();
        List<String> cells = cells();
        if (p == null || !gp.isAlive() || cells.isEmpty() || jailed(gp)) {
            return false;
        }
        // La cellule la moins pleine
        String best = cells.get(0);
        int bestCount = Integer.MAX_VALUE;
        for (String cell : cells) {
            int count = 0;
            for (Stay s : inmates.values()) {
                if (s.cell().equals(cell)) {
                    count++;
                }
            }
            if (count < bestCount) {
                best = cell;
                bestCount = count;
            }
        }
        game.cameras().leave(gp.uuid(), null);
        int duration = Math.max(5, game.t("prison.duree"));
        inmates.put(gp.uuid(), new Stay(best, p.getLocation().clone(), game.second() + duration));
        gp.mission(null);
        p.teleport(game.arena().point(best));
        if (game.plugin().voice() != null) {
            game.plugin().voice().jail(gp.uuid()); // n'entend plus que les autres prisonniers
        }
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 1f, 0.7f);
        p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1f, 0.8f);
        p.showTitle(Title.title(Msg.mm("<dark_gray>" + "Au trou !"),
                Msg.mm("<gray>" + duration + " s de prison au sous-sol"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))));
        Msg.send(p, "<gray>Trop de missions ratées : le Parrain t'envoie <white>" + duration
                + " s</white> en prison, au sous-sol. Tu ressortiras avec <white>" + back() + "</white> avertissement"
                + (back() > 1 ? "s" : "") + ".");
        game.broadcast("<dark_gray>" + gp.name() + " est conduit(e) en prison, au sous-sol, pour " + duration + " s.");
        game.log().add(game.second(), gp.name() + " passe " + duration + " s en prison (" + gp.warnings() + " avertissements).");
        return true;
    }

    /** Avertissements gardés à la sortie de prison. */
    private int back() {
        return Math.max(0, game.t("prison.retour-a"));
    }

    /** Une fois par seconde : compte à rebours et libération. */
    void secondTick() {
        for (Map.Entry<UUID, Stay> e : new ArrayList<>(inmates.entrySet())) {
            GamePlayer gp = game.get(e.getKey());
            if (gp == null || !gp.isAlive() || gp.player() == null) {
                inmates.remove(e.getKey());
                if (game.plugin().voice() != null) {
                    game.plugin().voice().release(e.getKey());
                }
                continue;
            }
            int left = e.getValue().until() - game.second();
            if (left <= 0) {
                release(gp, false);
            } else {
                gp.player().sendActionBar(Msg.mm("<dark_gray>Prison : <white>" + left + " s</white> avant la sortie"));
            }
        }
    }

    /** Libère tout le monde (départ de la soirée, fin de partie). */
    void releaseAll(boolean toHall) {
        for (UUID uuid : new ArrayList<>(inmates.keySet())) {
            GamePlayer gp = game.get(uuid);
            if (gp == null || !gp.isAlive()) {
                inmates.remove(uuid);
            } else {
                release(gp, toHall);
            }
        }
    }

    void clear() {
        if (game.plugin().voice() != null) {
            for (UUID uuid : inmates.keySet()) {
                game.plugin().voice().release(uuid);
            }
        }
        inmates.clear();
    }

    private void release(GamePlayer gp, boolean toHall) {
        Stay s = inmates.remove(gp.uuid());
        if (s == null) {
            return;
        }
        if (game.plugin().voice() != null) {
            game.plugin().voice().release(gp.uuid());
        }
        while (gp.warnings() > back()) {
            gp.removeWarning();
        }
        Player p = gp.player();
        if (p == null) {
            return;
        }
        Location hall = game.arena().point("hall");
        p.teleport(toHall && hall != null ? hall : s.back());
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.9f);
        Msg.send(p, "<green>Tu sors de prison.</green> <gray>Tu redescends à " + gp.warnings() + " avertissement"
                + (gp.warnings() > 1 ? "s" : "") + ".");
        game.log().add(game.second(), gp.name() + " sort de prison.");
        // Un rassemblement est en cours : on le rejoint comme les autres
        Game.TimedEvent gathering = game.activeGathering();
        if (gathering != null && game.gatheringDeadline() > game.second()) {
            gp.mission(new Mission(gathering.name(), gathering.room(), game.gatheringDeadline(), true));
            Msg.send(p, "<gold>" + gathering.name() + "</gold> : rejoins vite " + gathering.room().displayName() + ".");
        }
    }
}
