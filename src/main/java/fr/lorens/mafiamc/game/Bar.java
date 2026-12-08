package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.util.ClickMenu;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Les cocktails et les cigares, offerts sur tous les alambics du domaine (bar, salle à manger, bureau, fumoir, casino),
 * en nombre limité par invité. Deux verres en moins de 90 secondes et la tête tourne.
 */
public class Bar {

    public enum Drink {
        NEGRONI("negroni", "Negroni", "Vitesse pendant 20 s."),
        LIMONCELLO("limoncello", "Limoncello", "Des bonds plus hauts et des chutes douces, 20 s."),
        GRAPPA("grappa", "Grappa de la nonna", "Très vite pendant 10 s, mais la tête tourne."),
        CHAMPAGNE("champagne", "Coupe de champagne", "Une tournée : tous ceux qui sont près de toi", "vont plus vite pendant 12 s.");

        private final String id;
        private final String label;
        private final String[] lore;

        Drink(String id, String label, String... lore) {
            this.id = id;
            this.label = label;
            this.lore = lore;
        }

        public String id() { return id; }
        public String label() { return label; }
        public String[] lore() { return lore; }
    }

    private static final long DRUNK_WINDOW = 90_000;

    private final Game game;
    private final Map<UUID, Deque<Long>> drunk = new HashMap<>();
    private final Map<UUID, Long> lastPuff = new HashMap<>();
    /** Cocktails et cigares déjà pris, par invité. */
    private final Map<UUID, Integer> cocktails = new HashMap<>();
    private final Map<UUID, Integer> cigars = new HashMap<>();

    Bar(Game game) {
        this.game = game;
    }

    void clear() {
        drunk.clear();
        lastPuff.clear();
        cocktails.clear();
        cigars.clear();
    }

    private boolean enabled() {
        return game.cfg().getBoolean("bar.actif", true);
    }

    private int left(GamePlayer gp, Map<UUID, Integer> taken) {
        return Math.max(0, game.cfg().getInt("bar.max-par-personne", 2) - taken.getOrDefault(gp.uuid(), 0));
    }

    /** Clic droit sur un alambic. @return true si c'en est un. */
    public boolean interact(GamePlayer gp, Block block) {
        if (block == null || block.getType() != Material.BREWING_STAND || !enabled()) {
            return false;
        }
        open(gp);
        return true;
    }

    private void open(GamePlayer gp) {
        ClickMenu menu = new ClickMenu("Le bar", 3);
        int slot = 10;
        String glasses = "<white>Offert. Il te reste <gold>" + left(gp, cocktails) + "</gold> verre(s) ce soir.";
        for (Drink drink : Drink.values()) {
            String[] lore = new String[drink.lore.length + 1];
            for (int i = 0; i < drink.lore.length; i++) {
                lore[i] = "<gray>" + drink.lore[i];
            }
            lore[drink.lore.length] = glasses;
            menu.set(slot, Material.HONEY_BOTTLE, 1, () -> take(gp, Items.cocktail(drink), cocktails), "<yellow>" + drink.label, lore);
            menu.model(slot, "cocktail");
            slot++;
        }
        menu.set(15, Material.STICK, 1, () -> take(gp, Items.cigar(), cigars), "<yellow>Cigare",
                "<gray>Six bouffées, et de la vraie fumée.", "<gray>Il calme aussi la tête qui tourne.",
                "<white>Offert. Il t'en reste <gold>" + left(gp, cigars) + "</gold> ce soir.");
        menu.model(15, "cigar");
        gp.player().openInventory(menu.getInventory());
    }

