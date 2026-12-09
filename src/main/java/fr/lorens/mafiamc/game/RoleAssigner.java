package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Role;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compose la table selon le nombre de joueurs.
 * Mode auto : exemple à 12, 6 Mafia, 3 Traîtres, 2 Police, 1 Cambrioleur (comme dans le game design),
 * les places en plus deviennent des Membres de la famille (Mafia) ou des Complices (Traîtres),
 * en sautant les rôles désactivés dans /mafia config.
 * Mode manuel : le nombre de chaque rôle est réglé dans /mafia config.
 */
public final class RoleAssigner {

    private static final Role[] MAFIA_ORDER = {
            Role.PARRAIN, Role.FEMME, Role.CUISINIER, Role.MEDECIN, Role.FAUSSAIRE, Role.TAUPE, Role.PORTIER, Role.GARDE,
            Role.CONSIGLIERE, Role.SOLDAT, Role.USURPATEUR, Role.VEILLEUR};
    private static final Role[] TRAITOR_ORDER = {Role.NEVEU, Role.COMPTABLE, Role.CHAUFFEUR, Role.JARDINIER, Role.PICKPOCKET};

    private RoleAssigner() {
    }

    public static String key(Role role) {
        return role.name().toLowerCase(Locale.ROOT);
    }

    public static boolean manual(FileConfiguration cfg) {
        return "manuel".equalsIgnoreCase(cfg.getString("composition.mode", "auto"));
    }

    public static boolean enabled(FileConfiguration cfg, Role role) {
        return role == Role.PARRAIN || cfg.getBoolean("composition.actifs." + key(role), true);
    }

    public static int manualCount(FileConfiguration cfg, Role role) {
        return cfg.getInt("composition.manuel." + key(role), 0);
    }

    public static List<Role> composition(int players, FileConfiguration cfg) {
        if (manual(cfg)) {
            List<Role> roles = new ArrayList<>();
            for (Role role : Role.values()) {
                int n = role == Role.PARRAIN ? 1 : Math.max(0, manualCount(cfg, role));
                for (int i = 0; i < n; i++) {
                    roles.add(role);
                }
            }
            return roles;
        }

        List<Role> police = new ArrayList<>();
        if (players >= cfg.getInt("joueurs.police-a-partir-de") && enabled(cfg, Role.AGENT)) {
            police.add(Role.AGENT);
            if (enabled(cfg, Role.INSPECTEUR)) {
                police.add(Role.INSPECTEUR);
            }
            if (players >= cfg.getInt("joueurs.legiste-a-partir-de") && enabled(cfg, Role.LEGISTE)) {
                police.add(Role.LEGISTE);
            }
            if (players >= cfg.getInt("joueurs.brigadier-a-partir-de") && enabled(cfg, Role.BRIGADIER)) {
                police.add(Role.BRIGADIER);
            }
        }
        List<Role> neutral = new ArrayList<>();
        if (players >= cfg.getInt("joueurs.neutre-a-partir-de") && enabled(cfg, Role.CAMBRIOLEUR)) {
            neutral.add(Role.CAMBRIOLEUR);
        }
        if (players >= cfg.getInt("joueurs.paparazzi-a-partir-de") && enabled(cfg, Role.PAPARAZZI)) {
            neutral.add(Role.PAPARAZZI);
        }
        if (players >= cfg.getInt("joueurs.amant-a-partir-de", 13) && enabled(cfg, Role.AMANT)) {
            neutral.add(Role.AMANT);
        }
        int traitors = Math.max(2, (int) Math.round(players * cfg.getDouble("joueurs.ratio-traitres")));
        // Toujours au moins un mafieux (le Parrain), même en partie de test forcée.
        traitors = Math.max(1, Math.min(traitors, players - police.size() - neutral.size() - 1));
        int mafia = players - police.size() - neutral.size() - traitors;

        List<Role> roles = new ArrayList<>();
        roles.addAll(fill(MAFIA_ORDER, mafia, Role.MEMBRE, cfg));
        roles.addAll(fill(TRAITOR_ORDER, traitors, Role.COMPLICE, cfg));
        roles.addAll(police);
        roles.addAll(neutral);
        return roles;
    }

    /** Les rôles activés dans l'ordre, puis le rôle de remplissage pour les places en plus. */
    private static List<Role> fill(Role[] order, int count, Role filler, FileConfiguration cfg) {
        List<Role> out = new ArrayList<>();
        for (Role role : order) {
            if (out.size() < count && enabled(cfg, role)) {
                out.add(role);
            }
        }
        while (out.size() < count) {
            out.add(filler);
        }
        return out;
    }
}
