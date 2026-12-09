package fr.lorens.mafiamc.ambiance;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Les morceaux du pack (composés par tools/pack/sounds.py) : durées en secondes et listes de lecture. */
public final class Tracks {

    public static final List<String> LOBBY = List.of("musique.swing", "musique.bossa", "musique.tarantelle", "musique.serenade",
            "musique.aperitif", "musique.diner", "musique.tango");
    static final List<String> APERITIF = List.of("musique.aperitif", "musique.bossa", "musique.swing");
    static final List<String> ENTREE = List.of("musique.diner", "musique.serenade", "musique.tarantelle");
    static final List<String> PLAT = List.of("musique.tango", "musique.noir", "musique.diner");
    static final List<String> DESSERT = List.of("musique.nocturne", "musique.noir", "musique.serenade");
    static final List<String> TENSION = List.of("musique.suspense", "musique.tension");

    private static final Map<String, Integer> LENGTH = Map.ofEntries(
            Map.entry("musique.aperitif", 44), Map.entry("musique.diner", 57), Map.entry("musique.tension", 51),
            Map.entry("musique.swing", 76), Map.entry("musique.bossa", 70), Map.entry("musique.tarantelle", 76),
            Map.entry("musique.serenade", 71), Map.entry("musique.tango", 68), Map.entry("musique.noir", 69),
            Map.entry("musique.nocturne", 74), Map.entry("musique.suspense", 46));

    private Tracks() {
    }

    public static int length(String track) {
        return LENGTH.getOrDefault(track, 60);
    }

    /** Un morceau de la liste, jamais celui qu'on vient d'entendre. */
    public static String next(List<String> list, String last, Random random) {
        List<String> choices = new ArrayList<>(list);
        if (choices.size() > 1) {
            choices.remove(last);
        }
        return choices.get(random.nextInt(choices.size()));
    }
}
