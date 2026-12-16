package me.dim4ik.bloodac.commands;

import me.dim4ik.bloodac.BloodAC;
import me.dim4ik.bloodac.utils.PredictHologram;
import me.dim4ik.bloodac.utils.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

public class BloodACCommandTabCompleter implements TabCompleter {

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Function<List<String>, List<String>> filter = list -> {
            String prefix = args[args.length - 1].toLowerCase();

            return list.stream()
                    .filter(s -> s.toLowerCase().startsWith(prefix))
                    .sorted()
                    .collect(Collectors.toList());
        };

        if (args.length == 1) {
            List<String> cmds = new ArrayList<>();

            if (sender.hasPermission("BloodAC.canPunish")) cmds.add("canPunish");
            if (PredictHologram.hasPermission(sender)) cmds.add("hologram");
            if (sender.hasPermission("BloodAC.punish")) cmds.add("punish");
            if (sender.hasPermission("BloodAC.prob")) cmds.add("prob");
            if (sender.hasPermission("BloodAC.monitor")) cmds.add("monitor");
            if (sender.hasPermission("BloodAC.suspectsMenu")) cmds.add("suspectsMenu");
            if (sender.hasPermission("BloodAC.config")) cmds.add("config");
            if (sender.hasPermission("BloodAC.reload")) cmds.add("reload");

            return filter.apply(cmds);
        }

        if (args.length == 2) {
            if ((args[0].equalsIgnoreCase("hologram") && PredictHologram.hasPermission(sender)) ||
                    (args[0].equalsIgnoreCase("canPunish") && sender.hasPermission("BloodAC.canPunish"))) {
                return filter.apply(Arrays.asList("on", "off"));
            }
            if (args[0].equalsIgnoreCase("prob") && sender.hasPermission("BloodAC.prob")) {
                return filter.apply(Arrays.asList("on", "off"));
            }
            if (args[0].equalsIgnoreCase("monitor") && sender.hasPermission("BloodAC.monitor")) {
                List<String> options = new ArrayList<>(Arrays.asList("on", "off"));
                for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
                return filter.apply(options);
            }
            if (args[0].equalsIgnoreCase("punish") && sender.hasPermission("BloodAC.punish")) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return filter.apply(players);
            }
            if (args[0].equalsIgnoreCase("config") && sender.hasPermission("BloodAC.config")) {
                return filter.apply(new ArrayList<>(BloodAC.getInstance().configManager.getEditableKeys()));
            }
        }

        if (args.length == 3) {
            if (args[0].equalsIgnoreCase("monitor") && sender.hasPermission("BloodAC.monitor")
                    && !args[1].equalsIgnoreCase("on") && !args[1].equalsIgnoreCase("off")) {
                return filter.apply(Arrays.asList("on", "off"));
            }
            if (args[0].equalsIgnoreCase("config") && sender.hasPermission("BloodAC.config")) {
                ConfigManager config = BloodAC.getInstance().configManager;
                String path = config.resolveKey(args[1]);
                if (path != null && !config.isProtectedKey(path)) {
                    String current = config.getString(path);
                    if (current != null && (current.equalsIgnoreCase("true") || current.equalsIgnoreCase("false"))) {
                        return filter.apply(Arrays.asList("true", "false"));
                    }
                    if (path.equalsIgnoreCase("language")) {
                        return filter.apply(Arrays.asList("en", "ru"));
                    }
                }
            }
        }

        return null;
    }
}
