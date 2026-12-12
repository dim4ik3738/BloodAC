package me.dim4ik.bloodac.utils.packet.listeners;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientVehicleMove;
import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PlayerData;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MovePacketsListener extends PacketListenerAbstract {
    public MovePacketsListener() {
        PacketListener.addListener(this);
    }

    private static final float maxDtMs = 5000;

    private static final Map<UUID, Float> lastYaw = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> lastPitch = new ConcurrentHashMap<>();

    private static final Map<UUID, Double> prevX = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> prevY = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> prevZ = new ConcurrentHashMap<>();

    private static final Map<UUID, Long> lastRotationTime = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> lastPositionTime = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> lastLiveMoveTime = new ConcurrentHashMap<>();

    private static final Map<UUID, Boolean> wasInVehicle = new ConcurrentHashMap<>();

    private static final Set<UUID> pendingSeed = ConcurrentHashMap.newKeySet();

    public static Map<UUID, Vector> playerVelocity = new ConcurrentHashMap<>();
    public static Map<UUID, Vector> playerPos = new ConcurrentHashMap<>();

    private static float dtMs(Long last, long now) {
        if (last == null) return 0;
        return Math.round(Math.min((now - last) / 1_000_000F, maxDtMs));
    }

    public static float posLiveDtNow(UUID uuid, PlayerData data) {
        Long last = lastLiveMoveTime.get(uuid);
        if (last == null) return data.posLiveDtMs;
        return Math.max(data.posLiveDtMs, dtMs(last, System.nanoTime()));
    }

    private static boolean isPassenger(Player player, Entity vehicle) {
        if (vehicle instanceof Minecart) return true;
        List<Entity> passengers = vehicle.getPassengers();
        return passengers.isEmpty() || !passengers.get(0).equals(player);
    }

    public static void remove(UUID uuid) {
        lastRotationTime.remove(uuid);
        lastPositionTime.remove(uuid);
        lastLiveMoveTime.remove(uuid);
        lastYaw.remove(uuid);
        lastPitch.remove(uuid);
        prevX.remove(uuid);
        prevY.remove(uuid);
        prevZ.remove(uuid);
        wasInVehicle.remove(uuid);
        pendingSeed.remove(uuid);
        playerVelocity.remove(uuid);
        playerPos.remove(uuid);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;

        UUID uuid = player.getUniqueId();
        PlayerData playerData = BloodAC.getInstance().playersData.get(uuid);

        if (playerData == null) return;

        long now = System.nanoTime();
        Entity vehicle = player.getVehicle();
        boolean inVehicle = vehicle != null;
        boolean passenger = inVehicle && isPassenger(player, vehicle);
        boolean driving = inVehicle && !passenger;

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            TeleportListener.consume(playerData);
        }

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION
                || event.getPacketType() == PacketType.Play.Client.PLAYER_ROTATION
                || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION) {

            boolean isLook = event.getPacketType() == PacketType.Play.Client.PLAYER_ROTATION
                    || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION;
            boolean isPosition = event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION
                    || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION;

            WrapperPlayClientPlayerFlying packet = new WrapperPlayClientPlayerFlying(event);

            playerData.tick++;

            resetSpeedOnVehicleChange(uuid, inVehicle);

            boolean positionChanged = false;

            if (passenger) {
                Location location = player.getLocation();
                positionChanged = updatePositionAndVelocity(uuid, location.getX(), location.getY(), location.getZ());
            } else if (!isPosition && !driving && playerVelocity.containsKey(uuid)) {
                playerVelocity.put(uuid, new Vector(0, 0, 0));
            }

            if (isPosition && !inVehicle) {
                positionChanged = updatePositionAndVelocity(uuid, packet.getLocation().getX(), packet.getLocation().getY(), packet.getLocation().getZ());
                playerData.isOnGround = packet.isOnGround();
            }

            updatePosTimings(uuid, playerData, now, positionChanged, inVehicle);

            float yawSpeed = 0F;
            float pitchSpeed = 0F;

            if (isLook) {
                float yaw = packet.getLocation().getYaw();
                float pitch = packet.getLocation().getPitch();

                Float prevYaw = lastYaw.put(uuid, yaw);
                Float prevPitch = lastPitch.put(uuid, pitch);

                if (prevYaw != null && prevPitch != null) {
                    yawSpeed = yaw - prevYaw;
                    pitchSpeed = pitch - prevPitch;

                    if (!inVehicle) {
                        updateRotDt(playerData, dtMs(lastRotationTime.put(uuid, now), now));
                    }
                } else {
                    lastRotationTime.put(uuid, now);
                }
            } else if (isPosition && !inVehicle) {
                Long lastRot = lastRotationTime.get(uuid);
                if (lastRot != null) {
                    updateRotDt(playerData, dtMs(lastRot, now));
                }
            }

            if (inVehicle) {
                return;
            }

            if (!positionChanged && yawSpeed == 0F && pitchSpeed == 0F) {
                return;
            }

            callMoveRotate(player, uuid, yawSpeed, pitchSpeed);
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.VEHICLE_MOVE) {
            playerData.tick++;

            WrapperPlayClientVehicleMove packet = new WrapperPlayClientVehicleMove(event);

            resetSpeedOnVehicleChange(uuid, true);

            boolean moved = updatePositionAndVelocity(uuid, packet.getPosition().getX(), packet.getPosition().getY(), packet.getPosition().getZ());
            updatePosTimings(uuid, playerData, now, moved, true);
        }
    }

    private void callMoveRotate(Player player, UUID uuid, float yawSpeed, float pitchSpeed) {
        float yaw = lastYaw.getOrDefault(uuid, 0F);
        float pitch = lastPitch.getOrDefault(uuid, 0F);
        BloodAC.getInstance().dataPredictor.onMove(player, yaw, pitch, yawSpeed, pitchSpeed);
    }

    private static void updateRotDt(PlayerData data, float dt) {
        data.rotDtMs = dt;
    }

    private static void updatePosTimings(UUID uuid, PlayerData data, long now, boolean moved, boolean inVehicle) {
        if (moved && !inVehicle) {
            data.posDtMs = dtMs(lastPositionTime.put(uuid, now), now);
        } else {
            Long last = lastPositionTime.get(uuid);
            if (last != null) data.posDtMs = dtMs(last, now);
        }

        if (moved) {
            data.posLiveDtMs = dtMs(lastLiveMoveTime.put(uuid, now), now);
        } else {
            Long last = lastLiveMoveTime.get(uuid);
            if (last != null) data.posLiveDtMs = dtMs(last, now);
        }
    }

    private void resetSpeedOnVehicleChange(UUID uuid, boolean inVehicle) {
        Boolean was = wasInVehicle.put(uuid, inVehicle);
        if (was != null && was != inVehicle) {
            prevX.remove(uuid);
            prevY.remove(uuid);
            prevZ.remove(uuid);
            playerVelocity.put(uuid, new Vector(0, 0, 0));
            pendingSeed.add(uuid);
        }
    }

    private boolean updatePositionAndVelocity(UUID uuid, double x, double y, double z) {
        boolean changed = !prevX.containsKey(uuid)
                || prevX.get(uuid) != x
                || prevY.get(uuid) != y
                || prevZ.get(uuid) != z;

        playerPos.put(uuid, new Vector(x, y, z));

        if (pendingSeed.remove(uuid)) {
            playerVelocity.put(uuid, new Vector(0, 0, 0));
        } else if (prevX.containsKey(uuid)) {
            playerVelocity.put(uuid, new Vector(x - prevX.get(uuid), y - prevY.get(uuid), z - prevZ.get(uuid)));
        } else {
            playerVelocity.putIfAbsent(uuid, new Vector(0, 0, 0));
        }

        prevX.put(uuid, x);
        prevY.put(uuid, y);
        prevZ.put(uuid, z);

        return changed;
    }
}