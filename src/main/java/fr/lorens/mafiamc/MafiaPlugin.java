package fr.lorens.mafiamc;

import fr.lorens.mafiamc.arena.Arena;
import fr.lorens.mafiamc.command.MafiaCommand;
import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.listener.GameListener;
import fr.lorens.mafiamc.listener.ProtectionListener;
import fr.lorens.mafiamc.lobby.Lobby;
import fr.lorens.mafiamc.lobby.LobbyListener;
import fr.lorens.mafiamc.pack.ResourcePack;
import fr.lorens.mafiamc.util.Items;
import fr.lorens.mafiamc.voice.Voice;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class MafiaPlugin extends JavaPlugin {

    private Game game;
    private ResourcePack pack;
    private Lobby lobby;
    private fr.lorens.mafiamc.stats.Stats stats;
    private Voice voice;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        fr.lorens.mafiamc.night.Lights.recover(this);
        Items.init(this);
        stats = new fr.lorens.mafiamc.stats.Stats(this);
        pack = new ResourcePack(this);
        pack.start();
        Arena arena = new Arena(this);
        arena.load();
        game = new Game(this, arena);
        lobby = new Lobby(this, game);

        MafiaCommand command = new MafiaCommand(this, game, arena);
        PluginCommand cmd = getCommand("mafia");
        if (cmd != null) {
            cmd.setExecutor(command);
            cmd.setTabCompleter(command);
        }
        getServer().getPluginManager().registerEvents(new GameListener(game), this);
        getServer().getPluginManager().registerEvents(new ProtectionListener(game, lobby), this);
        getServer().getPluginManager().registerEvents(new LobbyListener(lobby), this);
        lobby.start();
        voice = new Voice(this, game);
        voice.start();

        if (!arena.missing().isEmpty()) {
            getLogger().warning("La villa n'est pas encore configurée. Utilise /mafia admin (voir README).");
        }
    }

    /** La salle d'attente (null pendant le démarrage du plugin). */
    public Lobby lobbyRoom() {
        return lobby;
    }

    /** Classement et titres entre les parties (stats.yml). */
    public fr.lorens.mafiamc.stats.Stats stats() {
        return stats;
    }

    /** Le chat vocal de proximité (Simple Voice Chat), null pendant le démarrage du plugin. */
    public Voice voice() {
        return voice;
    }

    public ResourcePack resourcePack() {
        return pack;
    }

    @Override
    public void onDisable() {
        if (voice != null) {
            voice.stop();
        }
        if (game != null) {
            game.stop();
        }
        if (lobby != null) {
            lobby.stop();
        }
        if (pack != null) {
            pack.stop();
        }
    }
}
