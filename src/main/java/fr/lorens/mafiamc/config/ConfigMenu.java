package fr.lorens.mafiamc.config;

import fr.lorens.mafiamc.MafiaPlugin;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.game.RoleAssigner;
import fr.lorens.mafiamc.model.Camp;
import fr.lorens.mafiamc.model.Role;
import fr.lorens.mafiamc.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * /mafia config : un menu coffre pour régler la partie et les rôles,
 * à la manière des plugins de Loup-Garou UHC. Chaque clic est enregistré dans config.yml.
 */
public class ConfigMenu implements InventoryHolder {

    /** Fin de la 3e ligne : les rôles prennent les cases d'avant. */
    private static final int MODE_SLOT = 26;
    private static final int INFO_SLOT = 45;
    private static final int START_SLOT = 49;
    private static final int CLOSE_SLOT = 53;
    private static final int MERCHANT_SLOT = 52;

    private record Setting(String path, Material icon, String label, String unit, boolean bool, int step, int min, int max) {
    }

    private static final Map<Integer, Setting> SETTINGS = new LinkedHashMap<>();

    static {
        SETTINGS.put(27, new Setting("joueurs.minimum", Material.ARMOR_STAND, "Joueurs minimum", "", false, 1, 2, 20));
        SETTINGS.put(28, new Setting("deroule.rassemblement", Material.BELL, "Temps pour rejoindre un event", " s", false, 5, 15, 180));
        SETTINGS.put(29, new Setting("missions.intervalle", Material.CLOCK, "Une mission solo toutes les", " s", false, 15, 30, 600));
        SETTINGS.put(30, new Setting("missions.duree", Material.HOPPER, "Temps pour faire une mission", " s", false, 15, 30, 300));
        SETTINGS.put(31, new Setting("sanctions.expulsion-a", Material.IRON_BARS, "Expulsion au n-ième raté (0 = jamais)", "", false, 1, 0, 10));
        SETTINGS.put(32, new Setting("sanctions.brillance", Material.GLOWSTONE_DUST, "Brillance après un raté", " s", false, 5, 0, 120));
        SETTINGS.put(33, new Setting("nuit.lampes-torches", Material.LANTERN, "Lampes torches cachées", "", false, 1, 0, 20));
        SETTINGS.put(34, new Setting("roles.neveu.coupure", Material.REDSTONE_TORCH, "Durée de la coupure de courant", " s", false, 5, 5, 60));
        SETTINGS.put(35, new Setting("missions.temps-sur-place", Material.FEATHER, "Temps à rester sur place (mission)", " s", false, 1, 1, 15));
        SETTINGS.put(36, new Setting("nuit.active", Material.ENDER_EYE, "Partie de nuit", "", true, 0, 0, 0));
        SETTINGS.put(37, new Setting("regles.mafia-doit-tuer-tous-les-traitres", Material.SKELETON_SKULL, "La Mafia doit tuer tous les Traîtres", "", true, 0, 0, 0));
        SETTINGS.put(38, new Setting("regles.police-perd-si-mauvaise-arrestation", Material.CHAIN, "Mauvaise arrestation = Police perd", "", true, 0, 0, 0));
        SETTINGS.put(39, new Setting("regles.annoncer-les-morts", Material.PAPER, "Annoncer les morts", "", true, 0, 0, 0));
        SETTINGS.put(40, new Setting("sanctions.annoncer-absents", Material.OAK_SIGN, "Annoncer les absents aux events", "", true, 0, 0, 0));
        SETTINGS.put(41, new Setting("regles.cambrioleur-doit-etre-au-hall", Material.CHEST, "Le Cambrioleur doit être au hall", "", true, 0, 0, 0));
        SETTINGS.put(42, new Setting("guidage.faisceau", Material.BEACON, "Faisceau au-dessus des missions", "", true, 0, 0, 0));
        SETTINGS.put(43, new Setting("regles.fantomes-spectateurs", Material.PHANTOM_MEMBRANE, "Les morts deviennent fantômes", "", true, 0, 0, 0));
        SETTINGS.put(46, new Setting("ambiance.sons", Material.JUKEBOX, "Musiques et bruits d'ambiance", "", true, 0, 0, 0));
        SETTINGS.put(47, new Setting("ambiance.orage", Material.LIGHTNING_ROD, "Orage au dessert", "", true, 0, 0, 0));
        SETTINGS.put(48, new Setting("ambiance.particules", Material.FIREWORK_STAR, "Particules d'ambiance", "", true, 0, 0, 0));
        SETTINGS.put(50, new Setting("trouvailles.pieces-or", Material.GOLD_NUGGET, "Pièces d'or cachées", "", false, 1, 0, 30));
        SETTINGS.put(51, new Setting("registre.pour-dechiffrer", Material.MAP, "Pages pour déchiffrer le registre", "", false, 1, 1, 10));
    }

