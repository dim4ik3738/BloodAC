package me.dim4ik.bloodac.checks;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.commands.BloodACCommand;
import me.dim4ik.bloodac.suspectMenu.SuspectMenu;
import me.dim4ik.bloodac.utils.AttackUtil;
import me.dim4ik.bloodac.utils.ColorUtil;
import me.dim4ik.bloodac.utils.PlayerData;
import me.dim4ik.bloodac.utils.PredictHologram;
import me.dim4ik.bloodac.utils.ProbActionBar;
import me.dim4ik.bloodac.utils.SoundUtil;
import me.dim4ik.bloodac.utils.TickUtil;
import me.dim4ik.bloodac.utils.api.PredictClient;
import me.dim4ik.bloodac.utils.api.Telemetry;
import me.dim4ik.bloodac.utils.buffer.Buffer;
import me.dim4ik.bloodac.utils.buffer.BufferActions;
import me.dim4ik.bloodac.utils.lang.Lang;
import me.dim4ik.bloodac.utils.math.DeltaAngles;
import me.dim4ik.bloodac.utils.math.MathUtil;
import me.dim4ik.bloodac.utils.packet.FastPing;
import me.dim4ik.bloodac.utils.packet.listeners.AttackListener;
import me.dim4ik.bloodac.utils.packet.listeners.MovePacketsListener;
import me.dim4ik.bloodac.utils.packet.listeners.SprintListener;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DataPredictor {
    private static final int WINDOW_SIZE = 100;
    private static final int PREDICT_STEP = 10;
    private static final int INPUT_SIZE = 50;
    private static final float LEGIT_PREDICTION_THRESHOLD = 25f;
    private static final int DEFAULT_LEGIT_STREAK = 10;

    private final Map<UUID, ArrayDeque<float[]>> history = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> tickCounter = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> stepCounter = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastTarget = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> legitStreak = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> swingThisTick = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> attackThisTick = new ConcurrentHashMap<>();

    private BukkitTask task;

    public void start() {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(BloodAC.getInstance(), this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void tick() {
        if (tickCounter.isEmpty()) return;
        for (UUID uuid : tickCounter.keySet()) {
            if (!AttackListener.hasAttackedRecently(uuid)) clear(uuid);
        }
    }

    public void onAttack(Player player) {
        attackThisTick.put(player.getUniqueId(), true);
    }

    public void onSwing(Player player) {
        swingThisTick.put(player.getUniqueId(), true);
    }

    public void onMove(Player player, float yaw, float pitch, float yawSpeed, float pitchSpeed) {
        UUID uuid = player.getUniqueId();

        PlayerData playerData = BloodAC.getInstance().playersData.get(uuid);

        if (!AttackListener.hasAttackedRecently(uuid)) {
            clear(player);
            return;
        }

        if (player.isDead() || player.getHealth() <= 0) return;
        if (player.getGameMode() == GameMode.SPECTATOR) return;

        UUID victimUUID = AttackListener.lastVictim.get(uuid);
        if (victimUUID == null) return;

        Player target = Bukkit.getPlayer(victimUUID);
        if (target == null) return;
        if (target.isDead() || target.getHealth() <= 0) return;
        if (target.getGameMode() == GameMode.SPECTATOR) return;

        boolean attack = attackThisTick.getOrDefault(uuid, false);
        if (attack) attackThisTick.put(uuid, false);

        boolean swing = swingThisTick.getOrDefault(uuid, false);
        if (swing) swingThisTick.put(uuid, false);

        UUID targetUUID = target.getUniqueId();

        if (MovePacketsListener.playerVelocity.get(uuid) == null) return;
        if (MovePacketsListener.playerVelocity.get(targetUUID) == null) return;
        if (MovePacketsListener.playerPos.get(uuid) == null) return;
        if (MovePacketsListener.playerPos.get(targetUUID) == null) return;

        PlayerData selfData = BloodAC.getInstance().playersData.get(uuid);
        PlayerData targetData = BloodAC.getInstance().playersData.get(targetUUID);
        if (selfData == null || targetData == null) return;

        Vector selfPos = MovePacketsListener.playerPos.get(uuid);
        Vector targetPos = MovePacketsListener.playerPos.get(targetUUID);

        float distance = (float) selfPos.distance(targetPos);

        if (distance >= (player.isGliding() ? 20 : 6)) return;

        int ticks = tickCounter.merge(uuid, 1, Integer::sum);

        UUID prevTarget = lastTarget.put(uuid, targetUUID);
        boolean targetChanged = prevTarget != null && !prevTarget.equals(targetUUID);

        float[] angles = DeltaAngles.calculate(player, selfPos, yaw, pitch, target, targetPos);
        float yawAngleToCenterHitBox = angles[0];
        float pitchAngleToCenterHitBox = angles[1];
        float halfWidthAngle = angles[2];
        float halfHeightAngle = angles[3];
        float yawMargin = angles[4];
        float pitchMargin = angles[5];

        Vector targetVelocity = MovePacketsListener.playerVelocity.get(targetUUID);
        Vector selfVelocity = MovePacketsListener.playerVelocity.get(uuid);

        float targetPosLiveDt = MovePacketsListener.posLiveDtNow(targetUUID, targetData);

        float[] sample = {
                yawAngleToCenterHitBox,
                player.getInventory().getItemInMainHand().getAmount(),
                pitchAngleToCenterHitBox,
                halfWidthAngle,
                (float) targetPos.getX(),
                halfHeightAngle,
                yawMargin,
                pitchMargin,
                (float) selfPos.getX(),
                yawSpeed,
                pitchSpeed,
                (float) targetVelocity.getX(),
                player.getSaturation(),
                (float) targetVelocity.getY(),
                (float) targetVelocity.getZ(),
                (float) selfVelocity.getX(),
                player.getNoDamageTicks(),
                (float) selfVelocity.getY(),
                (float) selfVelocity.getZ(),
                (float) selfPos.getY(),
                (float) player.getHealth(),
                target.getNoDamageTicks(),
                target.getFoodLevel(),
                (float) target.getHealth(),
                yaw,
                pitch,
                selfData.posDtMs,
                player.getLevel(),
                targetPosLiveDt,
                selfData.rotDtMs,
                selfData.teleportThisTick ? 1 : 0,
                (float) targetPos.getY(),
                targetData.teleportThisTick ? 1 : 0,
                selfData.teleportRotateThisTick ? 1 : 0,
                targetChanged ? 1 : 0,
                AttackUtil.canCrit(player) ? 1 : 0,
                player.getInventory().getHeldItemSlot(),
                player.getFallDistance(),
                playerData.isSprinting ? 1 : 0,
                player.isSprinting() ? 1 : 0,
                (float) targetPos.getZ(),
                attack ? 1 : 0,
                swing ? 1 : 0,
                player.getFireTicks(),
                AttackListener.ticksSinceAttack(playerData),
                TickUtil.since(playerData.tick, SprintListener.lastStopSprintTick.get(uuid), 40),
                (float) selfPos.getZ(),
                TickUtil.since(playerData.tick, SprintListener.lastStartSprintTick.get(uuid), 40),
                BloodAC.getInstance().fastPing.getPing(targetUUID),
                BloodAC.getInstance().fastPing.getPing(uuid)
        };

        ArrayDeque<float[]> playerHistory = history.computeIfAbsent(uuid, key -> new ArrayDeque<>());

        synchronized (playerHistory) {
            playerHistory.addLast(sample);
            if (playerHistory.size() > WINDOW_SIZE) {
                playerHistory.pollFirst();
            }

            if (playerHistory.size() < WINDOW_SIZE) return;

            final boolean isFull = ticks >= WINDOW_SIZE;
            if (isFull) {
                tickCounter.put(uuid, 0);
                stepCounter.put(uuid, 0);
            } else {
                int sinceLast = stepCounter.merge(uuid, 1, Integer::sum);
                if (sinceLast < PREDICT_STEP) return;
                stepCounter.put(uuid, 0);
                if (shouldSkipRequest(uuid)) return;
            }

            float[] inputData = new float[WINDOW_SIZE * INPUT_SIZE];
            int w = 0;
            for (float[] vec : playerHistory) {
                if (w >= WINDOW_SIZE) break;
                System.arraycopy(vec, 0, inputData, w * INPUT_SIZE, INPUT_SIZE);
                w++;
            }

            PredictClient.predictBlood2Async(inputData, player.getName(), isFull).thenAccept(prediction -> {
                if (prediction < 0f) return;
                if (prediction >= LEGIT_PREDICTION_THRESHOLD) {
                    legitStreak.put(uuid, 0);
                }
                handlePrediction(player, prediction);
            });
        }
    }

    private boolean shouldSkipRequest(UUID uuid) {
        var config = BloodAC.getInstance().configManager;
        String enabled = config.getString("reduceServerRequests");
        if (enabled != null && !enabled.trim().equalsIgnoreCase("true")) return false;
        if (Buffer.get(uuid) > 0f) return false;
        return legitStreak.getOrDefault(uuid, 0) >= getRequiredLegitStreak();
    }

    private int getRequiredLegitStreak() {
        var config = BloodAC.getInstance().configManager;
        if (config.getString("reduceServerRequestsStreak") == null) return DEFAULT_LEGIT_STREAK;
        int value = config.getInt("reduceServerRequestsStreak");
        return value > 0 ? value : DEFAULT_LEGIT_STREAK;
    }

    public void clear(Player player) {
        clear(player.getUniqueId());
    }

    private void clear(UUID uuid) {
        history.remove(uuid);
        tickCounter.remove(uuid);
        stepCounter.remove(uuid);
        lastTarget.remove(uuid);
    }

    public void remove(Player player) {
        UUID uuid = player.getUniqueId();
        clear(player);
        legitStreak.remove(uuid);
        swingThisTick.remove(uuid);
        attackThisTick.remove(uuid);
        PredictionStore.clear(uuid);
    }

    private void handlePrediction(Player player, float prediction) {
        UUID uuid = player.getUniqueId();
        PredictionStore.add(uuid, prediction);

        Bukkit.getScheduler().runTask(BloodAC.getInstance(), () -> {
            if (!player.isOnline()) return;

            PredictHologram.updatePredictions(player);
            SuspectMenu.refreshPredictions(uuid);

            Buffer.Result result = Buffer.update(uuid, prediction);
            if (result.buffer > 0f || prediction >= LEGIT_PREDICTION_THRESHOLD) {
                legitStreak.put(uuid, 0);
            } else {
                legitStreak.merge(uuid, 1, Integer::sum);
            }

            sendMonitor(player, prediction, result);
            runBufferActions(player, result);
            ProbActionBar.updatePredictions(player, prediction, result.buffer, result.delta);
        });
    }

    public void flag(Player player) {
        BaseComponent[] message = TextComponent.fromLegacyText(
                Lang.prefix() + Lang.get("alert.flag",
                        "player", player.getName(),
                        "ping", getPlayerPing(player))
        );

        BaseComponent[] hover = TextComponent.fromLegacyText(Lang.get("alert.hover"));

        for (BaseComponent component : message) {
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover));
            component.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tp " + player.getName()));
        }

        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("BloodAC.alerts")) {
                staff.spigot().sendMessage(message);
            }
        }
    }

    public void punish(Player player) {
        if (!BloodAC.getInstance().configManager.getBoolean("canPunish")) return;
        BloodAC.getInstance().punishAnimation.punish(player);
    }

    private void runBufferActions(Player player, Buffer.Result result) {
        if (result.actions.isEmpty()) return;

        boolean detected = false;
        for (BufferActions.Action action : result.actions) {
            if (action.type == BufferActions.Type.FLAG || action.type == BufferActions.Type.PUNISH) {
                detected = true;
                break;
            }
        }
        if (detected) Telemetry.sendDetect(player);

        Bukkit.getScheduler().runTask(BloodAC.getInstance(), () -> {
            if (!player.isOnline()) return;
            for (BufferActions.Action action : result.actions) {
                if (action.type == BufferActions.Type.FLAG) {
                    flag(player);
                } else if (action.type == BufferActions.Type.PUNISH) {
                    punish(player);
                } else if (action.type == BufferActions.Type.ALERT) {
                    String text = Lang.get(action.arg,
                            "player", player.getName(),
                                "buffer", MathUtil.num(MathUtil.globalRound(result.reached)),
                            "buffer_warning", getBufferWarning(result.reached),
                            "ping", getPlayerPing(player));
                    for (Player staff : Bukkit.getOnlinePlayers()) {
                        if (staff.hasPermission("BloodAC.alerts")) {
                            staff.sendMessage(Lang.prefix() + text);
                        }
                    }
                } else if (action.type == BufferActions.Type.SOUND) {
                    for (Player staff : Bukkit.getOnlinePlayers()) {
                        if (staff.hasPermission("BloodAC.alerts")) SoundUtil.play(staff, action.arg);
                    }
                } else if (action.type == BufferActions.Type.COMMAND) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), fill(action.arg, player, result.reached));
                }
            }
        });
    }

    private String fill(String text, Player player, float buffer) {
        return text.replace("%player%", player.getName())
                .replace("{player}", player.getName())
                .replace("{buffer}", MathUtil.num(MathUtil.globalRound(buffer)));
    }

    public String getBufferWarning(float buffer) {
        float max = BufferActions.max(Buffer.PATH);
        if (max <= 0f || buffer <= max / 3f) return "";
        String color = ColorUtil.colorForBuffer(buffer, max);
        return Lang.get("alert.buffer_warning",
                "color", color,
                "buffer", MathUtil.num(MathUtil.globalRound(buffer)),
                "max", MathUtil.num(MathUtil.globalRound(max)));
    }

    public String getPlayerPing(Player player) {
        UUID uuid = player.getUniqueId();
        FastPing fastPing = BloodAC.getInstance().fastPing;
        int ping = fastPing.getPing(uuid);
        int[] throttle = fastPing.isThrottled(uuid);
        String pingColor = throttle != null ? "§c" : ColorUtil.colorForPing(ping);
        return Lang.get("alert.ping", "color", pingColor, "ping", fastPing.formatedPing(uuid));
    }

    private void sendMonitor(Player player, float prediction, Buffer.Result result) {
        String message = null;
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (!staff.hasPermission("BloodAC.alerts")) continue;

            UUID staffId = staff.getUniqueId();
            String playerFilter = BloodACCommand.monitor.get(staffId);
            if (playerFilter == null) continue;
            if (!playerFilter.isEmpty() && !playerFilter.equalsIgnoreCase(player.getName())) continue;

            if (message == null) {
                String body = Lang.get("alert.monitor",
                        "player", player.getName(),
                        "value", ColorUtil.colorForPrediction(prediction) + MathUtil.num(MathUtil.globalRound(prediction)),
                        "buffer_warning", getBufferWarning(result.buffer),
                        "ping", getPlayerPing(player));
                message = Lang.prefix() + body;
            }
            staff.sendMessage(message);
        }
    }
}
