package fr.lorens.mafiamc.game;

import fr.lorens.mafiamc.arena.Cuboid;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Les trouvailles cachées dans le domaine, à des endroits tirés au hasard à chaque soirée :
 * des pièces d'or, la lettre compromettante, la chasse au trésor (pelle, carte, clé enterrée dans les vignes,
 * coffre de la cave), la bouteille millésimée, une clé pour chaque passage secret, et les pages qui servent à déchiffrer le registre de la famille.
 */
public class Finds {

    public enum Kind {
        OR(null, "une pièce d'or"),
        LETTRE(Items.LETTRE, "une lettre compromettante"),
        PELLE(Items.PELLE, "une pelle"),
        CARTE(Items.CARTE, "une carte au trésor"),
        CLE(Items.CLE_COFFRE, "une petite clé rouillée"),
        BOUTEILLE(Items.BOUTEILLE, "une bouteille millésimée"),
        SILENCIEUX(Items.SILENCIEUX, "un pistolet à silencieux"),
        FIOLE(Items.FIOLE, "une fiole de résurrection"),
        MIROIR(Items.MIROIR, "le miroir de la Madone"),
        CLOCHE(Items.CLOCHE, "une cloche d'alarme"),
        CLE_PASSAGE(null, "une clé de passage secret"),
        PAGE(null, "une page chiffrée du registre"),
        COFFRE(null, "un vieux coffre");

        private final String item;
        private final String label;

        Kind(String item, String label) {
            this.item = item;
            this.label = label;
        }
    }

    /** passage : celui qu'ouvre la clé (seulement pour CLE_PASSAGE, sinon null). */
    private record Find(Kind kind, Location at, Interaction hitbox, Entity display, Passage passage) {
    }

    private final Game game;
    private final List<Find> finds = new ArrayList<>();
    private final Set<Chunk> chunks = new HashSet<>();

    // Chasse au trésor
    private Location digSpot;
    private int digs;
    private long lastDig;

    // Registre : la course aux pages
    private final Map<Camp, Integer> pages = new EnumMap<>(Camp.class);
    private Camp registerWinner;
    private boolean registerRead;
    // Faussaire : pages corrompues encore cachées, et pages corrompues ramassées par chaque camp
    private final Set<Find> corruptedPages = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final Map<Camp, Integer> corruptedTaken = new EnumMap<>(Camp.class);

    Finds(Game game) {
        this.game = game;
    }

    // ------------------------------------------------------------------
    // Cycle de vie
    // ------------------------------------------------------------------

    private boolean active() {
        return game.cfg().getBoolean("trouvailles.actives", true);
    }

    public boolean treasure() {
        return active() && game.cfg().getBoolean("trouvailles.tresor", true);
    }

    private boolean passageKeys() {
        return game.cfg().getBoolean("passages.cles", true);
    }

    /** Début de la soirée : tout est caché. */
    void start() {
        clear();
        lastCorners.clear();
        lastCorners.addAll(usedCorners);
        usedCorners.clear();
        explore();
        List<Location> quiet = new ArrayList<>(game.arena().lampSpots()); // les coins où les missions ne mènent pas
        Collections.shuffle(quiet, game.random());
        if (active()) {
            if (treasure()) {
                startTreasure(quiet);
            }
            if (game.cfg().getBoolean("trouvailles.lettre", true)) {
                place(Kind.LETTRE, somewhere(inRooms(randomRooms(1))));
            }
            if (game.cfg().getBoolean("trouvailles.bouteille", true)) {
                placeBottle();
            }
            if (game.merchant().enabled() && !quiet.isEmpty()) {
                for (int i = 0; i < game.t("trouvailles.pieces-or"); i++) {
                    place(Kind.OR, somewhere(around(quiet.get(i % quiet.size()), 7)));
                }
            }
        }
        if (passageKeys()) {
            List<Room> rooms = randomRooms(Integer.MAX_VALUE);
            for (Passage passage : game.arena().passages().values()) {
                // Une pièce différente pour chaque clé ; si elle n'a pas de place, la suivante.
                while (passage.complete() && !rooms.isEmpty()) {
                    if (place(Kind.CLE_PASSAGE, inRooms(List.of(rooms.remove(0))), passage)) {
                        break;
                    }
                }
            }
        }
        if (pagesNeeded() > 0) {
            List<Room> rooms = randomRooms(Integer.MAX_VALUE);
            for (int i = 0; i < game.t("registre.pages") && !rooms.isEmpty(); i++) {
                place(Kind.PAGE, inRooms(List.of(rooms.get(i % rooms.size()))));
            }
        }
        game.plugin().getLogger().info(finds.size() + " trouvailles cachées dans le domaine.");
    }

    private void startTreasure(List<Location> quiet) {
        Location vine = game.vineyardRevolver().vineSpot();
        Location chest = game.arena().point("coffre-tresor");
        if (chest == null) {
            List<Location> cave = inRooms(List.of(Room.CAVE));
            chest = cave.isEmpty() ? null : cave.get(game.random().nextInt(cave.size()));
        }
        if (vine == null || chest == null) {
            return;
        }
        digSpot = vine;
        add(Kind.COFFRE, chest);
        List<Location> open = new ArrayList<>(quiet);
        open.removeIf(l -> game.arena().roomAt(l) != null && game.isLocked(game.arena().roomAt(l)));
        place(Kind.PELLE, somewhere(open.isEmpty() ? inRooms(randomRooms(1)) : around(open.get(0), 5)));
        place(Kind.CARTE, somewhere(inRooms(randomRooms(1))));
    }

