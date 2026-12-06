package fr.lorens.mafiamc.hud;

import com.destroystokyo.paper.ParticleBuilder;
import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.util.Msg;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tout ce qui aide le joueur à s'y retrouver :
 * tableau à droite, flèche vers la mission, faisceau sur la pièce,
 * marqueurs des passages secrets (visibles seulement par ceux qui peuvent les ouvrir),
 * et repères des points utiles à son rôle (code, coffre, registre).
 */
public class Hud {

    private static final String[] ARROWS = {"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"};
    private static final Color PASSAGE_COLOR = Color.fromRGB(170, 60, 255);
    private static final Color MISSION_COLOR = Color.fromRGB(255, 220, 60);
    private static final Color GATHERING_COLOR = Color.fromRGB(255, 70, 50);
    private static final Color ROLE_POINT_COLOR = Color.fromRGB(80, 200, 255);

    private final Game game;
    private BukkitTask task;
    private int ticks;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final List<TextDisplay> labels = new ArrayList<>();
    private final Map<UUID, Boolean> labelsShown = new HashMap<>();

    /** Une entrée ou sortie de passage : sa position et la pièce où elle mène. */
    private record Door(Location at, String leadsTo) {
    }

    private final List<Door> doors = new ArrayList<>();

    public Hud(Game game) {
        this.game = game;
    }

    private Arena arena() {
        return game.arena();
    }

    // ------------------------------------------------------------------
    // Cycle de vie
    // ------------------------------------------------------------------

