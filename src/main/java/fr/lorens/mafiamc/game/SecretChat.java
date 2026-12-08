package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Le chat écrit est coupé pendant la soirée. Seul reste le chat secret des Traîtres, sans pseudo :
 * l'Agent infiltré et la Taupe y lisent et y écrivent aussi, et personne ne sait qui parle.
 */
public final class SecretChat {

    private static final int MAX_LENGTH = 160;

    private final Game game;

    SecretChat(Game game) {
        this.game = game;
    }

    /** Vrai si les vivants ne peuvent plus se parler dans le chat. */
    public boolean muted() {
        return game.cfg().getBoolean("chat.coupe", true);
    }

    private boolean secret() {
        return game.cfg().getBoolean("chat.traitres", true);
    }

    /** Ce joueur lit et écrit dans le chat secret. */
    public boolean member(GamePlayer gp) {
        return muted() && secret() && (gp.camp() == Camp.TRAITRES || gp.role() == Role.AGENT || gp.role() == Role.TAUPE);
    }

    /** Explication pour la fiche de rôle, ou null. */
    public String help(GamePlayer gp) {
        if (!member(gp)) {
            return null;
        }
        return gp.camp() == Camp.TRAITRES
                ? "Écris dans le chat pour parler aux Traîtres, sans pseudo. Attention : la Police ou la Mafia peuvent y lire et y écrire en secret."
                : "Tu lis le chat secret des Traîtres, et ce que tu y écris y apparaît sans ton pseudo.";
    }

    /** Un vivant écrit dans le chat (sur le fil du serveur). */
    public void say(GamePlayer gp, String text) {
        Player p = gp.player();
        if (!game.running() || p == null) {
            return;
        }
        if (!member(gp)) {
            Msg.send(p, "<gray>Le chat est coupé pendant la soirée : parle de vive voix.");
            return;
        }
        String clean = text.strip();
        if (clean.length() > MAX_LENGTH) {
            clean = clean.substring(0, MAX_LENGTH) + "…";
        }
        String line = "<dark_red>[Traîtres]</dark_red> <gray>???</gray> <white>" + MiniMessage.miniMessage().escapeTags(clean);
        for (GamePlayer other : game.players()) {
            Player o = other.player();
            if (o == null || (other.isAlive() && !member(other))) {
                continue;
            }
            Msg.raw(o, line);
            if (other.isAlive() && other != gp) {
                o.playSound(o.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.5f, 1.4f);
            }
        }
    }
}
