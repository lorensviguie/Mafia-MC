package fr.lorens.mafiamc.pack;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Cadavres des joueurs morts : un corps en costume allongé sur le dos (modèle du pack),
 * la tête avec le skin du joueur, une flaque de sang et son nom au-dessus.
 * Tout est fait d'entités d'affichage : on peut marcher dessus, rien ne gêne le jeu.
 * Ils restent jusqu'à la fin de la partie.
 */
public final class Corpses {

    public static final String TAG = "mafia-cadavre";

    private final List<Entity> entities = new ArrayList<>();
    /** Zone cliquable de chaque cadavre fouillable -> le joueur mort. */
    private final Map<UUID, UUID> searchable = new HashMap<>();
    /** Tout ce qui compose le corps de chaque mort. */
    private final Map<UUID, List<Entity>> bodies = new HashMap<>();
    private final Random random = new Random();

    /**
     * @param at    où est mort le joueur (sa position et la direction de son regard)
     * @param uuid  le joueur, pour le skin de la tête
     * @param label texte au-dessus du corps, ou null pour aucun
     * @param blood flaque de sang (false pour un empoisonnement, par exemple)
     */
    public void spawn(Location at, UUID uuid, String label, boolean blood) {
        if (!Glyphs.enabled() || at.getWorld() == null) {
            return;
        }
        int first = entities.size();
        World w = at.getWorld();
        double floor = floorY(at);
        Location base = new Location(w, at.getX(), floor, at.getZ());
        float yawDeg = at.getYaw() + 90f; // le corps est modelé le long de X : les pieds vers le regard du joueur
        Quaternionf yaw = new Quaternionf().rotateY((float) Math.toRadians(-yawDeg));

        // Corps : le modèle va de y=0 à y=4 px, et y=0 est à -0,5 bloc du centre de l'entité
        spawnItem(base.clone().add(0, 0.5, 0), Models.item(Material.PAPER, Models.CORPSE_BODY), yaw, new Vector3f());

        // Tête : centre du crâne à 1 bloc du centre du corps, côté épaules, 0,25 bloc au-dessus du sol
        Vector3f headOffset = yaw.transform(new Vector3f(-1f, 0f, 0f));
        Location headAt = base.clone().add(headOffset.x, 0.25, headOffset.z);
        Quaternionf headRot = new Quaternionf(yaw).rotateX((float) Math.toRadians(-90));
        // Le crâne est dessiné entre y=0 et y=8 px : on recentre la rotation sur lui
        Vector3f center = headRot.transform(new Vector3f(0f, -0.25f, 0f)).negate();
        spawnItem(headAt, head(uuid), headRot, center);

        if (blood) {
            Quaternionf poolYaw = new Quaternionf().rotateY((float) (random.nextDouble() * Math.PI * 2));
            spawnItem(base.clone().add(0, 0.502, 0), Models.item(Material.PAPER, Models.BLOOD_POOL), poolYaw, new Vector3f());
        }
        if (label != null) {
            entities.add(spawnLabel(base, label));
        }
        bodies.computeIfAbsent(uuid, k -> new ArrayList<>()).addAll(entities.subList(first, entities.size()));
    }

    private TextDisplay spawnLabel(Location base, String label) {
        return base.getWorld().spawn(base.clone().add(0, 0.9, 0), TextDisplay.class, td -> {
            td.text(fr.lorens.mafiamc.util.Msg.mm(label));
            td.setBillboard(Display.Billboard.CENTER);
            td.setViewRange(0.2f); // ~13 blocs
            td.setSeeThrough(false);
            td.setShadowed(true);
            td.setPersistent(false);
            td.addScoreboardTag(TAG);
        });
    }

    /** Met un nom au-dessus d'un corps déjà posé (on vient de le découvrir). */
    public void label(Location at, UUID victim, String label) {
        List<Entity> body = bodies.get(victim);
        if (!Glyphs.enabled() || body == null) {
            return;
        }
        TextDisplay text = spawnLabel(new Location(at.getWorld(), at.getX(), floorY(at), at.getZ()), label);
        entities.add(text);
        body.add(text);
    }

    /** Enlève le corps d'un joueur (il revient à la vie). */
    public void remove(UUID victim) {
        List<Entity> body = bodies.remove(victim);
        if (body != null) {
            body.forEach(Entity::remove);
            entities.removeAll(body);
        }
        searchable.values().removeIf(victim::equals);
    }

    /**
     * Rend le corps fouillable : une zone invisible qu'on peut viser d'un clic droit.
     * Posée même sans resource pack (on fouille alors l'endroit où la victime est tombée).
     */
    public void makeSearchable(Location at, UUID victim) {
        if (at.getWorld() == null) {
            return;
        }
        Location base = new Location(at.getWorld(), at.getX(), floorY(at), at.getZ());
        Interaction hitbox = at.getWorld().spawn(base, Interaction.class, i -> {
            i.setInteractionWidth(1.6f);
            i.setInteractionHeight(0.6f);
            i.setResponsive(true);
            i.setPersistent(false);
            i.addScoreboardTag(TAG);
        });
        entities.add(hitbox);
        bodies.computeIfAbsent(victim, k -> new ArrayList<>()).add(hitbox);
        searchable.put(hitbox.getUniqueId(), victim);
    }

    /** Le joueur mort dont ce cadavre est le corps, ou null si l'entité n'est pas un cadavre. */
    public UUID victimOf(Entity entity) {
        return entity == null ? null : searchable.get(entity.getUniqueId());
    }

    private void spawnItem(Location at, ItemStack stack, Quaternionf rotation, Vector3f translation) {
        ItemDisplay display = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(translation, rotation, new Vector3f(1f, 1f, 1f), new Quaternionf()));
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
        });
        entities.add(display);
    }

    private static ItemStack head(UUID uuid) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
        head.setItemMeta(meta);
        return head;
    }

    /** Hauteur du sol sous les pieds (dessus de tapis, de dalle…). */
    private static double floorY(Location at) {
        Location start = at.clone().add(0, 0.5, 0);
        RayTraceResult hit = at.getWorld().rayTraceBlocks(start, new Vector(0, -1, 0), 6, FluidCollisionMode.NEVER, true);
        return hit == null ? at.getY() : hit.getHitPosition().getY();
    }

    public void clear() {
        for (Entity e : entities) {
            e.remove();
        }
        entities.clear();
        searchable.clear();
        bodies.clear();
    }
}
