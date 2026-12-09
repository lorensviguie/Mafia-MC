package fr.lorens.mafiamc.util;

import fr.lorens.mafiamc.arena.Passage;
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
    /** Préfixe des clés de passage : il est suivi de l'id du passage. */
    public static final String CLE_PASSAGE = "cle-passage:";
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
    // Trouvailles
    public static final String LETTRE = "lettre";
    public static final String PELLE = "pelle";
    public static final String CARTE = "carte-tresor";
    public static final String CLE_COFFRE = "cle-coffre";
    public static final String BOUTEILLE = "bouteille";
    public static final String MEDAILLON = "medaillon";
    public static final String SILENCIEUX = "silencieux";
    public static final String FIOLE = "fiole";
    public static final String MIROIR = "miroir";
    public static final String CLOCHE = "cloche";
    // Police et Traîtres
    public static final String TROUSSE = "trousse";
    public static final String MENOTTES = "menottes";
    public static final String GANTS = "gants";
    public static final String ROSE = "rose";
    public static final String VERRE_TOAST = "verre-toast";
    public static final String DERNIERE_BALLE = "derniere-balle";
    public static final String INDICE = "indice";
    public static final String JETON_TELEPHONE = "jeton-telephone";
    public static final String EXPOSE = "expose";
    public static final String FAUX_PAPIERS = "faux-papiers";
    public static final String LISTE_INVITES = "liste-invites";
    public static final String DAGUE = "dague";
    public static final String PLAN = "plan-domaine";
    /** Préfixe des cocktails : il est suivi du nom du cocktail. */
    public static final String COCKTAIL = "cocktail:";
    public static final String CIGARE = "cigare";

    /** Objets qu'on peut donner à un autre invité : ceux qui ne sont pas liés à un rôle. */
    private static final java.util.Set<String> GIVEABLE = java.util.Set.of(REVOLVER, LAMPE_TORCHE, PASSE_CAVE, JETON_TELEPHONE, LETTRE,
            PELLE, CARTE, CLE_COFFRE, BOUTEILLE, MEDAILLON, SILENCIEUX, FIOLE, CLE_ANCIENNE, INDICE, MIROIR, CLOCHE);

    public static boolean giveable(String id) {
        return id != null && (GIVEABLE.contains(id) || id.startsWith(CLE_PASSAGE) || id.startsWith(COCKTAIL) || id.equals(CIGARE));
    }

    /** Objets qui ne s'utilisent pas d'un clic : il suffit de les avoir sur soi. Ils vont dans le sac, pas dans la barre. */
    private static final java.util.Set<String> PASSIVE = java.util.Set.of(CLE_ANCIENNE, CLE_COFFRE, BOUTEILLE, MEDAILLON, INDICE);

    public static boolean passive(String id) {
        return id != null && (PASSIVE.contains(id) || id.startsWith(CLE_PASSAGE));
    }

    /** Donne un objet : les objets passifs vont dans le sac (hors barre), les autres là où il y a de la place. */
    public static void give(org.bukkit.entity.Player p, ItemStack stack) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        if (passive(idOf(stack))) {
            int left = stack.getAmount();
            for (int slot = 9; slot < 36 && left > 0; slot++) {
                ItemStack in = inv.getItem(slot);
                if (in != null && in.isSimilar(stack) && in.getAmount() < in.getMaxStackSize()) {
                    int add = Math.min(left, in.getMaxStackSize() - in.getAmount());
                    in.setAmount(in.getAmount() + add);
                    left -= add;
                }
            }
            for (int slot = 9; slot < 36 && left > 0; slot++) {
                ItemStack in = inv.getItem(slot);
                if (in == null || in.getType().isAir()) {
                    ItemStack put = stack.clone();
                    put.setAmount(Math.min(left, stack.getMaxStackSize()));
                    inv.setItem(slot, put);
                    left -= put.getAmount();
                }
            }
            if (left <= 0) {
                return;
            }
            stack = stack.clone();
            stack.setAmount(left);
        }
        inv.addItem(stack);
    }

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
                    "1. Seul dans la cave : clic droit et reste 5 s,", "le courant se coupe.",
                    "2. Dans le noir : clic droit sur un invité", "qui est dans la même pièce que toi.");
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
                    "Au bar ou en cuisine : clic droit pour", "immuniser un invité contre le poison.");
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
            case LETTRE -> item(id, Material.PAPER, "Lettre compromettante",
                    "Clic droit : choisis un invité, la lettre", "te donne 3 rôles, dont le sien.");
            case PELLE -> item(id, Material.IRON_SHOVEL, "Pelle",
                    "Avec la carte au trésor, près de la croix :", "clic droit plusieurs fois pour creuser.");
            case CARTE -> item(id, Material.FILLED_MAP, "Carte au trésor",
                    "Tiens-la en main : elle te guide vers la croix,", "dans les vignes. Il faut une pelle.");
            case CLE_COFFRE -> item(id, Material.OMINOUS_TRIAL_KEY, "Petite clé rouillée",
                    "Elle ouvre le vieux coffre de la cave.");
            case BOUTEILLE -> item(id, Material.HONEY_BOTTLE, "Bouteille millésimée",
                    "Garde-la jusqu'au toast final, dans le hall :", "elle vaut des points au classement.");
            case MEDAILLON -> item(id, Material.TOTEM_OF_UNDYING, "Médaillon de la Madone",
                    "Tu survis à ta prochaine mort", "(une fois).");
            case SILENCIEUX -> item(id, Material.IRON_NUGGET, "Pistolet à silencieux",
                    "Une seule balle, sans bruit. Clic droit sur un joueur", "proche : sa mort ne sera pas annoncée.");
            case FIOLE -> item(id, Material.DRAGON_BREATH, "Fiole de résurrection",
                    "Clic droit sur un cadavre :", "le mort revient à la vie.");
            case MIROIR -> item(id, Material.GLASS_PANE, "Miroir de la Madone",
                    "Clic droit sur un cadavre : tout le monde", "apprend de quel camp était le mort (une fois).");
            case CLOCHE -> item(id, Material.BELL, "Cloche d'alarme",
                    "Clic droit : tous les invités sont téléportés", "dans le hall (une fois).");
            case TROUSSE -> item(id, Material.BRUSH, "Trousse du légiste",
                    "Clic droit sur un cadavre : tu apprends", "de quel camp est le tueur.");
            case MENOTTES -> item(id, Material.CHAIN, "Menottes",
                    "Clic droit sur un invité tout proche :", "il part en prison (une fois).");
            case GANTS -> item(id, Material.RABBIT_HIDE, "Gants de velours",
                    "Clic droit sur un invité qui te tourne le dos :", "tu lui voles de l'or.");
            case ROSE -> item(id, Material.POPPY, "Rose rouge",
                    "Clic droit sur ton âme sœur : elle échappera", "à la prochaine mort (une fois).");
            case VERRE_TOAST -> item(id, Material.HONEY_BOTTLE, "Verre du toast final",
                    "Dans le hall, au départ de la soirée :", "clic droit pour porter le toast.");
            case DERNIERE_BALLE -> item(id, Material.IRON_NUGGET, "Dernière balle",
                    "Pendant le toast final, dans le hall :", "clic droit sur le Parrain. Une seule balle pour tous les Traîtres.");
            case EXPOSE -> item(id, Material.PAPER, "Exposé du Parrain",
                    "Clic droit : choisis un invité, l'exposé", "te donne 3 rôles, dont le sien.");
            case FAUX_PAPIERS -> item(id, Material.MOJANG_BANNER_PATTERN, "Faux papiers",
                    "Clic droit : choisis un invité, il passera pour", "le Parrain dans le registre et les exposés (une fois).");
            case LISTE_INVITES -> item(id, Material.WRITABLE_BOOK, "Liste des invités",
                    "Clic droit : choisis un invité, tu sauras", "combien de meurtres il a commis.");
            case DAGUE -> item(id, Material.IRON_SWORD, "Dague de la vengeance",
                    "Clic droit sur l'assassin de ton modèle, tout près.", "Un seul coup : si tu te trompes, elle se brise.");
            case PLAN -> item(id, Material.FILLED_MAP, "Plan du domaine",
                    "Il suit ta position et montre ta mission.", "Clic droit : voir un autre niveau.");
            case JETON_TELEPHONE -> item(id, Material.CLOCK, "Jeton de téléphone",
                    "Au bureau, seul : clic droit pour un appel anonyme,", "puis écris ta rumeur dans le chat.");
            default -> throw new IllegalArgumentException(id);
        };
    }

    /** La clé d'un seul passage secret. */
    public static ItemStack passageKey(Passage passage) {
        return item(passageKeyId(passage), Material.TRIAL_KEY, "Clé de passage secret",
                "Ouvre " + passage.displayName() + ".", "Garde-la sur toi : clic droit près de l'entrée.");
    }

    public static ItemStack cocktail(fr.lorens.mafiamc.game.Bar.Drink drink) {
        ItemStack stack = item(COCKTAIL + drink.id(), Material.HONEY_BOTTLE, drink.label(), drink.lore());
        Models.apply(stack, "cocktail");
        return stack;
    }

    /** Un cigare : six bouffées. */
    public static ItemStack cigar() {
        ItemStack stack = item(CIGARE, Material.STICK, "Cigare", "Clic droit : une bouffée.");
        Models.apply(stack, "cigar");
        stack.setAmount(6);
        return stack;
    }

    public static String passageKeyId(Passage passage) {
        return CLE_PASSAGE + passage.id();
    }

    /** Sprite du resource pack pour chaque objet de rôle. */
    private static String model(String id) {
        if (id.startsWith(CLE_PASSAGE)) {
            return "antique_key";
        }
        return switch (id) {
            case POISON_VERRE -> "poison_vial";
            case POISON_ASSIETTE -> "chef_poison";
            case PISTOLET, REVOLVER, DERNIERE_BALLE, SILENCIEUX -> "pistol";
            case PIEGE -> "explosive";
            case CORDE -> "rope";
            case PASSE_PARTOUT -> "passkey";
            case CLE_CAVE, PASSE_CAVE, CLE_COFFRE -> "cellar_key";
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
