package fr.lorens.mafiamc.util;

import fr.lorens.mafiamc.pack.Models;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;

/** Objets de rôle, reconnus grâce à une étiquette cachée. */
public final class Items {

    public static final String POISON_VERRE = "poison-verre";
    public static final String POISON_ASSIETTE = "poison-assiette";
    public static final String PISTOLET = "pistolet";
    public static final String PIEGE = "piege";
    public static final String CLES_FERRARI = "cles-ferrari";
    public static final String CORDE = "corde";
    public static final String PASSE_PARTOUT = "passe-partout";
    public static final String CLE_CAVE = "cle-cave";
    public static final String INSIGNE = "insigne";
    public static final String CARNET = "carnet";
    public static final String CLE_ANCIENNE = "cle-ancienne";
    public static final String LAMPE_TORCHE = "lampe-torche";
    public static final String ANTIDOTE = "antidote";
    public static final String SECATEUR = "secateur";
    public static final String TALKIE = "talkie";
    public static final String APPAREIL_PHOTO = "appareil-photo";
    // Objets du Marchand
    public static final String MASQUE = "masque";
    public static final String REVOLVER = "revolver";
    public static final String PASSE_CAVE = "passe-cave";
    // Amant, toast final, indices
    public static final String ROSE = "rose";
    public static final String VERRE_TOAST = "verre-toast";
    public static final String DERNIERE_BALLE = "derniere-balle";
    public static final String INDICE = "indice";
    public static final String JETON_TELEPHONE = "jeton-telephone";

    private static NamespacedKey key;

    private Items() {
    }

    public static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "objet");
    }

    public static ItemStack create(String id) {
        return switch (id) {
            case POISON_VERRE -> item(id, Material.GLASS_BOTTLE, "Fiole de poison",
                    "Au bar, pendant l'entrée ou le plat.", "Clic droit pour empoisonner un verre.");
            case POISON_ASSIETTE -> item(id, Material.BOWL, "Poison du chef",
                    "En cuisine, avant le plat principal.", "Clic droit pour empoisonner une assiette.");
            case PISTOLET -> item(id, Material.IRON_NUGGET, "Pistolet",
                    "Dans la cave : clic droit pour couper le courant.", "Pendant la coupure : clic droit sur un joueur.");
            case PIEGE -> item(id, Material.REDSTONE, "Explosif",
                    "Au garage, pendant l'entrée ou le plat.", "Clic droit pour piéger la Ferrari.");
            case CLES_FERRARI -> item(id, Material.TRIPWIRE_HOOK, "Clés de la Ferrari",
                    "Clic droit sur un invité : il doit aller", "déplacer la Ferrari piégée… et elle explose.");
            case CORDE -> item(id, Material.STRING, "Corde",
                    "Dans un passage secret, seul avec ta cible :", "clic droit sur un joueur pour l'étrangler.");
            case PASSE_PARTOUT -> item(id, Material.GOLDEN_HOE, "Passe-partout",
                    "Clic droit : ouvre les passages secrets", "pour tout le monde (une fois).");
            case CLE_CAVE -> item(id, Material.TRIPWIRE_HOOK, "Clé de la cave",
                    "Clic droit : ouvre la cave pour tout le monde,", "pour le reste de la soirée.");
            case INSIGNE -> item(id, Material.GOLD_NUGGET, "Insigne de police",
                    "Au bureau, pendant le dessert, seul :", "clic droit pour lancer la descente de police.");
            case CARNET -> item(id, Material.BOOK, "Carnet de l'inspecteur",
                    "Au bureau, seul : clic droit", "pour téléphoner au commissariat.");
            case CLE_ANCIENNE -> item(id, Material.TRIAL_KEY, "Clé ancienne",
                    "Ouvre les passages secrets.", "Clic droit près d'une entrée cachée.");
            case LAMPE_TORCHE -> item(id, Material.LANTERN, "Lampe torche",
                    "Tiens-la en main pour éclairer", "autour de toi dans le noir.");
            case ANTIDOTE -> item(id, Material.GHAST_TEAR, "Antidote",
                    "Clic droit : protège un invité", "contre le prochain poison (une fois).");
            case SECATEUR -> item(id, Material.SHEARS, "Sécateur",
                    "Dans les vignes, sans témoin, contre un invité sans lampe :", "clic droit sur lui.");
            case TALKIE -> item(id, Material.COMPASS, "Talkie-walkie",
                    "Au poste de sécurité : clic droit", "pour voir où est le Parrain sur les caméras.");
            case APPAREIL_PHOTO -> item(id, Material.SPYGLASS, "Appareil photo",
                    "Clic droit près d'un mort récent", "pour photographier la scène du crime.");
            case REVOLVER -> item(id, Material.IRON_NUGGET, "Revolver",
                    "Une seule balle. Clic droit sur un joueur proche.", "Le coup de feu s'entend dans toute la villa.");
            case PASSE_CAVE -> item(id, Material.TRIPWIRE_HOOK, "Passe pour la cave",
                    "Clic droit : la porte de la cave s'ouvre", "pour toi seul pendant quelques instants.");
            case MASQUE -> item(id, Material.NAME_TAG, "Masque de l'Usurpateur",
                    "Clic droit sur un cadavre : tu apprends", "le rôle du mort (une fois).");
            case ROSE -> item(id, Material.POPPY, "Rose rouge",
                    "Clic droit sur ton âme sœur : elle échappera", "à la prochaine mort (une fois).");
            case VERRE_TOAST -> item(id, Material.HONEY_BOTTLE, "Verre du toast final",
                    "Dans le hall, au départ de la soirée :", "clic droit pour porter le toast.");
            case DERNIERE_BALLE -> item(id, Material.IRON_NUGGET, "Dernière balle",
                    "Pendant le toast final, dans le hall :", "clic droit sur le Parrain. Une seule balle pour tous les Traîtres.");
            case JETON_TELEPHONE -> item(id, Material.CLOCK, "Jeton de téléphone",
                    "Au bureau, seul : clic droit pour un appel anonyme,", "puis écris ta rumeur dans le chat.");
            default -> throw new IllegalArgumentException(id);
        };
    }

    /** Sprite du resource pack pour chaque objet de rôle. */
    private static String model(String id) {
        return switch (id) {
            case POISON_VERRE -> "poison_vial";
            case POISON_ASSIETTE -> "chef_poison";
            case PISTOLET, REVOLVER, DERNIERE_BALLE -> "pistol";
            case PIEGE -> "explosive";
            case CORDE -> "rope";
            case PASSE_PARTOUT -> "passkey";
            case CLE_CAVE, PASSE_CAVE -> "cellar_key";
            case INSIGNE -> "badge";
            case CARNET -> "notebook";
            case CLE_ANCIENNE -> "antique_key";
            default -> null;
        };
    }

    /** Un indice trouvé sur un cadavre (objet souvenir, sans pouvoir). */
    public static ItemStack clue(Material material, String name, String... lore) {
        return item(INDICE, material, name, lore);
    }

    public static String idOf(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private static ItemStack item(String id, Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(Arrays.stream(lore)
                .map(l -> (Component) Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false))
                .toList());
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        Models.apply(stack, model(id));
        return stack;
    }

}
