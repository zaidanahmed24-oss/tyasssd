package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * /rods                             - player: open the GUI
 * /rods open <player>               - open the GUI for someone (works from console)
 * /rods give <player> <type>        - give a rod directly (works from console)
 *   types: kit, cart, wind, warden, army, nazdragon
 */
public final class WardenRodCommand implements TabExecutor {

    /** "kit|cart|wind|warden|army|nazdragon" */
    private static final String TYPES = String.join("|",
            java.util.Arrays.stream(RodType.values()).map(t -> t.name().toLowerCase()).toList());

    private final RodItem rodItem;

    public WardenRodCommand(RodItem rodItem) {
        this.rodItem = rodItem;
    }

    private static void err(CommandSender s, String msg) {
        s.sendMessage(Component.text(msg, NamedTextColor.RED));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd,
                             @NotNull String label, @NotNull String[] args) {

        if (args.length == 0) {
            if (sender instanceof Player p) {
                p.openInventory(new RodGui().getInventory());
            } else {
                sender.sendMessage(Component.text("Console usage: /" + label
                        + " open <player>  |  /" + label + " give <player> <" + TYPES + ">", NamedTextColor.YELLOW));
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("open")) {
            Player target = resolveTarget(sender, label, args, 1);
            if (target == null) return true;
            target.openInventory(new RodGui().getInventory());
            if (target != sender) {
                sender.sendMessage(Component.text("Opened the rods GUI for " + target.getName() + ".", NamedTextColor.GREEN));
            }
            return true;
        }

        if (sub.equals("give")) {
            // /rods give <player> <type>   or (player) /rods give <type>
            RodType type;
            Player target;
            if (args.length >= 3) {
                type = RodType.fromString(args[2]);
                target = resolveTarget(sender, label, args, 1);
            } else if (args.length == 2 && RodType.fromString(args[1]) != null && sender instanceof Player p) {
                type = RodType.fromString(args[1]);
                target = p;
            } else {
                err(sender, "Usage: /" + label + " give <player> <" + TYPES + ">");
                return true;
            }
            if (target == null) return true;
            if (type == null) {
                err(sender, "Unknown rod. Use one of: " + TYPES.replace("|", ", "));
                return true;
            }
            var leftover = target.getInventory().addItem(rodItem.create(type));
            leftover.values().forEach(i -> target.getWorld().dropItemNaturally(target.getLocation(), i));
            target.sendMessage(Component.text("You received a " + type.displayName + ".", type.color));
            if (target != sender) {
                sender.sendMessage(Component.text("Gave a " + type.displayName + " to " + target.getName() + ".", NamedTextColor.GREEN));
            }
            return true;
        }

        err(sender, "Usage: /" + label + " [open <player> | give <player> <" + TYPES + ">]");
        return true;
    }

    /** Player named at args[index], or the sender themself if no name given. */
    private Player resolveTarget(CommandSender sender, String label, String[] args, int index) {
        if (args.length > index) {
            if (!sender.hasPermission("rods.others")) {
                err(sender, "You don't have permission to target other players.");
                return null;
            }
            Player p = Bukkit.getPlayerExact(args[index]);
            if (p == null) err(sender, "Player '" + args[index] + "' is not online.");
            return p;
        }
        if (sender instanceof Player p) return p;
        err(sender, "Console must name a player: /" + label + " " + args[0] + " <player>");
        return null;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("open", "give")) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2 && sender.hasPermission("rods.others")) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            for (RodType t : RodType.values()) {
                String n = t.name().toLowerCase();
                if (n.startsWith(args[2].toLowerCase())) out.add(n);
            }
        }
        return out;
    }
}
