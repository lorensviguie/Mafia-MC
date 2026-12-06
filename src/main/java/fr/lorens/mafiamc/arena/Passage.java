package fr.lorens.mafiamc.arena;

import org.bukkit.Location;

/**
 * Un passage secret entre deux pièces.
 * doorA / doorB : l'entrée cachée dans chaque pièce (bibliothèque, tableau...).
 * insideA / insideB : où l'on arrive dans le passage, côté A et côté B.
 * region : le couloir du passage (sert à l'étranglement du Garde du corps).
 */
public class Passage {

    public static final String[] PARTS = {"zone", "porte-a", "porte-b", "dedans-a", "dedans-b"};

    private final String id;
    private Cuboid region;
    private Location doorA;
    private Location doorB;
    private Location insideA;
    private Location insideB;

    public Passage(String id) {
        this.id = id;
    }

    public String id() { return id; }
    public Cuboid region() { return region; }
    public void region(Cuboid region) { this.region = region; }
    public Location doorA() { return doorA; }
    public void doorA(Location l) { this.doorA = l; }
    public Location doorB() { return doorB; }
    public void doorB(Location l) { this.doorB = l; }
    public Location insideA() { return insideA; }
    public void insideA(Location l) { this.insideA = l; }
    public Location insideB() { return insideB; }
    public void insideB(Location l) { this.insideB = l; }

    public boolean complete() {
        return region != null && doorA != null && doorB != null && insideA != null && insideB != null;
    }

    /** Nom lisible : « la salle secrète (bibliothèque ↔ bureau) ». */
    public String displayName() {
        return switch (id) {
            case "bibliotheque-bureau" -> "la salle secrète (bibliothèque ↔ bureau)";
            case "cave-garage" -> "le tunnel des contrebandiers (cave ↔ garage)";
            case "fumoir-terrasse" -> "le tunnel de la colline (fumoir ↔ grotte de la terrasse)";
            default -> "le passage " + id.replace("-", " ↔ ");
        };
    }
}
