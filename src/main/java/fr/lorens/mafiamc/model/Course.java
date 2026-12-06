package fr.lorens.mafiamc.model;

/** Les étapes du repas, qui rythment la partie. */
public enum Course {
    APERITIF("Apéritif"),
    ENTREE("Entrée"),
    PLAT("Plat principal"),
    DESSERT("Dessert"),
    DEPART("Départ de la soirée");

    private final String displayName;

    Course(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
