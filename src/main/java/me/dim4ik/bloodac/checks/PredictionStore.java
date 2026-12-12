package me.dim4ik.bloodac.checks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PredictionStore {
    private static final int MAX_PER_PLAYER = 1000;

    private static final Map<UUID, ArrayDeque<Float>> STORE = new ConcurrentHashMap<>();

    private PredictionStore() {
    }

    public static void add(UUID uuid, float value) {
        ArrayDeque<Float> deque = STORE.computeIfAbsent(uuid, key -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(value);
            while (deque.size() > MAX_PER_PLAYER) {
                deque.pollFirst();
            }
        }
    }

    public static List<Float> recentList(UUID uuid) {
        ArrayDeque<Float> deque = STORE.get(uuid);
        if (deque == null) return new ArrayList<>();
        synchronized (deque) {
            return new ArrayList<>(deque);
        }
    }

    public static boolean has(UUID uuid) {
        ArrayDeque<Float> deque = STORE.get(uuid);
        if (deque == null) return false;
        synchronized (deque) {
            return !deque.isEmpty();
        }
    }

    public static float latest(UUID uuid) {
        ArrayDeque<Float> deque = STORE.get(uuid);
        if (deque == null) return 0f;
        synchronized (deque) {
            return deque.isEmpty() ? 0f : deque.peekLast();
        }
    }

    public static float averageLast(UUID uuid, int count) {
        List<Float> values = recentList(uuid);
        if (values.isEmpty()) return 0f;
        int from = Math.max(0, values.size() - Math.max(1, count));
        return average(values.subList(from, values.size()));
    }

    public static float average(UUID uuid) {
        return average(recentList(uuid));
    }

    public static List<Float> last(UUID uuid, int count) {
        List<Float> values = recentList(uuid);
        if (values.isEmpty()) return new ArrayList<>();
        int from = Math.max(0, values.size() - Math.max(1, count));
        return new ArrayList<>(values.subList(from, values.size()));
    }

    public static Set<UUID> players() {
        return new HashSet<>(STORE.keySet());
    }

    public static void clear(UUID uuid) {
        STORE.remove(uuid);
    }

    public static void clearAll() {
        STORE.clear();
    }

    private static float average(List<Float> values) {
        if (values == null || values.isEmpty()) return 0f;
        float sum = 0f;
        for (float value : values) sum += value;
        return sum / values.size();
    }
}
