package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Room;

import java.util.List;

/** Les missions solo génériques (liste 3 du game design). */
public final class MissionPool {

    public record Entry(String label, Room room) {
    }

    public static final List<Entry> ENTRIES = List.of(
            new Entry("Prendre l'air sur la terrasse", Room.TERRASSE),
            new Entry("Se laver les mains", Room.SALLE_DE_BAIN),
            new Entry("Regarder les voitures de luxe", Room.GARAGE),
            new Entry("Fumer une clope dans le jardin", Room.TERRASSE),
            new Entry("Choisir une bouteille à la cave", Room.CAVE),
            new Entry("Admirer la collection de cigares", Room.FUMOIR),
            new Entry("Feuilleter un livre ancien", Room.BIBLIOTHEQUE),
            new Entry("Se servir un verre au bar", Room.BAR),
            new Entry("Se recoiffer devant le miroir du hall", Room.HALL),
            new Entry("Jouer une partie de billard", Room.SALON),
            new Entry("Goûter la sauce en cuisine", Room.CUISINE),
            new Entry("Passer un coup de fil", Room.BUREAU)
    );

    private MissionPool() {
    }
}
