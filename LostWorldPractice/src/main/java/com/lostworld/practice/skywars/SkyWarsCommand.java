package com.lostworld.practice.skywars;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /skywars (alias /sw): join, leave, stats, top. */
public class SkyWarsCommand implements CommandExecutor, TabCompleter {

    private final PracticePlugin plugin;

    public SkyWarsCommand(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join", "jugar" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return true;
                }
                plugin.skywars().join(p);
            }
            case "leave", "salir" -> {
                if (!(sender instanceof Player p)) return true;
                if (!plugin.queues().isQueued(p.getUniqueId())) {
                    Text.error(p, "No estas en ninguna cola.");
                    return true;
                }
                plugin.queues().leave(p, true);
                plugin.lobby().giveItems(p);
            }
            case "stats" -> {
                SkyWarsStats.Row r;
                String who;
                if (args.length > 1) {
                    who = args[1];
                    Player online = Bukkit.getPlayerExact(who);
                    r = online != null ? plugin.skywars().stats().peek(online.getUniqueId()) : plugin.skywars().stats().findByName(who);
                } else if (sender instanceof Player p) {
                    who = p.getName();
                    r = plugin.skywars().stats().peek(p.getUniqueId());
                } else {
                    Text.error(sender, "Uso: /skywars stats JUGADOR");
                    return true;
                }
                if (r == null) {
                    Text.info(sender, Text.escape(who) + " todavia no jugo SkyWars.");
                    return true;
                }
                double kd = r.deaths == 0 ? r.kills : (double) r.kills / r.deaths;
                Text.info(sender, "<aqua><bold>SkyWars</bold></aqua> <white>" + Text.escape(r.name) + "</white>");
                Text.info(sender, "Victorias: <green>" + r.wins + "</green> <dark_gray>|</dark_gray> Partidas: <white>" + r.games
                        + "</white> <dark_gray>|</dark_gray> Kills: <yellow>" + r.kills + "</yellow> <dark_gray>|</dark_gray> Muertes: <red>"
                        + r.deaths + "</red> <dark_gray>|</dark_gray> K/D: <white>" + String.format(Locale.ROOT, "%.2f", kd));
            }
            case "top" -> {
                List<SkyWarsStats.Row> top = plugin.skywars().stats().topWins(10);
                if (top.isEmpty()) {
                    Text.info(sender, "Todavia nadie gano una partida de SkyWars.");
                    return true;
                }
                Text.info(sender, "<aqua><bold>Top SkyWars</bold></aqua> <gray>(victorias)");
                int i = 1;
                for (SkyWarsStats.Row r : top) {
                    Text.info(sender, "<gold>#" + i++ + "</gold> <white>" + Text.escape(r.name) + "</white> <gray>- "
                            + r.wins + " victorias, " + r.kills + " kills");
                }
            }
            default -> {
                Text.info(sender, "<white>/skywars join</white> - entrar a la cola de SkyWars (desde el lobby PvP)");
                Text.info(sender, "<white>/skywars leave</white> - salir de la cola");
                Text.info(sender, "<white>/skywars stats [jugador]</white> | <white>/skywars top</white>");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("join", "leave", "stats", "top"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("stats")) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
