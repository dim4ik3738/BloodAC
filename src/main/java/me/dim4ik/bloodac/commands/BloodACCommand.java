package me.dim4ik.bloodac.commands;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.suspectMenu.SuspectMenu;
import me.dim4ik.bloodac.utils.PredictHologram;
import me.dim4ik.bloodac.utils.ProbActionBar;
import me.dim4ik.bloodac.utils.api.PredictClient;
import me.dim4ik.bloodac.utils.config.ConfigManager;
import me.dim4ik.bloodac.utils.lang.Lang;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class BloodACCommand implements CommandExecutor, Listener {
    public static Set<UUID> hologramViewers = ConcurrentHashMap.newKeySet();

    public static Map<UUID, String> monitor = new ConcurrentHashMap<>();

    private static final Set<String> playerOnlySubCommands = Set.of(
            "prob", "monitor", "suspectsmenu", "hologram"
    );

    @Override
    public boolean onCommand(CommandSender commandSender, Command command, String s, String[] strings) {
        if (strings.length == 0) {
            sendInfo(commandSender);
            return true;
        }

        String sub = strings[0];

        if (playerOnlySubCommands.contains(sub.toLowerCase()) && !(commandSender instanceof Player)) {
            commandSender.sendMessage(Lang.prefixed("command.player_only"));
            return true;
        }

        UUID senderUuid = (commandSender instanceof Player) ? ((Player) commandSender).getUniqueId() : null;
        Player senderPlayer = (commandSender instanceof Player) ? (Player) commandSender : null;

        if (sub.equalsIgnoreCase("prob")) {
            if (!commandSender.hasPermission("BloodAC.prob")) {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
                return true;
            }

            String usage = Lang.prefixed("command.prob_usage");

            if (strings.length != 2) {
                commandSender.sendMessage(usage);
                return true;
            }

            String state = strings[1];

            boolean on = state.equalsIgnoreCase("on");
            if (!on && !state.equalsIgnoreCase("off")) {
                commandSender.sendMessage(usage);
                return true;
            }

            if (senderUuid == null) {
                commandSender.sendMessage(Lang.prefixed("command.player_only"));
                return true;
            }

            if (on) {
                ProbActionBar.enableAll(senderUuid);
            } else {
                ProbActionBar.disableAll(senderUuid);
            }

            commandSender.sendMessage(Lang.prefixed("command.toggle", "name", "prob", "state", Lang.get(on ? "state.enabled" : "state.disabled")));
            return true;
        }

        if (sub.equalsIgnoreCase("canPunish")) {
            if (commandSender.hasPermission("BloodAC.canPunish")) {
                if (strings.length < 2 || !(strings[1].equalsIgnoreCase("on") || strings[1].equalsIgnoreCase("off"))) {
                    commandSender.sendMessage(Lang.prefixed("command.canpunish_usage"));
                    return true;
                }
                if (strings[1].equalsIgnoreCase("on")) {
                    commandSender.sendMessage(Lang.prefixed("command.toggle", "name", "canPunish", "state", Lang.get("state.enabled")));
                    BloodAC.getInstance().configManager.set("canPunish", true);
                } else {
                    commandSender.sendMessage(Lang.prefixed("command.toggle", "name", "canPunish", "state", Lang.get("state.disabled")));
                    BloodAC.getInstance().configManager.set("canPunish", false);
                }
            } else {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
            }
            return true;
        }

        if (sub.equalsIgnoreCase("reload")) {
            if (commandSender.hasPermission("BloodAC.reload")) {
                BloodAC.getInstance().configManager.reload();
                commandSender.sendMessage(Lang.prefixed("command.reloaded"));
            } else {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
            }
            return true;
        }

        if (sub.equalsIgnoreCase("monitor")) {
            if (!commandSender.hasPermission("BloodAC.monitor")) {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
                return true;
            }

            if (strings.length < 2) {
                commandSender.sendMessage(Lang.prefixed("command.monitor_usage"));
                return true;
            }

            boolean forAll = isOnOff(strings[1]);
            int stateIndex = forAll ? 1 : 2;

            if (strings.length != stateIndex + 1 || !isOnOff(strings[stateIndex])) {
                commandSender.sendMessage(Lang.prefixed("command.monitor_usage"));
                return true;
            }

            boolean on = strings[stateIndex].equalsIgnoreCase("on");

            if (!on) {
                monitor.remove(senderUuid);
                commandSender.sendMessage(Lang.prefixed("command.monitor_off"));
                return true;
            }

            if (forAll) {
                monitor.put(senderUuid, "");
                commandSender.sendMessage(Lang.prefixed("command.monitor_on_all"));
            } else {
                String targetNick = strings[1];
                Player targetPlayer = Bukkit.getPlayer(targetNick);
                if (targetPlayer != null) {
                    monitor.put(senderUuid, targetNick);
                    commandSender.sendMessage(Lang.prefixed("command.monitor_on_player", "player", targetNick));
                } else {
                    commandSender.sendMessage(Lang.prefixed("command.player_not_found"));
                }
            }
            return true;
        }

        if (sub.equalsIgnoreCase("punish")) {
            if (commandSender.hasPermission("BloodAC.punish")) {
                if (strings.length < 2) {
                    commandSender.sendMessage(Lang.prefixed("command.punish_usage"));
                    return true;
                }
                String playerName = strings[1];
                Player player = Bukkit.getPlayer(playerName);
                if (player != null) {
                    BloodAC.getInstance().punishAnimation.punish(player);
                } else {
                    commandSender.sendMessage(Lang.prefixed("command.player_not_found"));
                }
            } else {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
            }
            return true;
        }

        if (sub.equalsIgnoreCase("config")) {
            if (!commandSender.hasPermission("BloodAC.config")) {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
                return true;
            }

            if (strings.length < 2) {
                commandSender.sendMessage(Lang.prefixed("command.config_usage"));
                return true;
            }

            ConfigManager config = BloodAC.getInstance().configManager;
            String rawPath = strings[1];

            if (config.isProtectedKey(rawPath)) {
                commandSender.sendMessage(Lang.prefixed("command.config_protected"));
                return true;
            }

            String path = config.resolveKey(rawPath);
            if (path == null) {
                commandSender.sendMessage(Lang.prefixed("command.config_not_found", "key", rawPath));
                return true;
            }

            if (strings.length == 2) {
                String val = config.getString(path);
                commandSender.sendMessage(Lang.prefixed("command.config_get", "key", path, "color", configValueColor(val), "value", val));
                return true;
            }

            String newValue = String.join(" ", Arrays.copyOfRange(strings, 2, strings.length));
            String currentValue = config.getString(path);
            String validated = validateConfigValue(currentValue, newValue);
            if (validated == null) {
                commandSender.sendMessage(Lang.prefixed("command.config_invalid_value", "key", path, "expected", expectedTypeName(currentValue)));
                return true;
            }

            config.set(path, validated);
            config.applySideEffects(path);
            commandSender.sendMessage(Lang.prefixed("command.config_set", "key", path, "color", configValueColor(validated), "value", validated));
            return true;
        }

        if (sub.equalsIgnoreCase("suspectsMenu")) {
            if (commandSender.hasPermission("BloodAC.suspectsMenu")) {
                if (strings.length >= 2) {
                    Player target = Bukkit.getPlayer(strings[1]);
                    if (target != null) {
                        SuspectMenu.openDetail(senderPlayer, target.getUniqueId());
                    } else {
                        OfflinePlayer offlineTarget = Bukkit.getOfflinePlayer(strings[1]);
                        if (offlineTarget.hasPlayedBefore()) {
                            SuspectMenu.openDetail(senderPlayer, offlineTarget.getUniqueId());
                        } else {
                            commandSender.sendMessage(Lang.prefixed("command.player_not_found"));
                        }
                    }
                } else {
                    SuspectMenu.openMain(senderPlayer);
                }
            } else {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
            }
            return true;
        }

        if (sub.equalsIgnoreCase("hologram")) {
            if (PredictHologram.hasPermission(commandSender)) {
                if (strings.length < 2 || !(strings[1].equalsIgnoreCase("on") || strings[1].equalsIgnoreCase("off"))) {
                    commandSender.sendMessage(Lang.prefixed("command.hologram_usage"));
                    return true;
                }
                if (strings[1].equalsIgnoreCase("on")) {
                    hologramViewers.add(senderUuid);
                    PredictHologram.onViewerEnabled(senderPlayer);
                    commandSender.sendMessage(Lang.prefixed("command.hologram_toggle", "state", Lang.get("state.enabled")));
                } else {
                    hologramViewers.remove(senderUuid);
                    PredictHologram.onViewerDisabled(senderPlayer);
                    commandSender.sendMessage(Lang.prefixed("command.hologram_toggle", "state", Lang.get("state.disabled")));
                }
            } else {
                commandSender.sendMessage(Lang.prefixed("command.no_permission"));
            }
            return true;
        }

        commandSender.sendMessage(Lang.prefixed("command.unknown", "sub", sub));
        return true;
    }

    private static boolean isOnOff(String s) {
        return s.equalsIgnoreCase("on") || s.equalsIgnoreCase("off");
    }

    private void sendInfo(CommandSender sender) {
        String currentVersion = BloodAC.getInstance().getDescription().getVersion();
        List<String> available = getAvailableCommands(sender);
        if (available.isEmpty() && !sender.hasPermission("BloodAC.alerts")) {
            sender.sendMessage(Lang.prefix() + "§fBloodAC §7v" + currentVersion);
            return;
        }

        PredictClient.checkApiStatusAsync().thenAccept(status ->
                Bukkit.getScheduler().runTask(BloodAC.getInstance(), () -> {
                    if (sender instanceof Player p && !p.isOnline()) return;

                    sender.sendMessage(Lang.get("command.info_header", "version", currentVersion));
                    if (status.online && PredictClient.isNewerVersion(status.latestVersion, currentVersion)) {
                        sender.sendMessage(Lang.get("command.info_update", "latest", status.latestVersion));
                    }

                    String pingColor = status.pingMs <= 100 ? "§a" : status.pingMs <= 200 ? "§e" : "§c";
                    String apiLine = status.online
                            ? Lang.get("command.info_api_online", "color", pingColor, "ping", status.pingMs)
                            : Lang.get("command.info_api_offline");
                    sender.sendMessage(apiLine);

                    if (!available.isEmpty()) {
                        sender.sendMessage(Lang.get("command.info_commands", "commands", String.join(", ", available)));
                    }
                    sender.sendMessage(Lang.get("command.info_footer"));
                })
        );
    }

    private static List<String> getAvailableCommands(CommandSender sender) {
        List<String> cmds = new ArrayList<>();
        if (PredictHologram.hasPermission(sender)) cmds.add("hologram");
        if (sender.hasPermission("BloodAC.suspectsMenu")) cmds.add("suspectsMenu");
        if (sender.hasPermission("BloodAC.monitor")) cmds.add("monitor");
        if (sender.hasPermission("BloodAC.prob")) cmds.add("prob");
        if (sender.hasPermission("BloodAC.canPunish")) cmds.add("canPunish");
        if (sender.hasPermission("BloodAC.punish")) cmds.add("punish");
        if (sender.hasPermission("BloodAC.config")) cmds.add("config");
        if (sender.hasPermission("BloodAC.reload")) cmds.add("reload");
        return cmds;
    }

    private static boolean isBooleanValue(String val) {
        return val != null && (val.equalsIgnoreCase("true") || val.equalsIgnoreCase("false"));
    }

    private static boolean isIntValue(String val) {
        if (val == null) return false;
        try {
            Integer.parseInt(val.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isDoubleValue(String val) {
        if (val == null) return false;
        try {
            Double.parseDouble(val.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String validateConfigValue(String currentValue, String newValue) {
        if (isBooleanValue(currentValue)) {
            if (newValue.equalsIgnoreCase("true")) return "true";
            if (newValue.equalsIgnoreCase("false")) return "false";
            return null;
        }
        if (isIntValue(currentValue)) {
            try {
                return String.valueOf(Integer.parseInt(newValue.trim()));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (isDoubleValue(currentValue)) {
            try {
                Double.parseDouble(newValue.trim());
                return newValue.trim();
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return newValue;
    }

    private static String configValueColor(String val) {
        if (val == null) return "§f";
        if (val.equalsIgnoreCase("true")) return "§a";
        if (val.equalsIgnoreCase("false")) return "§c";
        return "§f";
    }

    private static String expectedTypeName(String currentValue) {
        if (isBooleanValue(currentValue)) return "true/false";
        if (isIntValue(currentValue)) return "integer";
        if (isDoubleValue(currentValue)) return "number";
        return "text";
    }

}
