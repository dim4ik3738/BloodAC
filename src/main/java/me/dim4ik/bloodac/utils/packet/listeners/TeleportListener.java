package me.dim4ik.bloodac.utils.packet.listeners;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.teleport.RelativeFlag;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTeleportConfirm;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerRotation;
import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PlayerData;
import me.dim4ik.bloodac.utils.ServerVersionUtil;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TeleportListener extends PacketListenerAbstract {
    private static final boolean hasTeleportConfirm = ServerVersionUtil.isNewerThanOrEquals(ServerVersion.V_1_9);

    private static final Map<UUID, Map<Integer, Boolean>> pendingTeleports = new ConcurrentHashMap<>();

    private static final Set<UUID> teleportPending = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> rotatePending = ConcurrentHashMap.newKeySet();

    public static void remove(UUID uuid) {
        pendingTeleports.remove(uuid);
        teleportPending.remove(uuid);
        rotatePending.remove(uuid);
    }

    public static void consume(PlayerData data) {
        data.teleportThisTick = teleportPending.remove(data.uuid);
        data.teleportRotateThisTick = rotatePending.remove(data.uuid);
    }

    public TeleportListener() {
        super(PacketListenerPriority.MONITOR);
        PacketListener.addListener(this);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled()) return;

        Player player = event.getPlayer();
        if (player == null) return;

        UUID uuid = player.getUniqueId();
        PlayerData data = BloodAC.getInstance().playersData.get(uuid);
        if (data == null) return;

        if (event.getPacketType() == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) {
            WrapperPlayServerPlayerPositionAndLook packet = new WrapperPlayServerPlayerPositionAndLook(event);
            boolean rotates = rotates(packet.isRelativeFlag(RelativeFlag.YAW), packet.getYaw(), packet.isRelativeFlag(RelativeFlag.PITCH), packet.getPitch());

            if (hasTeleportConfirm) {
                pendingTeleports.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(packet.getTeleportId(), rotates);
            } else {
                event.getTasksAfterSend().add(() -> {
                    teleportPending.add(uuid);
                    if (rotates) rotatePending.add(uuid);
                });
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.PLAYER_ROTATION) {
            WrapperPlayServerPlayerRotation packet = new WrapperPlayServerPlayerRotation(event);
            if (rotates(packet.isRelativeYaw(), packet.getYaw(), packet.isRelativePitch(), packet.getPitch())) {
                event.getTasksAfterSend().add(() -> rotatePending.add(uuid));
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.FACE_PLAYER) {
            event.getTasksAfterSend().add(() -> rotatePending.add(uuid));
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.TELEPORT_CONFIRM) return;

        Player player = event.getPlayer();
        if (player == null) return;

        UUID uuid = player.getUniqueId();
        PlayerData data = BloodAC.getInstance().playersData.get(uuid);
        if (data == null) return;

        Map<Integer, Boolean> pending = pendingTeleports.get(uuid);
        if (pending == null) return;

        WrapperPlayClientTeleportConfirm packet = new WrapperPlayClientTeleportConfirm(event);
        Boolean rotates = pending.remove(packet.getTeleportId());
        if (rotates == null) return;

        teleportPending.add(uuid);
        if (rotates) rotatePending.add(uuid);
    }

    private static boolean rotates(boolean relativeYaw, float yaw, boolean relativePitch, float pitch) {
        return !(relativeYaw && yaw == 0 && relativePitch && pitch == 0);
    }
}
