package fr.lorens.mafiamc.stats;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.game.EndScreen;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.game.GameLog;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Classement entre les parties, gardé dans stats.yml : parties jouées, victoires, meurtres,
 * survies, points et titres gagnés (« Meilleur menteur », « Empoisonneur »…).
 */
public class Stats {

    private final MafiaPlugin plugin;
    private final File file;
    private YamlConfiguration data;

    public Stats(MafiaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private int points(String path) {
        return plugin.getConfig().getInt("classement.points." + path);
    }

    /** Enregistre la soirée qui vient de se terminer. */
    public void record(Game game, EndScreen.Result result, Map<UUID, List<String>> titles) {
        for (GamePlayer gp : game.players()) {
            String base = "joueurs." + gp.uuid() + ".";
            int kills = 0;
            for (GameLog.Kill k : game.log().kills()) {
                if (gp.uuid().equals(k.killer())) {
                    kills++;
                }
            }
            boolean won = EndScreen.won(gp, result);
            boolean survived = gp.isAlive();
            List<String> mine = titles.getOrDefault(gp.uuid(), List.of());
            int earned = (won ? points("victoire") : 0) + kills * points("meurtre")
                    + (survived ? points("survie") : 0) + (gp.bottle() ? points("bouteille") : 0) + mine.size() * points("titre");

            data.set(base + "nom", gp.name());
            add(base + "parties", 1);
            add(base + "victoires", won ? 1 : 0);
            add(base + "meurtres", kills);
            add(base + "survies", survived ? 1 : 0);
            add(base + "points", earned);
            for (String title : mine) {
                add(base + "titres." + title, 1);
            }
            Player p = gp.player();
            if (p != null) {
                Msg.send(p, "<gold>+" + earned + " point" + (earned > 1 ? "s" : "") + "</gold> <gray>au classement (total "
                        + data.getInt(base + "points") + ").");
            }
        }
        save();
    }

    private void add(String path, int amount) {
        data.set(path, data.getInt(path) + amount);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'enregistrer stats.yml : " + e.getMessage());
        }
    }

    /** Le titre le plus souvent gagné par ce joueur, ou null. */
    public String favoriteTitle(UUID uuid) {
        ConfigurationSection titles = data.getConfigurationSection("joueurs." + uuid + ".titres");
        if (titles == null) {
            return null;
        }
        String best = null;
        for (String key : titles.getKeys(false)) {
            if (best == null || titles.getInt(key) > titles.getInt(best)) {
                best = key;
            }
        }
        return best;
    }

    private record Line(UUID uuid, String name, int points, int games, int wins, int kills) {
    }

    /** /mafia classement : le top 10, puis la ligne du joueur. */
    public void show(CommandSender to) {
        List<Line> lines = new ArrayList<>();
        ConfigurationSection players = data.getConfigurationSection("joueurs");
        if (players != null) {
            for (String key : players.getKeys(false)) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(key);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                ConfigurationSection s = players.getConfigurationSection(key);
                if (s != null) {
                    lines.add(new Line(uuid, s.getString("nom", "?"), s.getInt("points"), s.getInt("parties"),
                            s.getInt("victoires"), s.getInt("meurtres")));
                }
            }
        }
        lines.sort(Comparator.<Line>comparingInt(Line::points).reversed().thenComparing(Line::name));
        Msg.raw(to, "<dark_gray>═══════════════════════════════");
        Msg.raw(to, "<gold><b>Classement de la Famille</b>");
        if (lines.isEmpty()) {
            Msg.raw(to, " <gray>Aucune soirée jouée pour l'instant.");
        }
        for (int i = 0; i < lines.size() && i < 10; i++) {
            Msg.raw(to, format(i + 1, lines.get(i)));
        }
        if (to instanceof Player p) {
            for (int i = 10; i < lines.size(); i++) {
                if (lines.get(i).uuid().equals(p.getUniqueId())) {
                    Msg.raw(to, " <dark_gray>…");
                    Msg.raw(to, format(i + 1, lines.get(i)));
                }
            }
        }
        Msg.raw(to, "<dark_gray>═══════════════════════════════");
    }

    private String format(int rank, Line l) {
        String color = rank == 1 ? "gold" : rank == 2 ? "white" : rank == 3 ? "#CD7F32" : "gray";
        String title = favoriteTitle(l.uuid());
        return " <" + color + ">" + rank + ".</" + color + "> <yellow>" + l.name() + "</yellow>"
                + (title == null ? "" : " <light_purple>« " + title + " »</light_purple>")
                + " <gray>: <white>" + l.points() + " pts</white> • " + l.wins() + "/" + l.games() + " victoires • "
                + l.kills() + " meurtre" + (l.kills() > 1 ? "s" : "");
    }
}
