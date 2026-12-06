package fr.lorens.mafiamc.night;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Les luminaires de la villa, que l'on peut vraiment allumer et éteindre.
 *
 * Un luminaire éteint :
 * - bloc « allumable » (lampe de redstone, bougie, feu de camp) : il passe simplement à lit=false ;
 * - lanterne, torche… : le bloc est retiré et une copie sombre (BlockDisplay) prend sa place,
 *   avec une zone cliquable (Interaction) pour le rallumer ;
 * - bloc plein (shroomlight, glowstone…) : remplacé par une barrière invisible + la copie sombre.
 *
 * Les blocs modifiés sont notés dans lumieres-eteintes.yml, pour être remis en place même après un crash.
 */
public class Lights {

    public static final class Fixture {
        final Block block;
        final BlockData onData;
        boolean on = true;
        BlockDisplay display;
        Interaction hitbox;

        Fixture(Block block, BlockData onData) {
            this.block = block;
            this.onData = onData;
        }

        public boolean on() {
            return on;
        }

        public Location center() {
            return block.getLocation().add(0.5, 0.5, 0.5);
        }
    }

    private final Plugin plugin;
    private final File recoveryFile;
    private final Map<Block, Fixture> byBlock = new HashMap<>();
    private final Map<UUID, Fixture> byHitbox = new HashMap<>();
    private int batchDepth;
    private boolean dirty;

    public Lights(Plugin plugin) {
        this.plugin = plugin;
        this.recoveryFile = new File(plugin.getDataFolder(), "lumieres-eteintes.yml");
    }

    public void add(Block block) {
        byBlock.put(block, new Fixture(block, block.getBlockData().clone()));
    }

    public Collection<Fixture> all() {
        return byBlock.values();
    }

    public int size() {
        return byBlock.size();
    }

    public Fixture at(Block block) {
        return byBlock.get(block);
    }

    public Fixture byEntity(Entity entity) {
        return byHitbox.get(entity.getUniqueId());
    }

    // ------------------------------------------------------------------
    // Allumer / éteindre
    // ------------------------------------------------------------------

    public void turnOff(Fixture f) {
        if (!f.on) {
            return;
        }
        f.on = false;
        if (f.onData instanceof Lightable) {
            BlockData off = f.onData.clone();
            ((Lightable) off).setLit(false);
            f.block.setBlockData(off, false);
        } else {
            boolean full = f.onData.getMaterial().isOccluding();
            f.block.setType(full ? Material.BARRIER : Material.AIR, false);
            if (f.onData.getMaterial() != Material.LIGHT) {
                World world = f.block.getWorld();
                f.display = world.spawn(f.block.getLocation(), BlockDisplay.class, d -> {
                    d.setBlock(f.onData);
                    d.setBrightness(new Display.Brightness(1, 1));
                    d.setPersistent(false);
                });
            }
        }
        if (!(f.onData instanceof Lightable) && f.onData.getMaterial() != Material.LIGHT) {
            float size = f.onData.getMaterial().isOccluding() ? 1.0f : 0.7f;
            f.hitbox = f.block.getWorld().spawn(f.block.getLocation().add(0.5, (1 - size) / 2, 0.5), Interaction.class, i -> {
                i.setInteractionWidth(size);
                i.setInteractionHeight(size);
                i.setPersistent(false);
            });
            byHitbox.put(f.hitbox.getUniqueId(), f);
        }
        saveRecovery();
    }

    public void turnOn(Fixture f) {
        if (f.on) {
            return;
        }
        f.on = true;
        f.block.setBlockData(f.onData, false);
        if (f.display != null) {
            f.display.remove();
            f.display = null;
        }
        if (f.hitbox != null) {
            byHitbox.remove(f.hitbox.getUniqueId());
            f.hitbox.remove();
            f.hitbox = null;
        }
        saveRecovery();
    }

    /** Un joueur actionne l'interrupteur : petit bruit et un peu de fumée quand ça s'éteint. */
    public void toggleByHand(Fixture f) {
        Location c = f.center();
        if (f.on) {
            turnOff(f);
            c.getWorld().spawnParticle(Particle.SMOKE, c, 6, 0.15, 0.2, 0.15, 0.01);
            c.getWorld().playSound(c, Sound.BLOCK_LEVER_CLICK, 0.6f, 0.7f);
        } else {
            turnOn(f);
            c.getWorld().spawnParticle(Particle.WAX_ON, c, 5, 0.2, 0.2, 0.2, 0.0);
            c.getWorld().playSound(c, Sound.BLOCK_LEVER_CLICK, 0.6f, 1.2f);
        }
    }

    /** Remet tout comme au départ. */
    public void restoreAll() {
        for (Fixture f : byBlock.values()) {
            turnOn(f);
        }
        byBlock.clear();
        byHitbox.clear();
        recoveryFile.delete();
    }

    /** Regroupe plusieurs changements avant d'écrire le fichier de secours une seule fois. */
    public void batch(Runnable changes) {
        batchDepth++;
        try {
            changes.run();
        } finally {
            batchDepth--;
            if (batchDepth == 0 && dirty) {
                saveRecovery();
            }
        }
    }

    // ------------------------------------------------------------------
    // Sécurité : retrouver les lumières après un arrêt brutal du serveur
    // ------------------------------------------------------------------

    private void saveRecovery() {
        if (batchDepth > 0) {
            dirty = true;
            return;
        }
        dirty = false;
        YamlConfiguration yaml = new YamlConfiguration();
        List<String> entries = new ArrayList<>();
        for (Fixture f : byBlock.values()) {
            if (!f.on) {
                Block b = f.block;
                entries.add(b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ() + ";" + f.onData.getAsString());
            }
        }
        if (entries.isEmpty()) {
            recoveryFile.delete();
            return;
        }
        yaml.set("blocs", entries);
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(recoveryFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible d'enregistrer " + recoveryFile.getName() + " : " + e.getMessage());
        }
    }

    /** Au démarrage du plugin : rallume ce qu'une partie interrompue aurait laissé éteint. */
    public static void recover(Plugin plugin) {
        File file = new File(plugin.getDataFolder(), "lumieres-eteintes.yml");
        if (!file.exists()) {
            return;
        }
        int restored = 0;
        for (String entry : YamlConfiguration.loadConfiguration(file).getStringList("blocs")) {
            String[] parts = entry.split(";", 5);
            if (parts.length < 5) {
                continue;
            }
            World world = Bukkit.getWorld(parts[0]);
            if (world == null) {
                continue;
            }
            try {
                BlockData data = Bukkit.createBlockData(parts[4]);
                world.getBlockAt(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]))
                        .setBlockData(data, false);
                restored++;
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Lumière illisible dans " + file.getName() + " : " + entry);
            }
        }
        file.delete();
        if (restored > 0) {
            plugin.getLogger().info(restored + " luminaires rallumés après une partie interrompue.");
        }
    }
}
