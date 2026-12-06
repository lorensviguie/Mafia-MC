package fr.lorens.mafiamc.model;

import java.util.Locale;

public enum Room {
    HALL("hall", "le hall d'entrée"),
    SALON("salon", "le salon"),
    SALLE_A_MANGER("salle-a-manger", "la salle à manger"),
    CUISINE("cuisine", "la cuisine"),
    BAR("bar", "le bar"),
    CAVE("cave", "la cave"),
    BUREAU("bureau", "le bureau"),
    BIBLIOTHEQUE("bibliotheque", "la bibliothèque"),
    FUMOIR("fumoir", "le fumoir"),
    TERRASSE("terrasse", "la terrasse et le jardin"),
    GARAGE("garage", "le garage"),
    SALLE_DE_BAIN("salle-de-bain", "la salle de bain"),
    VIGNOBLE("vignoble", "les vignes"),
    PRODUCTION("production", "la salle des cuves"),
    SECURITE("securite", "le poste de sécurité"),
    CHAMBRE("chambre", "la chambre du Parrain");

    private final String key;
    private final String displayName;

    Room(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    /** Les pièces ajoutées pour la grande villa sont facultatives : sans elles, leurs missions ne sortent pas. */
    public boolean required() {
        return ordinal() <= SALLE_DE_BAIN.ordinal();
    }

    public static Room fromKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        for (Room room : values()) {
            if (room.key.equals(k)) {
                return room;
            }
        }
        return null;
    }
}