    private static final Map<Role, Material> ICONS = new EnumMap<>(Role.class);

    static {
        ICONS.put(Role.PARRAIN, Material.GOLDEN_HELMET);
        ICONS.put(Role.FEMME, Material.GLASS_BOTTLE);
        ICONS.put(Role.CONSIGLIERE, Material.WRITABLE_BOOK);
        ICONS.put(Role.GARDE, Material.STRING);
        ICONS.put(Role.CUISINIER, Material.BOWL);
        ICONS.put(Role.SOLDAT, Material.TRIPWIRE_HOOK);
        ICONS.put(Role.MEDECIN, Material.GHAST_TEAR);
        ICONS.put(Role.FAUSSAIRE, Material.MOJANG_BANNER_PATTERN);
        ICONS.put(Role.PORTIER, Material.OAK_DOOR);
        ICONS.put(Role.VEILLEUR, Material.COMPASS);
        ICONS.put(Role.MEMBRE, Material.IRON_HELMET);
        ICONS.put(Role.COMPTABLE, Material.PAPER);
        ICONS.put(Role.NEVEU, Material.IRON_NUGGET);
        ICONS.put(Role.CHAUFFEUR, Material.REDSTONE);
        ICONS.put(Role.JARDINIER, Material.SHEARS);
        ICONS.put(Role.COMPLICE, Material.LEATHER);
        ICONS.put(Role.AGENT, Material.GOLD_NUGGET);
        ICONS.put(Role.INSPECTEUR, Material.BOOK);
        ICONS.put(Role.CAMBRIOLEUR, Material.FLINT);
        ICONS.put(Role.PAPARAZZI, Material.SPYGLASS);
        ICONS.put(Role.AMANT, Material.POPPY);
        ICONS.put(Role.USURPATEUR, Material.NAME_TAG);
        ICONS.put(Role.TAUPE, Material.ECHO_SHARD);
        ICONS.put(Role.PICKPOCKET, Material.RABBIT_HIDE);
        ICONS.put(Role.LEGISTE, Material.BRUSH);
        ICONS.put(Role.BRIGADIER, Material.CHAIN);
    }

    private final MafiaPlugin plugin;
    private final Game game;
    private final Inventory inventory;

