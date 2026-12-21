package com.lostworld.practicelite.command;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.gui.Menus;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.match.Match;
import com.lostworld.practicelite.stats.StatsManager;
import com.lostworld.practicelite.tier.Tier;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /duel, /spectate, /pvpstats, /elotop, /pvplobby, /cosmeticos (solo en los mundos de practica) */
public class PlayerCommands implements CommandExecutor, TabCompleter {

    private final PracticePlugin plugin;

    public PlayerCommands(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo los jugadores pueden usar este comando.");
            return true;
        }
        if (!plugin.isPracticeWorld(p.getWorld())) {
            Text.error(p, "Los comandos de PvP solo funcionan en los mundos <white>" + plugin.lobbyWorldName()
                    + "</white> y <white>" + plugin.arenaWorldName() + "</white>.");
            return true;
        }
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "duel" -> duel(p, args);
            case "cosmeticos" -> p.performCommand("menu");
            case "party" -> party(p, args);
            case "spectate" -> spectate(p, args);
            case "pvpstats" -> stats(p, args);
            case "elotop" -> top(p, args);
            case "pvplobby" -> pvpLobby(p);
            case "salir" -> leaveMatch(p);
            case "leavequeue" -> leaveQueue(p);
            default -> { }
        }
        return true;
    }

    // ---------------- /duel ----------------

    private void duel(Player p, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(p);
            return;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        if (first.equals("accept")) {
            plugin.challenges().accept(p, args.length > 1 ? args[1] : null);
            return;
        }
        if (first.equals("deny")) {
            plugin.challenges().deny(p, args.length > 1 ? args[1] : null);
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            Text.error(p, "No encontre al jugador '" + Text.escape(args[0]) + "'. Usa <white>/duel help</white> para ver los comandos.");
            return;
        }
        if (args.length >= 2) {
            Kit kit = plugin.kits().get(args[1]);
            if (kit == null) {
                Text.error(p, "Ese kit no existe.");
                return;
            }
            plugin.challenges().send(p, target, kit);
        } else {
            Menus.kitSelect(plugin, p, "<gold>Reto a " + Text.escape(target.getName()),
                    kit -> plugin.challenges().send(p, target, kit));
        }
    }

    private void sendHelp(Player p) {
        p.sendMessage(Text.mm("<gradient:#55ff55:#00aa00><bold>AYUDA PvP</bold></gradient>"));
        helpLine(p, "/duel JUGADOR [kit]", "Retar a un jugador a un duelo 1v1");
        helpLine(p, "/duel accept | deny", "Responder a un reto");
        helpLine(p, "/spectate [jugador]", "Menu de partidas en curso o espectar a alguien");
        helpLine(p, "/pvpstats [jugador]", "Ver victorias, derrotas y ELO");
        helpLine(p, "/party", "Party: create, invite, accept, leave, kick, list (hasta 6 jugadores)");
        helpLine(p, "/skywars", "Entrar a la cola de SkyWars");
        helpLine(p, "/elotop", "Top de ELO global");
        helpLine(p, "/ffa", "Entrar a la arena FFA. Sal con /salir");
        helpLine(p, "/cosmeticos", "Trims de armadura segun tu rango");
        helpLine(p, "/leavequeue", "Salir de la cola de busqueda");
        helpLine(p, "/pvplobby", "Abandonar partida o cola y volver al lobby");
        helpLine(p, "/salir", "Si ya te eliminaron (o estas espectando), volver al lobby a jugar otra cosa");
        p.sendMessage(Text.mm("<gray>Tip: casi todo se hace con los items del lobby (colas, FFA, editor de kits, espectar).</gray>"));
        plugin.pro().hint(p);
        if (p.hasPermission("practice.admin")) {
            p.sendMessage(Text.mm("<gold><bold>ADMIN</bold></gold>"));
            helpLine(p, "/practice", "Arenas, kits, lobby, diagnostico (doctor), forceend, matches, reload");
        }
    }

    private void helpLine(Player p, String cmd, String desc) {
        p.sendMessage(Text.mm("<dark_gray>▪</dark_gray> <yellow>" + Text.escape(cmd) + "</yellow> <gray>" + desc));
    }

    // ---------------- /party ----------------

    private void party(Player p, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("menu")) {
            Menus.party(plugin, p);
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> plugin.parties().create(p);
            case "leave" -> {
                plugin.parties().leave(p);
                if (plugin.isLobbyWorld(p.getWorld()) && !plugin.matches().isInMatch(p.getUniqueId())) plugin.lobby().giveItems(p);
            }
            case "disband" -> plugin.parties().disband(p);
            case "accept" -> plugin.parties().accept(p, args.length > 1 ? args[1] : null);
            case "invite", "kick" -> {
                if (args.length < 2) {
                    Text.error(p, "Uso: /party " + args[0] + " <jugador>");
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    Text.error(p, "Jugador no encontrado.");
                    return;
                }
                if (args[0].equalsIgnoreCase("invite")) plugin.parties().invite(p, target);
                else plugin.parties().kick(p, target);
            }
            case "list" -> {
                com.lostworld.practicelite.party.Party party = plugin.parties().get(p.getUniqueId());
                if (party == null) {
                    Text.error(p, "No estas en ninguna party.");
                    return;
                }
                List<String> names = new ArrayList<>();
                for (UUID id : party.members()) {
                    Player m = Bukkit.getPlayer(id);
                    names.add((party.isLeader(id) ? "👑 " : "") + (m != null ? m.getName() : "?"));
                }
                Text.info(p, "Party: <white>" + String.join("<gray>, </gray>", names));
            }
            default -> Text.info(p, "Uso: /party <create|invite|accept|leave|disband|kick|list|menu>");
        }
    }

    // ---------------- /spectate ----------------

    private void spectate(Player p, String[] args) {
        if (!plugin.isLobbyWorld(p.getWorld()) || plugin.matches().isInMatch(p.getUniqueId())) {
            Text.error(p, "Solo puedes espectar desde el lobby PvP.");
            return;
        }
        if (args.length == 0) {
            Menus.spectate(plugin, p);
            return;
        }
        Match m = plugin.matches().findByPlayerName(args[0]);
        if (m == null) {
            Text.error(p, "Ese jugador no esta en una partida.");
            return;
        }
        plugin.matches().spectate(p, m);
    }

    // ---------------- /pvpstats /elotop ----------------

    private void stats(Player p, String[] args) {
        UUID id;
        String name;
        if (args.length > 0) {
            Player online = Bukkit.getPlayerExact(args[0]);
            id = online != null ? online.getUniqueId() : plugin.stats().findIdByName(args[0]);
            if (id == null) {
                Text.error(p, "No hay estadisticas de ese jugador.");
                return;
            }
            name = online != null ? online.getName() : args[0];
        } else {
            id = p.getUniqueId();
            name = p.getName();
        }
        StatsManager.PlayerStats ps = plugin.stats().peek(id);
        Tier tier = plugin.tiers().tierOf(id);
        Text.info(p, "<gold>Estadisticas de <white>" + Text.escape(name) + "</white>");
        Text.info(p, " Rango: " + tier.mini() + " <white>" + tier.name() + "</white> <gray>| ELO global:</gray> <yellow>"
                + plugin.stats().globalElo(id));
        Text.info(p, " <green>" + (ps == null ? 0 : ps.wins) + " victorias</green> <gray>/</gray> <red>"
                + (ps == null ? 0 : ps.losses) + " derrotas</red>");
    }

    private void top(Player p, String[] args) {
        if (args.length == 0) {
            Menus.tops(plugin, p);
            return;
        }
        List<Map.Entry<UUID, StatsManager.PlayerStats>> top = plugin.stats().topGlobal(10);
        if (top.isEmpty()) {
            Text.info(p, "Nadie tiene ELO todavia.");
            return;
        }
        Text.info(p, "<gold>Top ELO global");
        int pos = 1;
        for (Map.Entry<UUID, StatsManager.PlayerStats> e : top) {
            int elo = plugin.stats().globalElo(e.getKey());
            Tier t = plugin.tiers().forElo(elo);
            Text.info(p, " <yellow>" + pos++ + ".</yellow> <white>" + Text.escape(e.getValue().name) + "</white> "
                    + t.mini() + " <gray>-</gray> <gold>" + elo);
        }
    }

    // ---------------- /leavequeue ----------------

    private void leaveQueue(Player p) {
        if (!plugin.queues().isQueued(p.getUniqueId())) {
            Text.error(p, "No estas en ninguna cola.");
            return;
        }
        plugin.queues().leave(p, true);
        plugin.lobby().giveItems(p);
    }

    // ---------------- /pvplobby ----------------

    private void pvpLobby(Player p) {
        UUID id = p.getUniqueId();
        if (plugin.ffa().isIn(id)) {
            plugin.ffa().leave(p, true); // si esta en combate le avisa y no lo saca
            return;
        }
        plugin.queues().leave(p, false);
        Match m = plugin.matches().get(id);
        if (m != null) m.handleLeave(p);
        plugin.lobby().sendToLobby(p);
        Text.info(p, "Estas en el lobby PvP." + (plugin.parties().get(p.getUniqueId()) != null
                ? " Sigues en tu party: cuando el lider inicie otra partida entraras si estas en el lobby." : ""));
    }

    // ---------------- /salir ----------------

    /**
     * Sale de la partida SIN abandonar a su equipo: solo si ya lo eliminaron (o esta espectando).
     */
    private void leaveMatch(Player p) {
        if (plugin.ffa().isIn(p.getUniqueId())) {
            plugin.ffa().leave(p, true);
            return;
        }
        Match m = plugin.matches().get(p.getUniqueId());
        if (m == null) {
            pvpLobby(p);
            return;
        }
        String reason = m.leaveBlockReason(p.getUniqueId());
        if (reason != null) {
            Text.error(p, reason);
            return;
        }
        if (m.isSpectator(p.getUniqueId())) m.handleLeave(p);
        else m.leaveAfterDeath(p);
        plugin.lobby().sendToLobby(p);
        Text.info(p, "Estas en el lobby PvP.");
    }

    // ---------------- tab ----------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (sender instanceof Player tp && !plugin.isPracticeWorld(tp.getWorld())) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            switch (name) {
                case "duel" -> {
                    out.addAll(List.of("help", "accept", "deny"));
                    Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
                }
                case "elotop" -> out.add("global");
                case "party" -> out.addAll(List.of("create", "invite", "accept", "leave", "disband", "kick", "list", "menu"));
                case "spectate" -> Bukkit.getOnlinePlayers().forEach(pl -> {
                    if (plugin.matches().isInMatch(pl.getUniqueId())) out.add(pl.getName());
                });
                case "pvpstats" -> Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
                default -> { }
            }
        } else if (args.length == 2) {
            if (name.equals("duel")) plugin.kits().all().forEach(k -> out.add(k.name()));
            if (name.equals("party") && List.of("invite", "kick", "accept").contains(args[0].toLowerCase(Locale.ROOT))) {
                Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
