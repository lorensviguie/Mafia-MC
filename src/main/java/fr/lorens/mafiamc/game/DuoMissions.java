package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Les missions à deux, une fois par soirée : des duos au hasard (un trio si on est impair) se retrouvent dans une pièce.
 * La mission est validée quand tout le monde y a passé 10 s ensemble. Sinon, seuls les absents ont un avertissement.
 * Un mort reste attendu : sa mission ne doit pas trahir une mort que personne n'a encore découverte.
 */
public final class DuoMissions {

    private static final class Duo {
        final List<GamePlayer> members;
        final Room room;
        final int deadline;
        int together;

        Duo(List<GamePlayer> members, Room room, int deadline) {
            this.members = members;
            this.room = room;
            this.deadline = deadline;
        }
    }

    private final Game game;
    private final List<Duo> duos = new ArrayList<>();
    private boolean given;

    DuoMissions(Game game) {
        this.game = game;
    }

    void clear() {
        duos.clear();
        given = false;
    }

    private int stay() {
        return Math.max(1, game.t("missions.duo.ensemble"));
    }

    /** Seconde prévue des missions à deux, ou -1 si elles sont passées ou désactivées. */
    int plannedAt() {
        return given || !game.cfg().getBoolean("missions.duo.active", true) ? -1 : game.t("missions.duo.seconde");
    }

    /** Distribue les duos si c'est l'heure (après l'event obligatoire en cours, s'il y en a un). @return true si c'est fait. */
    boolean tryStart() {
        int at = plannedAt();
        int duration = game.t("missions.duo.duree");
        if (at < 0 || game.second() < at || game.activeGathering() != null || game.second() >= game.t("deroule.depart")
                || game.gatheringBefore(game.second() + duration)) {
            return false;
        }
        given = true;
        List<GamePlayer> guests = new ArrayList<>();
        for (GamePlayer gp : game.alive()) {
            Mission m = gp.mission();
            if (!game.prison().jailed(gp) && !(m != null && !m.done() && m.carMission())) {
                guests.add(gp);
            }
        }
        Collections.shuffle(guests, game.random());
        Set<Room> taken = new HashSet<>();
        while (guests.size() >= 2) {
            int size = guests.size() == 3 ? 3 : 2;
            List<GamePlayer> members = new ArrayList<>(guests.subList(0, size));
            guests.subList(0, size).clear();
            Room room = pickRoom(members, taken);
            if (room != null) {
                taken.add(room);
                start(new Duo(members, room, game.second() + duration));
            }
        }
        return !duos.isEmpty();
    }

    /** Une pièce ouverte à tous les membres, où aucun n'est déjà, et si possible pas prise par un autre duo. */
    private Room pickRoom(List<GamePlayer> members, Set<Room> taken) {
        List<Room> free = new ArrayList<>();
        List<Room> all = new ArrayList<>();
        for (Room room : Room.values()) {
            if (game.arena().cuboid(room) != null && members.stream().allMatch(gp -> game.canEnter(gp, room)
                    && game.arena().roomAt(game.where(gp)) != room)) {
                all.add(room);
                if (!taken.contains(room)) {
                    free.add(room);
                }
            }
        }
        List<Room> options = free.isEmpty() ? all : free;
        return options.isEmpty() ? null : options.get(game.random().nextInt(options.size()));
    }

    private void start(Duo duo) {
        duos.add(duo);
        for (GamePlayer gp : duo.members) {
            String names = names(duo, gp);
            gp.mission(new Mission("Retrouver " + names, duo.room, duo.deadline, false).duo(true));
            Player p = gp.player();
            p.showTitle(Title.title(Msg.mm("<light_purple>Mission à " + (duo.members.size() > 2 ? "trois" : "deux")),
                    Msg.mm("<yellow>Retrouve " + names + " <gray>(" + duo.room.displayName() + ")"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(400))));
            Msg.send(p, "<light_purple>Mission à plusieurs :</light_purple> retrouve <yellow>" + names + "</yellow> dans <yellow>"
                    + duo.room.displayName() + "</yellow> avant " + Msg.time(duo.deadline) + ", et passez-y <white>" + stay()
                    + " s ensemble</white>. <gray>Si elle rate, seuls les absents ont un avertissement.");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
        }
    }

