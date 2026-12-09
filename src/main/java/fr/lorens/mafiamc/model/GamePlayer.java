package fr.lorens.mafiamc.model;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** État d'un joueur pendant une partie. */
public class GamePlayer {

    public enum Status { ALIVE, DEAD, ARRESTED, LEFT }

    private final UUID uuid;
    private final String name;
    private final Role role;
    private Status status = Status.ALIVE;

    /** Joueurs dont ce joueur connaît le rôle. */
    private final Set<UUID> known = new LinkedHashSet<>();

    // Mission solo en cours
    private Mission mission;

    // Effets en attente
    private boolean poisonedGlass;
    private boolean poisonedPlate;
    private UUID poisonedBy;

    // Objets et usages
    private boolean hasAncientKey;
    private boolean powerUsed;
    private int kills;
    private int warnings;
    private boolean antidote;
    private int photos;
    private long lastRadioMillis;
    private int calls;
    private long lastCallMillis;
    private long lastKeyUseMillis;
    private boolean readRegister;
    private final Set<String> codeParts = new LinkedHashSet<>();

    // Marchand
    private int gold;
    private final Map<String, Integer> purchases = new HashMap<>();
    /** Usages en plus du pouvoir (achetés au Marchand), pour les rôles qui comptent leurs morts. */
    private int bonusUses;
    private boolean vest;
    private int caveAccessUntil;

    // Amant, indices, toast final
    private UUID soulmate;
    private boolean roseShield;
    private final Set<UUID> searchedBodies = new java.util.HashSet<>();
    private int cluesFound;

    // Trouvailles, Pickpocket
    private boolean medallion;
    private boolean bottle;
    private int nextSteal;

    // Parrain : exposés déjà gagnés
    private int exposes;

    // Changement de camp (Portier)
    private Camp campOverride;
    // Médecin : l'invité qu'il protège en ce moment
    private UUID protege;
    // Portier : son modèle, le tueur à venger, vengeance accomplie
    private UUID model;
    private UUID vengeance;
    private boolean avenged;

    public GamePlayer(UUID uuid, String name, Role role) {
        this.uuid = uuid;
        this.name = name;
        this.role = role;
    }

    public UUID uuid() { return uuid; }
    public String name() { return name; }
    public Role role() { return role; }
    /** Le camp du joueur : celui de son rôle, sauf s'il en a changé en cours de soirée (le Portier). */
    public Camp camp() { return campOverride != null ? campOverride : role.camp(); }
    public void camp(Camp camp) { this.campOverride = camp; }

    public Player player() { return Bukkit.getPlayer(uuid); }

    public Status status() { return status; }
    public void status(Status status) { this.status = status; }
    public boolean isAlive() { return status == Status.ALIVE; }

    public Set<UUID> known() { return known; }

    public Mission mission() { return mission; }
    public void mission(Mission mission) { this.mission = mission; }

    public boolean poisonedGlass() { return poisonedGlass; }
    public void poisonedGlass(boolean v) { this.poisonedGlass = v; }
    public boolean poisonedPlate() { return poisonedPlate; }
    public void poisonedPlate(boolean v) { this.poisonedPlate = v; }
    public UUID poisonedBy() { return poisonedBy; }
    public void poisonedBy(UUID v) { this.poisonedBy = v; }

    public boolean hasAncientKey() { return hasAncientKey; }
    public void hasAncientKey(boolean v) { this.hasAncientKey = v; }
    public boolean powerUsed() { return powerUsed; }
    public void powerUsed(boolean v) { this.powerUsed = v; }
    public int kills() { return kills; }
    public void addKill() { kills++; }
    public boolean antidote() { return antidote; }
    public void antidote(boolean v) { this.antidote = v; }
    public int photos() { return photos; }
    public void addPhoto() { photos++; }
    public long lastRadioMillis() { return lastRadioMillis; }
    public void lastRadioMillis(long v) { this.lastRadioMillis = v; }
    public int warnings() { return warnings; }
    public void addWarning() { warnings++; }
    public int calls() { return calls; }
    public void addCall() { calls++; lastCallMillis = System.currentTimeMillis(); }
    public long lastCallMillis() { return lastCallMillis; }
    public long lastKeyUseMillis() { return lastKeyUseMillis; }
    public void lastKeyUseMillis(long v) { this.lastKeyUseMillis = v; }
    public boolean readRegister() { return readRegister; }
    public void readRegister(boolean v) { this.readRegister = v; }
    public Set<String> codeParts() { return codeParts; }

    public void removeWarning() { if (warnings > 0) warnings--; }

    public int gold() { return gold; }
    public void addGold(int v) { gold = Math.max(0, gold + v); }
    public int purchases(String id) { return purchases.getOrDefault(id, 0); }
    public void addPurchase(String id) { purchases.merge(id, 1, Integer::sum); }
    public int bonusUses() { return bonusUses; }
    public void addBonusUse() { bonusUses++; }
    public boolean vest() { return vest; }
    public void vest(boolean v) { this.vest = v; }
    public int caveAccessUntil() { return caveAccessUntil; }
    public void caveAccessUntil(int v) { this.caveAccessUntil = v; }

    /** L'âme sœur de l'Amant (null pour les autres rôles). */
    public UUID soulmate() { return soulmate; }
    public void soulmate(UUID v) { this.soulmate = v; }
    /** Protégé(e) par la rose de l'Amant contre la prochaine mort. */
    public boolean roseShield() { return roseShield; }
    public void roseShield(boolean v) { this.roseShield = v; }
    /** Corps déjà fouillés par ce joueur (un seul indice par corps). */
    public Set<UUID> searchedBodies() { return searchedBodies; }
    public int cluesFound() { return cluesFound; }
    public void addClue() { cluesFound++; }

    /** Porte le médaillon de la Madone : survit à sa prochaine mort. */
    public boolean medallion() { return medallion; }
    public void medallion(boolean v) { this.medallion = v; }
    /** A rapporté la bouteille millésimée au toast. */
    public boolean bottle() { return bottle; }
    public void bottle(boolean v) { this.bottle = v; }
    /** Pickpocket : seconde à partir de laquelle il peut de nouveau voler. */
    public int nextSteal() { return nextSteal; }
    public void nextSteal(int v) { this.nextSteal = v; }
    public int exposes() { return exposes; }
    public void addExpose() { exposes++; }

    public UUID protege() { return protege; }
    public void protege(UUID v) { this.protege = v; }
    public UUID model() { return model; }
    public void model(UUID v) { this.model = v; }
    public UUID vengeance() { return vengeance; }
    public void vengeance(UUID v) { this.vengeance = v; }
    public boolean avenged() { return avenged; }
    public void avenged(boolean v) { this.avenged = v; }
}
