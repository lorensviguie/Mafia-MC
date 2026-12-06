package fr.lorens.mafiamc.game;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Le journal de la soirée : actions clés et morts, pour l'écran de fin. */
public class GameLog {

    public record Entry(int second, String text) {
    }

    public record Kill(int second, UUID victim, UUID killer, String cause, org.bukkit.Location where) {
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<Kill> kills = new ArrayList<>();

    public void add(int second, String text) {
        entries.add(new Entry(second, text));
    }

    public void kill(int second, UUID victim, UUID killer, String cause, org.bukkit.Location where) {
        kills.add(new Kill(second, victim, killer, cause, where));
    }

    public List<Entry> entries() {
        return entries;
    }

    public List<Kill> kills() {
        return kills;
    }
}
