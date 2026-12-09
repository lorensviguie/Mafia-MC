package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Menu « donner à… » : de l'or (1, 2, 5, 10 ou tout) et, dessous, les objets qui ne sont pas liés au rôle. */
public class GoldMenu implements InventoryHolder {

    private static final int ALL_SLOT = 7;

    private final Inventory inventory;
    private final int[] amounts = new int[9];
    private final List<ItemStack> items;
    private final IntConsumer onGold;
    private final Consumer<ItemStack> onItem;

    public GoldMenu(GamePlayer to, int gold, List<ItemStack> items, IntConsumer onGold, Consumer<ItemStack> onItem) {
        this.onGold = onGold;
        this.onItem = onItem;
        this.items = items.size() > 45 ? items.subList(0, 45) : items;
        int rows = 1 + (this.items.size() + 8) / 9;
        this.inventory = Bukkit.createInventory(this, rows * 9, Glyphs.menuTitle("Donner à " + to.name(), rows));
        int[] steps = {1, 2, 5, 10};
        for (int i = 0; i < steps.length; i++) {
            if (gold >= steps[i]) {
                set(1 + i, steps[i], "<gold>Donner " + steps[i] + " or");
            }
        }
        if (gold > 0) {
            set(ALL_SLOT, gold, "<gold>Tout donner <gray>(" + gold + " or)");
        }
        for (int i = 0; i < this.items.size(); i++) {
            ItemStack shown = this.items.get(i).clone();
            shown.editMeta(meta -> {
                List<Component> lore = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
                lore.add(Msg.mm("<yellow>Clic : donner à " + to.name()).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
            });
            inventory.setItem(9 + i, shown);
        }
    }

    private void set(int slot, int amount, String name) {
        amounts[slot] = amount;
        ItemStack stack = new ItemStack(slot == ALL_SLOT ? Material.GOLD_INGOT : Material.GOLD_NUGGET, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        stack.setItemMeta(meta);
        inventory.setItem(slot, stack);
    }

    public void click(int slot) {
        if (slot >= 0 && slot < 9) {
            if (amounts[slot] > 0) {
                onGold.accept(amounts[slot]);
            }
        } else if (slot >= 9 && slot - 9 < items.size()) {
            onItem.accept(items.get(slot - 9));
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
