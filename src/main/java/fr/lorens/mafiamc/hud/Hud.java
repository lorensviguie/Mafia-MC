package fr.lorens.mafiamc.hud;

import com.destroystokyo.paper.ParticleBuilder;
import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.game.Finds;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Mission;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.util.Msg;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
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
 * marqueurs des passages secrets (visibles seulement par ceux qui peuvent les ouvrir ; les autres
 * voient seulement « mur creux » de près), guidage et vitesse dans les tunnels,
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
    private final Map<TextDisplay, Passage> labelPassages = new HashMap<>();
    /** Pour chaque joueur, les passages dont il voit les étiquettes (ids séparés par des virgules). */
    private final Map<UUID, String> labelsShown = new HashMap<>();

    /** Une entrée ou sortie de passage : sa position et son passage. */
    private record Door(Location at, Passage passage, boolean exit) {
    }

    private final List<Door> doors = new ArrayList<>();
    /** La barre de mission de chaque joueur, sous celle de la soirée. */
    private final Map<UUID, BossBar> missionBars = new HashMap<>();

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
            doors.add(new Door(p.doorA(), p, false));
            doors.add(new Door(p.doorB(), p, false));
            doors.add(new Door(p.insideA(), p, true));
            doors.add(new Door(p.insideB(), p, true));
            spawnLabel(p, p.doorA(), "<light_purple>✦ Passage secret</light_purple>\n<gray>vers " + roomB);
            spawnLabel(p, p.doorB(), "<light_purple>✦ Passage secret</light_purple>\n<gray>vers " + roomA);
            // Les sorties (dans le tunnel) sont visibles par tous : on ne reste jamais coincé dedans.
            spawnLabel(null, p.insideA(), "<light_purple>Sortie</light_purple>\n<gray>vers " + roomA);
            spawnLabel(null, p.insideB(), "<light_purple>Sortie</light_purple>\n<gray>vers " + roomB);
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
        labelPassages.clear();
        labelsShown.clear();
        for (Map.Entry<UUID, BossBar> e : missionBars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) {
                p.hideBossBar(e.getValue());
            }
        }
        missionBars.clear();
        for (UUID uuid : boards.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
        boards.clear();
    }

    private void spawnLabel(Passage passage, Location at, String text) {
        Location loc = at.clone().add(0, 2.2, 0);
        TextDisplay label = loc.getWorld().spawn(loc, TextDisplay.class, td -> {
            td.text(Msg.mm(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setVisibleByDefault(false);
            td.setPersistent(false);
            td.setShadowed(true);
        });
        labels.add(label);
        if (passage != null) {
            labelPassages.put(label, passage);
        }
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
            updateMissionBar(gp, p);
            StringBuilder open = new StringBuilder();
            if (gp.isAlive()) {
                for (Passage passage : arena().passages().values()) {
                    if (game.canUsePassage(gp, passage)) {
                        open.append(passage.id()).append(',');
                    }
                }
            }
            String key = open.toString();
            if (!key.equals(labelsShown.get(gp.uuid()))) {
                labelsShown.put(gp.uuid(), key);
                for (TextDisplay label : labels) {
                    Passage passage = labelPassages.get(label);
                    if (gp.isAlive() && (passage == null || game.canUsePassage(gp, passage))) {
                        p.showEntity(game.plugin(), label);
                    } else {
                        p.hideEntity(game.plugin(), label);
                    }
                }
            }
        }
    }

    /** Quoi faire, où, et combien de temps il reste (les events obligatoires sont déjà sur la barre du haut). */
    private void updateMissionBar(GamePlayer gp, Player p) {
        int now = game.second();
        Mission m = gp.mission();
        boolean active = m != null && !m.done();
        String text = null;
        float progress = 1f;
        BossBar.Color color = BossBar.Color.WHITE;
        if (gp.isAlive() && !game.prison().jailed(gp)) {
            if (active && !m.gathering()) {
                int left = Math.max(0, m.deadline() - now);
                color = left <= 30 ? BossBar.Color.RED : BossBar.Color.YELLOW;
                progress = left / (float) Math.max(1, Math.max(left, game.t("missions.duree")));
                text = "<yellow>" + m.label() + "</yellow> <gray>→</gray> <white>" + m.room().displayName()
                        + "</white> <gray>• reste <white>" + Msg.time(left);
            } else if (active) {
                text = null;
            } else if (game.activeGathering() != null && m != null && m.gathering()) {
                color = BossBar.Color.GREEN;
                text = "<green>✔ Présence notée</green> <gray>: tu es libre";
            } else if (game.nextMissionAt() > 0) {
                int wait = game.nextMissionAt() - now;
                progress = Math.min(1f, wait / (float) Math.max(1, game.t("missions.intervalle")));
                text = "<gray>Pas de mission • la prochaine dans <white>" + Msg.time(wait);
            }
        }
        BossBar bar = missionBars.get(gp.uuid());
        if (text == null) {
            if (bar != null) {
                p.hideBossBar(bar);
            }
            return;
        }
        if (bar == null) {
            bar = BossBar.bossBar(Component.empty(), 1f, color, BossBar.Overlay.PROGRESS);
            missionBars.put(gp.uuid(), bar);
        }
        bar.name(Msg.mm(text));
        bar.progress(Math.max(0f, Math.min(1f, progress)));
        bar.color(color);
        p.showBossBar(bar);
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
            // Marqueurs des passages secrets que le joueur peut ouvrir
            for (Door door : doors) {
                if (arena().near(here, door.at(), passageView) && (door.exit() || game.canUsePassage(gp, door.passage()))) {
                    particles(p, door.at().clone().add(0, 1, 0), PASSAGE_COLOR, 8, 0.35, 0.8);
                }
            }
            // Dans un tunnel : on court plus vite (on connaît le chemin)
            Passage inside = arena().passageAt(here);
            int speed = game.cfg().getInt("passages.vitesse", 2);
            if (inside != null && speed > 0) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 15, speed - 1, true, false, false));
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
            String hint = interactionHint(gp, here, radius);
            if (hint == null && inside != null) {
                hint = tunnelHint(inside, here);
            }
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
        if (game.finds().canReadRegister(gp) && arena().point("registre") != null) {
            points.add(arena().point("registre"));
        }
        if (gp.role() == Role.SOLDAT && game.prison().enabled() && game.prison().gate() != null) {
            points.add(game.prison().gate());
        }
        points.addAll(game.riddles().points(gp));
        points.addAll(game.finds().sparkles(gp, gp.player().getLocation()));
        Location revolver = game.vineyardRevolver().location();
        if (revolver != null && arena().near(gp.player().getLocation(), revolver, 6)) {
            points.add(revolver.clone().add(0, -0.8, 0)); // un éclat dans les vignes, vu seulement de tout près
        }
        return points;
    }

    /** Dans un tunnel : les deux sorties, avec flèche et distance. */
    private String tunnelHint(Passage passage, Location here) {
        if (!passage.complete()) {
            return null;
        }
        return "<light_purple>✦ " + passage.displayName() + "</light_purple> <gray>│ "
                + "<white>" + roomName(passage.doorA()) + " " + direction(here, passage.insideA())
                + " <gray>│ <white>" + roomName(passage.doorB()) + " " + direction(here, passage.insideB());
    }

    private String interactionHint(GamePlayer gp, Location here, double radius) {
        Arena.Crossing crossing = arena().crossing(here, radius);
        if (crossing != null) {
            Passage passage = crossing.passage();
            if (crossing.leaving()) {
                return "<light_purple>✦ Clic droit</light_purple> <white>: sortir vers " + roomName(crossing.dest());
            }
            return game.canUsePassage(gp, passage)
                    ? "<light_purple>✦ Clic droit</light_purple> <white>: passage secret vers "
                            + roomName(crossing.sideA() ? passage.doorB() : passage.doorA())
                    : "<dark_aqua>✦ Ce mur sonne creux…</dark_aqua> <gray>un passage secret, fermé pour toi";
        }
        if (game.prison().inCorridor(here)) {
            if (arena().near(here, game.prison().corridor(), radius)) {
                return "<aqua>Clic droit</aqua> <white>: ressortir vers la cave";
            }
            int wait = game.prison().freeCooldown(gp);
            return gp.role() != Role.SOLDAT ? null : wait > 0 ? "<gray>Prochaine libération dans " + wait + " s"
                    : "<aqua>Clic droit</aqua> <white>: libérer un détenu";
        }
        if (gp.role() == Role.SOLDAT && game.prison().enabled() && arena().near(here, game.prison().gate(), radius)) {
            return "<aqua>Clic droit</aqua> <white>: entrer dans la prison";
        }
        if (gp.role() == Role.NEVEU && !gp.powerUsed() && arena().roomAt(here) == Room.CAVE
                && game.second() >= game.t("roles.neveu.fenetre-debut") && game.second() < game.t("roles.neveu.fenetre-fin")) {
            return game.aloneInZone(gp, Room.CAVE.key(), null)
                    ? "<gold>Clic droit avec le pistolet</gold> <white>: couper le courant (reste seul " + game.t("actions.canalisation") + " s)"
                    : "<red>Tu n'es pas seul dans la cave</red> <gray>: impossible de couper le courant";
        }
        if (game.freshBodyNear(gp, here)) {
            return "<dark_red>Un corps…</dark_red> <white>clic droit dessus pour donner l'alerte";
        }
        String find = game.finds().hint(gp, here);
        if (find != null) {
            return find;
        }
        String riddle = game.riddles().hint(gp, here);
        String fun = riddle != null ? riddle : game.casino().hint(here);
        if (fun != null) {
            return fun;
        }
        org.bukkit.block.Block looked = gp.player().getTargetBlockExact(4);
        if (looked != null && looked.getType() == org.bukkit.Material.BREWING_STAND && game.cfg().getBoolean("bar.actif", true)) {
            return "<gold>Clic droit</gold> <white>: commander un cocktail ou un cigare";
        }
        if (arena().near(here, game.vineyardRevolver().location(), 3)) {
            return "<gold>Quelque chose brille au pied de la vigne…</gold> <white>clic droit";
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
        if (game.finds().canReadRegister(gp) && arena().near(here, arena().point("registre"), radius)) {
            return "<aqua>Clic droit</aqua> <white>: lire le registre de la famille (seul)";
        }
        Location cross = game.finds().mapTarget(gp);
        return cross == null ? null : "<gold>✗ Le trésor</gold> " + direction(here, cross);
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
        String duo = m.duo() ? game.duoMissions().hint(gp) : null;
        if (duo != null) {
            return duo;
        }
        if (!m.carMission() && !m.duo() && arena().roomAt(here) == m.room()) {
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
        l.add("<white>" + Glyphs.clock() + "</white><gray>" + game.course().displayName() + " <dark_gray>•</dark_gray> <white>" + Msg.time(now) + " <gray>/ " + Msg.time(end));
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
            l.add("<gray>Avertissements : <" + color + ">" + gp.warnings() + (max > 0 ? "/" + max : "")
                    + (game.merchant().enabled() ? " <gray>• Or : <gold>" + gp.gold() + (gp.vest() ? " <gray>• <white>gilet" : "") : ""));
            if (game.prison().jailed(gp)) {
                l.add("<dark_gray>En prison : <white>" + game.prison().remaining(gp) + " s");
            }
            Finds finds = game.finds();
            if (Finds.races(gp.camp()) && finds.pagesNeeded() > 0) {
                l.add(finds.registerRead() ? "<gray>Registre : déchiffré"
                        : finds.registerWinner() == null ? "<gray>Registre : <blue>Police " + finds.pages(Camp.POLICE) + "</blue> • <red>Traîtres "
                        + finds.pages(Camp.TRAITRES) + "</red> /" + finds.pagesNeeded()
                        : finds.registerWinner() == gp.camp() ? "<green>Registre : va le lire !" : "<gray>Registre : perdu");
            }
            String power = powerLine(gp);
            if (power != null) {
                l.add(power);
            }
            int open = 0;
            for (Passage passage : arena().passages().values()) {
                if (game.canUsePassage(gp, passage)) {
                    open++;
                }
            }
            if (open > 0) {
                l.add("<light_purple>✦ Passages secrets : " + open + "/" + arena().passages().size());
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
            case PARRAIN -> Finds.carried(gp, fr.lorens.mafiamc.util.Items.EXPOSE) ? "<green>Exposé : prêt <gray>(clic droit)"
                    : gp.exposes() < game.t("roles.parrain.exposes") ? "<gray>Exposé : au prochain event" : "<gray>Exposés : utilisés";
            case FEMME -> window(gp, "roles.femme", "bar");
            case CUISINIER -> window(gp, "roles.cuisinier", "cuisine");
            case NEVEU -> game.blackout() && gp.powerUsed() ? "<red>Courant coupé : tire !"
                    : !gp.powerUsed() && game.second() >= game.t("roles.neveu.fenetre-debut") && !game.canEnter(gp, Room.CAVE)
                    ? "<gray>Coupure : cave fermée à clé" : window(gp, "roles.neveu", "seul, cave");
            case CHAUFFEUR -> window(gp, "roles.chauffeur", "garage");
            case AGENT -> window(gp, "roles.agent", "bureau");
            case GARDE -> gp.powerUsed() ? "<gray>Passe-partout : utilisé" : "<green>Passe-partout : prêt";
            case BRIGADIER -> gp.powerUsed() ? "<gray>Menottes : utilisées" : "<green>Menottes : prêtes";
            case PICKPOCKET -> gp.nextSteal() > game.second() ? "<gray>Vol dans <white>" + (gp.nextSteal() - game.second()) + " s" : "<green>Vol : prêt";
            case USURPATEUR -> gp.powerUsed() ? "<gray>Masque : utilisé" : "<green>Masque : prêt <gray>(un cadavre)";
            case INSPECTEUR -> "<gray>Appels : <white>" + gp.calls() + "/2 <gray>(bureau)";
            case MEDECIN -> {
                GamePlayer protege = gp.protege() == null ? null : game.get(gp.protege());
                yield gp.powerUsed() ? "<gray>Antidote : épuisé"
                        : protege == null ? "<green>Antidote : prêt <gray>(bar ou cuisine)" : "<green>Immunisé(e) : <white>" + protege.name();
            }
            case FAUSSAIRE -> {
                GamePlayer fake = game.fakeParrain() == null ? null : game.get(game.fakeParrain());
                yield fake == null ? "<green>Faux papiers : prêts" : "<gray>Faux Parrain : <white>" + fake.name();
            }
            case PORTIER -> {
                GamePlayer model = gp.model() == null ? null : game.get(gp.model());
                yield gp.avenged() ? "<green>Vengeance accomplie"
                        : gp.vengeance() != null ? "<red>Venge " + (model == null ? "ton modèle" : model.name()) + " <gray>(dague)"
                        : model == null ? "<gray>Liste : premier à un event" : "<gold>Modèle : <white>" + model.name() + " <gray>• liste : premier à un event";
            }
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