    /** La bouteille est sous terre : dans la cave, ou dans un des tunnels. */
    private void placeBottle() {
        List<List<Location>> places = new ArrayList<>();
        places.add(inRooms(List.of(Room.CAVE)));
        for (Passage p : game.arena().passages().values()) {
            if (p.complete() && p.region() != null
                    && (p.insideA().getY() < p.doorA().getY() - 2 || p.insideB().getY() < p.doorB().getY() - 2)) {
                places.add(around(p.insideB(), 12));
            }
        }
        places.removeIf(List::isEmpty);
        if (!places.isEmpty()) {
            place(Kind.BOUTEILLE, places.get(game.random().nextInt(places.size())));
        }
    }

    /** Ce que les invités apprennent au début. */
    void announce() {
        if (active()) {
            game.broadcast("<gold>Le domaine est plein de secrets :</gold> <gray>des pièces d'or, une lettre compromettante, "
                    + "une bouteille millésimée et, avec une pelle et une carte, la clé d'un coffre… Fouille les coins tranquilles.");
        }
        if (passageKeys()) {
            game.broadcast("<light_purple>✦ Une clé pour chaque passage secret</light_purple> <gray>est cachée dans une pièce du domaine.");
        }
        if (pagesNeeded() > 0) {
            for (Camp camp : new Camp[]{Camp.POLICE, Camp.TRAITRES}) {
                tellCamp(camp, "<aqua>Le registre de la famille est chiffré.</aqua> <gray>Police et Traîtres cherchent ses pages dans les pièces "
                        + "du domaine : le premier camp qui en réunit <white>" + pagesNeeded() + "</white> pourra le déchiffrer.");
            }
        }
    }

    void clear() {
        for (Find f : finds) {
            f.hitbox().remove();
            f.display().remove();
        }
        finds.clear();
        for (Chunk c : chunks) {
            c.removePluginChunkTicket(game.plugin());
        }
        chunks.clear();
        digSpot = null;
        digs = 0;
        pages.clear();
        registerWinner = null;
        registerRead = false;
        corruptedPages.clear();
        corruptedTaken.clear();
    }

    /** Le revolver des vignes rend le ticket de son chunk : on garde les nôtres. */
    void keepChunks() {
        for (Chunk c : chunks) {
            c.addPluginChunkTicket(game.plugin());
        }
    }

    // ------------------------------------------------------------------
    // Cacher
    // ------------------------------------------------------------------

    /** Des pièces au hasard, sans le hall ni les pièces fermées à clé. */
    private List<Room> randomRooms(int count) {
        List<Room> rooms = new ArrayList<>();
        for (Room room : Room.values()) {
            if (room != Room.HALL && !game.isLocked(room) && game.arena().cuboid(room) != null) {
                rooms.add(room);
            }
        }
        Collections.shuffle(rooms, game.random());
        return rooms.size() > count ? new ArrayList<>(rooms.subList(0, count)) : rooms;
    }