    public void start() {
        doors.clear();
        for (Passage p : arena().passages().values()) {
            if (!p.complete()) {
                continue;
            }
            String roomA = roomName(p.doorA());
            String roomB = roomName(p.doorB());
            doors.add(new Door(p.doorA(), roomB));
            doors.add(new Door(p.doorB(), roomA));
            doors.add(new Door(p.insideA(), roomA));
            doors.add(new Door(p.insideB(), roomB));
            spawnLabel(p.doorA(), "<light_purple>✦ Passage secret</light_purple>\n<gray>vers " + roomB);
            spawnLabel(p.doorB(), "<light_purple>✦ Passage secret</light_purple>\n<gray>vers " + roomA);
            spawnLabel(p.insideA(), "<light_purple>Sortie</light_purple>\n<gray>vers " + roomA);
            spawnLabel(p.insideB(), "<light_purple>Sortie</light_purple>\n<gray>vers " + roomB);
        }
        task = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::fastTick, 5L, 5L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (TextDisplay label : labels) {
            label.remove();
        }
        labels.clear();
        labelsShown.clear();
        for (UUID uuid : boards.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
        boards.clear();
    }

    private void spawnLabel(Location at, String text) {
        Location loc = at.clone().add(0, 2.2, 0);
        TextDisplay label = loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(Msg.mm(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setVisibleByDefault(false);
            td.setPersistent(false);
            td.setShadowed(true);
        });
        labels.add(label);
    }

    private String roomName(Location loc) {
        Room room = arena().roomAt(loc);
        return room == null ? "un autre endroit" : room.displayName();
    }

    // ------------------------------------------------------------------
    // Toutes les secondes : tableau et visibilité des passages
    // ------------------------------------------------------------------

    public void secondTick() {
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            if (p == null) {
                continue;
            }
            updateBoard(gp, p);
            boolean show = gp.isAlive() && game.canUsePassages(gp);
            Boolean shown = labelsShown.get(gp.uuid());
            if (shown == null || shown != show) {
                labelsShown.put(gp.uuid(), show);
                for (TextDisplay label : labels) {
                    if (show) {
                        p.showEntity(game.plugin(), label);
                    } else {
                        p.hideEntity(game.plugin(), label);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 4 fois par seconde : flèche, faisceau, particules
    // ------------------------------------------------------------------

    private void fastTick() {
        if (!game.running()) {
            return;
        }
        ticks++;
        double radius = game.cfg().getDouble("actions.rayon-interaction");
        double passageView = game.cfg().getDouble("guidage.distance-passages");
        for (GamePlayer gp : game.alive()) {
            Player p = gp.player();
            Location here = p.getLocation();
            boolean passages = game.canUsePassages(gp);

            // Marqueurs des passages secrets
            if (passages) {
                for (Door door : doors) {
                    if (arena().near(here, door.at(), passageView)) {
                        particles(p, door.at().clone().add(0, 1, 0), PASSAGE_COLOR, 8, 0.35, 0.8);
                    }
                }
            }
            // Points utiles au rôle
            for (Location point : rolePoints(gp)) {
                if (arena().near(here, point, passageView)) {
                    particles(p, point.clone().add(0, 1, 0), ROLE_POINT_COLOR, 6, 0.3, 0.6);
                }
            }
            // Faisceau au-dessus de la pièce de la mission
            Mission m = gp.mission();
            Location target = missionTarget(m);
            if (target != null && game.cfg().getBoolean("guidage.faisceau") && ticks % 2 == 0) {
                beam(p, target, m.gathering() ? GATHERING_COLOR : MISSION_COLOR);
            }

            if (game.channeling(gp) || game.cameras().watching(gp.uuid()) || game.prison().jailed(gp)) {
                continue; // la barre d'action montre l'action, la caméra ou le temps de prison
            }
            String hint = interactionHint(gp, here, radius, passages);
            if (hint == null) {
                hint = missionHint(gp, m, target, here);
            }
            if (hint != null) {
                p.sendActionBar(Msg.mm(hint));
            }
        }
    }

    private List<Location> rolePoints(GamePlayer gp) {
        List<Location> points = new ArrayList<>();
        if (gp.role() == Role.CAMBRIOLEUR) {
            for (String part : new String[]{"code-tableau", "code-cave", "code-voiture"}) {
                if (!gp.codeParts().contains(part) && arena().point(part) != null) {
                    points.add(arena().point(part));
                }
            }
            if (gp.codeParts().size() >= 3 && !game.safeOpened() && arena().point("coffre") != null) {
                points.add(arena().point("coffre"));
            }
        }
        if (gp.camp() == Camp.POLICE && !gp.readRegister() && arena().point("registre") != null) {
            points.add(arena().point("registre"));
        }
        return points;
    }

    private String interactionHint(GamePlayer gp, Location here, double radius, boolean passages) {
        for (Door door : doors) {
            if (arena().near(here, door.at(), radius)) {
                return passages
                        ? "<light_purple>✦ Clic droit</light_purple> <white>: passage secret vers " + door.leadsTo()
                        : null;
            }
        }
        if (gp.role() == Role.CAMBRIOLEUR) {
            for (String part : new String[]{"code-tableau", "code-cave", "code-voiture"}) {
                if (!gp.codeParts().contains(part) && arena().near(here, arena().point(part), radius)) {
                    return "<aqua>Clic droit</aqua> <white>: fouiller (seul dans la pièce)";
                }
            }
            if (!game.safeOpened() && arena().near(here, arena().point("coffre"), radius)) {
                return gp.codeParts().size() >= 3
                        ? "<aqua>Clic droit</aqua> <white>: ouvrir le coffre (seul dans la pièce)"
                        : "<gray>Le coffre : il te manque " + (3 - gp.codeParts().size()) + " partie(s) du code";
            }
        }
        if (gp.camp() == Camp.POLICE && !gp.readRegister() && arena().near(here, arena().point("registre"), radius)) {
            return "<aqua>Clic droit</aqua> <white>: lire le registre de la famille (seul)";
        }
        return null;
    }

    private Location missionTarget(Mission m) {
        if (m == null || m.done()) {
            return null;
        }
        if (m.carMission()) {
            return game.car() == null ? null : game.car().getLocation();
        }
        Cuboid c = arena().cuboid(m.room());
        if (c == null) {
            return null;
        }
        var world = Bukkit.getWorld(c.world());
        return world == null ? null : c.floorCenter(world);
    }

    private String missionHint(GamePlayer gp, Mission m, Location target, Location here) {
        int now = game.second();
        if (m == null || m.done()) {
            Game.TimedEvent next = game.nextEvent();
            if (next == null) {
                return null;
            }
            return "<gray>Pas de mission. Prochain event : <white>" + next.name() + "</white> dans " + Msg.time(next.second() - now);
        }
        int left = Math.max(0, m.deadline() - now);
        String color = m.gathering() ? "red" : "yellow";
        String prefix = m.gathering() ? "⚠ " : "";
        if (!m.carMission() && arena().roomAt(here) == m.room()) {
            int stay = Math.max(0, game.t("missions.temps-sur-place") - m.secondsInRoom());
            return "<green>✔ Tu y es</green> <white>: " + m.label() + " <gray>(reste encore " + stay + " s)";
        }
        String guide = target == null ? "" : " " + direction(here, target);
        return "<" + color + ">" + prefix + m.label() + "</" + color + "> <gray>→ " + m.room().displayName()
                + guide + " <white>" + left + " s";
    }

    /** Flèche, distance et étage vers la cible. */
    private String direction(Location from, Location to) {
        if (from.getWorld() == null || !from.getWorld().equals(to.getWorld())) {
            return "";
        }
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double dy = to.getY() - from.getY();
        int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double diff = ((targetYaw - from.getYaw()) % 360 + 360) % 360;
        String arrow = ARROWS[(int) Math.round(diff / 45.0) % 8];
        String floor = dy > 3 ? " <aqua>▲ monte" : dy < -3 ? " <aqua>▼ descends" : "";
        return "<gold>" + arrow + "</gold> <white>" + distance + " m" + floor;
    }

    private void particles(Player p, Location at, Color color, int count, double spread, double spreadY) {
        new ParticleBuilder(Particle.DUST)
                .location(at)
                .receivers(p)
                .count(count)
                .offset(spread, spreadY, spread)
                .color(color, 1.4f)
                .force(true)
                .spawn();
    }

    private void beam(Player p, Location base, Color color) {
        if (!p.getWorld().equals(base.getWorld())) {
            return;
        }
        for (double y = 0; y < 14; y += 0.7) {
            new ParticleBuilder(Particle.DUST)
                    .location(base.clone().add(0, y, 0))
                    .receivers(p)
                    .count(1)
                    .color(color, 2.0f)
                    .force(true)
                    .spawn();
        }
    }

    // ------------------------------------------------------------------
    // Tableau à droite
    // ------------------------------------------------------------------

    private static final String[] ENTRIES = new String[15];

    static {
        for (int i = 0; i < ENTRIES.length; i++) {
            ENTRIES[i] = "§" + Integer.toHexString(i) + "§r";
        }
    }

    /** Cache les pseudos au-dessus des têtes : chaque joueur a son propre tableau, donc une équipe par tableau. */
    private void hideNames(Scoreboard board) {
        if (!game.cfg().getBoolean("guidage.cacher-pseudos", true)) {
            return;
        }
        org.bukkit.scoreboard.Team team = board.getTeam("mafia-pseudos");
        if (team == null) {
            team = board.registerNewTeam("mafia-pseudos");
            team.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY, org.bukkit.scoreboard.Team.OptionStatus.NEVER);
            team.setCanSeeFriendlyInvisibles(false);
        }
        for (GamePlayer other : game.players()) {
            Player op = other.player();
            if (op != null && !team.hasEntry(op.getName())) {
                team.addEntry(op.getName());
            }
        }
    }

    private void updateBoard(GamePlayer gp, Player p) {
        Scoreboard board = boards.computeIfAbsent(gp.uuid(), u -> {
            Scoreboard b = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = b.registerNewObjective("mafia", Criteria.DUMMY, Msg.mm("<white>" + Glyphs.glass() + "</white><gold><b>Repas de la Mafia"));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
            return b;
        });
        if (p.getScoreboard() != board) {
            p.setScoreboard(board);
        }
        hideNames(board);
        Objective o = board.getObjective("mafia");
        if (o == null) {
            return;
        }
        List<Component> lines = boardLines(gp);
        for (int i = 0; i < ENTRIES.length; i++) {
            if (i < lines.size()) {
                Score score = o.getScore(ENTRIES[i]);
                score.setScore(ENTRIES.length - i);
                score.customName(lines.get(i));
            } else {
                board.resetScores(ENTRIES[i]);
            }
        }
    }

    private List<Component> boardLines(GamePlayer gp) {
        List<String> l = new ArrayList<>();
        int now = game.second();
        int end = game.t("deroule.fin");
        String c = gp.camp().colorTag();
        l.add("<white>" + Glyphs.camp(gp.camp()) + "</white><gray>Rôle : <" + c + ">" + Game.capitalize(gp.role().displayName()));
        l.add("<white>" + Glyphs.clock() + "</white><gray>" + game.course().displayName() + " <dark_gray>•</dark_gray> <white>" + Msg.time(Math.max(0, end - now)));
        l.add(" ");
        if (!gp.isAlive()) {
            l.add("<dark_gray>Tu es un fantôme.");
            l.add("<dark_gray>Tu ne parles qu'aux fantômes.");
        } else {
            Mission m = gp.mission();
            if (m != null && !m.done()) {
                l.add(m.gathering() ? "<red><b>⚠ Event obligatoire" : "<yellow><b>Ta mission");
                l.add(" <white>" + shorten(m.label(), 28));
                l.add(" <gray>" + shorten(m.room().displayName(), 20) + " <white>" + Math.max(0, m.deadline() - now) + " s");
            } else {
                l.add("<yellow><b>Ta mission");
                l.add(" <gray>Aucune pour l'instant");
            }
        }
        l.add("  ");
        Game.TimedEvent next = game.nextEvent();
        if (next != null) {
            l.add("<gold><b>Prochain event");
            l.add(" <white>" + shorten(next.name(), 28));
            String where = next.room() == null ? "" : " <gray>• " + shorten(next.room().displayName(), 16);
            l.add(" <gray>dans <white>" + Msg.time(next.second() - now) + where);
        }
        if (gp.isAlive()) {
            l.add("   ");
            int max = game.t("sanctions.expulsion-a");
            String color = gp.warnings() == 0 ? "green" : "red";
            l.add("<gray>Avertissements : <" + color + ">" + gp.warnings() + (max > 0 ? "/" + max : ""));
            if (game.prison().jailed(gp)) {
                l.add("<dark_gray>En prison : <white>" + game.prison().remaining(gp) + " s");
            }
            if (game.merchant().enabled()) {
                l.add("<gray>Or : <gold>" + gp.gold() + (gp.vest() ? " <gray>• <white>gilet" : ""));
            }
            String power = powerLine(gp);
            if (power != null) {
                l.add(power);
            }
            if (game.canUsePassages(gp)) {
                l.add("<light_purple>✦ Passages secrets ouverts");
            }
        }
        List<Component> out = new ArrayList<>();
        for (String s : l) {
            out.add(Msg.mm(s));
        }
        return out;
    }

    private String powerLine(GamePlayer gp) {
        return switch (gp.role()) {
            case FEMME -> window(gp, "roles.femme", "bar");
            case CUISINIER -> window(gp, "roles.cuisinier", "cuisine");
            case NEVEU -> window(gp, "roles.neveu", "cave");
            case CHAUFFEUR -> window(gp, "roles.chauffeur", "garage");
            case AGENT -> window(gp, "roles.agent", "bureau");
            case GARDE -> gp.powerUsed() ? "<gray>Passe-partout : utilisé" : "<green>Passe-partout : prêt";
            case INSPECTEUR -> "<gray>Appels : <white>" + gp.calls() + "/2 <gray>(bureau)";
            case MEDECIN -> gp.powerUsed() ? "<gray>Antidote : donné" : "<green>Antidote : prêt";
            case VEILLEUR -> "<gray>Caméras : <white>" + game.cfg().getString("roles.veilleur.piece", "securite");
            case JARDINIER -> gp.kills() >= 1 + gp.bonusUses() ? "<gray>Sécateur : utilisé" : "<green>Sécateur : prêt <gray>(vignes)";
            case PAPARAZZI -> "<gray>Photos : <white>" + gp.photos() + "/" + game.t("roles.paparazzi.photos");
            case AMANT -> {
                GamePlayer mate = gp.soulmate() == null ? null : game.get(gp.soulmate());
                yield mate == null ? null : "<light_purple>❤ " + mate.name() + " <gray>: "
                        + (mate.status() == GamePlayer.Status.DEAD || mate.status() == GamePlayer.Status.LEFT ? "<red>perdu(e)"
                        : gp.powerUsed() ? "<green>en vie, rose offerte" : "<green>en vie");
            }
            case CAMBRIOLEUR -> "<gray>Code : <white>" + gp.codeParts().size() + "/3"
                    + (game.safeOpened() ? " <green>coffre ouvert" : "");
            default -> null;
        };
    }

    private String window(GamePlayer gp, String path, String where) {
        if (gp.powerUsed()) {
            return "<gray>Pouvoir : utilisé";
        }
        int now = game.second();
        int start = game.t(path + ".fenetre-debut");
        int end = game.t(path + ".fenetre-fin");
        if (now < start) {
            return "<gray>Pouvoir dans <white>" + Msg.time(start - now) + " <gray>(" + where + ")";
        }
        if (now < end) {
            return "<green>Pouvoir prêt <gray>(" + where + ", " + Msg.time(end - now) + ")";
        }
        return "<dark_gray>Pouvoir : trop tard";
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
