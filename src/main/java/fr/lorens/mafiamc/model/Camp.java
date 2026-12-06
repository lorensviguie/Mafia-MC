package fr.lorens.mafiamc.model;

import net.kyori.adventure.text.format.NamedTextColor;

public enum Camp {
    MAFIA("la Mafia", NamedTextColor.GOLD),
    TRAITRES("les Traîtres", NamedTextColor.RED),
    POLICE("la Police", NamedTextColor.BLUE),
    NEUTRE("Neutre", NamedTextColor.GRAY);

    private final String displayName;
    private final NamedTextColor color;

    Camp(String displayName, NamedTextColor color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor color() {
        return color;
    }

    /** Nom de la couleur pour MiniMessage (ex. "gold"). */
    public String colorTag() {
        return NamedTextColor.NAMES.key(color);
    }
}
