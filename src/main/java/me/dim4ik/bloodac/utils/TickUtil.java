package me.dim4ik.bloodac.utils;

public final class TickUtil {
    private TickUtil() {}

    public static int since(int nowTick, Integer eventTick, int max) {
        if (eventTick == null) return max;
        int diff = nowTick - eventTick;
        if (diff < 0) return max;
        return Math.min(diff, max);
    }
}