    private static String names(Duo duo, GamePlayer except) {
        List<String> names = new ArrayList<>();
        for (GamePlayer gp : duo.members) {
            if (gp != except) {
                names.add(gp.name());
            }
        }
        return String.join(" et ", names);
    }

    /** Ce joueur est en train de faire la mission de ce duo. */
    private static boolean playing(GamePlayer gp) {
        Mission m = gp.mission();
        return gp.isAlive() && gp.player() != null && m != null && m.duo() && !m.done();
    }

    private boolean inRoom(GamePlayer gp, Duo duo) {
        return gp.isAlive() && gp.player() != null && !game.prison().jailed(gp) && game.arena().roomAt(game.where(gp)) == duo.room;
    }

    void secondTick() {
        for (Duo duo : new ArrayList<>(duos)) {
            // Quelqu'un est parti de la partie (annoncé à tous) : on ne l'attend plus.
            duo.members.removeIf(gp -> gp.status() == GamePlayer.Status.LEFT || gp.status() == GamePlayer.Status.ARRESTED);
            if (duo.members.size() < 2 || duo.members.stream().noneMatch(DuoMissions::playing)) {
                duos.remove(duo);
                for (GamePlayer gp : duo.members) {
                    if (playing(gp)) {
                        gp.mission().done(true);
                        Msg.send(gp.player(), "<gray>Il n'y a plus personne à retrouver : ta mission est annulée, sans avertissement.");
                    }
                }
                continue;
            }
            for (GamePlayer gp : duo.members) {
                if (playing(gp) && inRoom(gp, duo)) {
                    gp.mission().tickInRoom();
                }
            }
            if (duo.members.stream().allMatch(gp -> inRoom(gp, duo))) {
                duo.together++;
                if (duo.together >= stay()) {
                    duos.remove(duo);
                    succeed(duo);
                    continue;
                }
            }
            if (game.second() >= duo.deadline) {
                duos.remove(duo);
                fail(duo);
            }
        }
    }

    private void succeed(Duo duo) {
        List<String> all = new ArrayList<>();
        for (GamePlayer gp : duo.members) {
            all.add(gp.name());
            if (playing(gp)) {
                gp.mission().done(true);
            }
            Player p = gp.player();
            Msg.send(p, "<green>Mission réussie avec " + names(duo, gp) + ".");
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
            game.merchant().pay(gp, game.t("missions.duo.or"));
        }
        game.log().add(game.second(), String.join(" et ", all) + " réussissent leur mission ensemble dans " + duo.room.displayName() + ".");
    }

    /** Temps écoulé : présent = dans la pièce à la fin, ou venu y attendre assez longtemps. Un prisonnier est excusé. */
    private void fail(Duo duo) {
        List<GamePlayer> absent = new ArrayList<>();
        for (GamePlayer gp : duo.members) {
            if (!playing(gp)) {
                continue;
            }
            Mission m = gp.mission();
            m.done(true);
            if (inRoom(gp, duo) || m.secondsInRoom() >= stay() || game.prison().jailed(gp)) {
                Msg.send(gp.player(), "<gray>Mission à plusieurs non validée : vous n'avez pas été " + stay()
                        + " s ensemble. Tu es venu(e), donc <white>pas d'avertissement</white> pour toi.");
            } else {
                absent.add(gp);
            }
        }
        for (GamePlayer gp : absent) {
            game.sanction(gp, "Retrouver " + names(duo, gp));
        }
    }

    /** Barre d'action d'un joueur arrivé dans la pièce, ou null. */
    public String hint(GamePlayer gp) {
        for (Duo duo : duos) {
            if (duo.members.contains(gp) && playing(gp) && inRoom(gp, duo)) {
                return duo.members.stream().allMatch(o -> inRoom(o, duo))
                        ? "<green>✔ Vous y êtes</green> <white>: restez ensemble <gray>(" + duo.together + "/" + stay() + " s)"
                        : "<green>✔ Tu y es</green> <white>: attends " + names(duo, gp) + " <gray>(ensemble " + duo.together + "/" + stay()
                        + " s, reste " + Msg.time(Math.max(0, duo.deadline - game.second())) + ")";
            }
        }
        return null;
    }
}
