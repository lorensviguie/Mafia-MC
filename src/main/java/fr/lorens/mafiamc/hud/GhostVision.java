package fr.lorens.mafiamc.hud;

import fr.lorens.mafiamc.game.Game;
import fr.lorens.mafiamc.model.GamePlayer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Les morts spectateurs voient les vivants en surbrillance, et eux seuls : le contour est envoyé
 * dans un paquet à chaque fantôme (Paper n'a pas de surbrillance par joueur, d'où la réflexion).
 */
public final class GhostVision {

    private final Game game;
    private BukkitTask task;
    /** Fantômes qui voient la surbrillance en ce moment. */
    private final Set<UUID> viewers = new HashSet<>();

    private Constructor<?> dataValue;
    private Constructor<?> packet;
    private Object byteSerializer;
    private Method send;

    public GhostVision(Game game) {
        this.game = game;
    }

    public void start() {
        stop();
        if (!game.cfg().getBoolean("regles.fantomes-voient-vivants", true)) {
            return;
        }
        try {
            Class<?> serializer = Class.forName("net.minecraft.network.syncher.EntityDataSerializer");
            dataValue = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue")
                    .getConstructor(int.class, serializer, Object.class);
            packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket")
                    .getConstructor(int.class, List.class);
            byteSerializer = Class.forName("net.minecraft.network.syncher.EntityDataSerializers").getField("BYTE").get(null);
            send = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                    .getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
        } catch (ReflectiveOperationException e) {
            game.plugin().getLogger().warning("Surbrillance des vivants indisponible sur cette version : " + e);
            return;
        }
        task = Bukkit.getScheduler().runTaskTimer(game.plugin(), this::tick, 5L, 5L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID uuid : new HashSet<>(viewers)) {
            show(uuid, false);
        }
        viewers.clear();
    }

    private void tick() {
        if (!game.running()) {
            stop();
            return;
        }
        for (GamePlayer gp : game.players()) {
            Player p = gp.player();
            boolean ghost = p != null && !gp.isAlive() && p.getGameMode() == GameMode.SPECTATOR;
            if (ghost) {
                viewers.add(gp.uuid());
                show(gp.uuid(), true);
            } else if (viewers.remove(gp.uuid())) {
                show(gp.uuid(), false); // revenu à la vie
            }
        }
    }

    private void show(UUID viewer, boolean glow) {
        Player to = Bukkit.getPlayer(viewer);
        if (to == null) {
            return;
        }
        try {
            Object handle = to.getClass().getMethod("getHandle").invoke(to);
            Object connection = handle.getClass().getField("connection").get(handle);
            for (GamePlayer gp : game.players()) {
                Player p = gp.player();
                if (p == null || p == to || !gp.isAlive() || !to.canSee(p)) {
                    continue;
                }
                byte flags = (byte) (flags(p) | (glow ? 0x40 : 0));
                send.invoke(connection, packet.newInstance(p.getEntityId(), List.of(dataValue.newInstance(0, byteSerializer, flags))));
            }
        } catch (ReflectiveOperationException e) {
            game.plugin().getLogger().warning("Surbrillance des vivants arrêtée : " + e);
            if (task != null) {
                task.cancel();
                task = null;
            }
        }
    }

    /** Les vrais états visibles du joueur (octet 0 des métadonnées d'une entité). */
    private static int flags(Player p) {
        return (p.getFireTicks() > 0 ? 0x01 : 0)
                | (p.isSneaking() ? 0x02 : 0)
                | (p.isSprinting() ? 0x08 : 0)
                | (p.getPose() == Pose.SWIMMING ? 0x10 : 0)
                | (p.isInvisible() ? 0x20 : 0)
                | (p.isGlowing() || p.hasPotionEffect(org.bukkit.potion.PotionEffectType.GLOWING) ? 0x40 : 0)
                | (p.isGliding() ? 0x80 : 0);
    }
}
