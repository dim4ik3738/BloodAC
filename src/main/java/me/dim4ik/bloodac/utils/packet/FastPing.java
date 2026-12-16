package me.dim4ik.bloodac.utils.packet;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPong;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientWindowConfirmation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPing;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowConfirmation;
import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PredictHologram;
import me.dim4ik.bloodac.utils.packet.listeners.PacketListener;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.LinkedList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

public class FastPing extends PacketListenerAbstract {
    private static final long HOLOGRAM_INTERVAL_NS = 1_000_000_000L;
    private static final long TIMEOUT_NS = 1_000_000_000L;
    private static final long KICK_TIMEOUT_NS = 60_000_000_000L;

    private static final int MIN_ID = 1;
    private static final int MAX_ID = Short.MAX_VALUE;

    private static final int HISTORY_SIZE = 20;

    private static final boolean isNewServerVersion = PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_17);

    private static final class PendingPing {
        final int id;
        final long sentAt;

        PendingPing(int id, long sentAt) {
            this.id = id;
            this.sentAt = sentAt;
        }
    }

    private static final class PlayerState {
        final ConcurrentLinkedQueue<PendingPing> pending = new ConcurrentLinkedQueue<>();
        final AtomicInteger nextId = new AtomicInteger(MIN_ID);

        int takeId() {
            return nextId.getAndUpdate(v -> v >= MAX_ID ? MIN_ID : v + 1);
        }
    }

    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> pings = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastAnswer = new ConcurrentHashMap<>();
    private final Map<UUID, LinkedList<Integer>> history = new ConcurrentHashMap<>();

    private long lastHologram = System.nanoTime();
    private final BukkitTask task;

    public FastPing() {
        System.setProperty("com.viaversion.handlePingsAsInvAcknowledgements", "true");

        PacketListener.addListener(this);

        this.task = new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.nanoTime();

                boolean hologramTick = now - lastHologram >= HOLOGRAM_INTERVAL_NS;
                if (hologramTick) lastHologram = now;

                for (Player player : BloodAC.getInstance().getServer().getOnlinePlayers()) {
                    UUID uuid = player.getUniqueId();
                    long answeredAt = lastAnswer.computeIfAbsent(uuid, k -> now);

                    if (now - answeredAt >= KICK_TIMEOUT_NS) {
                        removePlayer(uuid);
                        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
                        if (user != null) user.closeConnection();
                        continue;
                    }

                    sendPing(player);

                    if (!hologramTick) continue;

                    final boolean isLag = now - answeredAt >= TIMEOUT_NS;
                    final int pingVal = isLag ? 0 : getPing(uuid);
                    Bukkit.getScheduler().runTask(BloodAC.getInstance(), () -> {
                        if (!player.isOnline()) return;
                        PredictHologram.updatePing(player, pingVal, isLag);
                    });
                }
            }
        }.runTaskTimerAsynchronously(BloodAC.getInstance(), 0L, 1);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;

        if (event.getPacketType() == PacketType.Play.Client.PONG) {
            handleResponse(player.getUniqueId(), new WrapperPlayClientPong(event).getId());
        } else if (event.getPacketType() == PacketType.Play.Client.WINDOW_CONFIRMATION) {
            handleResponse(player.getUniqueId(), new WrapperPlayClientWindowConfirmation(event).getActionId());
        }
    }

    private void handleResponse(UUID uuid, int id) {
        PlayerState state = states.get(uuid);
        if (state == null) return;

        PendingPing matched = null;
        for (PendingPing p : state.pending) {
            if (p.id == id) {
                matched = p;
                break;
            }
        }
        if (matched == null) return;

        PendingPing head;
        while ((head = state.pending.poll()) != null) {
            if (head == matched) break;
        }

        long now = System.nanoTime();
        int currentPing = (int) ((now - matched.sentAt) / 1_000_000L);
        pings.put(uuid, currentPing);
        lastAnswer.put(uuid, now);

        LinkedList<Integer> list = history.computeIfAbsent(uuid, k -> new LinkedList<>());
        synchronized (list) {
            list.add(currentPing);
            if (list.size() > HISTORY_SIZE) list.removeFirst();
        }
    }

    private void sendPing(Player player) {
        if (!player.isOnline()) return;

        UUID uuid = player.getUniqueId();
        PlayerState state = states.computeIfAbsent(uuid, k -> new PlayerState());

        int id = state.takeId();
        PendingPing ping = new PendingPing(id, System.nanoTime());

        state.pending.add(ping);

        if (isNewServerVersion) {
            PacketUtil.send(player, new WrapperPlayServerPing(id));
        } else {
            PacketUtil.send(player, new WrapperPlayServerWindowConfirmation(0, (short) id, false));
        }
    }

    public String formatedPing(UUID uuid) {
        int[] throttle = isThrottled(uuid);
        if (throttle != null) {
            return "(" + throttle[0] + "-" + throttle[1] + ")";
        }
        return String.valueOf(getPing(uuid));
    }

    public int[] isThrottled(UUID uuid) {
        LinkedList<Integer> list = history.get(uuid);
        if (list == null) return null;

        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        synchronized (list) {
            if (list.size() < HISTORY_SIZE) return null;
            for (int v : list) {
                if (v < min) min = v;
                if (v > max) max = v;
            }
        }

        if (max - min > 50) return new int[]{min, max};
        return null;
    }

    public void removePlayer(UUID uuid) {
        states.remove(uuid);
        pings.remove(uuid);
        lastAnswer.remove(uuid);
        history.remove(uuid);
    }

    public void stop() {
        if (task != null) task.cancel();
    }

    public int getPing(UUID uuid) {
        return pings.getOrDefault(uuid, -1);
    }
}