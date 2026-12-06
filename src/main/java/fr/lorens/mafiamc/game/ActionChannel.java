package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;

/**
 * Une action qui doit être tenue seul dans la pièce pendant quelques secondes.
 * Si quelqu'un entre (ou si le joueur sort), l'action est annulée et pourra être retentée.
 */
public class ActionChannel {

    private final GamePlayer actor;
    private final String zone;
    private final GamePlayer companion; // la cible, autorisée à être là (étranglement)
    private final String label;
    private final int duration;
    private final Runnable onSuccess;
    private int elapsed;

    public ActionChannel(GamePlayer actor, String zone, GamePlayer companion, String label, int duration, Runnable onSuccess) {
        this.actor = actor;
        this.zone = zone;
        this.companion = companion;
        this.label = label;
        this.duration = duration;
        this.onSuccess = onSuccess;
    }

    public GamePlayer actor() { return actor; }
    public String zone() { return zone; }
    public GamePlayer companion() { return companion; }
    public String label() { return label; }
    public int duration() { return duration; }
    public int elapsed() { return elapsed; }

    /** @return true quand l'action est terminée. */
    public boolean tick() {
        elapsed++;
        if (elapsed >= duration) {
            onSuccess.run();
            return true;
        }
        return false;
    }
}
