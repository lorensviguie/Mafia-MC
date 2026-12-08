package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.util.ClickMenu;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Les énigmes des passages secrets, tirées au hasard à chaque soirée :
 * le code du registre (salle secrète, Police et Traîtres), la suite des contrebandiers (tunnel cave ↔ garage, Mafia)
 * et les cristaux de la grotte (tunnel de la colline, pour tous).
 */
public class Riddles {

    public static final String SMUGGLERS = "enigme-garage", GROTTO = "enigme-jardin";

    private static final Material[] COLORS = {Material.RED_WOOL, Material.YELLOW_WOOL, Material.LIME_WOOL, Material.LIGHT_BLUE_WOOL, Material.PURPLE_WOOL};
    private static final Material[] DARK = {Material.RED_TERRACOTTA, Material.YELLOW_TERRACOTTA, Material.LIME_TERRACOTTA, Material.LIGHT_BLUE_TERRACOTTA};
    private static final String[] NAMES = {"<red>Rouge", "<yellow>Jaune", "<green>Vert", "<aqua>Bleu", "<light_purple>Violet"};
    private static final int TRIES = 5;

    /** Le code que cherche un joueur, et ses essais. */
    private static final class Code {
        final int[] secret = new int[3];
        final List<int[]> tries = new ArrayList<>();
        final List<Integer> entry = new ArrayList<>();
    }

    private final Game game;
    private int evening;
    private final Map<UUID, Code> codes = new HashMap<>();
    private final Set<Camp> registerOpen = EnumSet.noneOf(Camp.class);
    private final Set<UUID> smugglersDone = new HashSet<>();
    private final Set<UUID> grottoDone = new HashSet<>();

    Riddles(Game game) {
        this.game = game;
    }

    void clear() {
        evening++;
        codes.clear();
        registerOpen.clear();
        smugglersDone.clear();
        grottoDone.clear();
    }

    private boolean enabled() {
        return game.cfg().getBoolean("enigmes.actives", true);
    }

    private boolean ready(GamePlayer gp, int tonight) {
        return tonight == evening && game.running() && gp.isAlive() && gp.player() != null;
    }

    private String at(Location here) {
        if (enabled()) {
            for (String id : new String[]{SMUGGLERS, GROTTO}) {
                if (game.arena().near(here, game.arena().point(id), 2.6)) {
                    return id;
                }
            }
        }
        return null;
    }

    private boolean done(GamePlayer gp, String id) {
        return (id.equals(SMUGGLERS) ? smugglersDone : grottoDone).contains(gp.uuid());
    }

    public String hint(GamePlayer gp, Location here) {
        String id = at(here);
        if (id == null || done(gp, id)) {
            return null;
        }
        return "<gold>Clic droit</gold> <white>sur le pupitre : l'énigme " + (id.equals(GROTTO) ? "des cristaux" : "des contrebandiers");
    }

    /** Énigmes encore à faire par ce joueur, à marquer dans les tunnels. */
    public List<Location> points(GamePlayer gp) {
        List<Location> out = new ArrayList<>();
        for (String id : new String[]{SMUGGLERS, GROTTO}) {
            Location point = game.arena().point(id);
            if (enabled() && point != null && !done(gp, id) && (id.equals(GROTTO) || gp.camp() == Camp.MAFIA)) {
                out.add(point);
            }
        }
        return out;
    }

