package me.dim4ik.bloodac.utils.api;

import me.dim4ik.bloodac.BloodAC;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;

public final class Telemetry {
    private static final String ONLINE_ENDPOINT = "/api/plugin/telemetry/online";
    private static final String DETECT_ENDPOINT = "/api/plugin/telemetry/detect";

    private static final long FIRST_DELAY_TICKS = 100L;
    private static final long ONLINE_INTERVAL_TICKS = 5L * 60L * 20L;

    private Telemetry() {
    }

    public static void start() {
        sendOnline();
        Bukkit.getScheduler().runTaskTimer(BloodAC.getInstance(), Telemetry::sendOnline, FIRST_DELAY_TICKS, ONLINE_INTERVAL_TICKS);
    }

    public static boolean isEnabled() {
        return BloodAC.getInstance().configManager.getBoolean("telemetry");
    }

    public static void sendOnline() {
        if (!isEnabled()) return;
        Map<String, Object> body = new HashMap<>();
        body.put("online", Bukkit.getOnlinePlayers().size());
        PredictClient.postAsync(ONLINE_ENDPOINT, body);
    }

    public static void sendDetect(Player player) {
        if (!isEnabled()) return;
        Map<String, Object> body = new HashMap<>();
        body.put("playerName", player.getName());
        PredictClient.postAsync(DETECT_ENDPOINT, body);
    }
}