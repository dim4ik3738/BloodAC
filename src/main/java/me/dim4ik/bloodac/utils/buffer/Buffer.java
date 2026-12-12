package me.dim4ik.bloodac.utils.buffer;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.buffer.BufferActions.Action;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class Buffer {
    public static final String PATH = "BufferSettings";

    public static final class Result {
        public final float buffer;
        public final float reached;
        public final float delta;
        public final List<Action> actions;

        private Result(float buffer, float reached, float delta, List<Action> actions) {
            this.buffer = buffer;
            this.reached = reached;
            this.delta = delta;
            this.actions = actions;
        }
    }

    private static final Map<UUID, Float> buffers = new ConcurrentHashMap<>();

    private Buffer() {
    }

    public static Result update(UUID uuid, float prediction) {
        float decrease = (float) BloodAC.getInstance().configManager.getDouble(PATH + ".bufferDecrease");
        float increase = (float) BloodAC.getInstance().configManager.getDouble(PATH + ".bufferIncrease");
        NavigableMap<Integer, List<Action>> actions = BufferActions.get(PATH);

        float delta = computeDelta(prediction, decrease, increase);

        float[] prev = new float[1];
        float[] next = new float[1];
        float stored = buffers.compute(uuid, (key, current) -> {
            float base = current == null ? 0f : current;
            prev[0] = base;
            next[0] = Math.max(0f, base + delta);
            boolean reachedLast = !actions.isEmpty() && base <= actions.lastKey() && next[0] > actions.lastKey();
            return reachedLast ? 0f : next[0];
        });

        List<Action> fired = new ArrayList<>();
        if (next[0] > prev[0]) {
            for (Map.Entry<Integer, List<Action>> e : actions.entrySet()) {
                int value = e.getKey();
                if (value > 0 && prev[0] <= value && next[0] > value) fired.addAll(e.getValue());
            }
        }
        return new Result(stored, next[0], delta, fired.isEmpty() ? Collections.emptyList() : fired);
    }

    public static float get(UUID uuid) {
        return buffers.getOrDefault(uuid, 0f);
    }

    public static float computeDelta(float prediction, float decrease, float increase) {
        if (prediction <= 0f) {
            return -decrease;
        }
        if (prediction < 10f) {
            return -decrease * (1f - prediction / 10f);
        }
        if (prediction <= 75f) {
            return 0f;
        }
        if (prediction >= 100f) {
            return increase;
        }
        return increase * (prediction - 75f) / 25f;
    }
}