    /** Tous les endroits où l'on peut marcher dans ces pièces (la plus grande partie d'un seul tenant de chacune). */
    private List<Location> inRooms(List<Room> rooms) {
        List<Location> out = new ArrayList<>();
        for (Room room : rooms) {
            Cuboid c = game.arena().cuboid(room);
            World w = c == null ? null : Bukkit.getWorld(c.world());
            if (w == null) {
                continue;
            }
            List<Location> best = List.of();
            Set<Block> seen = new HashSet<>();
            for (int x = c.minX(); x <= c.maxX(); x++) {
                for (int z = c.minZ(); z <= c.maxZ(); z++) {
                    Block b = w.getBlockAt(x, c.minY(), z);
                    if (!seen.contains(b) && standable(b)) {
                        List<Location> part = flood(b, o -> c.contains(o.getLocation()) && o.getY() <= c.minY() + 1, seen);
                        if (part.size() > best.size()) {
                            best = part;
                        }
                    }
                }
            }
            out.addAll(best);
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Tout le domaine, coin par coin
    // ------------------------------------------------------------------

    /** Limite de l'exploration du domaine (cases où l'on peut marcher). */
    private static final int EXPLORE_MAX = 60_000;

    /** Les coins du domaine (cubes de 8 blocs) où l'on peut aller à pied : dans les pièces, et ailleurs. */
    private final Map<String, List<Location>> indoorCorners = new HashMap<>();
    private final Map<String, List<Location>> otherCorners = new HashMap<>();
    /** Les coins qui ont servi ce soir, et la soirée d'avant. */
    private final Set<String> usedCorners = new HashSet<>();
    private final Set<String> lastCorners = new HashSet<>();

    /** Parcourt à pied tout le domaine depuis le hall, portes ouvertes (une seule fois par démarrage du serveur). */
    private void explore() {
        Location hall = game.arena().point("hall");
        if (!indoorCorners.isEmpty() || hall == null || hall.getWorld() == null) {
            return;
        }
        int minX = hall.getBlockX(), maxX = minX, minZ = hall.getBlockZ(), maxZ = minZ;
        for (Room room : Room.values()) {
            Cuboid c = game.arena().cuboid(room);
            if (c != null) {
                minX = Math.min(minX, c.minX());
                maxX = Math.max(maxX, c.maxX());
                minZ = Math.min(minZ, c.minZ());
                maxZ = Math.max(maxZ, c.maxZ());
            }
        }
        int x1 = minX - 10, x2 = maxX + 30, z1 = minZ - 5, z2 = maxZ + 5;
        long began = System.currentTimeMillis();
        Set<Block> seen = new HashSet<>();
        ArrayDeque<Block> todo = new ArrayDeque<>();
        Block first = hall.getBlock();
        seen.add(first);
        todo.add(first);
        int count = 0;
        while (!todo.isEmpty() && count < EXPLORE_MAX) {
            Block b = todo.poll();
            count++;
            if (!door(b)) {
                Location at = b.getLocation().add(0.5, 0, 0.5);
                Room room = game.arena().roomAt(at);
                if (room != Room.HALL && (room == null || !game.isLocked(room)) && game.arena().passageAt(at) == null) {
                    String corner = (b.getX() >> 3) + "," + (b.getY() >> 3) + "," + (b.getZ() >> 3);
                    (room != null ? indoorCorners : otherCorners).computeIfAbsent(corner, k -> new ArrayList<>()).add(at);
                }
            }
            for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                for (int dy : new int[]{0, 1, -1}) {
                    Block next = b.getRelative(face).getRelative(0, dy, 0);
                    if (next.getX() >= x1 && next.getX() <= x2 && next.getZ() >= z1 && next.getZ() <= z2 && (door(next) || standable(next))) {
                        if (seen.add(next)) {
                            todo.add(next);
                        }
                        break;
                    }
                }
            }
        }
        game.plugin().getLogger().info("Cachettes possibles : " + count + " cases, " + indoorCorners.size() + " coins dans les pièces et "
                + otherCorners.size() + " ailleurs (" + (System.currentTimeMillis() - began) + " ms).");
    }

    private static boolean door(Block b) {
        return b.getType().name().endsWith("_DOOR") || b.getType().name().endsWith("_FENCE_GATE");
    }

    /** Un coin du domaine au hasard, jamais deux fois le même, ni un coin de la soirée d'avant. Sinon, les endroits de secours. */
    private List<Location> somewhere(List<Location> fallback) {
        Map<String, List<Location>> corners = game.random().nextInt(100) < game.t("trouvailles.dans-les-pieces") ? indoorCorners : otherCorners;
        List<String> fresh = new ArrayList<>(corners.keySet());
        fresh.removeIf(c -> usedCorners.contains(c) || lastCorners.contains(c));
        if (fresh.isEmpty()) {
            return fallback;
        }
        String corner = fresh.get(game.random().nextInt(fresh.size()));
        usedCorners.add(corner);
        return new ArrayList<>(corners.get(corner));
    }

    /** Les endroits où l'on peut aller à pied depuis ce point, sans trop s'éloigner. */
    private List<Location> around(Location anchor, int radius) {
        for (int dy : new int[]{0, -1, 1}) {
            Block start = anchor.getBlock().getRelative(0, dy, 0);
            if (standable(start)) {
                return flood(start, b -> b.getLocation().distanceSquared(start.getLocation()) <= radius * radius, new HashSet<>());
            }
        }
        return new ArrayList<>(List.of(anchor.clone()));
    }

    private static List<Location> flood(Block start, Predicate<Block> inside, Set<Block> seen) {
        List<Location> out = new ArrayList<>();
        ArrayDeque<Block> todo = new ArrayDeque<>();
        seen.add(start);
        todo.add(start);
        while (!todo.isEmpty()) {
            Block b = todo.poll();
            out.add(b.getLocation().add(0.5, 0, 0.5));
            for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                for (int dy : new int[]{0, 1, -1}) {
                    Block next = b.getRelative(face).getRelative(0, dy, 0);
                    if (standable(next) && inside.test(next)) {
                        if (seen.add(next)) {
                            todo.add(next);
                        }
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static boolean standable(Block b) {
        Block below = b.getRelative(BlockFace.DOWN);
        String floor = below.getType().name();
        return free(b) && free(b.getRelative(BlockFace.UP)) && below.getType().isSolid()
                && !floor.endsWith("_FENCE") && !floor.endsWith("_WALL") && !floor.endsWith("_LEAVES")
                && !floor.endsWith("_PANE") && !floor.endsWith("_BARS") && !floor.endsWith("_SIGN");
    }

    private static boolean free(Block b) {
        return (b.isPassable() && !b.isLiquid() && b.getType() != Material.FIRE) || b.getType().name().endsWith("_CARPET");
    }

    /** Pose la trouvaille à l'un de ces endroits, au hasard, pas collée à une autre. */
    private void place(Kind kind, List<Location> spots) {
        place(kind, spots, null);
    }

    private boolean place(Kind kind, List<Location> spots, Passage passage) {
        Collections.shuffle(spots, game.random());
        for (Location at : spots) {
            if (finds.stream().noneMatch(f -> game.arena().near(f.at(), at, 3))) {
                add(kind, at, passage);
                return true;
            }
        }
        return false;
    }

    private void add(Kind kind, Location at) {
        add(kind, at, null);
    }

    private void add(Kind kind, Location at, Passage passage) {
        Interaction hitbox = at.getWorld().spawn(at, Interaction.class, i -> {
            i.setInteractionWidth(1.1f);
            i.setInteractionHeight(kind == Kind.COFFRE ? 1f : 0.8f);
            i.setResponsive(true);
            i.setPersistent(false);
        });
        Entity display;
        if (kind == Kind.COFFRE) {
            Location corner = new Location(at.getWorld(), at.getBlockX(), at.getY(), at.getBlockZ());
            display = at.getWorld().spawn(corner, BlockDisplay.class, d -> {
                d.setBlock(Material.CHEST.createBlockData());
                d.setPersistent(false);
            });
        } else {
            display = at.getWorld().spawn(at.clone().add(0, 0.2, 0), ItemDisplay.class, d -> {
                d.setItemStack(kind == Kind.CLE_PASSAGE ? Items.passageKey(passage) : icon(kind));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                d.setPersistent(false);
            });
        }
        finds.add(new Find(kind, at.clone(), hitbox, display, passage));
        // Le chunk reste chargé : sinon ces entités disparaîtraient quand personne n'est à côté.
        chunks.add(at.getChunk());
        at.getChunk().addPluginChunkTicket(game.plugin());
    }

    private static ItemStack icon(Kind kind) {
        return switch (kind) {
            case OR -> new ItemStack(Material.GOLD_NUGGET);
            case PAGE -> new ItemStack(Material.MAP);
            case COFFRE -> new ItemStack(Material.CHEST);
            default -> Items.create(kind.item);
        };
    }

    private void remove(Find f) {
        finds.remove(f);
        f.hitbox().remove();
        f.display().remove();
    }

    // ------------------------------------------------------------------
    // Trouver
    // ------------------------------------------------------------------

    private Find nearest(GamePlayer gp, Location here, double radius) {
        Find best = null;
        for (Find f : finds) {
            if (game.arena().near(here, f.at(), radius) && (f.kind() != Kind.PAGE || races(gp.camp()) || gp.role() == Role.FAUSSAIRE)
                    && (best == null || here.distanceSquared(f.at()) < here.distanceSquared(best.at()))) {
                best = f;
            }
        }
        return best;
    }

    /** Ce qui brille tout près de ce joueur (marqueurs de particules). */
    public List<Location> sparkles(GamePlayer gp, Location here) {
        List<Location> out = new ArrayList<>();
        Find f = nearest(gp, here, 5);
        if (f != null) {
            out.add(f.at().clone().add(0, -0.7, 0));
        }
        if (digSpot != null && game.arena().near(here, digSpot, 10) && carries(gp, Items.CARTE)) {
            out.add(digSpot.clone().add(0, -0.7, 0));
        }
        return out;
    }

    /** Texte de la barre d'action, ou null. */
    public String hint(GamePlayer gp, Location here) {
        Find f = nearest(gp, here, 2.5);
        if (f != null) {
            if (f.kind() == Kind.PAGE && gp.role() == Role.FAUSSAIRE) {
                return corruptedPages.contains(f) ? "<gray>Une page du registre, déjà corrompue"
                        : "<gold>Clic droit</gold> <white>: corrompre cette page du registre";
            }
            return f.kind() != Kind.COFFRE ? "<gold>Clic droit</gold> <white>: ramasser " + f.kind().label
                    : carries(gp, Items.CLE_COFFRE) ? "<gold>Clic droit</gold> <white>: ouvrir le vieux coffre" : "<gray>Un vieux coffre, fermé à clé";
        }
        if (digSpot != null && game.arena().near(here, digSpot, 3) && carries(gp, Items.CARTE)) {
            return carries(gp, Items.PELLE) ? "<gold>La croix est ici !</gold> <white>Clic droit avec la pelle pour creuser"
                    : "<gold>La croix est ici !</gold> <gray>Il te faut une pelle";
        }
        return null;
    }

    /** Où creuser, si ce joueur tient la carte en main (sinon null). */
    public Location mapTarget(GamePlayer gp) {
        return digSpot != null && Items.CARTE.equals(Items.idOf(gp.player().getInventory().getItemInMainHand())) ? digSpot : null;
    }

    /** Clic droit sur une trouvaille. @return true si c'en est une. */
    public boolean click(GamePlayer gp, Entity hitbox) {
        for (Find f : finds) {
            if (f.hitbox().equals(hitbox)) {
                if (gp != null && !game.prison().jailed(gp)) {
                    take(gp, f);
                }
                return true;
            }
        }
        return false;
    }

    private void take(GamePlayer gp, Find f) {
        Player p = gp.player();
        switch (f.kind()) {
            case OR -> {
                remove(f);
                int amount = Math.max(1, game.t("trouvailles.or-par-piece"));
                gp.addGold(amount);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
                Msg.send(p, "<gold>Tu trouves une pièce d'or : +" + amount + " or</gold> <gray>(" + gp.gold() + " en poche)");
            }
            case PAGE -> {
                if (gp.role() == Role.FAUSSAIRE) {
                    corrupt(gp, f);
                } else {
                    takePage(gp, f);
                }
            }
            case CLE_PASSAGE -> {
                remove(f);
                Items.give(p, Items.passageKey(f.passage()));
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 0.9f);
                Msg.send(p, "<gold>Tu trouves la clé d'un passage secret !</gold> Elle ouvre <light_purple>" + f.passage().displayName()
                        + "</light_purple> : <gray>garde-la sur toi, les entrées sont marquées en violet.");
                game.log().add(game.second(), gp.name() + " trouve la clé de " + f.passage().displayName() + ".");
            }
            case COFFRE -> openChest(gp, f);
            default -> {
                remove(f);
                Items.give(p, Items.create(f.kind().item));
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 0.9f);
                Msg.send(p, "<gold>Tu trouves " + f.kind().label + ".</gold> <gray>" + usage(f.kind()));
                game.log().add(game.second(), gp.name() + " trouve " + f.kind().label + ".");
            }
        }
    }

    private static String usage(Kind kind) {
        return switch (kind) {
            case LETTRE -> "Clic droit pour choisir un invité : la lettre te donnera 3 rôles, dont le sien.";
            case PELLE -> "Avec la carte au trésor, elle servirait à quelque chose…";
            case CARTE -> "Tiens-la en main : elle te guide vers une croix, dans les vignes. Il faut une pelle pour creuser.";
            case CLE -> "Elle ouvre le vieux coffre de la cave.";
            case BOUTEILLE -> "Garde-la jusqu'au toast final : en vie, dans la pièce du toast, elle vaut des points au classement.";
            case SILENCIEUX -> "Une balle, sans bruit : clic droit sur un joueur proche et en vue. Sa mort ne sera pas annoncée.";
            case FIOLE -> "Clic droit sur un cadavre, la fiole en main : le mort revient à la vie.";
            case MIROIR -> "Clic droit sur un cadavre, le miroir en main : tout le monde apprend de quel camp il était.";
            case CLOCHE -> "Clic droit : tous les invités sont téléportés dans le hall.";
            default -> "";
        };
    }

    /** Ce joueur meurt, est arrêté ou s'en va : ses trouvailles restent par terre. */
    void drop(Player p) {
        for (Passage passage : game.arena().passages().values()) {
            while (removeOne(p, Items.passageKeyId(passage))) {
                add(Kind.CLE_PASSAGE, beside(p), passage);
            }
        }
        for (Kind kind : Kind.values()) {
            while (kind.item != null && removeOne(p, kind.item)) {
                add(kind, beside(p));
            }
        }
    }

    private Location beside(Player p) {
        return p.getLocation().add((game.random().nextDouble() - 0.5) * 0.8, 0, (game.random().nextDouble() - 0.5) * 0.8);
    }

    public static boolean carried(GamePlayer gp, String item) {
        return carries(gp, item);
    }

    static boolean carries(GamePlayer gp, String item) {
        Player p = gp.player();
        if (p == null) {
            return false;
        }
        for (ItemStack stack : p.getInventory().getContents()) {
            if (stack != null && item.equals(Items.idOf(stack))) {
                return true;
            }
        }
        return false;
    }

    static boolean removeOne(Player p, String item) {
        for (ItemStack stack : p.getInventory().getContents()) {
            if (stack != null && item.equals(Items.idOf(stack))) {
                stack.setAmount(stack.getAmount() - 1);
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // La lettre compromettante
    // ------------------------------------------------------------------

    /** On choisit un invité : la lettre donne 3 rôles, et le sien est parmi eux. */
    void readLetter(GamePlayer gp) {
        threeRoles(gp, Items.LETTRE, "La lettre parle de…", "La lettre parle de", "lit la lettre compromettante sur");
    }

    /** Le Parrain se fait faire un exposé sur un invité : 3 rôles, dont le sien. */
    void readExpose(GamePlayer gp) {
        if (gp.role() == Role.PARRAIN) {
            threeRoles(gp, Items.EXPOSE, "Un exposé sur…", "Exposé sur", "(le Parrain) demande un exposé sur");
        }
    }

    private void threeRoles(GamePlayer gp, String item, String title, String intro, String logged) {
        Player p = gp.player();
        List<GamePlayer> others = new ArrayList<>(game.alive());
        others.remove(gp);
        if (others.stream().anyMatch(o -> !gp.known().contains(o.uuid()))) {
            others.removeIf(o -> gp.known().contains(o.uuid())); // ceux dont il connaît déjà le rôle
        }
        p.openInventory(new TargetMenu(title, others, target -> {
            p.closeInventory();
            if (!game.running() || !gp.isAlive() || !removeOne(p, item)) {
                return;
            }
            // Les faux papiers du Faussaire : le faux Parrain passe pour le Parrain, et le vrai pour l'autre.
            GamePlayer fake = game.fakeParrain() == null ? null : game.get(game.fakeParrain());
            boolean forged = fake != null && (target == fake || target.role() == Role.PARRAIN);
            Role shown = !forged ? target.role() : target == fake ? Role.PARRAIN : fake.role();
            Set<Role> roles = new LinkedHashSet<>();
            roles.add(shown);
            List<Role> decoys = new ArrayList<>();
            for (GamePlayer other : game.players()) {
                if (other.role() != gp.role()) {
                    decoys.add(other.role()); // des rôles vraiment en jeu : plus difficile à deviner
                }
            }
            Collections.shuffle(decoys, game.random());
            List<Role> spare = new ArrayList<>(List.of(Role.values()));
            Collections.shuffle(spare, game.random());
            decoys.addAll(spare);
            decoys.removeIf(r -> r == shown || (forged && r == Role.PARRAIN));
            decoys.removeIf(r -> r == gp.role());
            for (java.util.UUID id : gp.known()) {
                GamePlayer friend = game.get(id);
                if (friend != null) {
                    decoys.removeIf(r -> r == friend.role() && r != Role.MEMBRE && r != Role.COMPLICE); // il sait déjà qui c'est
                }
            }
            for (Role role : decoys) {
                if (roles.size() < 3) {
                    roles.add(role);
                }
            }
            List<String> names = new ArrayList<>();
            for (Role role : roles) {
                names.add(role.displayName());
            }
            Collections.shuffle(names, game.random());
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.8f);
            Msg.send(p, "<gold>" + intro + " " + target.name() + ".</gold> Son rôle est l'un de ces trois : <yellow>"
                    + String.join("</yellow>, <yellow>", names) + "</yellow>.");
            game.log().add(game.second(), gp.name() + " " + logged + " " + target.name() + " : " + String.join(", ", names) + ".");
        }).getInventory());
    }

    // ------------------------------------------------------------------
    // Les indices du Marchand
    // ------------------------------------------------------------------

    /** Où se trouve encore cette trouvaille, ou null si quelqu'un l'a. */
    public Location hidden(Kind kind) {
        for (Find f : finds) {
            if (f.kind() == kind) {
                return f.at();
            }
        }
        return null;
    }

    /** « dans le salon, côté nord » ou « dehors, à une vingtaine de pas au nord-est du bar ». */
    public String describe(Location at) {
        Passage passage = game.arena().passageAt(at);
        if (passage != null) {
            return "sous terre, dans un passage secret";
        }
        Room best = game.arena().roomAt(at);
        boolean inside = best != null;
        double bestDistance = Double.MAX_VALUE;
        for (Room room : Room.values()) {
            Cuboid c = game.arena().cuboid(room);
            if (!inside && c != null && at.getWorld().getName().equals(c.world())) {
                double d = c.floorCenter(at.getWorld()).distanceSquared(at);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = room;
                }
            }
        }
        if (best == null) {
            return "quelque part dans le domaine";
        }
        Location center = game.arena().cuboid(best).floorCenter(at.getWorld());
        double dx = at.getX() - center.getX();
        double dz = at.getZ() - center.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        String[] names = {"nord", "nord-est", "est", "sud-est", "sud", "sud-ouest", "ouest", "nord-ouest"};
        String side = names[Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45), 8)];
        String place = best == Room.VIGNOBLE ? "la cabane des vignes" : best.displayName();
        if (inside) {
            return "dans " + place + (distance < 2 ? ", au milieu" : ", côté " + side);
        }
        long ew = 5 * Math.round(Math.abs(dx) / 5);
        long ns = 5 * Math.round(Math.abs(dz) / 5);
        List<String> steps = new ArrayList<>();
        if (ns > 0) {
            steps.add(ns + " pas vers le " + (dz < 0 ? "nord" : "sud"));
        }
        if (ew > 0) {
            steps.add(ew + " pas vers l'" + (dx > 0 ? "est" : "ouest"));
        }
        return steps.isEmpty() ? "tout près de : " + place : "en partant de " + place + ", à environ " + String.join(" et ", steps);
    }

    // ------------------------------------------------------------------
    // La chasse au trésor
    // ------------------------------------------------------------------

    /** Un coup de pelle. */
    void dig(GamePlayer gp) {
        Player p = gp.player();
        if (digSpot == null) {
            Msg.send(p, "<gray>Le trésor a déjà été déterré.");
            return;
        }
        if (!carries(gp, Items.CARTE)) {
            Msg.send(p, "<gray>Creuser, oui, mais où ? Il te faut la carte au trésor.");
            return;
        }
        if (!game.arena().near(p.getLocation(), digSpot, 3)) {
            Msg.send(p, "<gray>Ce n'est pas ici. Tiens la carte en main et suis la flèche.");
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastDig < 500) {
            return;
        }
        lastDig = now;
        digs++;
        World w = digSpot.getWorld();
        w.spawnParticle(Particle.BLOCK, digSpot.clone().add(0, 0.2, 0), 25, 0.3, 0.1, 0.3, Material.COARSE_DIRT.createBlockData());
        w.playSound(digSpot, Sound.ITEM_SHOVEL_FLATTEN, 1f, 0.8f);
        int needed = Math.max(1, game.t("trouvailles.coups-de-pelle"));
        if (digs < needed) {
            p.sendActionBar(Msg.mm("<gold>Tu creuses… <white>" + digs + "/" + needed));
            return;
        }
        digSpot = null;
        removeOne(p, Items.CARTE);
        removeOne(p, Items.PELLE);
        Items.give(p, Items.create(Items.CLE_COFFRE));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        Msg.send(p, "<gold>Tu déterres une petite clé rouillée !</gold> <gray>" + usage(Kind.CLE));
        game.broadcast("<gold>Quelqu'un vient de déterrer la clé du coffre de la cave…");
        game.log().add(game.second(), gp.name() + " déterre la clé du coffre dans les vignes.");
    }

    /** Le coffre de la cave : médaillon, pistolet à silencieux ou fiole de résurrection, au hasard. */
    private void openChest(GamePlayer gp, Find f) {
        Player p = gp.player();
        if (!removeOne(p, Items.CLE_COFFRE)) {
            p.playSound(p.getLocation(), Sound.BLOCK_CHEST_LOCKED, 0.8f, 1f);
            Msg.send(p, "<gray>Le coffre est fermé. On dit que sa clé est enterrée quelque part dans les vignes.");
            return;
        }
        remove(f);
        p.getWorld().playSound(f.at(), Sound.BLOCK_CHEST_OPEN, 1f, 0.9f);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, f.at().clone().add(0, 0.8, 0), 20, 0.4, 0.4, 0.4, 0);
        String name = "un pistolet à silencieux";
        String effect = usage(Kind.SILENCIEUX);
        Items.give(p, Items.create(Items.SILENCIEUX));
        p.showTitle(Title.title(Msg.mm("<gold>Le trésor !"), Msg.mm("<yellow>" + Game.capitalize(name))));
        Msg.send(p, "<gold>Dans le coffre : " + name + ".</gold> <gray>" + effect);
        game.broadcast("<gold>Le vieux coffre de la cave a été ouvert…");
        game.log().add(game.second(), gp.name() + " ouvre le coffre de la cave et trouve " + name + ".");
    }

    // ------------------------------------------------------------------
    // Le registre : Police contre Traîtres
    // ------------------------------------------------------------------

    public int pagesNeeded() {
        return game.t("registre.pour-dechiffrer");
    }

    /** Camps qui cherchent à déchiffrer le registre. */
    public static boolean races(Camp camp) {
        return camp == Camp.POLICE || camp == Camp.TRAITRES;
    }

    public int pages(Camp camp) {
        return pages.getOrDefault(camp, 0);
    }

    /** Le camp qui a gagné la course aux pages, ou null. */
    public Camp registerWinner() {
        return registerWinner;
    }

    public boolean registerRead() {
        return registerRead;
    }

    public void registerRead(boolean v) {
        registerRead = v;
    }

    /** Ce joueur peut encore aller lire le registre (sans course aux pages : la Police, comme avant). */
    public boolean canReadRegister(GamePlayer gp) {
        return !registerRead && races(gp.camp()) && (registerWinner == gp.camp() || (pagesNeeded() <= 0 && gp.camp() == Camp.POLICE));
    }

    /** Le camp qui a percé le code sait aussi entrer dans la salle du registre. */
    boolean opensPassage(GamePlayer gp, Passage passage) {
        Location register = game.arena().point("registre");
        return registerWinner != null && canReadRegister(gp) && register != null
                && passage.region() != null && passage.region().contains(register);
    }

    /** Message à tous les membres vivants d'un camp. */
    void tellCamp(Camp camp, String text) {
        for (GamePlayer gp : game.byCamp(camp)) {
            if (gp.isAlive() && gp.player() != null) {
                Msg.send(gp.player(), text);
            }
        }
    }


    /** Le Faussaire corrompt une page du registre : elle reste cachée, mais ce qu'elle dit est faux. */
    private void corrupt(GamePlayer gp, Find f) {
        Player p = gp.player();
        if (corruptedPages.contains(f)) {
            Msg.send(p, "<gray>Tu as déjà corrompu cette page.");
            return;
        }
        corruptedPages.add(f);
        int needed = game.t("roles.faussaire.pages-corrompues");
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.5f);
        Msg.send(p, "<gold>Tu corromps cette page du registre</gold> <gray>(" + corruptedPages.size() + " corrompue"
                + (corruptedPages.size() > 1 ? "s" : "") + " en tout). Un camp qui en ramasse " + needed
                + " lira " + game.t("roles.faussaire.noms-si-corrompu") + " noms, sans aucun Traître.");
        game.log().add(game.second(), "Le Faussaire (" + gp.name() + ") corrompt une page du registre.");
    }

