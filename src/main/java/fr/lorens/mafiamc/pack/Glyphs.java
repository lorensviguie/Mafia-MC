package fr.lorens.mafiamc.pack;

import fr.lorens.mafiamc.model.Camp;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/**
 * Caractères spéciaux du resource pack (police par défaut, zone privée Unicode).
 * Sans le pack, chaque méthode renvoie une chaîne vide ou un repli lisible.
 * Les images sont générées par tools/pack/generate.py : garder les codes alignés.
 */
public final class Glyphs {

    private static final int ICON_MAFIA = 0xE000;
    private static final int SKULL = 0xE004;
    private static final int CLOCK = 0xE005;
    private static final int GLASS = 0xE006;
    private static final int KEY = 0xE007;
    private static final int CARD_MAFIA = 0xE010;
    private static final int MENU = 0xE100;

    private static boolean enabled;

    private Glyphs() {
    }

    static void enable(boolean on) {
        enabled = on;
    }

    public static boolean enabled() {
        return enabled;
    }

    private static String ch(int code) {
        return String.valueOf((char) code);
    }

    /** Icône du camp suivie d'une espace (vide sans le pack). */
    public static String camp(Camp camp) {
        return enabled ? ch(ICON_MAFIA + camp.ordinal()) + " " : "";
    }

    public static String skull() {
        return enabled ? ch(SKULL) : "☠";
    }

    public static String clock() {
        return enabled ? ch(CLOCK) + " " : "";
    }

    public static String glass() {
        return enabled ? ch(GLASS) + " " : "";
    }

    public static String key() {
        return enabled ? ch(KEY) + " " : "";
    }

    /** Carte de rôle géante, à afficher en titre (null sans le pack). */
    public static Component card(Camp camp) {
        return enabled ? Component.text(ch(CARD_MAFIA + camp.ordinal()), NamedTextColor.WHITE) : null;
    }

    /**
     * Décale le texte de {@code px} pixels (négatif = vers la gauche),
     * avec les espaces de la police du pack.
     */
    public static String shift(int px) {
        if (!enabled || px == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int left = Math.abs(px);
        if (px < 0) {
            for (int bit = 128; bit >= 1; bit >>= 1) {
                while (left >= bit) {
                    sb.append((char) (0xF800 + bit)); // F801..F880
                    left -= bit;
                }
            }
        } else {
            int[][] steps = {{64, 0xF832}, {32, 0xF831}, {16, 0xF830}, {8, 0xF828}, {4, 0xF824}, {2, 0xF822}, {1, 0xF821}};
            for (int[] s : steps) {
                while (left >= s[0]) {
                    sb.append((char) s[1]);
                    left -= s[0];
                }
            }
        }
        return sb.toString();
    }

    /**
     * Titre d'un menu coffre avec le fond « table de poker » du pack.
     * Le titre vanilla commence à x=8 : on recule de 8, on dessine le fond (176 px + 1),
     * puis on revient à x=8 pour écrire le titre.
     */
    public static Component menuTitle(String title, int rows) {
        if (!enabled) {
            return Component.text(title);
        }
        int r = Math.max(1, Math.min(6, rows));
        return Component.text()
                .append(Component.text(shift(-8) + ch(MENU + r) + shift(-169), NamedTextColor.WHITE))
                .append(Component.text(title, TextColor.color(0xE8C66A)))
                .build();
    }
}
