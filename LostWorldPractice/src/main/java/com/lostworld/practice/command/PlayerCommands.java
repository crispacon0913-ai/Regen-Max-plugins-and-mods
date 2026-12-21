package com.lostworld.practice.command;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.gui.Menus;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.party.Party;
import com.lostworld.practice.stats.StatsManager;
import com.lostworld.practice.tier.Tier;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /duel, /party, /spectate, /pvpstats, /elotop, /pvplobby (solo en los mundos de practica) */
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
        // v2.5.0: /party funciona en todos los mundos (la party tambien entra junta a los minijuegos)
        if (!plugin.isPracticeWorld(p.getWorld()) && !cmd.getName().equalsIgnoreCase("event") && !cmd.getName().equalsIgnoreCase("party") && !cmd.getName().equalsIgnoreCase("p")
                && !cmd.getName().equalsIgnoreCase("pvplobby")) { // v2.5.1: /pvplobby es la entrada a Arena PvP desde cualquier mundo
            Text.error(p, "Los comandos de PvP solo funcionan en los mundos <white>" + plugin.lobbyWorldName()
                    + "</white> y <white>" + plugin.arenaWorldName() + "</white>.");
            return true;
        }
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "duel" -> duel(p, args);
            case "party" -> party(p, args);
            case "p" -> {
                if (args.length == 0) Text.info(p, "Chat de party: <white>/p <mensaje></white>");
                else plugin.parties().chat(p, String.join(" ", args));
            }
            case "spectate" -> spectate(p, args);
            case "pvpstats" -> stats(p, args);
            case "elotop" -> top(p, args);
            case "pvplobby" -> pvpLobby(p);
            case "salir" -> leaveMatch(p);
            case "leavequeue" -> leaveQueue(p);
            case "event" -> event(p, args);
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
        helpLine(p, "/party", "Menu de party (create, invite, accept, leave, kick, list)");
        helpLine(p, "/spectate [jugador]", "Menu de partidas en curso o espectar a alguien");
        helpLine(p, "/pvpstats [jugador]", "Ver victorias, derrotas y ELO");
        helpLine(p, "/elotop [kit]", "Menu con los tops de ELO de cada modo (o el top de un kit en el chat)");
        helpLine(p, "/event join | leave | info | status", "Unirte a un evento abierto, salir de la sala o ver su estado");
        helpLine(p, "/ffa [arena]", "Entrar a una arena FFA (Crystal, NethPot, UHC). Sal con /salir");
        helpLine(p, "/leavequeue", "Salir de la cola de busqueda");
        helpLine(p, "/pvplobby", "Abandonar partida o cola y volver al lobby");
        helpLine(p, "/salir", "Si ya te eliminaron (o estas espectando), volver al lobby a jugar otra cosa");
        p.sendMessage(Text.mm("<gray>Tip: casi todo se hace con los items del lobby (colas, party, editor de kits, espectar).</gray>"));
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
            if (!plugin.isPracticeWorld(p.getWorld())) { // el menu de party es del lobby PvP (colas de party)
                Text.info(p, "Party: <white>/party create</white>, <white>invite <jugador></white>, <white>accept</white>, <white>leave</white>, <white>list</white>. Tu party entra contigo a los minijuegos.");
                return;
            }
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
            case "deny" -> plugin.parties().deny(p, args.length > 1 ? args[1] : null);
            case "chat" -> {
                if (args.length < 2) Text.error(p, "Uso: /party chat <mensaje>  (o /p <mensaje>)");
                else plugin.parties().chat(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "invite", "kick", "promote" -> {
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
                else if (args[0].equalsIgnoreCase("promote")) plugin.parties().promote(p, target);
                else plugin.parties().kick(p, target);
            }
            case "list" -> {
                Party party = plugin.parties().get(p.getUniqueId());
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
            default -> Text.info(p, "Uso: /party <create|invite|accept|deny|leave|disband|kick|promote|chat|list|menu>");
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
        for (Kit k : plugin.kits().all()) {
            if (!k.hasItems() || plugin.events().isEventKit(k.name())) continue;
            Text.info(p, "  <white>" + k.name() + "</white>: <yellow>" + plugin.stats().elo(id, k.name()) + " ELO");
        }
    }

    private void top(Player p, String[] args) {
        if (args.length == 0) {
            Menus.tops(plugin, p);
            return;
        }
        if (args[0].equalsIgnoreCase("global")) {
            List<Map.Entry<UUID, StatsManager.PlayerStats>> top = plugin.stats().topGlobal(10);
            if (top.isEmpty()) {
                Text.info(p, "Nadie tiene ELO todavia.");
                return;
            }
            Text.info(p, "<gold>Top ELO global <gray>(promedio de todos los modos)</gray>");
            int pos = 1;
            for (Map.Entry<UUID, StatsManager.PlayerStats> e : top) {
                int elo = plugin.stats().globalElo(e.getKey());
                Tier t = plugin.tiers().forElo(elo);
                Text.info(p, " <yellow>" + pos++ + ".</yellow> <white>" + Text.escape(e.getValue().name) + "</white> "
                        + t.mini() + " <gray>-</gray> <gold>" + elo);
            }
            return;
        }
        String kitName = args[0];
        List<Map.Entry<UUID, StatsManager.PlayerStats>> top = plugin.stats().top(kitName, 10);
        if (top.isEmpty()) {
            Text.info(p, "Nadie tiene ELO en <white>" + Text.escape(kitName) + "</white> todavia.");
            return;
        }
        Text.info(p, "<gold>Top ELO - <white>" + Text.escape(kitName));
        int pos = 1;
        for (Map.Entry<UUID, StatsManager.PlayerStats> e : top) {
            Text.info(p, " <yellow>" + pos++ + ".</yellow> <white>" + Text.escape(e.getValue().name) + "</white> <gray>-</gray> <gold>"
                    + e.getValue().elo.get(kitName.toLowerCase(Locale.ROOT)));
        }
    }

    // ---------------- /event ----------------

    private boolean canHost(Player p) {
        return p.hasPermission("practice.events.host") || p.hasPermission("practice.admin");
    }

    private void event(Player p, String[] args) {
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        if (!plugin.isPracticeWorld(p.getWorld()) && !sub.equals("join") && !sub.equals("status")) {
            Text.error(p, "Ese subcomando solo funciona en los mundos de PvP. Desde cualquier mundo puedes usar /event join.");
            return;
        }
        switch (sub) {
            case "join" -> plugin.events().join(p);
            case "info" -> plugin.events().sendInfo(p);
            case "set" -> {
                if (args.length >= 2 && List.of("info", "desc", "lancha", "bomba").contains(args[1].toLowerCase(Locale.ROOT))) {
                    com.lostworld.practice.event.EventIntroCommands.handle(plugin, p, java.util.Arrays.copyOfRange(args, 1, args.length));
                } else if (p.hasPermission("practice.admin")) {
                    com.lostworld.practice.event.EventIntroCommands.help(p);
                } else {
                    Text.error(p, "No tienes permiso para configurar eventos.");
                }
            }
            case "leave" -> plugin.events().leave(p, true);
            case "start" -> {
                if (!canHost(p)) {
                    Text.error(p, "No tienes permiso para iniciar eventos.");
                    return;
                }
                if (args.length >= 2) {
                    if (args[1].equalsIgnoreCase("now")) plugin.events().startNow(p);
                    else plugin.events().open(p, args[1]);
                } else {
                    Menus.eventStart(plugin, p);
                }
            }
            case "stop" -> {
                if (!canHost(p)) {
                    Text.error(p, "No tienes permiso para detener eventos.");
                    return;
                }
                plugin.events().stopActive(p);
            }
            default -> plugin.events().status(p);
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
        if (plugin.lobby().lobbyLocation() == null) {
            Text.error(p, "El lobby PvP no esta listo (el mundo " + plugin.lobbyWorldName() + " no esta cargado).");
            return;
        }
        plugin.lobby().sendToLobby(p);
        Text.info(p, "Estas en el lobby PvP.");
    }

    // ---------------- /salir ----------------

    /**
     * Sale de la partida SIN abandonar a su equipo: solo si ya lo eliminaron (o esta espectando).
     * Ideal en parties: mueres, vuelves al lobby y entras de nuevo cuando el lider inicie otra partida.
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
        Text.info(p, "Estas en el lobby PvP." + (plugin.parties().get(p.getUniqueId()) != null
                ? " Sigues en tu party: cuando el lider inicie otra partida entraras si estas en el lobby." : ""));
    }

    // ---------------- tab ----------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (sender instanceof Player tp && !plugin.isPracticeWorld(tp.getWorld()) && !cmd.getName().equalsIgnoreCase("event")
                && !cmd.getName().equalsIgnoreCase("party") && !cmd.getName().equalsIgnoreCase("p")) {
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
                case "party" -> out.addAll(List.of("create", "invite", "accept", "deny", "leave", "disband", "kick", "promote", "chat", "list", "menu"));
                case "event" -> {
                    out.addAll(List.of("join", "leave", "info", "status", "start", "stop"));
                    if (sender.hasPermission("practice.admin")) out.add("set");
                }
                case "elotop" -> {
                    out.add("global");
                    plugin.kits().all().forEach(k -> out.add(k.name()));
                }
                case "spectate" -> Bukkit.getOnlinePlayers().forEach(pl -> {
                    if (plugin.matches().isInMatch(pl.getUniqueId())) out.add(pl.getName());
                });
                case "pvpstats" -> Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
                default -> { }
            }
        } else if (args.length == 2) {
            if (name.equals("duel")) plugin.kits().all().forEach(k -> out.add(k.name()));
            if (name.equals("event") && args[0].equalsIgnoreCase("set") && sender.hasPermission("practice.admin")) {
                out.addAll(List.of("info", "desc", "lancha", "bomba"));
            }
            if (name.equals("event") && args[0].equalsIgnoreCase("start")) {
                out.add("now");
                plugin.events().all().forEach(d -> out.add(d.id));
            }
            if (name.equals("party") && List.of("invite", "kick", "accept", "deny", "promote").contains(args[0].toLowerCase(Locale.ROOT))) {
                Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            }
        }
        if (name.equals("event") && args.length >= 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission("practice.admin")) {
            if (args.length == 3) {
                plugin.events().all().forEach(d -> out.add(d.id));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("info")) {
                var d = plugin.events().get(args[2]);
                int next = d == null || d.scenes.isEmpty() ? 1 : d.scenes.lastKey() + 1;
                for (int i = 1; i <= next; i++) {
                    out.add("pos" + i);
                    out.add(String.valueOf(i));
                }
                out.addAll(List.of("list", "tp", "remove", "clear", "preview"));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("desc")) {
                out.addAll(List.of("list", "clear"));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("lancha")) {
                var d = plugin.events().get(args[2]);
                int next = d == null || d.lanes.isEmpty() ? 1 : d.lanes.lastKey() + 1;
                for (int i = 1; i <= next; i++) out.add(String.valueOf(i));
                out.add("list");
            } else if (args.length == 5 && args[1].equalsIgnoreCase("lancha")) {
                out.addAll(List.of("esquina1", "esquina2", "llegada", "boton", "equipo", "ver", "test", "remove"));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("bomba")) {
                out.addAll(List.of("add", "list", "remove", "clear", "tp", "cada", "dano", "cantidad", "dispersion", "radio"));
            } else if (args.length == 5 && args[3].toLowerCase(Locale.ROOT).startsWith("pos")) {
                out.addAll(List.of("3s", "5s", "8s", "10s"));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
