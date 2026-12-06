package fr.lorens.mafiamc.game;

import org.bukkit.Material;

/**
 * Indice trouvé en fouillant un cadavre, selon la façon dont la victime est morte.
 * Il dit comment, jamais qui : aux invités d'en déduire le rôle du tueur.
 */
public enum Clue {
    VERRE(Material.GLASS_BOTTLE, "un verre", "Un verre à moitié vide",
            "Il sent l'amande amère…", "La victime a été empoisonnée."),
    DOUILLE(Material.IRON_NUGGET, "une douille", "Une douille encore tiède",
            "Quelqu'un a tiré ici.", "La victime a été abattue d'une balle."),
    CLE(Material.TRIPWIRE_HOOK, "une clé", "Une clé de voiture calcinée",
            "Le porte-clés de la Ferrari, noirci.", "La voiture était piégée."),
    CORDE(Material.STRING, "un bout de corde", "Un bout de corde",
            "Des fibres serrées, arrachées.", "La victime a été étranglée."),
    FEUILLES(Material.OAK_LEAVES, "des feuilles de vigne", "Des feuilles de vigne coupées net",
            "Une coupe propre, comme au sécateur.", "La victime a été tuée dans les vignes."),
    RIEN(Material.PAPER, "rien de particulier", "Un mouchoir taché",
            "Aucune trace évidente.", "Impossible de dire comment.");

    private final Material material;
    private final String shortName;
    private final String itemName;
    private final String hint;
    private final String meaning;

    Clue(Material material, String shortName, String itemName, String hint, String meaning) {
        this.material = material;
        this.shortName = shortName;
        this.itemName = itemName;
        this.hint = hint;
        this.meaning = meaning;
    }

    public Material material() { return material; }
    public String shortName() { return shortName; }
    public String itemName() { return itemName; }
    public String hint() { return hint; }
    public String meaning() { return meaning; }

    /** L'indice qui correspond à la cause de la mort (texte passé à Game.kill). */
    public static Clue fromCause(String cause) {
        String c = cause == null ? "" : cause.toLowerCase(java.util.Locale.ROOT);
        if (c.contains("empoisonn")) {
            return VERRE;
        }
        if (c.contains("balle")) {
            return DOUILLE;
        }
        if (c.contains("ferrari") || c.contains("explosion")) {
            return CLE;
        }
        if (c.contains("étrangl")) {
            return CORDE;
        }
        if (c.contains("sécateur")) {
            return FEUILLES;
        }
        return RIEN;
    }
}
