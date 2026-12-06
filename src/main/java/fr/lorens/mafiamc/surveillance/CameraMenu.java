package fr.lorens.mafiamc.surveillance;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.pack.Glyphs;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** Menu du mur d'écrans : une case par caméra. */
public class CameraMenu implements InventoryHolder {

    private final Inventory inventory;
    private final GamePlayer viewer;
    private final List<Cameras.Spot> spots;

    CameraMenu(Cameras cameras, GamePlayer viewer, List<Cameras.Spot> spots) {
        this.viewer = viewer;
        this.spots = new ArrayList<>(spots);
        int size = Math.max(9, Math.min(54, ((spots.size() + 8) / 9) * 9));
        this.inventory = Bukkit.createInventory(this, size, Glyphs.menuTitle("Caméras de sécurité", size / 9));
        for (int i = 0; i < this.spots.size() && i < size; i++) {
            Cameras.Spot spot = this.spots.get(i);
            ItemStack item = new ItemStack(spot.icon());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text("Caméra " + (i + 1) + " : " + spot.name(), NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Elle balaye la zone : gare aux angles morts.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Clic pour regarder.", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false)));
            item.setItemMeta(meta);
            inventory.setItem(i, item);
        }
    }

    GamePlayer viewer() {
        return viewer;
    }

    Cameras.Spot spotAt(int slot) {
        return slot >= 0 && slot < spots.size() ? spots.get(slot) : null;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
