package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.Room;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Les missions solo, lues dans config.yml (missions.liste). */
public final class MissionPool {

    public record Entry(String label, Room room) {
    }

    private MissionPool() {
    }

    public static List<Entry> load(FileConfiguration cfg, Logger logger) {
        List<Entry> entries = new ArrayList<>();
        for (Map<?, ?> map : cfg.getMapList("missions.liste")) {
            Object text = map.get("texte");
            Object key = map.get("piece");
            Room room = key == null ? null : Room.fromKey(key.toString());
            if (text == null || room == null) {
                logger.warning("Mission ignorée dans config.yml (texte ou pièce invalide) : " + map);
                continue;
            }
            entries.add(new Entry(text.toString(), room));
        }
        return entries;
    }
}
