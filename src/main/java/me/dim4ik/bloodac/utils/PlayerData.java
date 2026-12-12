package me.dim4ik.bloodac.utils;

import org.bukkit.entity.Player;

import java.util.UUID;

public class PlayerData {
    public Player player;
    public UUID uuid;

    public PlayerData(Player player) {
        this.player = player;
        uuid = player.getUniqueId();
    }

    public boolean isSprinting;
    public boolean isOnGround;

    public volatile int tick;

    public volatile float posDtMs;
    public volatile float rotDtMs;

    public volatile float posLiveDtMs;

    public volatile boolean teleportThisTick;
    public volatile boolean teleportRotateThisTick;
}
