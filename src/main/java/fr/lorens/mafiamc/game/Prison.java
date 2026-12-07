package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Role;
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

    /** Seconde à partir de laquelle chaque Soldat peut de nouveau libérer quelqu'un. */
    private final Map<UUID, Integer> nextFree = new LinkedHashMap<>();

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

    /** Trop de missions ratées. Renvoie false s'il n'y a pas de prison sur la carte. */
    public boolean jail(GamePlayer gp) {
        return jail(gp, "Trop de missions ratées : le Parrain t'envoie");
    }

    /** Envoie le joueur en cellule. Renvoie false s'il n'y a pas de prison sur la carte. */
    public boolean jail(GamePlayer gp, String reason) {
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
        Msg.send(p, "<gray>" + reason + " <white>" + duration + " s</white> en prison, au sous-sol."
                + (gp.warnings() > back() ? " Tu ressortiras avec <white>" + back() + "</white> avertissement" + (back() > 1 ? "s" : "") + "." : ""));
        game.broadcast("<dark_gray>" + gp.name() + " est conduit(e) en prison, au sous-sol, pour " + duration + " s.");
        game.log().add(game.second(), gp.name() + " passe " + duration + " s en prison.");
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
        nextFree.clear();
    }

    // ------------------------------------------------------------------
    // Le Soldat : il entre par la grille de la cave et libère un détenu
    // ------------------------------------------------------------------

    /** Côté cave, devant la grille (se déduit de la première cellule de la villa). */
    public Location gate() {
        return fromCell(13.5, 9.9, 90f);
    }

    /** Côté couloir, derrière la grille. */
    public Location corridor() {
        return fromCell(9.5, 9.0, 180f);
    }

    private Location fromCell(double dx, double dz, float yaw) {
        Location cell = game.arena().point(CELLS[0]);
        if (cell == null || cell.getWorld() == null) {
            return null;
        }
        Location at = cell.clone().add(dx, 0, dz);
        at.setYaw(yaw);
        return at.getBlock().isPassable() && at.clone().add(0, 1, 0).getBlock().isPassable() ? at : null;
    }

    /** Vrai dans le couloir de garde (devant les cellules, pas dedans). */
    public boolean inCorridor(Location loc) {
        Location cell = game.arena().point(CELLS[0]);
        if (cell == null || loc.getWorld() != cell.getWorld()) {
            return false;
        }
        double dx = loc.getX() - cell.getX();
        double dy = loc.getY() - cell.getY();
        double dz = loc.getZ() - cell.getZ();
        return dx > -1.5 && dx < 12 && dy > -1 && dy < 4 && dz > 4.4 && dz < 10.5;
    }

    /** Secondes avant que ce Soldat puisse libérer quelqu'un (0 = prêt). */
    public int freeCooldown(GamePlayer guard) {
        return Math.max(0, nextFree.getOrDefault(guard.uuid(), 0) - game.second());
    }

    /** Clic droit dans la prison ou devant sa grille. @return true si l'interaction a été prise en charge. */
    boolean interact(GamePlayer gp, double radius) {
        Player p = gp.player();
        Location gate = gate();
        Location corridor = corridor();
        if (!enabled() || gate == null || corridor == null || jailed(gp)) {
            return false;
        }
        Location loc = p.getLocation();
        if (inCorridor(loc)) {
            if (game.arena().near(loc, corridor, radius)) {
                move(p, gate); // on peut toujours ressortir
                return true;
            }
            if (gp.role() == Role.SOLDAT) {
                openFreeMenu(gp);
                return true;
            }
            return false;
        }
        if (gp.role() == Role.SOLDAT && game.arena().near(loc, gate, radius)) {
            move(p, corridor);
            return true;
        }
        return false;
    }

    private final Map<UUID, Long> lastMove = new java.util.HashMap<>();

    private void move(Player p, Location to) {
        long now = System.currentTimeMillis();
        Long last = lastMove.put(p.getUniqueId(), now);
        if (last != null && now - last < 700) {
            return; // un même clic peut compter deux fois : on ne ressort pas aussitôt entré
        }
        p.teleport(to);
        p.getWorld().playSound(to, Sound.BLOCK_IRON_DOOR_OPEN, 0.7f, 0.8f);
    }

    private void openFreeMenu(GamePlayer guard) {
        Player p = guard.player();
        int wait = freeCooldown(guard);
        if (wait > 0) {
            Msg.send(p, "<red>Tu pourras libérer un autre détenu dans " + wait + " s.");
            return;
        }
        List<GamePlayer> list = new ArrayList<>();
        for (UUID uuid : inmates.keySet()) {
            GamePlayer gp = game.get(uuid);
            if (gp != null && gp.isAlive() && gp.player() != null) {
                list.add(gp);
            }
        }
        if (list.isEmpty()) {
            Msg.send(p, "<gray>Les cellules sont vides.");
            return;
        }
        p.openInventory(new TargetMenu("Libérer…", list, target -> {
            p.closeInventory();
            if (!game.running() || !guard.isAlive() || guard.role() != Role.SOLDAT || jailed(guard)
                    || !inCorridor(p.getLocation()) || freeCooldown(guard) > 0) {
                return;
            }
            if (!jailed(target)) {
                Msg.send(p, "<gray>" + target.name() + " est déjà sorti(e).");
                return;
            }
            int recharge = game.t("roles.soldat.liberation-recharge");
            nextFree.put(guard.uuid(), game.second() + recharge);
            if (target.player() != null) {
                Msg.send(target.player(), "<gold>Quelqu'un ouvre ta cellule en silence…");
            }
            game.log().add(game.second(), "Le Soldat (" + guard.name() + ") libère " + target.name() + ".");
            release(target, false);
            Msg.send(p, "<green>Tu libères " + target.name() + ".</green> <gray>Prochaine libération dans " + recharge + " s.");
        }).getInventory());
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
        Msg.send(p, "<green>Tu sors de prison.</green> <gray>Tu as " + gp.warnings() + " avertissement"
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
