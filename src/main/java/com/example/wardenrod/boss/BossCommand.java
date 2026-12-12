package com.example.wardenrod.boss;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * /wardenboss spawn [player | x y z [world]]   – summon the Sculk Tyrant
 * /wardenboss settings                         – HP / damage GUI (players)
 * /wardenboss kill                             – banish the active Tyrant
 * /wardenboss status                           – where is it, how much HP
 */
public final class BossCommand implements TabExecutor {

    private final BossManager manager;

    public BossCommand(BossManager manager) {
        this.manager = manager;
    }

    private static void msg(CommandSender s, String text, NamedTextColor color) {
        s.sendMessage(Component.text(text, color));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd,
                             @NotNull String label, @NotNull String[] args) {
        String sub = args.length == 0 ? (sender instanceof Player ? "settings" : "status") : args[0].toLowerCase();
        switch (sub) {
            case "settings", "gui" -> {
                if (!(sender instanceof Player p)) {
                    msg(sender, "Only players can open the settings GUI. Edit boss.health / boss.damage-multiplier in config.yml.", NamedTextColor.RED);
                    return true;
                }
                p.openInventory(new BossSettingsGui(manager).getInventory());
            }
            case "spawn", "summon" -> {
                Location at = spawnLocation(sender, label, args);
                if (at == null) return true;
                if (!manager.spawn(at)) msg(sender, "A Sculk Tyrant is already alive. Use /" + label + " kill first.", NamedTextColor.RED);
                else msg(sender, "The Sculk Tyrant is rising...", NamedTextColor.DARK_AQUA);
            }
            case "kill", "banish" -> {
                if (!manager.kill()) msg(sender, "No Sculk Tyrant is alive.", NamedTextColor.GRAY);
            }
            case "status", "info" -> msg(sender, manager.status(), NamedTextColor.AQUA);
            default -> msg(sender, "Usage: /" + label + " <spawn [player | x y z [world]] | settings | kill | status>", NamedTextColor.RED);
        }
        return true;
    }

    private Location spawnLocation(CommandSender sender, String label, String[] args) {
        if (args.length >= 4) {
            try {
                double x = Double.parseDouble(args[1]), y = Double.parseDouble(args[2]), z = Double.parseDouble(args[3]);
                World world = args.length >= 5 ? Bukkit.getWorld(args[4])
                        : sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
                if (world == null) {
                    msg(sender, "Unknown world '" + args[4] + "'.", NamedTextColor.RED);
                    return null;
                }
                return new Location(world, x, y, z);
            } catch (NumberFormatException e) {
                msg(sender, "Coordinates must be numbers.", NamedTextColor.RED);
                return null;
            }
        }
        if (args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                msg(sender, "Player '" + args[1] + "' is not online.", NamedTextColor.RED);
                return null;
            }
            return target.getLocation();
        }
        if (sender instanceof Player p) return p.getLocation();
        msg(sender, "Console usage: /" + label + " spawn <player> or /" + label + " spawn <x> <y> <z> [world]", NamedTextColor.RED);
        return null;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("spawn", "settings", "kill", "status")) {
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        }
        return out;
    }
}
