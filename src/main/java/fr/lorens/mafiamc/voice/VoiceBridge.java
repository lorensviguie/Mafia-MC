package fr.lorens.mafiamc.voice;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.CreateGroupEvent;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.JoinGroupEvent;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
import de.maxhenkel.voicechat.api.events.StaticSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Branchement sur l'API de Simple Voice Chat. Seule cette classe dépend de l'API : elle n'est
 * chargée que si le plugin « voicechat » est installé sur le serveur.
 */
final class VoiceBridge implements VoicechatPlugin {

    private final Voice voice;
    private volatile VoicechatServerApi api;
    /** Dernier état « chuchote » de chaque joueur (le paquet micro arrive juste avant ses paquets de son). */
    private final Map<UUID, Boolean> whispering = new ConcurrentHashMap<>();

    VoiceBridge(Voice voice) {
        this.voice = voice;
    }

    boolean register(JavaPlugin plugin) {
        BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            return false;
        }
        service.registerPlugin(this);
        return true;
    }

    boolean hasMod(UUID uuid) {
        VoicechatServerApi a = api;
        if (a == null) {
            return false;
        }
        VoicechatConnection c = a.getConnectionOf(uuid);
        return c != null && c.isInstalled();
    }

    @Override
    public String getPluginId() {
        return "mafiamc";
    }

    @Override
    public void initialize(VoicechatApi api) {
        if (api instanceof VoicechatServerApi server) {
            this.api = server;
        }
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
        registration.registerEvent(EntitySoundPacketEvent.class, this::onSound);
        registration.registerEvent(LocationalSoundPacketEvent.class, this::onSound);
        registration.registerEvent(StaticSoundPacketEvent.class, this::onSound);
        registration.registerEvent(CreateGroupEvent.class, e -> {
            if (voice.running() && e.isCancellable()) {
                e.cancel();
            }
        });
        registration.registerEvent(JoinGroupEvent.class, e -> {
            if (voice.running() && e.isCancellable()) {
                e.cancel();
            }
        });
    }

    /** Les fantômes et les prisonniers parlent sur un canal à part, sans distance. */
    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) {
            return;
        }
        UUID from = sender.getPlayer().getUuid();
        whispering.put(from, event.getPacket().isWhispering());
        Voice.Mode mode = voice.mode(from);
        if (mode != Voice.Mode.GHOST && mode != Voice.Mode.JAILED) {
            return;
        }
        event.cancel();
        VoicechatServerApi a = event.getVoicechat();
        MicrophonePacket packet = event.getPacket();
        StaticSoundPacket out = packet.toStaticSoundPacket();
        for (UUID to : voice.inMode(mode)) {
            if (to.equals(from)) {
                continue;
            }
            VoicechatConnection c = a.getConnectionOf(to);
            if (c != null) {
                a.sendStaticSoundPacketTo(c, out);
            }
        }
    }

    /** Filtre chaque paquet de voix, destinataire par destinataire. */
    private void onSound(SoundPacketEvent<?> event) {
        if (!voice.running() || SoundPacketEvent.SOURCE_PLUGIN.equals(event.getSource())) {
            return;
        }
        if (SoundPacketEvent.SOURCE_GROUP.equals(event.getSource())) {
            event.cancel(); // pas de groupe privé pendant la partie
            return;
        }
        VoicechatConnection sender = event.getSenderConnection();
        VoicechatConnection receiver = event.getReceiverConnection();
        if (sender == null || receiver == null) {
            return;
        }
        UUID from = sender.getPlayer().getUuid();
        boolean whisper = whispering.getOrDefault(from, false);
        if (!voice.canHearProximity(from, receiver.getPlayer().getUuid(), whisper)) {
            event.cancel();
        }
    }
}
