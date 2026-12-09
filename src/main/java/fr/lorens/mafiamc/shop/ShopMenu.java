package fr.lorens.mafiamc.shop;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** La boutique du Marchand : un objet par case, clic pour acheter. */
public class ShopMenu implements InventoryHolder {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 21, 23, 25};
    private static final int GOLD_SLOT = 31;

    private final Merchant merchant;
    private final GamePlayer buyer;
    private final Inventory inventory;
    private final Map<Integer, Merchant.Offer> offers = new LinkedHashMap<>();

    public ShopMenu(Merchant merchant, GamePlayer buyer) {
        this.merchant = merchant;
        this.buyer = buyer;
        this.inventory = Bukkit.createInventory(this, 36, Msg.mm("<dark_gray>Le Marchand"));
        render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private void render() {
        inventory.clear();
        offers.clear();
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }
        int i = 0;
        for (Merchant.Offer o : Merchant.Offer.values()) {
            if (merchant.max(o) <= 0 || i >= SLOTS.length) {
                continue;
            }
            int slot = SLOTS[i++];
            offers.put(slot, o);
            inventory.setItem(slot, offerItem(o));
        }
        inventory.setItem(GOLD_SLOT, item(Material.GOLD_NUGGET, "<gold>Ta bourse : <yellow>" + buyer.gold() + " or",
                "<gray>Chaque mission réussie rapporte de l'or."));
    }

    private ItemStack offerItem(Merchant.Offer o) {
        String why = merchant.refusal(buyer, o);
        int bought = buyer.purchases(o.key());
        List<String> lore = new ArrayList<>();
        lore.add("<gray>" + o.line1());
        lore.add("<gray>" + o.line2());
        lore.add("");
        lore.add("<white>Prix : <gold>" + merchant.price(o) + " or");
        lore.add("<gray>Acheté : " + bought + "/" + merchant.max(o));
        if (merchant.stock(o) > 0) {
            lore.add("<gray>Stock de la soirée : <white>" + merchant.left(o) + "/" + merchant.stock(o));
        }
        lore.add("");
        lore.add(why == null ? "<green>Clic : acheter" : "<red>" + why);
        ItemStack stack = item(why == null ? o.icon() : Material.GRAY_DYE,
                (why == null ? "<yellow>" : "<gray>") + o.label(), lore.toArray(new String[0]));
        return stack;
    }

    public void click(int slot) {
        Merchant.Offer o = offers.get(slot);
        if (o == null || !buyer.isAlive()) {
            return;
        }
        merchant.buy(buyer, o);
        render();
    }

    private static ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(Msg.mm(l).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }
}
