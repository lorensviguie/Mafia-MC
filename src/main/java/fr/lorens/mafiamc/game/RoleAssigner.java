package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Role;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Compose la table selon le nombre de joueurs.
 * Exemple à 12 : 6 Mafia, 3 Traîtres, 2 Police, 1 Cambrioleur (comme dans le game design).
 */
public final class RoleAssigner {

    private static final Role[] MAFIA_ORDER = {
            Role.PARRAIN, Role.FEMME, Role.GARDE, Role.CUISINIER, Role.CONSIGLIERE, Role.SOLDAT};
    private static final Role[] TRAITOR_ORDER = {Role.NEVEU, Role.COMPTABLE, Role.CHAUFFEUR};

    private RoleAssigner() {
    }

    public static List<Role> composition(int players, FileConfiguration cfg) {
        int police = players >= cfg.getInt("joueurs.police-a-partir-de") ? 2 : 0;
        int neutral = players >= cfg.getInt("joueurs.neutre-a-partir-de") ? 1 : 0;
        int traitors = Math.max(2, (int) Math.round(players * cfg.getDouble("joueurs.ratio-traitres")));
        // Toujours au moins un mafieux (le Parrain), même en partie de test forcée.
        traitors = Math.max(1, Math.min(traitors, players - police - neutral - 1));
        int mafia = players - police - neutral - traitors;

        List<Role> roles = new ArrayList<>();
        for (int i = 0; i < mafia; i++) {
            // Au-delà des rôles prévus, les membres en plus sont des Soldats.
            roles.add(i < MAFIA_ORDER.length ? MAFIA_ORDER[i] : Role.SOLDAT);
        }
        for (int i = 0; i < traitors; i++) {
            roles.add(i < TRAITOR_ORDER.length ? TRAITOR_ORDER[i] : Role.COMPLICE);
        }
        if (police > 0) {
            roles.add(Role.AGENT);
            roles.add(Role.INSPECTEUR);
        }
        if (neutral > 0) {
            roles.add(Role.CAMBRIOLEUR);
        }
        return roles;
    }
}
