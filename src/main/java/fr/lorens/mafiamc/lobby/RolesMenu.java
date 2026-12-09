package fr.lorens.mafiamc.lobby;

import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.game.RoleAssigner;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.pack.Glyphs;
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
import java.util.List;

/** Menu de la salle d'attente : tous les rôles, rangés par camp, et ceux qui seront en jeu. */
public class RolesMenu implements InventoryHolder {

    private final Inventory inventory;

    public RolesMenu(Game game, int seated) {
        int players = Math.max(seated, game.t("joueurs.minimum"));
        List<Role> composition = RoleAssigner.composition(players, game.cfg());
        this.inventory = Bukkit.createInventory(this, 54, Glyphs.menuTitle("Les rôles de la soirée", 6));

        Camp[] camps = Camp.values();
        int row = 0;
        for (Camp camp : camps) {
            long inGame = composition.stream().filter(r -> r.camp() == camp).count();
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Objectif : <white>" + game.objective(camp));
            lore.add("");
            lore.add(inGame > 0
                    ? "<" + camp.colorTag() + ">" + inGame + " joueur" + (inGame > 1 ? "s" : "") + "</" + camp.colorTag() + "> <gray>dans ce camp à " + players + " joueurs"
                    : "<dark_gray>Pas de ce camp à " + players + " joueurs");
            inventory.setItem(row * 9, item(banner(camp), "<b><" + camp.colorTag() + ">" + Game.capitalize(camp.displayName()), lore, false));

            int col = 1;
            for (Role role : Role.values()) {
                if (role.camp() != camp) {
                    continue;
                }
                if (col > 8) { // camp nombreux (la Mafia) : on continue sur la ligne suivante
                    row++;
                    col = 1;
                }
                long count = composition.stream().filter(r -> r == role).count();
                List<String> roleLore = new ArrayList<>(wrap(role.description(), 38));
                roleLore.add("");
                roleLore.add(count > 0
                        ? "<green>✔ En jeu à " + players + " joueurs" + (count > 1 ? " (x" + count + ")" : "")
                        : "<dark_gray>Pas en jeu à " + players + " joueurs");
                inventory.setItem(row * 9 + col, item(icon(role), "<" + camp.colorTag() + ">" + Game.capitalize(role.displayName()), roleLore, count > 0));
                col++;
            }
            row++;
        }
        List<String> rules = List.of(
                "<gray>• Personne ne peut taper : seuls certains rôles",
                "<gray>  tuent, chacun d'une seule façon.",
                "<gray>• Tu ne connais que certains de tes alliés.",
                "<gray>• Suis les missions et les services du repas,",
                "<gray>  sinon tu reçois des avertissements.",
                "<gray>• La soirée finit au départ, dans le hall :",
                "<gray>  puis on révèle tout.");
        inventory.setItem(49, item(Material.CLOCK, "<gold>Règles de la soirée", rules, false));
    }

    private static Material banner(Camp camp) {
        return switch (camp) {
            case MAFIA -> Material.YELLOW_BANNER;
            case TRAITRES -> Material.RED_BANNER;
            case POLICE -> Material.BLUE_BANNER;
            case NEUTRE -> Material.LIGHT_GRAY_BANNER;
        };
    }

    private static Material icon(Role role) {
        return switch (role) {
            case PARRAIN -> Material.GOLDEN_HELMET;
            case FEMME -> Material.GLASS_BOTTLE;
            case CONSIGLIERE -> Material.WRITABLE_BOOK;
            case GARDE -> Material.STRING;
            case CUISINIER -> Material.BOWL;
            case SOLDAT -> Material.TRIPWIRE_HOOK;
            case MEDECIN -> Material.GHAST_TEAR;
            case FAUSSAIRE -> Material.MOJANG_BANNER_PATTERN;
            case PORTIER -> Material.OAK_DOOR;
            case VEILLEUR -> Material.LANTERN;
            case MEMBRE -> Material.IRON_HELMET;
            case COMPTABLE -> Material.PAPER;
            case NEVEU -> Material.IRON_NUGGET;
            case CHAUFFEUR -> Material.REDSTONE;
            case JARDINIER -> Material.SHEARS;
            case COMPLICE -> Material.LEATHER_HELMET;
            case AGENT -> Material.GOLD_NUGGET;
            case INSPECTEUR -> Material.BOOK;
            case CAMBRIOLEUR -> Material.IRON_DOOR;
            case PAPARAZZI -> Material.SPYGLASS;
            case AMANT -> Material.POPPY;
            case USURPATEUR -> Material.NAME_TAG;
            case TAUPE -> Material.ECHO_SHARD;
            case PICKPOCKET -> Material.RABBIT_HIDE;
            case LEGISTE -> Material.BRUSH;
            case BRIGADIER -> Material.CHAIN;
        };
    }

    private static ItemStack item(Material material, String name, List<String> lore, boolean glow) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(Msg.mm(l).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        meta.setEnchantmentGlintOverride(glow);
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    /** Coupe un texte en lignes d'environ {@code width} caractères. */
    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + word.length() + 1 > width) {
                out.add("<white>" + line);
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            out.add("<white>" + line);
        }
        return out;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
