package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.function.IntConsumer;

/** Menu « donner de l'or » : 1, 2, 5, 10 ou tout. */
public class GoldMenu implements InventoryHolder {

    private static final int ALL_SLOT = 7;

    private final Inventory inventory;
    private final int[] amounts = new int[9];
    private final IntConsumer onPick;

    public GoldMenu(GamePlayer from, GamePlayer to, IntConsumer onPick) {
        this.onPick = onPick;
        this.inventory = Bukkit.createInventory(this, 9, Glyphs.menuTitle("Donner de l'or à " + to.name(), 1));
        int[] steps = {1, 2, 5, 10};
        for (int i = 0; i < steps.length; i++) {
            if (from.gold() >= steps[i]) {
                set(1 + i, steps[i], "<gold>Donner " + steps[i] + " or");
            }
        }
        set(ALL_SLOT, from.gold(), "<gold>Tout donner <gray>(" + from.gold() + " or)");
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
        if (slot >= 0 && slot < amounts.length && amounts[slot] > 0) {
            onPick.accept(amounts[slot]);
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
