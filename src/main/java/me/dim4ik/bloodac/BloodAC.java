package me.dim4ik.bloodac;

import lombok.Getter;
import me.dim4ik.bloodac.checks.DataPredictor;
import me.dim4ik.bloodac.commands.BloodACCommand;
import me.dim4ik.bloodac.commands.BloodACCommandTabCompleter;
import me.dim4ik.bloodac.suspectMenu.SuspectMenuListener;
import me.dim4ik.bloodac.utils.*;
import me.dim4ik.bloodac.utils.buffer.BufferActions;
import me.dim4ik.bloodac.utils.config.ConfigManager;
import me.dim4ik.bloodac.utils.lang.Lang;
import me.dim4ik.bloodac.utils.packet.FastPing;
import me.dim4ik.bloodac.utils.packet.listeners.*;
import me.dim4ik.bloodac.utils.api.PredictClient;
import me.dim4ik.bloodac.utils.api.Telemetry;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

public final class BloodAC extends JavaPlugin implements Listener {
    @Getter
    private static BloodAC instance;

    public Map<UUID, PlayerData> playersData = new ConcurrentHashMap<>();

    public PunishAnimation punishAnimation;
    public ConfigManager configManager;
    public FastPing fastPing;
    public DataPredictor dataPredictor;
    public static String licenseKey;

    @Override
    public void onEnable() {
        instance = this;

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        configManager = new ConfigManager();
        Lang.load(configManager.getString("language"));
        BufferActions.validate();
        licenseKey = configManager.getString("Key");

        if (licenseKey == null || licenseKey.isEmpty()) {
            getLogger().severe(Lang.get("log.no_key"));
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        String currentVersion = getDescription().getVersion();
        PredictClient.checkApiStatusAsync().thenAccept(status -> {
            if (!status.online || status.latestVersion.isEmpty()) {
                getLogger().warning(Lang.get("log.version_check_failed"));
            } else if (PredictClient.isNewerVersion(status.latestVersion, currentVersion)) {
                getLogger().warning(Lang.get("log.outdated", "current", currentVersion, "latest", status.latestVersion));
            }
        });

        fastPing = new FastPing();
        dataPredictor = new DataPredictor();
        dataPredictor.start();
        punishAnimation = new PunishAnimation();

        getCommand("bloodac").setExecutor(new BloodACCommand());
        getCommand("bloodac").setTabCompleter(new BloodACCommandTabCompleter());

        new AttackListener();
        new ItemCountChange();
        new HealthListener();
        new EffectListener();
        new MovePacketsListener();
        new SprintListener();
        new GameModeSpoofListener();
        new MovePacketsForHologramListener();
        new ItemNameChangeListener();
        new TeleportListener();

        for (Player player : Bukkit.getOnlinePlayers()) {
            playersData.put(player.getUniqueId(), new PlayerData(player));
        }
        PredictHologram.seedTrackedOnlinePlayers();

        getServer().getPluginManager().registerEvents(new InventoryListener(), this);
        getServer().getPluginManager().registerEvents(new SuspectMenuListener(), this);
        getServer().getPluginManager().registerEvents(new BukkitEvents(), this);
        getServer().getPluginManager().registerEvents(new HitMissTracker(), this);

        Telemetry.start();
    }

    @Override
    public void onDisable() {
        if (dataPredictor != null) dataPredictor.stop();
        if (fastPing != null) fastPing.stop();
        PredictHologram.removeAll();
        PacketListener.unregisterAll();
    }
}