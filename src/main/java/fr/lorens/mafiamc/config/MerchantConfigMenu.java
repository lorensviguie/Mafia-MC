package fr.lorens.mafiamc.config;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.shop.Merchant;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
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

/** /mafia config → Marchand : l'or, les prix et les limites de la boutique. */
public class MerchantConfigMenu implements InventoryHolder {

    private static final int BUYERS_SLOT = 6;
    private static final int BACK_SLOT = 45;
    private static final int CLOSE_SLOT = 53;
    private static final List<String> BUYERS = List.of("tous", "traitres-police", "tueurs");

    private record Setting(String path, Material icon, String label, String unit, boolean bool, int step, int min, int max) {
    }

    private final Map<Integer, Setting> settings = new LinkedHashMap<>();
    private final MafiaPlugin plugin;
    private final Game game;
    private final Inventory inventory;

    public MerchantConfigMenu(MafiaPlugin plugin, Game game) {
        this.plugin = plugin;
        this.game = game;
        settings.put(0, new Setting("marchand.actif", Material.EMERALD, "Marchand dans la villa", "", true, 0, 0, 0));
        settings.put(1, new Setting("marchand.or-par-mission", Material.GOLD_NUGGET, "Or par mission solo réussie", " or", false, 1, 0, 20));
        settings.put(2, new Setting("marchand.or-par-event", Material.BELL, "Or par présence à un event", " or", false, 1, 0, 20));
        settings.put(3, new Setting("marchand.or-de-depart", Material.GOLD_INGOT, "Or au début de la partie", " or", false, 1, 0, 50));
        settings.put(4, new Setting("marchand.ferme-pendant-events", Material.IRON_DOOR, "Boutique fermée pendant les events", "", true, 0, 0, 0));
        settings.put(7, new Setting("marchand.revolver.portee", Material.SPYGLASS, "Portée du revolver", " blocs", false, 1, 2, 40));
        settings.put(8, new Setting("marchand.revolver.brillance-tireur", Material.GLOWSTONE_DUST, "Le tireur brille pendant", " s", false, 5, 0, 120));
        settings.put(5, new Setting("marchand.telephone.temps-pour-ecrire", Material.CLOCK, "Temps pour écrire la rumeur", " s", false, 5, 10, 120));
        settings.put(46, new Setting("marchand.passe-cave.duree", Material.TRIPWIRE_HOOK, "Durée du passe pour la cave", " s", false, 5, 5, 120));
        int i = 0;
        int hints = 0;
        for (Merchant.Offer o : Merchant.Offer.values()) {
            String base = "marchand.objets." + o.key();
            if (o.key().startsWith("indice-")) { // les indices n'ont qu'un prix (0 achat max dans config.yml pour les retirer)
                settings.put(48 + hints++, new Setting(base + ".prix", o.icon(), "Prix : " + o.label(), " or", false, 1, 0, 50));
                continue;
            }
            settings.put(19 + i, new Setting(base + ".prix", o.icon(), "Prix : " + o.label(), " or", false, 1, 0, 50));
            settings.put(28 + i, new Setting(base + ".max", Material.HOPPER, "Achats max par joueur : " + o.label(), " (0 = pas en vente)", false, 1, 0, 9));
            settings.put(37 + i, new Setting(base + ".stock", Material.CHEST, "Stock de la soirée : " + o.label(), " (0 = illimité)", false, 1, 0, 20));
            i++;
        }
        this.inventory = Bukkit.createInventory(this, 54, Msg.mm("<dark_gray>Réglages du Marchand"));
        render();
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private void render() {
        inventory.clear();
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }
        for (Map.Entry<Integer, Setting> e : settings.entrySet()) {
            inventory.setItem(e.getKey(), settingItem(e.getValue()));
        }
        String who = cfg().getString("marchand.revolver.acheteurs", "tous");
        inventory.setItem(BUYERS_SLOT, item(Material.IRON_NUGGET, "<yellow>Qui peut acheter le revolver",
                line("tous", who, "Tout le monde"),
                line("traitres-police", who, "Seulement les Traîtres et la Police"),
                line("tueurs", who, "Seulement les rôles qui tuent déjà"),
                "",
                "<yellow>Clic : changer"));
        inventory.setItem(BACK_SLOT, item(Material.ARROW, "<yellow>Retour aux réglages"));
        inventory.setItem(CLOSE_SLOT, item(Material.BARRIER, "<red>Fermer"));
    }

    private static String line(String value, String current, String label) {
        return (value.equals(current) ? "<green>▶ " : "<gray>  ") + label;
    }

    private ItemStack settingItem(Setting s) {
        if (s.bool()) {
            boolean on = cfg().getBoolean(s.path());
            ItemStack stack = item(s.icon(), "<yellow>" + s.label(), on ? "<green>✔ Oui" : "<red>✘ Non", "", "<yellow>Clic : changer");
            if (!on) {
                ItemStack out = new ItemStack(Material.GRAY_DYE);
                out.setItemMeta(stack.getItemMeta());
                return out;
            }
            return stack;
        }
        int value = cfg().getInt(s.path());
        return item(s.icon(), "<yellow>" + s.label(), "<white>Valeur : <gold>" + value + s.unit(), "",
                "<yellow>Clic gauche : +" + s.step() + " <gray>• <yellow>clic droit : -" + s.step(),
                "<gray>Avec Maj : par " + (s.step() * 5));
    }

    public void click(Player who, int slot, ClickType type) {
        boolean right = type.isRightClick();
        int factor = type.isShiftClick() ? 5 : 1;
        if (settings.containsKey(slot)) {
            Setting s = settings.get(slot);
            if (s.bool()) {
                cfg().set(s.path(), !cfg().getBoolean(s.path()));
            } else {
                int v = cfg().getInt(s.path()) + (right ? -1 : 1) * s.step() * factor;
                cfg().set(s.path(), Math.max(s.min(), Math.min(s.max(), v)));
            }
        } else if (slot == BUYERS_SLOT) {
            int idx = BUYERS.indexOf(cfg().getString("marchand.revolver.acheteurs", "tous"));
            cfg().set("marchand.revolver.acheteurs", BUYERS.get((idx + (right ? BUYERS.size() - 1 : 1)) % BUYERS.size()));
        } else if (slot == BACK_SLOT) {
            who.openInventory(new ConfigMenu(plugin, game).getInventory());
            return;
        } else if (slot == CLOSE_SLOT) {
            who.closeInventory();
            return;
        } else {
            return;
        }
        plugin.saveConfig();
        who.playSound(who.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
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
