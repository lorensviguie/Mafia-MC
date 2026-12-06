package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.pack.Glyphs;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Menu de choix d'une cible (têtes des joueurs). */
public class TargetMenu implements InventoryHolder {

    private final Inventory inventory;
    private final List<GamePlayer> targets;
    private final Consumer<GamePlayer> onPick;

    public TargetMenu(String title, List<GamePlayer> targets, Consumer<GamePlayer> onPick) {
        this.targets = new ArrayList<>(targets);
        this.onPick = onPick;
        int size = Math.max(9, Math.min(54, ((targets.size() + 8) / 9) * 9));
        this.inventory = Bukkit.createInventory(this, size, Glyphs.menuTitle(title, size / 9));
        for (int i = 0; i < this.targets.size() && i < size; i++) {
            GamePlayer gp = this.targets.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(gp.uuid()));
            meta.displayName(Component.text(gp.name(), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            head.setItemMeta(meta);
            inventory.setItem(i, head);
        }
    }

    public void click(int slot) {
        if (slot >= 0 && slot < targets.size()) {
            onPick.accept(targets.get(slot));
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
