package me.dim4ik.bloodac.utils;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.checks.PredictionStore;
import me.dim4ik.bloodac.utils.config.ConfigManager;

import java.util.UUID;

public final class SuspectRules {
    private SuspectRules() {
    }

    public static boolean isSuspect(UUID uuid) {
        ConfigManager config = BloodAC.getInstance().configManager;
        int count = Math.max(1, Math.min(1000, config.getInt("Suspects.predictions")));
        double threshold = config.getDouble("Suspects.threshold");
        return PredictionStore.averageLast(uuid, count) > threshold;
    }
}
