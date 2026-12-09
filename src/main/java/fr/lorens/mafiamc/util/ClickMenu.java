package fr.lorens.mafiamc.util;

import fr.lorens.mafiamc.pack.Models;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Un menu coffre simple : une case, une icône, une action. */
public class ClickMenu implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Runnable> actions = new HashMap<>();

    public ClickMenu(String title, int rows) {
        this.inventory = Bukkit.createInventory(this, rows * 9, Msg.mm("<dark_gray>" + title));
        for (int i = 0; i < inventory.getSize(); i++) {
            set(i, Material.BLACK_STAINED_GLASS_PANE, 1, null, " ");
        }
    }

    public void set(int slot, Material material, int amount, Runnable action, String name, String... lore) {
        ItemStack stack = new ItemStack(material, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(Msg.mm(l).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        inventory.setItem(slot, stack);
        if (action == null) {
            actions.remove(slot);
        } else {
            actions.put(slot, action);
        }
    }

    /** Donne à une case un modèle du resource pack. */
    public void model(int slot, String model) {
        ItemStack stack = inventory.getItem(slot);
        Models.apply(stack, model);
        inventory.setItem(slot, stack);
    }

    public void click(int slot) {
        Runnable action = actions.get(slot);
        if (action != null) {
            action.run();
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
