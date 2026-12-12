package me.dim4ik.bloodac.utils.packet.listeners;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PlayerData;
import me.dim4ik.bloodac.utils.PredictHologram;
import me.dim4ik.bloodac.suspectMenu.SuspectMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.UUID;

public class BukkitEvents implements Listener {
    private void refreshHologram(Player player, long delay) {
        Bukkit.getScheduler().runTaskLater(BloodAC.getInstance(), () -> {
            if (!player.isOnline()) return;
            PredictHologram.refresh(player);
            PredictHologram.refreshViewer(player);
        }, delay);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        refreshHologram(event.getEntity(), 1L);
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        refreshHologram(event.getPlayer(), 2L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        refreshHologram(event.getPlayer(), 2L);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        refreshHologram(event.getPlayer(), 3L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerGameModeChange(PlayerGameModeChangeEvent event) {
        refreshHologram(event.getPlayer(), 1L);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        BloodAC.getInstance().playersData.put(uuid, new PlayerData(player));

        // Holograms mount automatically once SPAWN_ENTITY arrives for nearby players;
        // delayed refresh acts as a safety sync after initial login packets finish.
        Bukkit.getScheduler().runTaskLater(BloodAC.getInstance(), () -> {
            if (!player.isOnline()) return;
            PredictHologram.refreshViewer(player);
        }, 10L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        PredictHologram.remove(uuid);
        BloodAC.getInstance().fastPing.removePlayer(uuid);
        BloodAC.getInstance().playersData.remove(uuid);

        SuspectMenu.openMainViewers.remove(uuid);
        SuspectMenu.openDetailViewers.remove(uuid);
        SuspectMenu.slotUuidMap.remove(uuid);
        SuspectMenu.openPredictsViewers.remove(uuid);

        Bukkit.getScheduler().runTaskLater(BloodAC.getInstance(), () -> SuspectMenu.refresh(uuid), 1L);

        HitMissTracker.clearFlags(uuid);
        AttackListener.remove(uuid);
        SprintListener.remove(uuid);
        ItemNameChangeListener.remove(uuid);
        HealthListener.remove(uuid);
        TeleportListener.remove(uuid);
        MovePacketsListener.remove(uuid);
        BloodAC.getInstance().dataPredictor.remove(player);
    }
}