    public ConfigMenu(MafiaPlugin plugin, Game game) {
        this.plugin = plugin;
        this.game = game;
        this.inventory = Bukkit.createInventory(this, 54, Msg.mm("<dark_gray>Réglages de la soirée"));
        render();
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    // ------------------------------------------------------------------
    // Affichage
    // ------------------------------------------------------------------

    private void render() {
        inventory.clear();
        boolean manual = RoleAssigner.manual(cfg());
        Role[] roles = Role.values();
        for (int i = 0; i < roles.length && i < MODE_SLOT; i++) {
            inventory.setItem(i, roleItem(roles[i], manual));
        }
        inventory.setItem(MODE_SLOT, item(manual ? Material.REPEATER : Material.COMPARATOR,
                "<yellow>Composition : <white>" + (manual ? "manuelle" : "automatique"),
                manual ? "<gray>Tu choisis le nombre exact de chaque rôle."
                        : "<gray>Les rôles sont répartis selon le nombre de joueurs.",
                "<gray>Les rôles désactivés sont sautés.",
                "",
                "<yellow>Clic : changer de mode"));
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = roles.length; i < MODE_SLOT; i++) {
            inventory.setItem(i, pane);
        }
        for (Map.Entry<Integer, Setting> e : SETTINGS.entrySet()) {
            inventory.setItem(e.getKey(), settingItem(e.getValue()));
        }
        for (int i = 44; i < 54; i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, pane);
            }
        }
        inventory.setItem(INFO_SLOT, compositionItem());
        inventory.setItem(START_SLOT, game.state() == Game.State.LOBBY
                ? item(Material.EMERALD_BLOCK, "<green><b>Lancer la soirée", "<gray>Avec les joueurs inscrits (/mafia join).")
                : item(Material.REDSTONE_BLOCK, "<red>Une partie est en cours", "<gray>Les réglages s'appliqueront à la prochaine."));
        inventory.setItem(CLOSE_SLOT, item(Material.BARRIER, "<red>Fermer"));
        inventory.setItem(MERCHANT_SLOT, item(Material.EMERALD, "<gold>Le Marchand et l'or",
                cfg().getBoolean("marchand.actif", true) ? "<green>✔ Activé" : "<red>✘ Désactivé",
                "<gray>Or gagné, prix et limites de la boutique.", "", "<yellow>Clic : ouvrir"));
    }

    private ItemStack roleItem(Role role, boolean manual) {
        String c = role.camp().colorTag();
        List<String> lore = new ArrayList<>();
        lore.add("<gray>Camp : <" + c + ">" + role.camp().displayName());
        lore.addAll(wrap(role.description(), 38));
        lore.add("");
        if (manual) {
            int n = role == Role.PARRAIN ? 1 : RoleAssigner.manualCount(cfg(), role);
            lore.add("<white>Nombre : <yellow>" + n);
            lore.add(role == Role.PARRAIN ? "<gray>Toujours exactement 1." : "<yellow>Clic gauche : +1 <gray>• <yellow>clic droit : -1");
            ItemStack stack = item(ICONS.getOrDefault(role, Material.PAPER), "<" + c + ">" + Game.capitalize(role.displayName()), lore.toArray(new String[0]));
            stack.setAmount(Math.max(1, Math.min(stack.getMaxStackSize(), n)));
            if (n == 0) {
                stack = gray(stack);
            }
            return stack;
        }
        boolean on = RoleAssigner.enabled(cfg(), role);
        lore.add(on ? "<green>✔ Activé" : "<red>✘ Désactivé");
        lore.add(role == Role.PARRAIN ? "<gray>Obligatoire." : "<yellow>Clic : activer / désactiver");
        ItemStack stack = item(ICONS.getOrDefault(role, Material.PAPER), "<" + c + ">" + Game.capitalize(role.displayName()), lore.toArray(new String[0]));
        return on ? stack : gray(stack);
    }

    private ItemStack settingItem(Setting s) {
        if (s.bool()) {
            boolean on = cfg().getBoolean(s.path());
            ItemStack stack = item(s.icon(), "<yellow>" + s.label(), on ? "<green>✔ Oui" : "<red>✘ Non", "", "<yellow>Clic : changer");
            return on ? stack : gray(stack);
        }
        int value = cfg().getInt(s.path());
        return item(s.icon(), "<yellow>" + s.label(), "<white>Valeur : <gold>" + value + s.unit(), "",
                "<yellow>Clic gauche : +" + s.step() + " <gray>• <yellow>clic droit : -" + s.step(),
                "<gray>Avec Maj : par " + (s.step() * 5));
    }

    private ItemStack compositionItem() {
        int players = game.lobby().size() > 0 ? game.lobby().size() : 12;
        List<Role> roles = RoleAssigner.composition(players, cfg());
        Map<Camp, List<String>> byCamp = new EnumMap<>(Camp.class);
        for (Role r : roles) {
            byCamp.computeIfAbsent(r.camp(), k -> new ArrayList<>()).add(r.displayName());
        }
        List<String> lore = new ArrayList<>();
        lore.add("<gray>Pour <white>" + players + "</white> joueurs" + (game.lobby().isEmpty() ? " (exemple)" : " inscrits") + " :");
        for (Map.Entry<Camp, List<String>> e : byCamp.entrySet()) {
            String c = e.getKey().colorTag();
            lore.add("<" + c + ">" + Game.capitalize(e.getKey().displayName()) + " (" + e.getValue().size() + ")");
            for (String line : wrap(String.join(", ", e.getValue()), 40)) {
                lore.add(" " + line);
            }
        }
        if (roles.size() != players) {
            lore.add("");
            lore.add("<red>⚠ " + roles.size() + " rôles pour " + players + " joueurs !");
        }
        return item(Material.KNOWLEDGE_BOOK, "<gold>Composition de la table", lore.toArray(new String[0]));
    }

    // ------------------------------------------------------------------
    // Clics
    // ------------------------------------------------------------------

    public void click(Player who, int slot, ClickType type) {
        Role[] roles = Role.values();
        boolean right = type.isRightClick();
        int factor = type.isShiftClick() ? 5 : 1;
        if (slot >= 0 && slot < roles.length && slot < MODE_SLOT) {
            Role role = roles[slot];
            if (role == Role.PARRAIN) {
                return;
            }
            String key = RoleAssigner.key(role);
            if (RoleAssigner.manual(cfg())) {
                int n = RoleAssigner.manualCount(cfg(), role) + (right ? -factor : factor);
                cfg().set("composition.manuel." + key, Math.max(0, Math.min(20, n)));
            } else {
                cfg().set("composition.actifs." + key, !RoleAssigner.enabled(cfg(), role));
            }
        } else if (slot == MODE_SLOT) {
            cfg().set("composition.mode", RoleAssigner.manual(cfg()) ? "auto" : "manuel");
        } else if (SETTINGS.containsKey(slot)) {
            Setting s = SETTINGS.get(slot);
            if (s.bool()) {
                cfg().set(s.path(), !cfg().getBoolean(s.path()));
            } else {
                int v = cfg().getInt(s.path()) + (right ? -1 : 1) * s.step() * factor;
                cfg().set(s.path(), Math.max(s.min(), Math.min(s.max(), v)));
            }
        } else if (slot == START_SLOT) {
            if (game.state() == Game.State.LOBBY) {
                who.closeInventory();
                String error = game.start(false);
                Msg.send(who, error == null ? "<green>La soirée commence !" : "<red>" + error);
            }
            return;
        } else if (slot == CLOSE_SLOT) {
            who.closeInventory();
            return;
        } else if (slot == MERCHANT_SLOT) {
            who.openInventory(new MerchantConfigMenu(plugin, game).getInventory());
            return;
        } else {
            return;
        }
        plugin.saveConfig();
        who.playSound(who.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
        render();
    }

    // ------------------------------------------------------------------
    // Outils
    // ------------------------------------------------------------------

    private static ItemStack item(Material material, String name, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Msg.mm(name).decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(Msg.mm(l).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    /** Version « éteinte » d'un bouton : même nom et même texte, sur une vitre grise. */
    private static ItemStack gray(ItemStack stack) {
        ItemStack out = new ItemStack(Material.GRAY_DYE, stack.getAmount());
        out.setItemMeta(stack.getItemMeta());
        return out;
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() + word.length() + 1 > width && !line.isEmpty()) {
                lines.add("<gray>" + line);
                line.setLength(0);
            }
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(word);
        }
        if (!line.isEmpty()) {
            lines.add("<gray>" + line);
        }
        return lines;
    }
}
