package me.dim4ik.bloodac.utils;

import me.dim4ik.bloodac.utils.math.MathUtil;
import org.bukkit.ChatColor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ColorUtil {
    public static String colorForPing(int ping) {
        if (ping < 75) return "§a";
        if (ping < 150) return "§e";
        return "§c";
    }

    public static String colorForBuffer(float buffer, float maxBuffer) {
        if (buffer < maxBuffer / 2f) return "§a";
        if (buffer < maxBuffer * 2f / 3f) return "§e";
        return "§c";
    }

    public static String colorForPrediction(float p) {
        p = MathUtil.globalRound(p);
        if (p < 25) return "§a";
        if (p < 75) return "§e";
        return "§c";
    }

    public static String colorForPredictionReverse(float p) {
        p = MathUtil.globalRound(p);
        if (p < 25) return "§c";
        if (p < 75) return "§e";
        return "§a";
    }

    public static ChatColor missColor(float score) {
        score = MathUtil.globalRound(score);
        if (score < 85F) return ChatColor.GREEN;
        if (score < 95F) return ChatColor.YELLOW;
        return ChatColor.RED;
    }

    public static ChatColor riskColor(float score) {
        score = MathUtil.globalRound(score);
        if (score < 25f) return ChatColor.GREEN;
        if (score < 75f) return ChatColor.YELLOW;
        return ChatColor.RED;
    }

    public static String translateHexColors(String message) {
        Pattern pattern = Pattern.compile("&#([A-Fa-f0-9]{6})");
        Matcher matcher = pattern.matcher(message);
        StringBuilder buffer = new StringBuilder();

        while (matcher.find()) {
            String hex = matcher.group(1);
            StringBuilder replacement = new StringBuilder();
            replacement.append(ChatColor.COLOR_CHAR).append('x');
            for (char c : hex.toCharArray()) {
                replacement.append(ChatColor.COLOR_CHAR).append(c);
            }
            matcher.appendReplacement(buffer, replacement.toString());
        }
        matcher.appendTail(buffer);

        return buffer.toString();
    }

    public static String gradient(String text, int... stops) {
        if (text == null || text.isEmpty()) return "";
        if (stops == null || stops.length == 0) return text;
        if (stops.length == 1) return hex(stops[0]) + text;

        int n = text.length();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                out.append(c);
                continue;
            }
            float t = n == 1 ? 0f : (float) i / (n - 1);
            float pos = t * (stops.length - 1);
            int seg = Math.min((int) pos, stops.length - 2);
            float local = pos - seg;
            out.append(hex(lerp(stops[seg], stops[seg + 1], local))).append(c);
        }
        return out.toString();
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static String hex(int rgb) {
        String h = String.format("%06X", rgb & 0xFFFFFF);
        StringBuilder sb = new StringBuilder().append(ChatColor.COLOR_CHAR).append('x');
        for (char c : h.toCharArray()) sb.append(ChatColor.COLOR_CHAR).append(c);
        return sb.toString();
    }
}
