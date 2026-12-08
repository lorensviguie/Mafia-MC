package fr.lorens.mafiamc.command;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.arena.Passage;
import fr.lorens.mafiamc.config.ConfigMenu;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.game.RoleSheet;
import fr.lorens.mafiamc.model.GamePlayer;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.model.Room;
import fr.lorens.mafiamc.util.Msg;
import fr.lorens.mafiamc.villa.LobbyBuilder;
import fr.lorens.mafiamc.villa.VillaBuilder;
import fr.lorens.mafiamc.villa.VillaDecor;
import fr.lorens.mafiamc.pack.Glyphs;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class MafiaCommand implements TabExecutor {

    private final MafiaPlugin plugin;
    private final Game game;
    private final Arena arena;
    private final Map<UUID, Location> pos1 = new HashMap<>();
    private final Map<UUID, Location> pos2 = new HashMap<>();
    private final VillaBuilder villa;

    public MafiaCommand(MafiaPlugin plugin, Game game, Arena arena) {
        this.plugin = plugin;
        this.game = game;
        this.arena = arena;
        this.villa = new VillaBuilder(plugin, arena);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                if (sender instanceof Player p) {
                    game.join(p);
                }
            }
            case "leave" -> {
                if (sender instanceof Player p) {
                    game.leave(p);
                }
            }
            case "role" -> {
                GamePlayer gp = sender instanceof Player p ? game.get(p) : null;
                if (gp == null || !game.running()) {
                    Msg.send(sender, "<red>Tu n'es pas dans une partie.");
                } else {
                    game.revealRole(gp);
                    if (plugin.getConfig().getBoolean("fiche-role.active")) {
                        RoleSheet.open(game, gp);
                    }
                }
            }
            case "indic" -> indic(sender, args);
            case "classement", "top" -> plugin.stats().show(sender);
            case "start" -> {
                if (!admin(sender)) {
                    return true;
                }
                boolean force = args.length > 1 && args[1].equalsIgnoreCase("force");
                plugin.lobbyRoom().requestStart(sender, force);
            }
            case "stop" -> {
                if (admin(sender)) {
                    game.stop();
                    Msg.send(sender, "Partie arrêtée.");
                }
            }
            case "config" -> {
                if (admin(sender) && sender instanceof Player p) {
                    p.openInventory(new ConfigMenu(plugin, game).getInventory());
                }
            }
            case "admin" -> {
                if (admin(sender)) {
                    admin(sender, Arrays.copyOfRange(args, 1, args.length));
                }
            }
            default -> help(sender);
        }
        return true;
    }

    private boolean admin(CommandSender sender) {
        if (!sender.hasPermission("mafia.admin")) {
            Msg.send(sender, "<red>Tu n'as pas la permission.");
            return false;
        }
        return true;
    }

    private void help(CommandSender s) {
        Msg.raw(s, "<gold><b>Le Repas de la Mafia</b>");
        Msg.raw(s, "<yellow>/mafia join</yellow> <gray>| <yellow>leave</yellow> : rejoindre ou quitter la table");
        Msg.raw(s, "<yellow>/mafia role</yellow> <gray>: rouvrir ta fiche de rôle");
        Msg.raw(s, "<yellow>/mafia classement</yellow> <gray>: points et titres gagnés entre les soirées");
        Msg.raw(s, "<yellow>/mafia indic <joueur></yellow> <gray>: (Inspecteur) envoyer tes soupçons à l'Agent");
        if (s.hasPermission("mafia.admin")) {
            Msg.raw(s, "<yellow>/mafia start [force]</yellow> <gray>: compte à rebours puis lancement | <yellow>stop</yellow>");
            Msg.raw(s, "<yellow>/mafia admin villa</yellow> <gray>: construit la villa toute prête depuis ta position");
            Msg.raw(s, "<yellow>/mafia admin villa reconstruire</yellow> <gray>: reconstruit la villa à sa place actuelle");
            Msg.raw(s, "<yellow>/mafia admin villa reparer</yellow> <gray>: refait seulement les escaliers retouchés, sans reconstruire");
            Msg.raw(s, "<yellow>/mafia admin lobby [ici]</yellow> <gray>: construit la salle d'attente à l'écart du domaine (ou à ta position)");
            Msg.raw(s, "<yellow>/mafia admin decor [retirer]</yellow> <gray>: pose (ou retire) les objets 3D sur les tables");
            Msg.raw(s, "<yellow>/mafia admin cadavre [retirer]</yellow> <gray>: pose un cadavre de test à tes pieds");
            Msg.raw(s, "<yellow>/mafia admin pack</yellow> <gray>: te renvoie le resource pack");
            Msg.raw(s, "<yellow>/mafia admin pos1|pos2</yellow> <gray>: sélection à ta position");
            Msg.raw(s, "<yellow>/mafia admin piece <nom></yellow> <gray>: enregistre la sélection comme pièce");
            Msg.raw(s, "<yellow>/mafia admin point <nom></yellow> <gray>: enregistre ta position comme point");
            Msg.raw(s, "<yellow>/mafia admin passage <id> <zone|porte-a|porte-b|dedans-a|dedans-b></yellow>");
            Msg.raw(s, "<yellow>/mafia config</yellow> <gray>: menu pour régler la partie et les rôles");
            Msg.raw(s, "<yellow>/mafia admin lampe</yellow> <gray>| <yellow>lampes-effacer</yellow> <gray>: cachettes des lampes torches");
            Msg.raw(s, "<yellow>/mafia admin check</yellow> <gray>| <yellow>reload</yellow>");
        }
    }

    private void indic(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p) || !game.running()) {
            return;
        }
        GamePlayer gp = game.get(p);
        if (gp == null || !gp.isAlive() || gp.role() != Role.INSPECTEUR) {
            Msg.send(p, "<red>Seul l'Inspecteur peut faire ça.");
            return;
        }
        GamePlayer agent = game.byRole(Role.AGENT);
        if (agent == null || !gp.known().contains(agent.uuid())) {
            Msg.send(p, "<red>Tu ne sais pas encore qui est l'Agent infiltré.");
            return;
        }
        if (args.length < 2) {
            Msg.send(p, "<red>Usage : /mafia indic <joueur>");
            return;
        }
        if (!agent.isAlive() || agent.player() == null) {
            Msg.send(p, "<red>L'Agent infiltré ne peut plus te répondre.");
            return;
        }
        String suspect = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Msg.send(agent.player(), "<blue>Message du commissariat :</blue> l'Inspecteur soupçonne <yellow>" + suspect + "</yellow>.");
        Msg.send(p, "<green>Message transmis à l'Agent infiltré.");
        game.log().add(game.second(), "L'Inspecteur passe ses soupçons à l'Agent : " + suspect + ".");
    }

    private void admin(CommandSender sender, String[] args) {
        if (args.length == 0) {
            help(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("check")) {
            List<String> missing = arena.missing();
            Msg.send(sender, missing.isEmpty() ? "<green>La villa est prête." : "<red>Il manque : " + String.join(", ", missing));
            return;
        }
        if (sub.equals("reload")) {
            plugin.reloadConfig();
            arena.load();
            Msg.send(sender, "<green>Configuration rechargée.");
            return;
        }
        if (sub.equals("villa") && args.length > 1 && args[1].equalsIgnoreCase("reparer")) {
            Msg.send(sender, game.state() != Game.State.LOBBY ? "<red>Impossible pendant une partie." : villa.repair());
            return;
        }
        if (!(sender instanceof Player p)) {
            Msg.send(sender, "<red>Commande à faire en jeu.");
            return;
        }
        Location here = p.getLocation();
        switch (sub) {
            case "lampe" -> {
                arena.addLampSpot(here.toBlockLocation());
                Msg.send(p, "<green>Cachette de lampe torche ajoutée (" + arena.lampSpots().size() + " en tout).");
            }
            case "lampes-effacer" -> {
                arena.clearLampSpots();
                Msg.send(p, "Cachettes de lampes torches effacées.");
            }
            case "pos1" -> {
                pos1.put(p.getUniqueId(), here.toBlockLocation());
                Msg.send(p, "Position 1 : " + here.getBlockX() + " " + here.getBlockY() + " " + here.getBlockZ());
            }
            case "pos2" -> {
                pos2.put(p.getUniqueId(), here.toBlockLocation());
                Msg.send(p, "Position 2 : " + here.getBlockX() + " " + here.getBlockY() + " " + here.getBlockZ());
            }
            case "piece" -> {
                Room room = args.length > 1 ? Room.fromKey(args[1]) : null;
                if (room == null) {
                    Msg.send(p, "<red>Pièces : " + String.join(", ", roomKeys()));
                    return;
                }
                Location a = pos1.get(p.getUniqueId());
                Location b = pos2.get(p.getUniqueId());
                if (a == null || b == null) {
                    Msg.send(p, "<red>Fais d'abord /mafia admin pos1 et pos2.");
                    return;
                }
                arena.setRoom(room, a, b);
                Msg.send(p, "<green>Pièce " + room.key() + " enregistrée.");
            }
            case "point" -> {
                if (args.length < 2 || !(Arrays.asList(Arena.POINTS).contains(args[1])
                        || Arrays.asList(Arena.OPTIONAL_POINTS).contains(args[1]))) {
                    Msg.send(p, "<red>Points : " + String.join(", ", Arena.POINTS) + ", " + String.join(", ", Arena.OPTIONAL_POINTS));
                    return;
                }
                arena.setPoint(args[1], here);
                Msg.send(p, "<green>Point " + args[1] + " enregistré.");
            }
            case "passage" -> {
                if (args.length < 3 || !arena.passages().containsKey(args[1]) || !Arrays.asList(Passage.PARTS).contains(args[2])) {
                    Msg.send(p, "<red>Usage : /mafia admin passage <" + String.join("|", Arena.PASSAGES) + "> <" + String.join("|", Passage.PARTS) + ">");
                    return;
                }
                if (args[2].equals("zone")) {
                    Location a = pos1.get(p.getUniqueId());
                    Location b = pos2.get(p.getUniqueId());
                    if (a == null || b == null) {
                        Msg.send(p, "<red>Fais d'abord /mafia admin pos1 et pos2.");
                        return;
                    }
                    arena.setPassageRegion(args[1], a, b);
                } else {
                    arena.setPassagePoint(args[1], args[2], here);
                }
                Msg.send(p, "<green>Passage " + args[1] + " : " + args[2] + " enregistré.");
            }
            case "villa" -> {
                if (game.state() != Game.State.LOBBY) {
                    Msg.send(p, "<red>Impossible pendant une partie.");
                    return;
                }
                boolean rebuild = args.length > 1 && args[1].equalsIgnoreCase("reconstruire");
                Location origin = rebuild ? villa.originFromArena() : VillaBuilder.originFor(here);
                if (origin == null) {
                    Msg.send(p, "<red>Aucune villa enregistrée dans arena.yml : place-toi au coin nord-ouest et fais /mafia admin villa.");
                    return;
                }
                boolean confirmed = args[args.length - 1].equalsIgnoreCase("confirmer");
                if (!confirmed) {
                    Msg.send(p, (rebuild ? "La villa sera reconstruite à sa place actuelle. " : "Tu es au coin nord-ouest du domaine. ")
                            + VillaBuilder.describe(origin));
                    String error = VillaBuilder.check(origin);
                    if (error != null) {
                        Msg.send(p, "<red>" + error);
                    } else {
                        Msg.send(p, "Tape <yellow>/mafia admin villa " + (rebuild ? "reconstruire " : "")
                                + "confirmer</yellow> pour construire (arena.yml sera remplacé, la salle d'attente est gardée).");
                    }
                    return;
                }
                villa.build(p, origin);
            }
            case "lobby" -> {
                if (game.state() != Game.State.LOBBY) {
                    Msg.send(p, "<red>Impossible pendant une partie.");
                    return;
                }
                // Par défaut, la salle se place toute seule à l'écart du domaine (à l'ouest, en hauteur).
                // "ici" : à la position du joueur, mais jamais sur la villa.
                boolean atPlayer = args.length > 1 && args[1].equalsIgnoreCase("ici");
                Location villaOrigin = villa.originFromArena();
                Location origin = atPlayer || villaOrigin == null
                        ? VillaBuilder.originFor(here) : LobbyBuilder.besideVilla(villaOrigin);
                boolean confirmed = args[args.length - 1].equalsIgnoreCase("confirmer");
                String error = LobbyBuilder.check(origin);
                if (error == null && villaOrigin != null && LobbyBuilder.overlapsVilla(origin, villaOrigin)) {
                    error = "Ici, la salle d'attente empiéterait sur le domaine de la villa. Fais /mafia admin lobby "
                            + "(sans « ici ») pour la placer automatiquement à l'écart.";
                }
                if (!confirmed || error != null) {
                    if (atPlayer || villaOrigin == null) {
                        Msg.send(p, "Tu es au coin nord-ouest de la salle d'attente. " + LobbyBuilder.describe(origin));
                    } else {
                        Msg.send(p, "La salle d'attente sera posée à l'écart du domaine, à l'ouest et en hauteur. "
                                + LobbyBuilder.describe(origin));
                    }
                    if (error != null) {
                        Msg.send(p, "<red>" + error);
                    } else {
                        Msg.send(p, "Tape <yellow>/mafia admin lobby " + (atPlayer ? "ici " : "") + "confirmer</yellow> pour la construire.");
                    }
                    return;
                }
                LobbyBuilder.build(plugin, arena, p, origin,
                        plugin.getConfig().getInt("joueurs.police-a-partir-de"),
                        plugin.getConfig().getInt("joueurs.neutre-a-partir-de"));
            }
            case "decor" -> {
                if (!Glyphs.enabled()) {
                    Msg.send(p, "<red>Le resource pack n'est pas actif (voir resource-pack dans config.yml).");
                    return;
                }
                Location origin = villa.originFromArena();
                if (origin == null) {
                    Msg.send(p, "<red>Aucune villa enregistrée dans arena.yml : construis-la d'abord avec /mafia admin villa.");
                    return;
                }
                boolean remove = args.length > 1 && args[1].equalsIgnoreCase("retirer");
                if (remove) {
                    VillaDecor.remove(origin.getWorld(), origin.getBlockX(), origin.getBlockY(), origin.getBlockZ());
                    Msg.send(p, "<green>Décor retiré.");
                } else {
                    int n = VillaDecor.place(origin.getWorld(), origin.getBlockX(), origin.getBlockY(), origin.getBlockZ());
                    Msg.send(p, "<green>" + n + " objets de décor posés sur les tables de la villa.");
                }
            }
            case "cadavre" -> {
                if (!Glyphs.enabled()) {
                    Msg.send(p, "<red>Le resource pack n'est pas actif (voir resource-pack dans config.yml).");
                    return;
                }
                if (args.length > 1 && args[1].equalsIgnoreCase("retirer")) {
                    game.corpses().clear();
                    Msg.send(p, "<green>Cadavres retirés.");
                    return;
                }
                game.corpses().spawn(here, p.getUniqueId(), "<dark_red>" + Glyphs.skull() + " " + p.getName(), true);
                Msg.send(p, "<green>Cadavre de test posé à tes pieds.</green> <gray>/mafia admin cadavre retirer pour l'enlever.");
            }
            case "pack" -> {
                plugin.resourcePack().send(p);
                Msg.send(p, "<green>Resource pack renvoyé.");
            }
            default -> help(p);
        }
    }

    private List<String> roomKeys() {
        List<String> keys = new ArrayList<>();
        for (Room r : Room.values()) {
            keys.add(r.key());
        }
        return keys;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        List<String> options = new ArrayList<>();
        boolean admin = sender.hasPermission("mafia.admin");
        if (args.length == 1) {
            options.addAll(List.of("join", "leave", "role", "indic", "classement"));
            if (admin) {
                options.addAll(List.of("start", "stop", "config", "admin"));
            }
        } else if (args[0].equalsIgnoreCase("start") && args.length == 2) {
            options.add("force");
        } else if (args[0].equalsIgnoreCase("indic") && args.length == 2) {
            for (GamePlayer gp : game.alive()) {
                options.add(gp.name());
            }
        } else if (args[0].equalsIgnoreCase("admin") && admin) {
            if (args.length == 2) {
                options.addAll(List.of("villa", "lobby", "decor", "cadavre", "pack", "lampe", "lampes-effacer", "pos1", "pos2", "piece", "point", "passage", "check", "reload"));
            } else if (args.length == 3) {
                switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "piece" -> options.addAll(roomKeys());
                    case "point" -> {
                        options.addAll(List.of(Arena.POINTS));
                        options.addAll(List.of(Arena.OPTIONAL_POINTS));
                    }
                    case "passage" -> options.addAll(List.of(Arena.PASSAGES));
                    case "villa" -> options.addAll(List.of("confirmer", "reconstruire", "reparer"));
                    case "lobby" -> options.addAll(List.of("confirmer", "ici"));
                    case "decor", "cadavre" -> options.add("retirer");
                    default -> {
                    }
                }
            } else if (args.length == 4 && args[1].equalsIgnoreCase("passage")) {
                options.addAll(List.of(Passage.PARTS));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return options;
    }
}
