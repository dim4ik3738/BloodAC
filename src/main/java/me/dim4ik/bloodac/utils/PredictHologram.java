package me.dim4ik.bloodac.utils;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.checks.PredictionStore;
import me.dim4ik.bloodac.commands.BloodACCommand;
import me.dim4ik.bloodac.utils.lang.Lang;
import me.dim4ik.bloodac.utils.math.MathUtil;
import me.dim4ik.bloodac.utils.packet.FastPing;
import me.dim4ik.bloodac.utils.packet.PacketUtil;
import me.dim4ik.bloodac.utils.packet.listeners.HitMissTracker;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class PredictHologram {
    private static final double viewDist = 20;

    public static final int PREDICTIONS = 0;
    public static final int PING = 1;

    private static final double[] baseYOffsets = {2.75, 2.5};

    private static volatile Double heightOffset;
    private static volatile Boolean seeThroughWalls;

    public static double getHeightOffset() {
        Double value = heightOffset;
        if (value == null) {
            value = BloodAC.getInstance().configManager.getDouble("Hologram.heightOffset");
            heightOffset = value;
        }
        return value;
    }

    public static boolean isSeeThroughWalls() {
        Boolean value = seeThroughWalls;
        if (value == null) {
            value = BloodAC.getInstance().configManager.getBoolean("Hologram.seeThroughWalls");
            seeThroughWalls = value;
        }
        return value;
    }

    public static double getYOffset(int index) {
        return baseYOffsets[index] + getHeightOffset();
    }

    private static final Map<UUID, int[]> holograms = new ConcurrentHashMap<>();
    private static final Map<UUID, String[]> names = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<UUID>> sentTo = new ConcurrentHashMap<>();

    private static final Map<UUID, Integer> pingValues = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> pingLag = new ConcurrentHashMap<>();
    private static final Map<UUID, float[]> misHitValues = new ConcurrentHashMap<>();

    private static final Map<Integer, UUID> playerEntityIdToOwner = new ConcurrentHashMap<>();
    // entity IDs of other players that have actually been spawned on each viewer's client
    private static final Map<UUID, Set<Integer>> viewerTrackedEntityIds = new ConcurrentHashMap<>();

    private static volatile Boolean newMode;

    public static boolean isNew() {
        Boolean mode = newMode;
        if (mode == null) {
            mode = resolveMode();
            newMode = mode;
        }
        return mode;
    }

    private static boolean resolveMode() {
        if (!BloodAC.getInstance().configManager.getBoolean("Hologram.newHolograms")) return false;
        if (!PacketUtil.supportsTextDisplay()) {
            BloodAC.getInstance().getLogger().warning("Hologram.newHolograms needs a server 1.19.4 or newer, classic holograms are used");
            return false;
        }
        return true;
    }

    public static void reloadMode() {
        Boolean old = newMode;
        boolean now = resolveMode();
        newMode = now;
        Double oldHeight = heightOffset;
        double nowHeight = BloodAC.getInstance().configManager.getDouble("Hologram.heightOffset");
        heightOffset = nowHeight;
        seeThroughWalls = BloodAC.getInstance().configManager.getBoolean("Hologram.seeThroughWalls");
        boolean modeChanged = old != null && old != now;
        boolean heightChanged = oldHeight != null && oldHeight != nowHeight;
        if (modeChanged || heightChanged) {
            removeAll(false);
            for (Player target : Bukkit.getOnlinePlayers()) {
                ensureExists(target);
            }
        } else {
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (holograms.containsKey(target.getUniqueId())) {
                    updateMetadata(target, PREDICTIONS);
                } else {
                    ensureExists(target);
                }
            }
        }
    }

    public static void seedTrackedOnlinePlayers() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Set<Integer> tracked = viewerTrackedEntityIds.computeIfAbsent(viewer.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
            for (Player target : viewer.getWorld().getPlayers()) {
                if (viewer.equals(target)) continue;
                if (!viewer.canSee(target)) continue;
                if (viewer.getLocation().distanceSquared(target.getLocation()) <= 64.0 * 64.0) {
                    tracked.add(target.getEntityId());
                }
            }
        }
    }

    public static void markEntityTracked(UUID viewerUuid, int entityId) {
        viewerTrackedEntityIds.computeIfAbsent(viewerUuid, k -> ConcurrentHashMap.newKeySet()).add(entityId);
    }

    public static void unmarkEntityTracked(UUID viewerUuid, int entityId) {
        Set<Integer> tracked = viewerTrackedEntityIds.get(viewerUuid);
        if (tracked != null) tracked.remove(entityId);
    }

    public static boolean isEntityTrackedByViewer(UUID viewerUuid, int entityId) {
        Set<Integer> tracked = viewerTrackedEntityIds.get(viewerUuid);
        return tracked != null && tracked.contains(entityId);
    }

    public static void onViewerClientReset(UUID viewerUuid) {
        viewerTrackedEntityIds.remove(viewerUuid);
        for (Set<UUID> viewers : sentTo.values()) {
            viewers.remove(viewerUuid);
        }
    }

    public static void onTargetSpawnedForViewer(UUID viewerUuid, int targetEntityId) {
        Player viewer = Bukkit.getPlayer(viewerUuid);
        if (viewer == null || !viewer.isOnline()) return;
        if (!isEntityTrackedByViewer(viewerUuid, targetEntityId)) return;

        Player target = findOnlinePlayerByEntityId(targetEntityId);
        if (target == null || !target.isOnline() || viewer.equals(target)) return;

        ensureExists(target);
        UUID targetUuid = target.getUniqueId();
        int[] ids = holograms.get(targetUuid);
        String[] curNames = names.get(targetUuid);
        if (ids == null || curNames == null) return;

        Set<UUID> viewers = sentTo.computeIfAbsent(targetUuid, k -> ConcurrentHashMap.newKeySet());
        if (!canSee(viewer, target) || !isInRange(viewer, target.getLocation())) {
            if (viewers.remove(viewerUuid)) {
                PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
            }
            return;
        }

        if (viewers.contains(viewerUuid)) {
            PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
        }
        viewers.add(viewerUuid);
        spawnFor(viewer, target, ids, curNames);
    }

    private static Player findOnlinePlayerByEntityId(int entityId) {
        UUID ownerUuid = playerEntityIdToOwner.get(entityId);
        if (ownerUuid != null) {
            Player p = Bukkit.getPlayer(ownerUuid);
            if (p != null && p.getEntityId() == entityId) return p;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getEntityId() == entityId) return p;
        }
        return null;
    }

    public static void updatePredictions(Player target) {
        ensureExists(target);
        String[] curNames = names.get(target.getUniqueId());
        if (curNames == null) return;
        curNames[PREDICTIONS] = buildModelsLine(target.getUniqueId());
        updateMetadata(target, PREDICTIONS);
    }

    public static void updatePing(Player target, int ping, boolean lag) {
        ensureExists(target);
        UUID uuid = target.getUniqueId();
        String[] curNames = names.get(uuid);
        if (curNames == null) return;
        pingValues.put(uuid, ping);
        pingLag.put(uuid, lag);
        float[] misHit = misHitValues.getOrDefault(uuid, new float[]{0, 0, 0});
        curNames[PING] = buildPingAndHitsLine(target.getUniqueId(), ping, lag, (int) misHit[0], (int) misHit[1], misHit[2]);
        updateMetadata(target, PING);
    }

    public static void updateMisHit(Player target, int hits, int misses, float hitRate) {
        ensureExists(target);
        UUID uuid = target.getUniqueId();
        String[] curNames = names.get(uuid);
        if (curNames == null) return;
        misHitValues.put(uuid, new float[]{hits, misses, hitRate});
        int ping = pingValues.getOrDefault(uuid, 0);
        boolean lag = pingLag.getOrDefault(uuid, false);
        curNames[PING] = buildPingAndHitsLine(target.getUniqueId(), ping, lag, hits, misses, hitRate);
        updateMetadata(target, PING);
    }

    public static void remove(UUID uuid) {
        int[] ids = holograms.remove(uuid);
        Set<UUID> viewers = sentTo.remove(uuid);
        names.remove(uuid);
        pingValues.remove(uuid);
        pingLag.remove(uuid);
        misHitValues.remove(uuid);
        viewerTrackedEntityIds.remove(uuid);
        List<Integer> removedEntityIds = new ArrayList<>();
        playerEntityIdToOwner.entrySet().removeIf(e -> {
            if (e.getValue().equals(uuid)) {
                removedEntityIds.add(e.getKey());
                return true;
            }
            return false;
        });
        for (int entityId : removedEntityIds) {
            for (Set<Integer> tracked : viewerTrackedEntityIds.values()) {
                tracked.remove(entityId);
            }
        }
        for (Set<UUID> v : sentTo.values()) v.remove(uuid);
        if (ids == null) return;

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (viewers == null || viewers.contains(online.getUniqueId())) {
                PacketUtil.send(online, PacketUtil.buildDestroy(ids));
            }
        }
    }

    public static void removeAll() {
        removeAll(true);
    }

    private static void removeAll(boolean clearTracked) {
        List<Integer> allIds = new ArrayList<>();
        for (int[] ids : holograms.values()) {
            for (int id : ids) allIds.add(id);
        }

        holograms.clear();
        sentTo.clear();
        names.clear();
        pingValues.clear();
        pingLag.clear();
        misHitValues.clear();
        playerEntityIdToOwner.clear();
        if (clearTracked) viewerTrackedEntityIds.clear();

        if (allIds.isEmpty()) return;

        int[] merged = new int[allIds.size()];
        for (int i = 0; i < merged.length; i++) merged[i] = allIds.get(i);

        for (Player online : Bukkit.getOnlinePlayers()) {
            PacketUtil.send(online, PacketUtil.buildDestroy(merged));
        }
    }

    public static void onViewerEnabled(Player viewer) {
        refreshViewer(viewer);
    }

    public static void onViewerDisabled(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        for (Map.Entry<UUID, int[]> entry : holograms.entrySet()) {
            UUID targetUuid = entry.getKey();
            int[] ids = entry.getValue();
            Set<UUID> viewers = sentTo.get(targetUuid);
            if (viewers == null) continue;
            if (viewers.remove(viewerId)) {
                PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
            }
        }
    }

    public static void showExistingTo(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        for (Map.Entry<UUID, int[]> entry : holograms.entrySet()) {
            UUID targetUuid = entry.getKey();
            int[] ids = entry.getValue();

            Player target = Bukkit.getPlayer(targetUuid);
            if (target == null || !target.isOnline()) continue;
            if (!canSee(viewer, target)) continue;
            if (!isInRange(viewer, target.getLocation())) continue;
            if (!isEntityTrackedByViewer(viewerId, target.getEntityId())) continue;

            String[] curNames = names.get(targetUuid);
            if (curNames == null) continue;

            Set<UUID> viewers = sentTo.computeIfAbsent(targetUuid, k -> ConcurrentHashMap.newKeySet());
            if (viewers.add(viewerId)) {
                spawnFor(viewer, target, ids, curNames);
            }
        }
    }

    public static void refresh(Player target) {
        UUID uuid = target.getUniqueId();
        int[] ids = holograms.get(uuid);
        if (ids == null) return;

        Set<UUID> viewers = sentTo.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
        for (UUID viewerId : new ArrayList<>(viewers)) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
        }
        viewers.clear();

        playerEntityIdToOwner.values().removeIf(v -> v.equals(uuid));
        playerEntityIdToOwner.put(target.getEntityId(), uuid);

        String[] curNames = names.get(uuid);
        if (curNames == null || !target.isOnline()) return;

        for (Player viewer : target.getWorld().getPlayers()) {
            UUID viewerId = viewer.getUniqueId();
            if (!canSee(viewer, target)) continue;
            if (!isInRange(viewer, target.getLocation())) continue;
            if (!isEntityTrackedByViewer(viewerId, target.getEntityId())) continue;
            viewers.add(viewerId);
            spawnFor(viewer, target, ids, curNames);
        }
    }

    public static void refreshViewer(Player viewer) {
        if (!viewer.isOnline()) return;
        UUID viewerId = viewer.getUniqueId();
        for (Player target : viewer.getWorld().getPlayers()) {
            if (!viewer.equals(target) && canSee(viewer, target)) {
                ensureExists(target);
            }
        }
        for (Map.Entry<UUID, int[]> entry : holograms.entrySet()) {
            UUID targetUuid = entry.getKey();
            int[] ids = entry.getValue();
            Set<UUID> viewers = sentTo.computeIfAbsent(targetUuid, k -> ConcurrentHashMap.newKeySet());

            if (viewers.remove(viewerId)) PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));

            Player target = Bukkit.getPlayer(targetUuid);
            String[] curNames = names.get(targetUuid);
            if (target == null || !target.isOnline() || curNames == null) continue;
            if (!canSee(viewer, target)) continue;
            if (!isInRange(viewer, target.getLocation())) continue;
            if (!isEntityTrackedByViewer(viewerId, target.getEntityId())) continue;

            viewers.add(viewerId);
            spawnFor(viewer, target, ids, curNames);
        }
    }

    private static void ensureExists(Player target) {
        UUID uuid = target.getUniqueId();
        if (!target.isOnline()) return;

        if (!uuid.equals(playerEntityIdToOwner.get(target.getEntityId())) && holograms.containsKey(uuid)) {
            playerEntityIdToOwner.values().removeIf(v -> v.equals(uuid));
            playerEntityIdToOwner.put(target.getEntityId(), uuid);
        }

        int[] existing = holograms.get(uuid);
        if (existing != null) return;

        int[] newIds = isNew() ? new int[]{PacketUtil.nextEntityId()} : new int[]{PacketUtil.nextEntityId(), PacketUtil.nextEntityId()};
        if (holograms.putIfAbsent(uuid, newIds) != null) return;

        playerEntityIdToOwner.put(target.getEntityId(), uuid);

        Location base = target.getLocation();

        float hitRate = HitMissTracker.getHitRateAll(uuid);
        int hits = HitMissTracker.totalHits.getOrDefault(uuid, 0);
        int misses = HitMissTracker.totalMisses.getOrDefault(uuid, 0);

        misHitValues.put(uuid, new float[]{hits, misses, hitRate});

        String[] curNames = new String[]{buildModelsLine(uuid), buildPingAndHitsLine(uuid, 0, false, hits, misses, hitRate)};
        names.put(uuid, curNames);

        Set<UUID> viewers = sentTo.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());

        for (Player viewer : target.getWorld().getPlayers()) {
            UUID viewerId = viewer.getUniqueId();
            if (!canSee(viewer, target)) continue;
            if (!isInRange(viewer, base)) continue;
            if (!isEntityTrackedByViewer(viewerId, target.getEntityId())) continue;
            viewers.add(viewerId);
            spawnFor(viewer, target, newIds, curNames);
        }
    }

    private static void updateMetadata(Player target, int index) {
        UUID uuid = target.getUniqueId();
        int[] ids = holograms.get(uuid);
        String[] curNames = names.get(uuid);
        if (ids == null || curNames == null) return;

        Set<UUID> viewers = sentTo.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
        List<Player> worldPlayers = target.getWorld().getPlayers();
        Set<UUID> worldPlayerIds = new HashSet<>(worldPlayers.size());

        for (Player viewer : worldPlayers) {
            UUID viewerId = viewer.getUniqueId();
            worldPlayerIds.add(viewerId);
            boolean allowed = canSee(viewer, target);
            boolean inRange = isInRange(viewer, target.getLocation());
            boolean tracked = isEntityTrackedByViewer(viewerId, target.getEntityId());
            boolean sent = viewers.contains(viewerId);

            if (allowed && inRange && tracked) {
                if (!sent) {
                    viewers.add(viewerId);
                    spawnFor(viewer, target, ids, curNames);
                } else {
                    PacketUtil.send(viewer, isNew() ? PacketUtil.buildTextDisplayMetadata(ids[0], joinLines(curNames)) : PacketUtil.buildArmorStandMetadata(ids[index], curNames[index]));
                }
            } else if (sent) {
                viewers.remove(viewerId);
                PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
            }
        }

        // Clean up any stale viewers who left the target's world or disconnected
        for (UUID viewerId : new ArrayList<>(viewers)) {
            if (!worldPlayerIds.contains(viewerId)) {
                viewers.remove(viewerId);
                Player viewer = Bukkit.getPlayer(viewerId);
                if (viewer != null && viewer.isOnline()) {
                    PacketUtil.send(viewer, PacketUtil.buildDestroy(ids));
                }
            }
        }
    }

    private static void spawnFor(Player viewer, Player target, int[] ids, String[] curNames) {
        if (isNew()) {
            PacketUtil.spawnTextDisplayTo(viewer, ids[0], target, joinLines(curNames));
        } else {
            Location[] locs = buildOffsetLocations(target.getLocation());
            PacketUtil.spawnTo(viewer, ids[PREDICTIONS], locs[PREDICTIONS], curNames[PREDICTIONS]);
            PacketUtil.spawnTo(viewer, ids[PING], locs[PING], curNames[PING]);
        }
    }

    private static String joinLines(String[] curNames) {
        return curNames[PREDICTIONS] + "\n" + curNames[PING];
    }

    private static Location[] buildOffsetLocations(Location base) {
        return new Location[]{base.clone().add(0, getYOffset(PREDICTIONS), 0), base.clone().add(0, getYOffset(PING), 0)};
    }

    public static boolean hasPermission(org.bukkit.command.CommandSender sender) {
        return sender.hasPermission("BloodAC.hologram");
    }

    private static boolean canSee(Player viewer, Player target) {
        if (viewer.equals(target)) return false;
        if (target.getGameMode() == org.bukkit.GameMode.SPECTATOR) return false;
        if (target.isDead()) return false;
        if (!viewer.canSee(target)) return false;
        if (!BloodAC.getInstance().configManager.getBoolean("Hologram.alwaysShow") && !SuspectRules.isSuspect(target.getUniqueId())) return false;
        return hasPermission(viewer) && BloodACCommand.hologramViewers.contains(viewer.getUniqueId());
    }

    private static boolean isInRange(Player viewer, Location targetLoc) {
        if (!viewer.getWorld().equals(targetLoc.getWorld())) return false;
        return viewer.getLocation().distanceSquared(targetLoc) <= viewDist * viewDist;
    }

    private static final int HISTORY_SIZE = 5;

    private static String buildModelsLine(UUID uuid) {
        List<Float> last = PredictionStore.last(uuid, HISTORY_SIZE);
        if (last.isEmpty()) return Lang.get("hologram.no_history");

        StringBuilder history = new StringBuilder();
        float sum = 0f;
        for (int i = 0; i < last.size(); i++) {
            float raw = last.get(i);
            float value = MathUtil.globalRound(raw);
            if (i > 0) history.append(" ");
            history.append(ColorUtil.colorForPrediction(value)).append(MathUtil.num(value)).append("%");
            sum += raw;
        }

        float avg = MathUtil.globalRound(sum / last.size());
        return Lang.get("hologram.avg") + " " + ColorUtil.colorForPrediction(avg) + MathUtil.num(avg) + "%" + " §7| " + history;
    }

    private static String buildPingAndHitsLine(UUID uuid, int ping, boolean lag, int hits, int misses, float hitRate) {
        FastPing fastPing = BloodAC.getInstance().fastPing;
        int[] throttle = fastPing.isThrottled(uuid);
        String pingColor = throttle != null ? "§c" : ColorUtil.colorForPing(ping);
        String pingText = pingColor + fastPing.formatedPing(uuid) + Lang.get("hologram.ms");
        return Lang.get("hologram.ping_line", "ping", lag ? Lang.get("hologram.lag") : pingText, "hits", hits, "misses", misses, "color", ColorUtil.missColor(hitRate), "rate", MathUtil.num(MathUtil.globalRound(hitRate)));
    }

    public static UUID getOwnerByPlayerEntityId(int entityId) {
        return playerEntityIdToOwner.get(entityId);
    }

    public static int[] getHologramIds(UUID uuid) {
        return holograms.get(uuid);
    }

    public static boolean isViewing(UUID targetUuid, UUID viewerUuid) {
        Set<UUID> viewers = sentTo.get(targetUuid);
        return viewers != null && viewers.contains(viewerUuid);
    }

    public static void removeViewer(UUID targetUuid, UUID viewerUuid) {
        Set<UUID> viewers = sentTo.get(targetUuid);
        if (viewers != null) viewers.remove(viewerUuid);
    }
}
