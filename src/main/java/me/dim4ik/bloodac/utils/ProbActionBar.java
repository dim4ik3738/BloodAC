package me.dim4ik.bloodac.utils;

import me.dim4ik.bloodac.utils.buffer.Buffer;
import me.dim4ik.bloodac.utils.buffer.BufferActions;
import me.dim4ik.bloodac.utils.math.MathUtil;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ProbActionBar {
    private static final Set<UUID> predictionsEnabled = ConcurrentHashMap.newKeySet();

    private static final Map<UUID, Channel> states = new ConcurrentHashMap<>();

    public static void enableAll(UUID uuid) {
        predictionsEnabled.add(uuid);
    }

    public static void disableAll(UUID uuid) {
        predictionsEnabled.remove(uuid);
        states.remove(uuid);
    }

    public static void updatePredictions(Player player, float prediction, float bufferValue, float delta) {
        UUID uuid = player.getUniqueId();
        if (!predictionsEnabled.contains(uuid)) return;

        states.computeIfAbsent(uuid, id -> new Channel()).set(prediction, bufferValue, delta);
        render(player);
    }

    private static void render(Player player) {
        UUID uuid = player.getUniqueId();
        if (!predictionsEnabled.contains(uuid)) return;

        Channel channel = states.get(uuid);
        String text;
        if (channel == null) {
            text = "§7—";
        } else {
            float max = BufferActions.max(Buffer.PATH);
            text = format(channel, max);
        }

        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    private static String format(Channel c, float maxBuffer) {
        String bufferColor = ColorUtil.colorForBuffer(c.buffer, maxBuffer);
        String deltaColor = c.delta > 0 ? "§c" : c.delta < 0 ? "§a" : "§7";

        return ColorUtil.colorForPrediction(c.prediction) + MathUtil.num(MathUtil.globalRound(c.prediction)) + "%"
                + " §7| " + bufferColor + MathUtil.num(MathUtil.globalRound(c.buffer))
                + " §7| " + deltaColor + (c.delta > 0 ? "+" : "") + MathUtil.num(MathUtil.globalRound(c.delta));
    }

    private static final class Channel {
        volatile float prediction;
        volatile float buffer;
        volatile float delta;

        void set(float prediction, float buffer, float delta) {
            this.prediction = prediction;
            this.buffer = buffer;
            this.delta = delta;
        }
    }
}
