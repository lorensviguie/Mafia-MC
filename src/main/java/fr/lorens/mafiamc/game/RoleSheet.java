package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * La fiche de rôle : un livre ouvert au début de la soirée (et gardé dans la barre pour la relire),
 * qui dit en clair qui on est, ce qu'on doit faire, comment, et ce qu'on sait.
 */
public final class RoleSheet {

    /** Emplacement de la barre où l'on range la fiche. */
    public static final int SLOT = 8;

    private RoleSheet() {
    }

    public static List<Component> pages(Game game, GamePlayer gp) {
        Role role = gp.role();
        Camp camp = gp.camp();
        String c = darkColor(camp);
        List<Component> pages = new ArrayList<>();

        // 1. Qui tu es
        pages.add(Msg.mm("<dark_gray>  ✦ FICHE DE RÔLE ✦\n\n"
                + "<black>Ce soir, tu es\n<" + c + "><b>" + Game.capitalize(role.displayName()) + "</b>\n\n"
                + "<black>Camp : <" + c + "><b>" + Game.capitalize(camp.displayName()) + "</b>\n\n"
                + "<dark_gray>Ton objectif :\n<black>" + Game.capitalize(game.objective(gp))));

        // 2. Ton pouvoir
        StringBuilder power = new StringBuilder("<" + c + "><b>TON RÔLE</b>\n\n<black>" + role.description());
        List<String> objects = objects(gp);
        if (!objects.isEmpty()) {
            power.append("\n\n<dark_gray>Tes objets (clic droit) :");
            for (String o : objects) {
                power.append("\n<black>• ").append(o);
            }
        }
        pages.add(Msg.mm(power.toString()));

        if (role == Role.NEVEU) {
            pages.add(Msg.mm("<" + c + "><b>COUPER LE COURANT</b>\n\n<black>"
                    + "1. Va dans <b>la cave</b> entre " + Msg.time(game.t("roles.neveu.fenetre-debut")) + " et " + Msg.time(game.t("roles.neveu.fenetre-fin"))
                    + (game.isLocked(Room.CAVE) ? " (elle ouvre à " + Msg.time(game.t("deroule.livraison-vin")) + ")" : "") + ".\n"
                    + "2. Sois-y <b>seul</b>.\n"
                    + "3. <b>Clic droit</b> avec le pistolet, reste " + game.t("actions.canalisation") + " s.\n"
                    + "4. Tu as <b>" + game.t("roles.neveu.coupure") + " s</b> de noir : clic droit sur un invité de ta pièce."));
        }

        // 3. Ce que tu sais
        StringBuilder knows = new StringBuilder("<" + c + "><b>CE QUE TU SAIS</b>\n\n");
        if (gp.known().isEmpty()) {
            knows.append("<black>Personne. Tu ne connais aucun allié : observe, et méfie-toi de tout le monde.");
        } else {
            for (UUID uuid : gp.known()) {
                GamePlayer other = game.get(uuid);
                if (other != null) {
                    knows.append("<black>• <b>").append(other.name()).append("</b>\n  <dark_gray>")
                            .append(other.role().displayName()).append("\n");
                }
            }
        }
        if (gp.soulmate() != null && game.get(gp.soulmate()) != null) {
            knows.append("\n<dark_purple>Ton âme sœur :</dark_purple>\n<black><b>").append(game.get(gp.soulmate()).name())
                    .append("</b>\n<dark_gray>Elle ne le sait pas. Tu ignores son rôle.\n");
        }
        if (role == Role.CONSIGLIERE) {
            knows.append("\n<dark_gray>À chaque plat servi, tu découvres un mafieux de plus.");
        }
        if (role == Role.GARDE) {
            List<String> names = new ArrayList<>();
            for (var passage : game.arena().passages().values()) {
                names.add(passage.displayName());
            }
            knows.append("\n<dark_purple>Passages secrets :</dark_purple>\n<black>").append(String.join(", ", names))
                    .append("\n<dark_gray>Entrées marquées en violet pour toi.");
        }
        pages.add(Msg.mm(knows.toString()));

        // 4. Rappels
        pages.add(Msg.mm("<dark_gray><b>RAPPELS</b>\n\n"
                + "<black>• Pas de combat : seuls certains rôles tuent.\n"
                + "• Suis la <gold>flèche</gold><black> pour tes missions.\n"
                + "• Viens à chaque service du repas.\n"
                + "• Fin au départ, dans le hall.\n\n"
                + "<dark_gray>Relis-moi : clic droit, ou /mafia role."));
        return pages;
    }

    /** Noms des objets de rôle que le joueur a en main au début. */
    private static List<String> objects(GamePlayer gp) {
        List<String> out = new ArrayList<>();
        Player p = gp.player();
        if (p == null) {
            return out;
        }
        for (ItemStack stack : p.getInventory().getContents()) {
            if (stack != null && Items.idOf(stack) != null && stack.getItemMeta().displayName() != null) {
                out.add(PlainTextComponentSerializer.plainText().serialize(stack.getItemMeta().displayName()));
            }
        }
        return out;
    }

    public static Book book(Game game, GamePlayer gp) {
        return Book.book(Component.text("Fiche de rôle"), Component.text("Le Parrain"), pages(game, gp));
    }

    /** Ouvre la fiche à l'écran. */
    public static void open(Game game, GamePlayer gp) {
        Player p = gp.player();
        if (p != null) {
            p.openBook(book(game, gp));
        }
    }

    /** Range un exemplaire de la fiche dans la barre. */
    public static void give(Game game, GamePlayer gp) {
        Player p = gp.player();
        if (p == null) {
            return;
        }
        ItemStack stack = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) stack.getItemMeta();
        meta.title(Component.text("Fiche de rôle"));
        meta.author(Component.text("Le Parrain"));
        meta.addPages(pages(game, gp).toArray(new Component[0]));
        meta.displayName(Msg.mm("<gold>Ta fiche de rôle <gray>(clic droit)").decoration(TextDecoration.ITALIC, false));
        stack.setItemMeta(meta);
        if (p.getInventory().getItem(SLOT) == null) {
            p.getInventory().setItem(SLOT, stack);
        } else {
            p.getInventory().addItem(stack);
        }
    }

    /** Couleurs lisibles sur le papier du livre. */
    private static String darkColor(Camp camp) {
        return switch (camp) {
            case MAFIA -> "color:#B8860B";
            case TRAITRES -> "dark_red";
            case POLICE -> "dark_blue";
            case NEUTRE -> "dark_gray";
        };
    }
}
