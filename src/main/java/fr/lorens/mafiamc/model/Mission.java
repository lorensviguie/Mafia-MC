package fr.lorens.mafiamc.model;

/**
 * Une mission : aller dans une pièce et y rester un peu avant l'échéance.
 * Sert aussi pour les rassemblements (services, toasts, départ).
 */
public class Mission {

    private final String label;
    private final Room room;
    private final int deadline;      // seconde de partie
    private final boolean gathering; // rassemblement général : pas de clé ancienne en récompense
    private boolean carMission;      // se valide en montant dans la Ferrari
    private boolean duo;             // mission à plusieurs : validée par DuoMissions
    private int secondsInRoom;
    private boolean done;

    public Mission(String label, Room room, int deadline, boolean gathering) {
        this.label = label;
        this.room = room;
        this.deadline = deadline;
        this.gathering = gathering;
    }

    public String label() { return label; }
    public Room room() { return room; }
    public int deadline() { return deadline; }
    public boolean gathering() { return gathering; }
    public boolean carMission() { return carMission; }
    public Mission carMission(boolean v) { this.carMission = v; return this; }
    public boolean duo() { return duo; }
    public Mission duo(boolean v) { this.duo = v; return this; }
    public int secondsInRoom() { return secondsInRoom; }
    public void tickInRoom() { secondsInRoom++; }
    public boolean done() { return done; }
    public void done(boolean done) { this.done = done; }
}