    /** Clic droit sur le pupitre d'une énigme. @return true si c'en est un. */
    public boolean interact(GamePlayer gp, Block block) {
        String id = block != null && block.getType() == Material.LECTERN ? at(block.getLocation().add(0.5, 0, 0.5)) : null;
        if (id == null) {
            return false;
        }
        if (done(gp, id)) {
            Msg.send(gp.player(), "<gray>Tu as déjà résolu cette énigme.");
        } else if (id.equals(GROTTO)) {
            lights(gp);
        } else if (gp.camp() != Camp.MAFIA) {
            Msg.send(gp.player(), "<gray>Des signes de la Famille… Seule la Mafia peut les comprendre.");
        } else {
            memory(gp);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Bibliothèque : le code du registre
    // ------------------------------------------------------------------

    boolean registerOpen(Camp camp) {
        return !enabled() || registerOpen.contains(camp);
    }

    /** Trois couleurs à retrouver, parmi cinq. Après 5 essais ratés, le code change. */
    void registerCode(GamePlayer gp) {
        Code code = codes.computeIfAbsent(gp.uuid(), k -> newCode());
        ClickMenu menu = new ClickMenu("Le code du registre", 6);
        for (int row = 0; row < code.tries.size(); row++) {
            int[] guess = code.tries.get(row);
            for (int i = 0; i < 3; i++) {
                menu.set(row * 9 + 1 + i, COLORS[guess[i]], 1, null, NAMES[guess[i]]);
            }
            int[] score = score(code.secret, guess);
            if (score[0] > 0) {
                menu.set(row * 9 + 5, Material.LIME_DYE, score[0], null, "<green>Bien placées : " + score[0]);
            }
            if (score[1] > 0) {
                menu.set(row * 9 + 6, Material.YELLOW_DYE, score[1], null, "<yellow>Bonnes couleurs, mal placées : " + score[1]);
            }
            if (score[0] + score[1] == 0) {
                menu.set(row * 9 + 5, Material.GRAY_DYE, 1, null, "<gray>Aucune bonne couleur");
            }
        }
        for (int i = 0; i < code.entry.size(); i++) {
            menu.set(code.tries.size() * 9 + 1 + i, COLORS[code.entry.get(i)], 1, null, NAMES[code.entry.get(i)]);
        }
        int tonight = evening;
        for (int i = 0; i < COLORS.length; i++) {
            int color = i;
            menu.set(46 + i, COLORS[i], 1, () -> {
                if (ready(gp, tonight)) {
                    guess(gp, code, color);
                }
            }, NAMES[i], "<gray>Clic : ajouter cette couleur");
        }
        menu.set(53, Material.BOOK, 1, null, "<gold>Retrouve les 3 couleurs, dans l'ordre", "<gray>Une couleur peut revenir.",
                "<green>Vert</green><gray> : bonne couleur, bien placée.", "<yellow>Jaune</yellow><gray> : bonne couleur, mal placée.",
                "<gray>" + TRIES + " essais, puis le code change.");
        gp.player().openInventory(menu.getInventory());
    }

    private Code newCode() {
        Code code = new Code();
        for (int i = 0; i < 3; i++) {
            code.secret[i] = game.random().nextInt(COLORS.length);
        }
        return code;
    }

    private void guess(GamePlayer gp, Code code, int color) {
        Player p = gp.player();
        if (codes.get(gp.uuid()) != code) {
            return;
        }
        code.entry.add(color);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.6f);
        if (code.entry.size() == 3) {
            int[] guess = {code.entry.get(0), code.entry.get(1), code.entry.get(2)};
            code.entry.clear();
            code.tries.add(guess);
            if (score(code.secret, guess)[0] == 3) {
                codes.remove(gp.uuid());
                registerOpen.add(gp.camp());
                p.closeInventory();
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 0.8f, 1.2f);
                Msg.send(p, "<green>Le code est le bon !</green> Clic droit encore une fois pour lire le registre, seul.");
                game.log().add(game.second(), gp.name() + " perce le code du registre.");
                return;
            }
            if (code.tries.size() >= TRIES) {
                codes.remove(gp.uuid());
                p.closeInventory();
                p.playSound(p.getLocation(), Sound.BLOCK_CHEST_LOCKED, 0.8f, 0.8f);
                Msg.send(p, "<red>Le mécanisme se bloque et le code change.</red> <gray>Recommence.");
                return;
            }
        }
        registerCode(gp);
    }

    /** {bien placées, bonnes couleurs mal placées}. */
    private static int[] score(int[] secret, int[] guess) {
        int placed = 0;
        int[] left = new int[COLORS.length];
        int[] tried = new int[COLORS.length];
        for (int i = 0; i < secret.length; i++) {
            if (secret[i] == guess[i]) {
                placed++;
            } else {
                left[secret[i]]++;
                tried[guess[i]]++;
            }
        }
        int misplaced = 0;
        for (int i = 0; i < left.length; i++) {
            misplaced += Math.min(left[i], tried[i]);
        }
        return new int[]{placed, misplaced};
    }

    // ------------------------------------------------------------------
    // Garage : la suite des contrebandiers (Mafia)
    // ------------------------------------------------------------------

