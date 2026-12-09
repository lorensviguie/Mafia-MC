package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.pack.Glyphs;
import fr.lorens.mafiamc.pack.Models;
import fr.lorens.mafiamc.util.ClickMenu;
import fr.lorens.mafiamc.util.Msg;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Le casino clandestin, dans la salle de droite du manoir. Trois jeux, avec l'or de la soirée :
 * la roulette, la machine à sous et le barillet (on tire tant qu'on ose : au mauvais coup, on perd tout).
 * Quand un joueur a trop gagné, la maison ne joue plus avec lui.
 */
public class Casino {

    public static final String ROULETTE = "casino-roulette", SLOTS = "casino-machine", BARREL = "casino-barillet";

    private static final int[] POT = {0, 1, 2, 3, 5, 8};
    private static final String[] SYMBOLS = {"<red>♥", "<yellow>★", "<green>♣", "<aqua>♦", "<gold>7"};

    private final Game game;
    /** Or gagné (moins l'or perdu) par chaque joueur. */
    private final Map<UUID, Integer> won = new HashMap<>();
    private final Set<UUID> playing = new HashSet<>();
    /** Barillet : coups déjà survécus. */
    private final Map<UUID, Integer> shots = new HashMap<>();
    private final List<ItemDisplay> props = new ArrayList<>();
    private int evening;

    Casino(Game game) {
        this.game = game;
    }

    void start() {
        clear();
        if (!enabled()) {
            return;
        }
        prop(ROULETTE, Models.POKER, -0.5, 1.0625, 1, 20);
        prop(ROULETTE, Models.CASH, 1, 1.0625, -1, 70);
        prop(ROULETTE, Models.ASHTRAY, 1, 1.0625, 1, 0);
        prop(BARREL, Models.REVOLVER, 0, 1.0625, 0, 30);
    }

    /** Un objet posé sur une table, le temps de la soirée. */
    private void prop(String point, String model, double dx, double dy, double dz, float yaw) {
        Location at = game.arena().point(point);
        if (at == null || !Glyphs.enabled()) {
            return;
        }
        Location loc = new Location(at.getWorld(), at.getX() + dx, at.getY() + dy + 0.5, at.getZ() + dz);
        loc.getChunk().addPluginChunkTicket(game.plugin());
        props.add(loc.getWorld().spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(Models.item(Material.PAPER, model));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY((float) Math.toRadians(-yaw)),
                    new Vector3f(1f, 1f, 1f), new Quaternionf()));
            d.setPersistent(false);
        }));
    }

    void announce() {
        if (enabled() && game.arena().point(ROULETTE) != null) {
            game.broadcast("<gold>Le manoir cache un casino clandestin,</gold> <gray>à droite du hall. "
                    + "Et les alambics du domaine servent cocktails et cigares.");
        }
    }

    void clear() {
        for (ItemDisplay d : props) {
            d.remove();
        }
        props.clear();
        evening++;
        won.clear();
        playing.clear();
        shots.clear();
    }

    private boolean enabled() {
        return game.cfg().getBoolean("casino.actif", true) && game.merchant().enabled();
    }

    private String gameAt(Location at) {
        for (String id : new String[]{ROULETTE, SLOTS, BARREL}) {
            if (game.arena().near(at, game.arena().point(id), 2.6)) {
                return id;
            }
        }
        return null;
    }

    public String hint(Location here) {
        String id = enabled() ? gameAt(here) : null;
        return id == null ? null : "<gold>Clic droit</gold> <white>: " + switch (id) {
            case ROULETTE -> "jouer à la roulette";
            case SLOTS -> "la machine à sous (1 or)";
            default -> "le jeu du barillet (1 or)";
        };
    }

    /** Clic droit sur une table. @return true si c'en est une. */
    public boolean interact(GamePlayer gp, Block block) {
        String id = enabled() && block != null ? gameAt(block.getLocation().add(0.5, 0, 0.5)) : null;
        if (id == null) {
            return false;
        }
        Player p = gp.player();
        if (playing.contains(gp.uuid())) {
            return true;
        }
        // Une mise déjà engagée au barillet peut toujours être jouée ou encaissée.
        if (!(id.equals(BARREL) && shots.containsKey(gp.uuid())) && full(gp)) {
            Msg.send(p, "<gold>Le croupier secoue la tête :</gold> <gray>tu as assez gagné pour ce soir.");
            return true;
        }
        switch (id) {
            case ROULETTE -> roulette(gp);
            case SLOTS -> slots(gp);
            default -> barrel(gp);
        }
        return true;
    }

    private boolean full(GamePlayer gp) {
        return won.getOrDefault(gp.uuid(), 0) >= game.t("casino.gain-max");
    }

    private boolean pay(GamePlayer gp, int amount) {
        if (!game.running() || !gp.isAlive() || gp.player() == null || playing.contains(gp.uuid()) || full(gp)) {
            return false;
        }
        if (gp.gold() < amount) {
            Msg.send(gp.player(), "<red>Il te faut " + amount + " or pour jouer.");
            return false;
        }
        gp.addGold(-amount);
        won.merge(gp.uuid(), -amount, Integer::sum);
        return true;
    }

    private void earn(GamePlayer gp, int amount) {
        gp.addGold(amount);
        won.merge(gp.uuid(), amount, Integer::sum);
    }

    private void sound(Location at, Sound sound, float volume, float pitch) {
        at.getWorld().playSound(at, sound, volume, pitch);
    }

    /** Fait tourner pendant quelques secondes, puis donne le résultat (si la soirée est toujours en cours). */
    private void spin(GamePlayer gp, Location at, int turns, Runnable onTurn, Runnable onEnd) {
        int tonight = evening;
        playing.add(gp.uuid());
        new BukkitRunnable() {
            int turn;

            @Override
            public void run() {
                if (tonight != evening || !game.running()) {
                    cancel();
                    return;
                }
                if (!gp.isAlive() || gp.player() == null) {
                    playing.remove(gp.uuid());
                    cancel();
                    return;
                }
                if (turn++ < turns) {
                    sound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 0.8f + turn / (float) turns);
                    onTurn.run();
                    return;
                }
                cancel();
                playing.remove(gp.uuid());
                onEnd.run();
            }
        }.runTaskTimer(game.plugin(), 2L, 4L);
    }

    // ------------------------------------------------------------------
    // La roulette
    // ------------------------------------------------------------------

    private void roulette(GamePlayer gp) {
        ClickMenu menu = new ClickMenu("Roulette", 3);
        int[] stakes = {1, 2, 5};
        for (int i = 0; i < stakes.length; i++) {
            int stake = stakes[i];
            menu.set(1 + i, Material.RED_WOOL, stake, () -> bet(gp, 0, stake), "<red>Rouge : miser " + stake + " or", "<gray>Rapporte 2 fois la mise.");
            menu.set(10 + i, Material.BLACK_WOOL, stake, () -> bet(gp, 1, stake), "<gray>Noir : miser " + stake + " or", "<gray>Rapporte 2 fois la mise.");
        }
        menu.set(15, Material.LIME_WOOL, 1, () -> bet(gp, 2, 1), "<green>Zéro : miser 1 or", "<gray>Une chance sur 37, rapporte 20 or.");
        menu.set(25, Material.GOLD_NUGGET, 1, null, "<gold>Ta bourse : <yellow>" + gp.gold() + " or");
        gp.player().openInventory(menu.getInventory());
    }

    private void bet(GamePlayer gp, int color, int stake) {
        if (!pay(gp, stake)) {
            return;
        }
        Player p = gp.player();
        p.closeInventory();
        Location at = game.arena().point(ROULETTE);
        String[] names = {"<red>rouge", "<dark_gray>noir", "<green>zéro"};
        int number = game.random().nextInt(37);
        int result = number == 0 ? 2 : number % 2 == 0 ? 1 : 0;
        spin(gp, at, 14, () -> p.sendActionBar(Msg.mm("<white>Les jeux sont faits… " + names[game.random().nextInt(2)])), () -> {
            for (GamePlayer other : game.alive()) {
                if (game.arena().near(other.player().getLocation(), at, 10)) {
                    Msg.send(other.player(), "<gold>Roulette :</gold> <white>le " + number + ", " + names[result] + "</white>");
                }
            }
            if (result == color) {
                int gain = color == 2 ? 20 : stake * 2;
                earn(gp, gain);
                win(p, at, gain, gp.gold());
            } else {
                lose(p, at);
            }
        });
    }

    private void win(Player p, Location at, int gain, int purse) {
        sound(at, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1.5, 0), 20, 0.8, 0.4, 0.8, 0);
        Msg.send(p, "<green>Tu gagnes " + gain + " or !</green> <gray>(" + purse + " en poche)");
    }

    private void lose(Player p, Location at) {
        sound(at, Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
        Msg.send(p, "<gray>Perdu.");
    }

    // ------------------------------------------------------------------
    // La machine à sous
    // ------------------------------------------------------------------

    private void slots(GamePlayer gp) {
        if (!pay(gp, 1)) {
            return;
        }
        Player p = gp.player();
        Location at = game.arena().point(SLOTS);
        int[] reel = new int[3];
        Runnable roll = () -> {
            for (int i = 0; i < 3; i++) {
                reel[i] = game.random().nextInt(SYMBOLS.length);
            }
            p.sendActionBar(Msg.mm("<white>[ " + SYMBOLS[reel[0]] + " <white>| " + SYMBOLS[reel[1]] + " <white>| " + SYMBOLS[reel[2]] + " <white>]"));
        };
        spin(gp, at, 10, roll, () -> {
            boolean three = reel[0] == reel[1] && reel[1] == reel[2];
            boolean two = reel[0] == reel[1] || reel[1] == reel[2] || reel[0] == reel[2];
            Msg.send(p, "<gold>Machine à sous :</gold> " + SYMBOLS[reel[0]] + " " + SYMBOLS[reel[1]] + " " + SYMBOLS[reel[2]]);
            if (three) {
                earn(gp, 10);
                win(p, at, 10, gp.gold());
            } else if (two) {
                earn(gp, 1);
                Msg.send(p, "<yellow>Deux pareils : tu récupères ta mise.");
            } else {
                lose(p, at);
            }
        });
    }

    // ------------------------------------------------------------------
    // Le barillet
    // ------------------------------------------------------------------

    private void barrel(GamePlayer gp) {
        ClickMenu menu = new ClickMenu("Le barillet", 3);
        Integer survived = shots.get(gp.uuid());
        if (survived == null) {
            menu.set(13, Material.CROSSBOW, 1, () -> {
                if (!shots.containsKey(gp.uuid()) && pay(gp, 1)) {
                    shots.put(gp.uuid(), 0);
                    barrel(gp);
                }
            }, "<gold>Miser 1 or et charger le barillet", "<gray>Six chambres, une seule balle (à blanc).",
                    "<gray>Chaque clic dans le vide fait monter le gain :", "<gold>1, 2, 3, 5 puis 8 or.", "<red>Si le coup part, tu perds tout.");
        } else {
            menu.set(11, Material.CROSSBOW, 1, () -> pull(gp), "<red>Presser la détente",
                    "<gray>Risque : <white>1 chance sur " + (6 - survived), "<gray>Si tu survis : <gold>" + POT[survived + 1] + " or");
            if (survived > 0) {
                menu.set(15, Material.GOLD_INGOT, POT[survived], () -> cashOut(gp), "<green>S'arrêter là : +" + POT[survived] + " or");
            }
        }
        gp.player().openInventory(menu.getInventory());
    }

    private void pull(GamePlayer gp) {
        Integer survived = shots.get(gp.uuid());
        Player p = gp.player();
        if (survived == null || p == null || !game.running() || !gp.isAlive()) {
            return;
        }
        Location at = p.getLocation();
        if (game.random().nextInt(6 - survived) == 0) {
            shots.remove(gp.uuid());
            p.closeInventory();
            sound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.7f);
            p.getWorld().spawnParticle(Particle.LARGE_SMOKE, p.getEyeLocation(), 20, 0.2, 0.2, 0.2, 0.02);
            p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 120, 0, false, false, false));
            Msg.send(p, "<red>BANG !</red> <gray>À blanc, heureusement… mais tu perds tout.");
            return;
        }
        shots.put(gp.uuid(), survived + 1);
        sound(at, Sound.BLOCK_DISPENSER_FAIL, 0.8f, 1.4f);
        if (survived + 1 >= POT.length - 1) {
            cashOut(gp);
        } else {
            barrel(gp);
        }
    }

    private void cashOut(GamePlayer gp) {
        Integer survived = shots.remove(gp.uuid());
        Player p = gp.player();
        if (survived == null || survived == 0 || p == null || !game.running() || !gp.isAlive()) {
            return;
        }
        p.closeInventory();
        earn(gp, POT[survived]);
        win(p, p.getLocation(), POT[survived], gp.gold());
    }
}