    /** Ce camp a ramassé assez de pages corrompues : le registre qu'il lira est brouillé. */
    public boolean corrupted(Camp camp) {
        int needed = game.t("roles.faussaire.pages-corrompues");
        return needed > 0 && corruptedTaken.getOrDefault(camp, 0) >= needed;
    }

    private void takePage(GamePlayer gp, Find f) {
        Player p = gp.player();
        if (!races(gp.camp())) {
            Msg.send(p, "<gray>Une page couverte de chiffres… Tu n'y comprends rien, mais quelqu'un doit la chercher.");
            return;
        }
        remove(f);
        gp.addClue();
        Camp mine = gp.camp();
        if (corruptedPages.remove(f)) {
            corruptedTaken.merge(mine, 1, Integer::sum);
        }
        int count = pages.merge(mine, 1, Integer::sum);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
        game.log().add(game.second(), gp.name() + " trouve une page du registre pour " + mine.displayName() + " (" + count + "/" + pagesNeeded() + ").");
        for (Camp camp : new Camp[]{Camp.POLICE, Camp.TRAITRES}) {
            tellCamp(camp, "<aqua>" + (camp == mine ? "Ton camp" : "L'autre camp") + " trouve une page du registre.</aqua> <gray>Police <white>"
                    + pages(Camp.POLICE) + "</white>, Traîtres <white>" + pages(Camp.TRAITRES) + "</white>, il en faut " + pagesNeeded() + ".");
        }
        if (count < pagesNeeded()) {
            return;
        }
        registerWinner = mine;
        for (Find other : new ArrayList<>(finds)) {
            if (other.kind() == Kind.PAGE) {
                remove(other);
            }
        }
        tellCamp(mine, "<aqua><b>Ton camp a percé le code du registre !</b></aqua> L'un de vous doit aller le lire, seul, dans la salle secrète : "
                + "<light_purple>le passage entre la bibliothèque et le bureau vous est ouvert.");
        tellCamp(mine == Camp.POLICE ? Camp.TRAITRES : Camp.POLICE,
                "<red>L'autre camp a percé le code du registre.</red> <gray>Vous n'en tirerez plus rien.");
        for (GamePlayer other : game.byCamp(mine)) {
            if (other.isAlive() && other.player() != null) {
                other.player().playSound(other.player().getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
            }
        }
        game.log().add(game.second(), Game.capitalize(mine.displayName()) + " : le code du registre est percé.");
    }

    // ------------------------------------------------------------------
    // La bouteille millésimée
    // ------------------------------------------------------------------

    /** Fin de la soirée : qui a rapporté la bouteille au toast ? */
    void scoreBottle() {
        for (GamePlayer gp : game.alive()) {
            if (carries(gp, Items.BOUTEILLE) && game.arena().roomAt(game.where(gp)) == game.toastRoom()) {
                gp.bottle(true);
                game.log().add(game.second(), "<b>" + gp.name() + "</b> rapporte la bouteille millésimée au toast.");
            }
        }
    }

    // ------------------------------------------------------------------
    // L'or change de main, dans le hall
    // ------------------------------------------------------------------

    private boolean canTrade(GamePlayer gp) {
        return gp.isAlive() && gp.player() != null && game.arena().roomAt(game.where(gp)) == Room.HALL;
    }

    /** Les deux invités sont dans le hall : ils peuvent s'échanger de l'or et des objets. */
    public boolean canTrade(GamePlayer gp, GamePlayer target) {
        return canTrade(gp) && canTrade(target);
    }

    /** Ce que ce joueur peut donner : ses objets qui ne sont pas liés à son rôle. */
    private List<ItemStack> giveableItems(GamePlayer gp) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : gp.player().getInventory().getContents()) {
            String id = Items.idOf(stack);
            if (Items.giveable(id) && !(gp.role() == Role.VEILLEUR && Items.LAMPE_TORCHE.equals(id))
                    && out.stream().noneMatch(o -> o.isSimilar(stack))) {
                out.add(stack.asOne());
            }
        }
        return out;
    }

    /** Clic droit, sans objet de rôle en main, sur un invité : lui donner de l'or ou un objet (seulement dans le hall). */
    public void openGoldMenu(GamePlayer gp, GamePlayer target) {
        Player p = gp.player();
        if (!target.isAlive()) {
            return;
        }
        if (!canTrade(gp, target)) {
            p.sendActionBar(Msg.mm("<gray>L'or et les objets ne s'échangent que dans le hall d'entrée."));
            return;
        }
        List<ItemStack> items = giveableItems(gp);
        int gold = game.merchant().enabled() ? gp.gold() : 0;
        if (gold <= 0 && items.isEmpty()) {
            p.sendActionBar(Msg.mm("<gray>Tu n'as rien à donner."));
            return;
        }
        p.openInventory(new GoldMenu(target, gold, items, amount -> {
            p.closeInventory();
            if (!game.running() || !canTrade(gp, target)) {
                Msg.send(p, "<red>L'or ne s'échange que dans le hall d'entrée.");
                return;
            }
            if (gp.gold() < amount) {
                Msg.send(p, "<red>Tu n'as pas assez d'or.");
                return;
            }
            gp.addGold(-amount);
            target.addGold(amount);
            Msg.send(p, "<gold>Tu donnes " + amount + " or à " + target.name() + "</gold> <gray>(il t'en reste " + gp.gold() + ").");
            Msg.send(target.player(), "<gold>" + gp.name() + " te donne " + amount + " or</gold> <gray>(" + target.gold() + " en poche).");
            p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.6f, 1.6f);
            target.player().playSound(target.player().getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
            game.log().add(game.second(), gp.name() + " donne " + amount + " or à " + target.name() + ".");
        }, item -> {
            p.closeInventory();
            giveItem(gp, target, item);
        }).getInventory());
    }

    private void giveItem(GamePlayer gp, GamePlayer target, ItemStack item) {
        Player p = gp.player();
        Player t = target.player();
        if (p == null || t == null || !game.running() || !canTrade(gp, target)) {
            if (p != null) {
                Msg.send(p, "<red>Les objets ne s'échangent que dans le hall d'entrée.");
            }
            return;
        }
        if (!p.getInventory().containsAtLeast(item, 1)) {
            return;
        }
        if (t.getInventory().firstEmpty() < 0) {
            Msg.send(p, "<red>" + target.name() + " a les poches pleines.");
            return;
        }
        p.getInventory().removeItem(item.clone());
        Items.give(t, item.clone());
        String id = Items.idOf(item);
        if (Items.MEDAILLON.equals(id)) {
            gp.medallion(false);
            target.medallion(true);
        } else if (Items.CLE_ANCIENNE.equals(id)) {
            gp.hasAncientKey(false);
            target.hasAncientKey(true);
        }
        String name = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
        Msg.send(p, "<gold>Tu donnes à " + target.name() + " :</gold> <white>" + name);
        Msg.send(t, "<gold>" + gp.name() + " te donne :</gold> <white>" + name);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.8f);
        t.playSound(t.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.1f);
        game.log().add(game.second(), gp.name() + " donne un objet à " + target.name() + " : " + name + ".");
    }
}