    /** Des couleurs s'allument l'une après l'autre : il faut les refaire dans l'ordre. */
    private void memory(GamePlayer gp) {
        Player p = gp.player();
        int tonight = evening;
        int length = Math.max(3, game.t("enigmes.memoire"));
        int[] sequence = new int[length];
        for (int i = 0; i < length; i++) {
            sequence[i] = game.random().nextInt(DARK.length);
        }
        ClickMenu menu = new ClickMenu("Retiens la suite…", 3);
        for (int i = 0; i < DARK.length; i++) {
            off(menu, i, null);
        }
        p.openInventory(menu.getInventory());
        new BukkitRunnable() {
            int tick;

            @Override
            public void run() {
                if (!ready(gp, tonight) || p.getOpenInventory().getTopInventory().getHolder() != menu) {
                    cancel();
                    return;
                }
                int step = tick / 2;
                if (step >= length) {
                    cancel();
                    answer(gp, menu, sequence, tonight);
                    return;
                }
                if (tick % 2 == 0) {
                    menu.set(slot(sequence[step]), COLORS[sequence[step]], step + 1, null, NAMES[sequence[step]]);
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.8f, 0.7f + 0.3f * sequence[step]);
                } else {
                    off(menu, sequence[step], null);
                }
                tick++;
            }
        }.runTaskTimer(game.plugin(), 15L, 10L);
    }

    private static int slot(int color) {
        return 10 + color * 2;
    }

    private void off(ClickMenu menu, int color, Runnable action) {
        menu.set(slot(color), DARK[color], 1, action, NAMES[color]);
    }

    private void answer(GamePlayer gp, ClickMenu menu, int[] sequence, int tonight) {
        int[] done = {0};
        Player p = gp.player();
        menu.set(4, Material.BOOK, 1, null, "<gold>À toi : refais la suite");
        for (int i = 0; i < DARK.length; i++) {
            int color = i;
            off(menu, i, () -> {
                if (!ready(gp, tonight) || smugglersDone.contains(gp.uuid())) {
                    return;
                }
                if (sequence[done[0]] != color) {
                    p.closeInventory();
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.5f);
                    Msg.send(p, "<red>Ce n'est pas ça.</red> <gray>Une nouvelle suite t'attend.");
                    return;
                }
                done[0]++;
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.8f, 0.7f + 0.3f * color);
                menu.set(4, Material.BOOK, done[0], null, "<gold>" + done[0] + " / " + sequence.length);
                if (done[0] == sequence.length) {
                    p.closeInventory();
                    smugglersSolved(gp);
                }
            });
        }
    }

    private void smugglersSolved(GamePlayer gp) {
        Player p = gp.player();
        smugglersDone.add(gp.uuid());
        gp.addGold(3);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        List<GamePlayer> loyal = new ArrayList<>(game.alive());
        loyal.removeIf(o -> o == gp || o.camp() != Camp.MAFIA || gp.known().contains(o.uuid()));
        if (loyal.isEmpty()) {
            Msg.send(p, "<gold>Le carnet des contrebandiers ne t'apprend rien de neuf,</gold> mais tu empoches 3 or.");
        } else {
            GamePlayer friend = loyal.get(game.random().nextInt(loyal.size()));
            Msg.send(p, "<gold>Le carnet des contrebandiers :</gold> <yellow>" + friend.name()
                    + "</yellow> est fidèle à la Famille. <gray>Et tu empoches 3 or.");
        }
        game.log().add(game.second(), gp.name() + " résout l'énigme des contrebandiers.");
    }

    // ------------------------------------------------------------------
    // Jardin : les cristaux de la grotte (pour tous)
    // ------------------------------------------------------------------

    /** Neuf cristaux : un clic change le cristal et ses voisins. Il faut tous les allumer. */
    private void lights(GamePlayer gp) {
        boolean[] lit = new boolean[9];
        Arrays.fill(lit, true);
        List<Integer> cells = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8));
        Collections.shuffle(cells, game.random());
        // On part de la grille résolue : il y a toujours une solution, en 4 clics.
        for (int cell : cells.subList(0, 4)) {
            press(lit, cell);
        }
        ClickMenu menu = new ClickMenu("Allume tous les cristaux", 3);
        draw(gp, menu, lit, evening);
        gp.player().openInventory(menu.getInventory());
    }

    private static void press(boolean[] lit, int cell) {
        int x = cell % 3, y = cell / 3;
        for (int[] d : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = x + d[0], ny = y + d[1];
            if (nx >= 0 && nx < 3 && ny >= 0 && ny < 3) {
                lit[ny * 3 + nx] ^= true;
            }
        }
    }

    private void draw(GamePlayer gp, ClickMenu menu, boolean[] lit, int tonight) {
        for (int i = 0; i < 9; i++) {
            int cell = i;
            menu.set(i / 3 * 9 + 3 + i % 3, lit[i] ? Material.SEA_LANTERN : Material.GRAY_CONCRETE, 1, () -> {
                if (!ready(gp, tonight) || grottoDone.contains(gp.uuid())) {
                    return;
                }
                press(lit, cell);
                Player p = gp.player();
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1f);
                for (boolean on : lit) {
                    if (!on) {
                        draw(gp, menu, lit, tonight);
                        return;
                    }
                }
                p.closeInventory();
                grottoSolved(gp);
            }, lit[i] ? "<aqua>Cristal allumé" : "<gray>Cristal éteint", "<gray>Un clic change ce cristal et ses voisins.");
        }
    }

    private void grottoSolved(GamePlayer gp) {
        Player p = gp.player();
        boolean first = grottoDone.isEmpty();
        grottoDone.add(gp.uuid());
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        if (first && p.getInventory().firstEmpty() >= 0) {
            String[] prizes = {Items.LETTRE, Items.FIOLE, Items.MEDAILLON};
            String prize = prizes[game.random().nextInt(prizes.length)];
            if (prize.equals(Items.MEDAILLON)) {
                gp.medallion(true);
            }
            p.getInventory().addItem(Items.create(prize));
            Msg.send(p, "<gold>La grotte s'illumine !</gold> Tu es le premier : elle t'offre " + switch (prize) {
                case Items.LETTRE -> "une lettre compromettante.";
                case Items.FIOLE -> "une fiole de résurrection.";
                default -> "le médaillon de la Madone.";
            });
        } else {
            gp.addGold(4);
            Msg.send(p, "<gold>La grotte s'illumine !</gold> Tu y trouves 4 or.");
        }
        game.log().add(game.second(), gp.name() + " résout l'énigme de la grotte.");
    }
}
