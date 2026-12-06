package fr.lorens.mafiamc;

import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.command.MafiaCommand;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.listener.GameListener;
import fr.lorens.mafiamc.listener.ProtectionListener;
import fr.lorens.mafiamc.pack.ResourcePack;
import fr.lorens.mafiamc.util.Items;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class MafiaPlugin extends JavaPlugin {

    private Game game;
    private ResourcePack pack;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        fr.lorens.mafiamc.night.Lights.recover(this);
        Items.init(this);
        pack = new ResourcePack(this);
        pack.start();
        Arena arena = new Arena(this);
        arena.load();
        game = new Game(this, arena);

        MafiaCommand command = new MafiaCommand(this, game, arena);
        PluginCommand cmd = getCommand("mafia");
        if (cmd != null) {
            cmd.setExecutor(command);
            cmd.setTabCompleter(command);
        }
        getServer().getPluginManager().registerEvents(new GameListener(game), this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(game), this);

        if (!arena.missing().isEmpty()) {
            getLogger().warning("La villa n'est pas encore configurée. Utilise /mafia admin (voir README).");
        }
    }

    public ResourcePack resourcePack() {
        return pack;
    }

    @Override
    public void onDisable() {
        if (game != null) {
            game.stop();
        }
        if (pack != null) {
            pack.stop();
        }
    }
}