    private void take(GamePlayer gp, ItemStack item, Map<UUID, Integer> taken) {
        Player p = gp.player();
        if (p == null || !game.running() || !gp.isAlive()) {
            return;
        }
        if (left(gp, taken) == 0) {
            Msg.send(p, "<red>Le barman secoue la tête : " + (taken == cigars ? "plus de cigare" : "plus de verre") + " pour toi ce soir.");
            return;
        }
        if (p.getInventory().firstEmpty() < 0) {
            Msg.send(p, "<red>Tu as les poches pleines.");
            return;
        }
        taken.merge(gp.uuid(), 1, Integer::sum);
        p.getInventory().addItem(item);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_BOTTLE_FILL, 0.8f, 1f);
        open(gp);
    }

    /** Boit le cocktail tenu en main. */
    void drink(GamePlayer gp, String item) {
        Player p = gp.player();
        for (Drink drink : Drink.values()) {
            if (!item.equals(Items.COCKTAIL + drink.id) || !Finds.removeOne(p, item)) {
                continue;
            }
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 0.9f, 1f);
            switch (drink) {
                case NEGRONI -> effect(p, PotionEffectType.SPEED, 20, 0);
                case LIMONCELLO -> {
                    effect(p, PotionEffectType.JUMP_BOOST, 20, 1);
                    effect(p, PotionEffectType.SLOW_FALLING, 20, 0);
                }
                case GRAPPA -> {
                    effect(p, PotionEffectType.SPEED, 10, 2);
                    effect(p, PotionEffectType.NAUSEA, 12, 0);
                }
                case CHAMPAGNE -> round(gp);
            }
            Msg.send(p, "<gold>Tu bois : " + drink.label + ".</gold> <gray>" + String.join(" ", drink.lore));
            countGlass(p);
            return;
        }
    }

    private void round(GamePlayer gp) {
        Player p = gp.player();
        Location at = p.getLocation().add(0, 1.6, 0);
        p.getWorld().playSound(at, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.6f);
        p.getWorld().spawnParticle(Particle.FIREWORK, at, 40, 0.3, 0.3, 0.3, 0.12);
        for (GamePlayer other : game.alive()) {
            if (game.arena().near(other.player().getLocation(), p.getLocation(), 8)) {
                effect(other.player(), PotionEffectType.SPEED, 12, 0);
                if (other != gp) {
                    Msg.send(other.player(), "<gold>" + gp.name() + " offre une tournée. Santé !");
                }
            }
        }
    }

    /** Au deuxième verre rapproché, la tête tourne. */
    private void countGlass(Player p) {
        long now = System.currentTimeMillis();
        Deque<Long> glasses = drunk.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        glasses.add(now);
        while (now - glasses.peek() > DRUNK_WINDOW) {
            glasses.poll();
        }
        if (glasses.size() >= 2) {
            effect(p, PotionEffectType.NAUSEA, 15, 0);
            Msg.send(p, "<green>Tu as trop bu…</green> <gray>un cigare te remettrait d'aplomb.");
        }
    }

    /** Une bouffée de cigare : de la fumée que tout le monde voit. */
    void smoke(GamePlayer gp) {
        Player p = gp.player();
        long now = System.currentTimeMillis();
        if (now - lastPuff.getOrDefault(p.getUniqueId(), 0L) < 2500 || !Finds.removeOne(p, Items.CIGARE)) {
            return;
        }
        lastPuff.put(p.getUniqueId(), now);
        p.removePotionEffect(PotionEffectType.NAUSEA);
        drunk.remove(p.getUniqueId());
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, 0.4f, 1.4f);
        for (int i = 0; i < 8; i++) {
            Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
                if (!p.isOnline()) {
                    return;
                }
                Vector look = p.getEyeLocation().getDirection();
                Location mouth = p.getEyeLocation().add(look.clone().multiply(0.5)).subtract(0, 0.2, 0);
                p.getWorld().spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, mouth, 0, look.getX(), look.getY() + 0.3, look.getZ(), 0.05);
            }, 12L + i * 3L);
        }
    }

    private static void effect(Player p, PotionEffectType type, int seconds, int level) {
        p.addPotionEffect(new PotionEffect(type, seconds * 20, level, false, false, true));
    }
}
