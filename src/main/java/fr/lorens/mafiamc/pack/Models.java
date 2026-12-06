package fr.lorens.mafiamc.pack;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Modèles 3D et objets du resource pack (espace de noms « mafia »). */
public final class Models {

    // Décor
    public static final String WINE_BOTTLE = "wine_bottle";
    public static final String WINE_GLASS = "wine_glass";
    public static final String PLATE_PASTA = "plate_pasta";
    public static final String ASHTRAY = "ashtray";
    public static final String CASH = "cash";
    public static final String POKER = "poker";
    public static final String PHONE = "phone";
    public static final String CANDELABRA = "candelabra";
    public static final String GRAPES = "grapes";
    public static final String REVOLVER = "revolver";
    public static final String CIGAR_BOX = "cigar_box";
    // Cadavres
    public static final String CORPSE_BODY = "corpse_body";
    public static final String BLOOD_POOL = "blood_pool";
    public static final String BLOOD_SPLAT = "blood_splat";

    private Models() {
    }

    public static NamespacedKey key(String model) {
        return new NamespacedKey("mafia", model);
    }

    /** Un objet qui s'affiche avec le modèle du pack (l'objet de base sert de repli sans le pack). */
    public static ItemStack item(Material base, String model) {
        ItemStack stack = new ItemStack(base);
        apply(stack, model);
        return stack;
    }

    /** Donne le modèle du pack à un objet existant, si le pack est actif. */
    public static void apply(ItemStack stack, String model) {
        if (!Glyphs.enabled() || model == null) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(key(model));
        stack.setItemMeta(meta);
    }
}
