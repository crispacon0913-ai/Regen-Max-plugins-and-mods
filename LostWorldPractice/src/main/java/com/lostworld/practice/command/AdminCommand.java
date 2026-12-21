package com.lostworld.practice.command;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.arena.Arena;
import com.lostworld.practice.arena.ArenaManager;
import com.lostworld.practice.listener.PracticeListener;
import com.lostworld.practice.util.Items;
import com.lostworld.practice.kit.BlockRule;
import com.lostworld.practice.kit.DeathDrops;
import com.lostworld.practice.gui.AdminMenus;
import com.lostworld.practice.event.EventDef;
import com.lostworld.practice.event.EventManager;
import com.lostworld.practice.kit.Kit;
import org.bukkit.block.Block;
import com.lostworld.practice.match.Match;
import com.lostworld.practice.stats.StatsManager;
import com.lostworld.practice.tier.Tier;
import org.bukkit.OfflinePlayer;
import java.util.UUID;
import com.lostworld.practice.match.MatchType;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class AdminCommand implements CommandExecutor, TabCompleter {

    private final PracticePlugin plugin;

    public AdminCommand(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("practice.admin")) {
            Text.error(sender, "No tienes permiso.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("mundos")) { // funciona desde cualquier mundo
            plugin.mundos().comando(sender, args);
            return true;
        }
        if (sender instanceof Player gp && !plugin.isPracticeWorld(gp.getWorld())) {
            Text.error(sender, "Los comandos de PvP solo funcionan en los mundos " + plugin.lobbyWorldName()
                    + " y " + plugin.arenaWorldName() + " (desde la consola si funcionan).");
            return true;
        }
        if (args.length == 0) {
            help(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "setlobby" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return true;
                }
                plugin.arenas().setLobby(LocRef.of(p.getLocation()));
                Text.ok(p, "Spawn del lobby PvP guardado.");
                if (!plugin.isLobbyWorld(p.getWorld())) {
                    Text.error(p, "Ojo: este mundo (" + p.getWorld().getName() + ") no coincide con worlds.lobby ("
                            + plugin.lobbyWorldName() + ") en config.yml.");
                }
            }
            case "reload" -> {
                plugin.reloadAll();
                Text.ok(sender, "Configuracion y kits recargados.");
            }
            case "arena" -> arena(sender, args);
            case "kit" -> kit(sender, args);
            case "forceend" -> {
                if (args.length < 2) {
                    Text.error(sender, "Uso: /practice forceend <jugador>");
                    return true;
                }
                Match m = plugin.matches().findByPlayerName(args[1]);
                if (m == null) {
                    Text.error(sender, "Ese jugador no esta en una partida.");
                    return true;
                }
                m.abort();
                Text.ok(sender, "Partida cancelada.");
            }
            case "doctor" -> doctor(sender);
            case "tops", "leaderboards" -> tops(sender, args);
            case "holo", "holograma", "hologram" -> holo(sender, args);
            case "elo" -> elo(sender, args);
            case "eventos", "events" -> eventos(sender, args);
            case "skywars", "sw" -> new com.lostworld.practice.skywars.SkyWarsAdmin(plugin).handle(sender, args);
            case "armas", "guns" -> plugin.guns().command(sender, args);
            case "ffa" -> plugin.ffaCommands().admin(sender, args);
            case "almas", "progreso" -> plugin.progress().admin(sender, args);
            case "matches" -> {
                Text.info(sender, "Partidas activas: " + plugin.matches().all().size());
                for (Match m : plugin.matches().all()) {
                    Text.info(sender, " - " + m.arena().name() + " | " + m.type().display() + " | " + m.kit().name()
                            + " | " + m.state() + " | jugadores: " + m.participants().size());
                }
            }
            default -> help(sender);
        }
        return true;
    }

    // =====================================================================
    //  ELO manual
    // =====================================================================

    // =====================================================================
    //  Eventos
    // =====================================================================

    private void eventosHelp(CommandSender s) {
        Text.info(s, "<white>/practice eventos create|delete|info NOMBRE</white> | <white>list</white>");
        Text.info(s, "<white>... arena NOMBRE ARENA</white> (la arena necesita center y de preferencia region)");
        Text.info(s, "<white>... team NOMBRE blue|red name TEXTO</white> | <white>kit NOMBRE blue|red KIT</white>");
        Text.info(s, "<white>... spawn add|remove|list|clear|tp NOMBRE blue|red [n]</white> (zonas de spawn de cada equipo)");
        Text.info(s, "<white>... objective NOMBRE destroyblock blue|red [vida]</white> (mirando el bloque) | <white>eliminate blue|red</white> | <white>list</white> | <white>clear</white>");
        Text.info(s, "<white>... set NOMBRE respawns|respawn-delay|protection|time-limit|on-timeout|min-players|max-players|spawn-radius|display|hunger|natural-regen VALOR</white>");
        Text.info(s, "Presentacion antes de empezar: <white>/event set info NOMBRE pos1 5s</white> y <white>/event set info NOMBRE 1 TEXTO</white> (ver /event set)");
        Text.info(s, "Para iniciarlo: <white>/event start NOMBRE</white> (hosts con permiso practice.events.host)");
    }

    private static int parseSeconds(String v) {
        String s = v.trim().toLowerCase(Locale.ROOT);
        if (s.equals("0") || s.equals("off") || s.equals("none")) return 0;
        if (s.endsWith("m")) return Integer.parseInt(s.substring(0, s.length() - 1)) * 60;
        if (s.endsWith("s")) return Integer.parseInt(s.substring(0, s.length() - 1));
        return Integer.parseInt(s);
    }

    private void eventos(CommandSender sender, String[] args) {
        EventManager em = plugin.events();
        if (args.length < 2) {
            eventosHelp(sender);
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            if (em.all().isEmpty()) {
                Text.info(sender, "No hay eventos todavia. Crea uno con /practice eventos create NOMBRE");
                return;
            }
            for (EventDef d : em.all()) {
                List<String> pr = em.problems(d);
                Text.info(sender, "<white>" + d.id + "</white> " + (pr.isEmpty() ? "<green>listo" : "<red>incompleto (" + pr.size() + ")")
                        + " <gray>- " + d.display);
            }
            return;
        }
        if (sub.equals("spawn")) {
            eventosSpawn(sender, args);
            return;
        }
        if (args.length < 3) {
            Text.error(sender, "Falta el nombre del evento.");
            return;
        }
        String id = args[2];
        if (sub.equals("create")) {
            if (em.get(id) != null) {
                Text.error(sender, "Ya existe un evento con ese nombre.");
                return;
            }
            em.create(id);
            Text.ok(sender, "Evento <white>" + id + "</white> creado. Siguientes pasos: arena, team, kit, spawn add (en cada zona), objective y set.");
            Text.info(sender, "Usa <white>/practice eventos info " + id + "</white> para ver que te falta.");
            return;
        }
        EventDef d = em.get(id);
        if (d == null) {
            Text.error(sender, "No existe ese evento.");
            return;
        }
        switch (sub) {
            case "delete" -> {
                if (em.delete(id)) Text.ok(sender, "Evento eliminado.");
                else Text.error(sender, "No se puede eliminar (esta activo).");
            }
            case "info", "check" -> eventoInfo(sender, d);
            case "arena" -> {
                if (args.length < 4 || plugin.arenas().get(args[3]) == null) {
                    Text.error(sender, "Uso: /practice eventos arena " + d.id + " NOMBRE_DE_ARENA (debe existir).");
                    return;
                }
                d.arena = plugin.arenas().get(args[3]).name();
                em.save();
                Text.ok(sender, "Arena del evento: <white>" + d.arena + "</white>. Esa arena queda reservada para eventos (las colas normales no la usan).");
            }
            case "team" -> {
                if (args.length < 6 || d.team(args[3]) == null || !args[4].equalsIgnoreCase("name")) {
                    Text.error(sender, "Uso: /practice eventos team " + d.id + " blue|red name TEXTO");
                    return;
                }
                d.team(args[3]).name = String.join(" ", Arrays.copyOfRange(args, 5, args.length));
                em.save();
                Text.ok(sender, "Nombre del equipo actualizado.");
            }
            case "kit" -> {
                if (args.length < 5 || d.team(args[3]) == null) {
                    Text.error(sender, "Uso: /practice eventos kit " + d.id + " blue|red KIT");
                    return;
                }
                Kit k = plugin.kits().get(args[4]);
                if (k == null) {
                    Text.error(sender, "Ese kit no existe (crealo con /practice kit save).");
                    return;
                }
                d.team(args[3]).kit = k.name();
                em.save();
                Text.ok(sender, "Kit del equipo " + args[3].toLowerCase(Locale.ROOT) + ": <white>" + k.name() + "</white>.");
            }
            case "set" -> eventoSet(sender, d, args);
            case "objective" -> eventoObjective(sender, d, args);
            default -> eventosHelp(sender);
        }
    }

    private void eventoInfo(CommandSender s, EventDef d) {
        Text.info(s, "<gold>" + d.id + "</gold> <gray>-</gray> " + d.display);
        Text.info(s, "Arena: <white>" + (d.arena == null ? "sin definir" : d.arena) + "</white> | Jugadores: <white>" + d.minPlayers + "-" + d.maxPlayers
                + "</white> | Respawns: <white>" + d.respawns + "</white> (espera " + d.respawnDelay + "s, proteccion " + d.protection + "s)");
        Text.info(s, "Tiempo limite: <white>" + (d.timeLimit > 0 ? d.timeLimit + "s" : "sin limite") + "</white> | Si se acaba: <white>"
                + d.onTimeout + "</white> | Radio de spawn: <white>" + d.spawnRadius + "</white>");
        for (String key : new String[]{"blue", "red"}) {
            EventDef.Team t = d.team(key);
            Text.info(s, " <white>" + key + "</white> (" + t.name + "): kit <white>" + (t.kit == null ? "-" : t.kit) + "</white>, zonas de spawn: <white>"
                    + t.spawns.size() + "</white>" + (t.respawns >= 0 ? ", respawns propios: " + t.respawns : ""));
        }
        if (d.objectives.isEmpty()) Text.info(s, " Objetivos: <red>ninguno</red>");
        for (int i = 0; i < d.objectives.size(); i++) {
            EventDef.Objective o = d.objectives.get(i);
            Text.info(s, " " + (i + 1) + ". " + o.team + " gana al " + (o.type == EventDef.Objective.Type.DESTROY_BLOCK
                    ? "destruir el bloque (vida " + o.hp + ")" : "eliminar a todos los rivales"));
        }
        List<String> problems = plugin.events().problems(d);
        if (problems.isEmpty()) {
            Text.ok(s, "Listo para iniciar: /event start " + d.id);
        } else {
            Text.error(s, "Falta:");
            for (String p : problems) Text.error(s, " - " + p);
        }
    }

    private void eventoSet(CommandSender sender, EventDef d, String[] args) {
        if (args.length < 5) {
            Text.error(sender, "Uso: /practice eventos set " + d.id + " CLAVE VALOR (ver /practice eventos)");
            return;
        }
        String key = args[3].toLowerCase(Locale.ROOT);
        String value = String.join(" ", Arrays.copyOfRange(args, 4, args.length));
        try {
            switch (key) {
                case "display" -> d.display = value;
                case "respawns" -> d.respawns = Math.max(0, Integer.parseInt(value));
                case "respawn-delay" -> d.respawnDelay = Math.max(0, Integer.parseInt(value));
                case "protection" -> d.protection = Math.max(0, Integer.parseInt(value));
                case "min-players" -> d.minPlayers = Math.max(2, Integer.parseInt(value));
                case "max-players" -> d.maxPlayers = Math.max(2, Integer.parseInt(value));
                case "spawn-radius" -> d.spawnRadius = Math.max(0.0, Double.parseDouble(value));
                case "time-limit" -> d.timeLimit = parseSeconds(value);
                case "on-timeout" -> {
                    String v = value.toLowerCase(Locale.ROOT);
                    if (!List.of("blue", "red", "draw").contains(v)) {
                        Text.error(sender, "on-timeout debe ser blue, red o draw.");
                        return;
                    }
                    d.onTimeout = v;
                }
                case "hunger" -> d.hunger = Boolean.parseBoolean(value);
                case "natural-regen" -> d.naturalRegen = Boolean.parseBoolean(value);
                case "blue-respawns" -> d.blue.respawns = Integer.parseInt(value);
                case "red-respawns" -> d.red.respawns = Integer.parseInt(value);
                default -> {
                    Text.error(sender, "Clave desconocida: " + key);
                    return;
                }
            }
        } catch (NumberFormatException ex) {
            Text.error(sender, "Valor invalido para " + key + ".");
            return;
        }
        plugin.events().save();
        Text.ok(sender, key + " actualizado.");
    }

    private void eventoObjective(CommandSender sender, EventDef d, String[] args) {
        if (args.length < 4) {
            Text.error(sender, "Uso: /practice eventos objective " + d.id + " destroyblock|eliminate blue|red | list | clear");
            return;
        }
        String type = args[3].toLowerCase(Locale.ROOT);
        if (type.equals("list")) {
            eventoInfo(sender, d);
            return;
        }
        if (type.equals("clear")) {
            d.objectives.clear();
            plugin.events().save();
            Text.ok(sender, "Objetivos borrados.");
            return;
        }
        if (args.length < 5 || d.team(args[4]) == null) {
            Text.error(sender, "Indica el equipo que GANA con ese objetivo: blue o red.");
            return;
        }
        EventDef.Objective o = new EventDef.Objective();
        o.team = args[4].toLowerCase(Locale.ROOT);
        switch (type) {
            case "destroyblock", "destroyingblock" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores (hay que mirar el bloque).");
                    return;
                }
                Block target = p.getTargetBlockExact(8);
                if (target == null || target.getType().isAir()) {
                    Text.error(sender, "Mira directamente al bloque objetivo (a menos de 8 bloques).");
                    return;
                }
                o.type = EventDef.Objective.Type.DESTROY_BLOCK;
                o.block = LocRef.of(target.getLocation());
                o.hp = plugin.getConfig().getInt("events.default-objective-hp", 20);
                if (args.length > 5) {
                    try {
                        o.hp = Math.max(1, Integer.parseInt(args[5]));
                    } catch (NumberFormatException ex) {
                        Text.error(sender, "La vida debe ser un numero.");
                        return;
                    }
                }
            }
            case "eliminate" -> o.type = EventDef.Objective.Type.ELIMINATE;
            default -> {
                Text.error(sender, "Tipo desconocido. Usa destroyblock o eliminate.");
                return;
            }
        }
        d.objectives.add(o);
        plugin.events().save();
        Text.ok(sender, "Objetivo agregado: " + o.team + " gana al "
                + (o.type == EventDef.Objective.Type.DESTROY_BLOCK ? "destruir el bloque (vida " + o.hp + ")" : "eliminar a todos los rivales") + ".");
    }

    private void eventosSpawn(CommandSender sender, String[] args) {
        if (args.length < 5) {
            Text.error(sender, "Uso: /practice eventos spawn add|remove|list|clear|tp NOMBRE blue|red [n]");
            return;
        }
        String action = args[2].toLowerCase(Locale.ROOT);
        EventDef d = plugin.events().get(args[3]);
        if (d == null) {
            Text.error(sender, "No existe ese evento.");
            return;
        }
        EventDef.Team t = d.team(args[4]);
        if (t == null) {
            Text.error(sender, "El equipo es blue o red.");
            return;
        }
        switch (action) {
            case "add" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                t.spawns.add(LocRef.of(p.getLocation()));
                plugin.events().save();
                Text.ok(sender, "Zona de spawn " + t.spawns.size() + " agregada al equipo " + args[4].toLowerCase(Locale.ROOT)
                        + " (radio " + d.spawnRadius + ").");
            }
            case "remove" -> {
                int n;
                try {
                    n = args.length > 5 ? Integer.parseInt(args[5]) : t.spawns.size();
                } catch (NumberFormatException ex) {
                    Text.error(sender, "El numero de zona no es valido.");
                    return;
                }
                if (n < 1 || n > t.spawns.size()) {
                    Text.error(sender, "Esa zona no existe (hay " + t.spawns.size() + ").");
                    return;
                }
                t.spawns.remove(n - 1);
                plugin.events().save();
                Text.ok(sender, "Zona " + n + " eliminada.");
            }
            case "list" -> {
                if (t.spawns.isEmpty()) Text.info(sender, "Ese equipo no tiene zonas de spawn.");
                for (int i = 0; i < t.spawns.size(); i++) {
                    LocRef r = t.spawns.get(i);
                    Text.info(sender, " " + (i + 1) + ". " + r.world() + " " + Math.round(r.x()) + " " + Math.round(r.y()) + " " + Math.round(r.z()));
                }
            }
            case "clear" -> {
                t.spawns.clear();
                plugin.events().save();
                Text.ok(sender, "Zonas de spawn borradas.");
            }
            case "tp" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                int n;
                try {
                    n = args.length > 5 ? Integer.parseInt(args[5]) : 1;
                } catch (NumberFormatException ex) {
                    Text.error(sender, "El numero de zona no es valido.");
                    return;
                }
                if (n < 1 || n > t.spawns.size() || t.spawns.get(n - 1).toLocation() == null) {
                    Text.error(sender, "Esa zona no existe o su mundo no esta cargado.");
                    return;
                }
                p.teleport(t.spawns.get(n - 1).toLocation());
            }
            default -> Text.error(sender, "Acciones: add, remove, list, clear, tp.");
        }
    }

    private UUID resolveId(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) return cached.getUniqueId();
        return plugin.stats().findIdByName(name);
    }

    private void elo(CommandSender sender, String[] args) {
        if (args.length < 3) {
            Text.info(sender, "<white>/practice elo info JUGADOR</white>");
            Text.info(sender, "<white>/practice elo set JUGADOR KIT|all VALOR|TIER</white> (ej: set Jugador all LT3)");
            Text.info(sender, "<white>/practice elo add|remove JUGADOR KIT|all CANTIDAD</white>");
            Text.info(sender, "<white>/practice elo reset JUGADOR KIT|all</white> (vuelve al ELO inicial)");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        UUID id = resolveId(args[2]);
        if (id == null) {
            Text.error(sender, "No conozco a ese jugador (tiene que haber entrado al servidor alguna vez).");
            return;
        }
        OfflinePlayer off = Bukkit.getOfflinePlayer(id);
        String name = off.getName() != null ? off.getName() : args[2];

        if (sub.equals("info")) {
            Tier tier = plugin.tiers().tierOf(id);
            Text.info(sender, "<white>" + Text.escape(name) + "</white> | ELO global: <yellow>" + plugin.stats().globalElo(id)
                    + "</yellow> | Rango: " + tier.mini() + " " + tier.name());
            for (Kit k : plugin.kits().all()) {
                if (!k.hasItems() || plugin.events().isEventKit(k.name())) continue;
                int e = plugin.stats().elo(id, k.name());
                Text.info(sender, "  <white>" + k.name() + "</white>: <yellow>" + e + "</yellow> " + plugin.tiers().forElo(e).mini());
            }
            return;
        }
        if (!List.of("set", "add", "remove", "reset").contains(sub)) {
            Text.error(sender, "Subcomando desconocido. Usa info, set, add, remove o reset.");
            return;
        }
        if (args.length < 4) {
            Text.error(sender, "Falta el kit (o escribe all para todos los modos).");
            return;
        }
        List<Kit> targets = new ArrayList<>();
        if (args[3].equalsIgnoreCase("all")) {
            for (Kit k : plugin.kits().all()) if (k.hasItems() && !plugin.events().isEventKit(k.name())) targets.add(k);
        } else {
            Kit k = plugin.kits().get(args[3]);
            if (k == null) {
                Text.error(sender, "Ese kit no existe.");
                return;
            }
            targets.add(k);
        }
        if (targets.isEmpty()) {
            Text.error(sender, "No hay kits con items configurados.");
            return;
        }

        int value = 0;
        if (!sub.equals("reset")) {
            if (args.length < 5) {
                Text.error(sender, sub.equals("set") ? "Falta el valor: un numero o un tier (IRON, GOLD, DIAMOND, LT5 ... HT1)."
                        : "Falta la cantidad.");
                return;
            }
            try {
                value = Integer.parseInt(args[4]);
            } catch (NumberFormatException ex) {
                Tier t = sub.equals("set") ? plugin.tiers().byId(args[4]) : null;
                if (t == null) {
                    Text.error(sender, sub.equals("set") ? "Valor invalido: usa un numero o un tier (IRON, GOLD, DIAMOND, LT5 ... HT1)."
                            : "La cantidad debe ser un numero.");
                    return;
                }
                value = t.minElo();
            }
            if (!sub.equals("set") && value < 0) value = Math.abs(value);
        }

        int last = 0;
        int before = 0;
        for (Kit k : targets) {
            before = plugin.stats().elo(id, k.name());
            switch (sub) {
                case "set" -> last = value;
                case "add" -> last = before + value;
                case "remove" -> last = before - value;
                default -> last = plugin.stats().startingElo();
            }
            if (sub.equals("reset")) plugin.stats().resetElo(id, name, k.name());
            else plugin.stats().setElo(id, name, k.name(), last);
        }
        plugin.stats().saveAsync();

        Player on = Bukkit.getPlayer(id);
        if (on != null) {
            plugin.tiers().refresh(on, null);
            plugin.boards().refresh(on);
        }
        int global = plugin.stats().globalElo(id);
        Tier tier = plugin.tiers().tierOf(id);
        String where = targets.size() == 1 ? "en <white>" + targets.get(0).name() + "</white> (" + before + " -> "
                + plugin.stats().elo(id, targets.get(0).name()) + ")" : "en <white>" + targets.size() + " modos</white>";
        Text.ok(sender, "ELO de <white>" + Text.escape(name) + "</white> actualizado " + where + ". Global: <yellow>" + global
                + "</yellow>, rango " + tier.mini() + " " + tier.name());
        plugin.getLogger().info(sender.getName() + " ajusto el ELO de " + name + " (" + sub + " " + args[3]
                + (args.length > 4 ? " " + args[4] : "") + ")");
    }

    private void doctor(CommandSender s) {
        Text.info(s, "<gold><bold>Diagnostico de LostWorldPractice</bold></gold>");
        Text.info(s, "Mundo lobby '" + plugin.lobbyWorldName() + "' cargado: " + ok(Bukkit.getWorld(plugin.lobbyWorldName()) != null));
        Text.info(s, "Mundo arenas '" + plugin.arenaWorldName() + "' cargado: " + ok(Bukkit.getWorld(plugin.arenaWorldName()) != null));
        Text.info(s, "Spawn del lobby definido (/practice setlobby): " + ok(plugin.arenas().lobbyRef() != null));
        for (com.lostworld.practice.ffa.FfaArena fa : plugin.ffa().all()) {
            String problem = fa.problem(plugin.ffa().kitOf(fa));
            boolean needsRegion = fa.canPlace() || fa.breakRule() != com.lostworld.practice.ffa.FfaArena.BreakRule.NADA || fa.resetSeconds() > 0;
            Text.info(s, "FFA '" + fa.name() + "': " + (problem == null ? ok(true) + "lista" : ok(false) + problem)
                    + (needsRegion && !fa.hasRegion() ? " <yellow>(sin esquinas: no se rompe/pone ni se resetea)" : ""));
        }

        int withItems = 0;
        List<String> empty = new ArrayList<>();
        for (Kit k : plugin.kits().all()) {
            if (k.hasItems()) withItems++;
            else empty.add(k.name());
        }
        Text.info(s, "Kits con items: " + withItems + "/" + plugin.kits().all().size() + " " + ok(withItems > 0));
        if (!empty.isEmpty()) Text.info(s, "  sin items (usa /practice kit save NOMBRE): <white>" + String.join(", ", empty));

        int enabled = 0;
        int duel = 0;
        int party = 0;
        int ffa = 0;
        for (Arena a : plugin.arenas().all()) {
            if (!a.enabled()) continue;
            enabled++;
            if (plugin.arenas().usable(a, MatchType.UNRANKED_1V1)) duel++;
            if (plugin.arenas().usable(a, MatchType.PARTY_SPLIT)) party++;
            if (plugin.arenas().usable(a, MatchType.PARTY_FFA)) ffa++;
        }
        Text.info(s, "Arenas: " + plugin.arenas().all().size() + " (activas " + enabled + "). Usables para 1v1: " + duel
                + ", party split: " + party + ", FFA: " + ffa + " " + ok(duel > 0));
        for (MatchType t : new MatchType[]{MatchType.UNRANKED_1V1, MatchType.PARTY_SPLIT, MatchType.PARTY_FFA}) {
            String problem = plugin.matches().arenaProblem(t);
            if (problem != null) Text.info(s, "  <red>" + t.display() + ":</red> " + problem);
        }
        for (Arena a : plugin.arenas().all()) {
            if (!a.enabled()) continue;
            for (MatchType t : new MatchType[]{MatchType.UNRANKED_1V1, MatchType.PARTY_SPLIT, MatchType.PARTY_FFA, MatchType.SKYWARS}) {
                if (!a.hasPoints(t)) continue;
                String sp = a.spawnProblem(t, plugin.lobbyWorldName());
                if (sp != null) {
                    Text.info(s, "  <red>Spawns:</red> " + sp + " <gray>(esa arena no se usa para " + t.display() + ")");
                    break;
                }
            }
        }
        List<String> noRegion = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.enabled() && !a.hasRegion()) noRegion.add(a.name());
        boolean require = plugin.arenas().requireRegion();
        Text.info(s, "Todas las arenas con sus 2 esquinas (cuboide): " + ok(noRegion.isEmpty())
                + (require ? " <gray>(obligatorio: arenas.require-region)" : ""));
        if (!noRegion.isEmpty()) {
            Text.info(s, "  sin esquinas" + (require ? " <red>(NO se usan)</red>" : "") + " - usa <white>/practice arena wand NOMBRE</white>: <white>"
                    + String.join(", ", noRegion));
        }
        List<String> flat = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.enabled() && a.hasRegion() && !a.is3D()) flat.add(a.name());
        if (!flat.isEmpty()) {
            Text.info(s, "  <yellow>esquinas a la misma altura (sin limite de piso/techo): <white>" + String.join(", ", flat)
                    + "</white> - marca una esquina abajo y otra arriba");
        }
        Text.info(s, "Arenas por kit (1v1):");
        for (Kit k : plugin.kits().all()) {
            if (!k.hasItems() || plugin.events().isEventKit(k.name())) continue;
            int n = 0;
            for (Arena a : plugin.arenas().all()) {
                if (plugin.arenas().usable(a, MatchType.UNRANKED_1V1) && plugin.arenas().allowsKit(a, k)
                        && !plugin.events().usesArena(a.name())) n++;
            }
            String g = ArenaManager.groupOf(k);
            Text.info(s, "  <white>" + k.name() + "</white> <gray>(grupo " + g + (plugin.arenas().anyTagged(g) ? "" : ", usa arenas generales")
                    + "):</gray> " + n + " " + ok(n > 0));
        }
        Text.info(s, "PlaceholderAPI presente: " + ok(Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null)
                + " (solo hace falta para usar el tier en TAB)");
        int readyEvents = 0;
        for (EventDef d : plugin.events().all()) if (plugin.events().problems(d).isEmpty()) readyEvents++;
        Text.info(s, "Eventos definidos: " + plugin.events().all().size() + " (listos para iniciar: " + readyEvents + ")");
        List<Arena> swMaps = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.isSkyWars()) swMaps.add(a);
        int swReady = plugin.skywars().readyMaps().size();
        Text.info(s, "SkyWars " + (plugin.skywars().enabled() ? "activado" : "<red>desactivado</red><gray>") + ": mapas " + swMaps.size()
                + ", listos " + swReady + " " + ok(swReady >= 1) + (swReady > 0 && swReady < 3 ? " <yellow>(recomendado 3+ para rotar)" : ""));
        for (Arena a : swMaps) {
            List<String> problems = plugin.skywars().problems(a);
            if (!problems.isEmpty()) Text.info(s, "  <red>" + a.name() + ":</red> " + String.join("; ", problems));
        }
        Text.info(s, "Scoreboard propio de PvP: " + ok(plugin.boards().enabled()));
        Text.info(s, "Ocultar el scoreboard de TAB automaticamente: " + ok(plugin.boards().tabHookAvailable())
                + (plugin.boards().tabHookAvailable() ? "" : " (no disponible: oculta el de TAB en spawn/arenas desde la config de TAB)"));
        Text.info(s, "Partidas activas ahora: " + plugin.matches().all().size());
    }

    private void help(CommandSender s) {
        Text.info(s, "<white>/practice setlobby</white> - guarda el spawn del lobby PvP");
        Text.info(s, "<white>/practice mundos</white> info|arenas|lobby confirmar|ir - mundos spawn/arenas y arenas de cristal");
        Text.info(s, "<white>/practice arena</white> create|delete|list|info|set|wand|show|group|tp|enable|disable");
        Text.info(s, "<white>/practice kit</white> save|delete|list|info|give|set|preset");
        Text.info(s, "<white>/practice doctor</white> - diagnostico de configuracion (mundos, kits, arenas)");
        Text.info(s, "<white>/practice tops [tabla|refresh]</white> - tops y placeholders para hologramas");
        Text.info(s, "<white>/practice holo</white> - hologramas de tops propios (sin DecentHolograms)");
        Text.info(s, "<white>/practice elo</white> info|set|add|remove|reset - ajustar ELO a mano (ej: elo set NOMBRE all LT3)");
        Text.info(s, "<white>/practice eventos</white> create|delete|list|info|arena|set|team|kit|spawn|objective - definir eventos (inicio: /event start)");
        Text.info(s, "<white>/practice skywars</white> create|region|addspawn|scanchests|info|list|kit|... - mapas de SkyWars");
        Text.info(s, "<white>/practice armas</white> info|menu|item|quitar - armas del datapack solo en partidas");
        Text.info(s, "<white>/practice almas</white> ver|dar|quitar|poner|mision - almas y misiones de un jugador (retos.yml)");
        Text.info(s, "<white>/practice ffa</white> menu|create|wand|spawn|kit|opcion|reset|... - arenas FFA siempre abiertas (Crystal, NethPot, UHC)");
        Text.info(s, "<white>/practice forceend <jugador></white> | <white>matches</white> | <white>reload</white>");
    }

    // =====================================================================
    //  Arenas
    // =====================================================================

    private void arena(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Text.info(sender, "Uso: /practice arena <menu|create|delete|list|info|set|wand|show|group|drops|tp|enable|disable> ...");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("menu")) {
            if (!(sender instanceof Player p)) {
                Text.error(sender, "Solo jugadores.");
                return;
            }
            if (args.length < 3) {
                AdminMenus.arenaList(plugin, p);
                return;
            }
            Arena target = plugin.arenas().get(args[2]);
            if (target == null) Text.error(sender, "No existe esa arena.");
            else AdminMenus.arenaPage(plugin, p, target);
            return;
        }
        if (sub.equals("list")) {
            if (plugin.arenas().all().isEmpty()) Text.info(sender, "No hay arenas todavia.");
            for (Arena a : plugin.arenas().all()) {
                Text.info(sender, "<white>" + a.name() + "</white> " + (a.enabled() ? "<green>activa" : "<red>desactivada")
                        + (a.busy() ? " <yellow>(en uso)" : "")
                        + " <dark_gray>|</dark_gray> <gray>grupos: <white>" + (a.isGeneral() ? "general" : String.join(", ", a.groups())) + "</white>"
                        + " <dark_gray>|</dark_gray> <gray>esquinas " + ok(a.hasRegion())
                        + " 1v1 " + ok(plugin.arenas().usable(a, MatchType.UNRANKED_1V1))
                        + " party " + ok(plugin.arenas().usable(a, MatchType.PARTY_SPLIT))
                        + " ffa " + ok(plugin.arenas().usable(a, MatchType.PARTY_FFA)));
            }
            return;
        }
        if (args.length < 3) {
            Text.error(sender, "Falta el nombre de la arena.");
            return;
        }
        String name = args[2];
        Arena a = plugin.arenas().get(name);

        switch (sub) {
            case "create" -> {
                if (a != null) {
                    Text.error(sender, "Ya existe esa arena.");
                    return;
                }
                plugin.arenas().create(name);
                Text.ok(sender, "Arena <white>" + name + "</white> creada. Pasos:");
                Text.info(sender, "1. Esquinas (OBLIGATORIAS): <white>/practice arena wand " + name + "</white> y clic izquierdo en un bloque"
                        + " de una esquina de abajo, clic derecho en la esquina opuesta de arriba.");
                Text.info(sender, "2. Spawns: <white>/practice arena set " + name + " duel1</white> y <white>duel2</white> (opcional party1, party2, center).");
                Text.info(sender, "3. Modalidad: <white>/practice arena group " + name + " add uhc</white> (sin grupo = arena general).");
                Text.info(sender, "4. Revisa: <white>/practice arena info " + name + "</white> y <white>/practice arena show " + name + "</white>.");
            }
            case "delete" -> {
                if (!plugin.arenas().delete(name)) Text.error(sender, "No existe o esta en uso.");
                else Text.ok(sender, "Arena eliminada.");
            }
            case "enable", "disable" -> {
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                a.setEnabled(sub.equals("enable"));
                plugin.arenas().save();
                Text.ok(sender, "Arena " + (a.enabled() ? "activada." : "desactivada."));
            }
            case "info" -> {
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                Text.info(sender, "<white>" + a.name() + "</white> " + (a.enabled() ? "<green>activa" : "<red>desactivada"));
                for (String point : Arena.POINTS) {
                    LocRef r = a.getPoint(point);
                    Text.info(sender, " " + point + ": " + (r == null ? "<red>sin definir"
                            : "<green>" + r.world() + " " + Math.round(r.x()) + " " + Math.round(r.y()) + " " + Math.round(r.z())));
                }
                Text.info(sender, "Modos disponibles: 1v1 " + ok(a.getPoint("duel1") != null && a.getPoint("duel2") != null)
                        + " | party split " + ok((a.getPoint("party1") != null && a.getPoint("party2") != null)
                        || (a.getPoint("duel1") != null && a.getPoint("duel2") != null))
                        + " | FFA " + ok(a.getPoint("center") != null || a.getPoint("duel1") != null));
                Text.info(sender, "Grupos: <white>" + (a.isGeneral() ? "ninguno (arena general)" : String.join(", ", a.groups())));
                Text.info(sender, "Soltar items al morir: <white>" + (a.deathDrops() == null ? "lo que diga cada modo" : a.deathDrops().label()));
                if (!a.hasRegion()) {
                    Text.info(sender, "<red>Sin cuboide" + (plugin.arenas().requireRegion() ? ": esta arena NO se usa" : "")
                            + ". Marca las 2 esquinas con /practice arena wand " + a.name() + ".");
                } else {
                    Text.info(sender, "Cuboide: <white>" + (a.maxX() - a.minX() + 1) + " x " + (a.is3D() ? (a.maxY() - a.minY() + 1) : "?") + " x "
                            + (a.maxZ() - a.minZ() + 1) + "</white> bloques" + (a.is3D() ? " (piso Y=" + a.minY() + ", techo Y=" + a.maxY() + ")"
                            : " <yellow>(esquinas a la misma altura: sin piso ni techo)"));
                }
            }
            case "set" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice arena set <arena> <" + String.join("|", Arena.POINTS) + ">");
                    return;
                }
                String point = Arena.normalizePoint(args[3]);
                if (!Arena.POINTS.contains(point)) {
                    Text.error(sender, "Punto invalido. Opciones: " + String.join(", ", Arena.POINTS) + " (corner1/corner2 = region1/region2)");
                    return;
                }
                if (point.startsWith("region")) {
                    // las esquinas se guardan en el bloque donde estas parado (incluido)
                    a.setPoint(point, LocRef.of(p.getLocation().getBlock().getLocation()));
                } else {
                    a.setPoint(point, LocRef.of(p.getLocation()));
                }
                plugin.arenas().save();
                Text.ok(sender, "Punto <white>" + point + "</white> de <white>" + a.name() + "</white> guardado.");
                if (point.startsWith("region") && a.hasRegion()) plugin.arenas().showOutline(p, a, 5);
                if (!point.startsWith("region") && a.hasRegion() && !a.inRegion(p.getLocation())) {
                    Text.error(sender, "Ojo: este punto quedo FUERA de las esquinas de la arena. Asi la arena no se usa"
                            + " (los jugadores no podrian aparecer ahi).");
                }
                if (plugin.isLobbyWorld(p.getWorld())) {
                    Text.error(sender, "Ojo: estas en el mundo del lobby. Los spawns de una arena tienen que estar en la arena.");
                } else if (!plugin.isArenaWorld(p.getWorld())) {
                    Text.error(sender, "Ojo: este mundo (" + p.getWorld().getName() + ") no coincide con worlds.arenas ("
                            + plugin.arenaWorldName() + ") en config.yml.");
                }
            }
            case "wand" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                p.getInventory().addItem(Items.make(Material.GOLDEN_AXE, "<gold><bold>Esquinas de " + a.name(),
                        List.of("<gray>Clic izquierdo en un bloque: <white>esquina 1", "<gray>Clic derecho en un bloque: <white>esquina 2",
                                "<gray>Pon una esquina abajo (piso) y la otra arriba (techo)."),
                        PracticeListener.WAND_PREFIX + a.name()));
                Text.ok(p, "Varita entregada. Clic izquierdo = esquina 1, clic derecho = esquina 2 de <white>" + a.name() + "</white>.");
            }
            case "show" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (a == null || !a.hasRegion()) {
                    Text.error(sender, "Esa arena no existe o no tiene sus 2 esquinas.");
                    return;
                }
                plugin.arenas().showOutline(p, a, 15);
                Text.ok(p, "Mostrando los bordes de <white>" + a.name() + "</white> por 15 segundos.");
            }
            case "group", "groups", "grupo" -> arenaGroup(sender, a, args);
            case "drops", "death-drops" -> {
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice arena drops " + a.name() + " <default|never|party|always>");
                    return;
                }
                DeathDrops d = DeathDrops.parse(args[3]);
                if (d == null && !args[3].equalsIgnoreCase("default")) {
                    Text.error(sender, "Usa default, never, party o always.");
                    return;
                }
                a.setDeathDrops(d);
                plugin.arenas().save();
                Text.ok(sender, "Soltar items al morir en <white>" + a.name() + "</white>: " + (d == null ? "lo que diga cada modo" : d.label()) + ".");
            }
            case "tp" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (a == null) {
                    Text.error(sender, "No existe esa arena.");
                    return;
                }
                Location l = a.centerLocation();
                if (l == null) {
                    Text.error(sender, "La arena no tiene puntos definidos (o su mundo no esta cargado).");
                    return;
                }
                p.teleport(l);
            }
            default -> Text.error(sender, "Subcomando desconocido.");
        }
    }

    /** /practice arena group NOMBRE add|remove|clear|list [grupo...] */
    private void arenaGroup(CommandSender sender, Arena a, String[] args) {
        if (a == null) {
            Text.error(sender, "No existe esa arena.");
            return;
        }
        String action = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "list";
        switch (action) {
            case "add", "remove" -> {
                if (args.length < 5) {
                    Text.error(sender, "Uso: /practice arena group " + a.name() + " " + action + " GRUPO [GRUPO...]  (ej: uhc, crystal, mace)");
                    return;
                }
                for (int i = 4; i < args.length; i++) {
                    for (String g : args[i].split(",")) {
                        if (g.isBlank()) continue;
                        if (action.equals("add")) a.addGroup(g.trim());
                        else a.removeGroup(g.trim());
                    }
                }
                plugin.arenas().save();
            }
            case "clear" -> {
                a.clearGroups();
                plugin.arenas().save();
            }
            case "list" -> { }
            default -> {
                Text.error(sender, "Uso: /practice arena group " + a.name() + " add|remove|clear|list [GRUPO...]");
                return;
            }
        }
        Text.ok(sender, "Grupos de <white>" + a.name() + "</white>: <white>" + (a.isGeneral() ? "ninguno (arena general)" : String.join(", ", a.groups())));
        List<String> kits = new ArrayList<>();
        for (Kit k : plugin.kits().all()) if (plugin.arenas().allowsKit(a, k)) kits.add(k.name());
        Text.info(sender, "Kits que pueden jugar aqui: <white>" + (kits.isEmpty() ? "ninguno" : String.join(", ", kits)));
    }

    private static String ok(boolean b) { return b ? "<green>✔</green><gray>" : "<red>✘</red><gray>"; }

    // =====================================================================
    //  Kits
    // =====================================================================

    private void kit(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Text.info(sender, "Uso: /practice kit <menu|save|delete|list|info|give|set|preset> ...");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("menu")) {
            if (!(sender instanceof Player p)) {
                Text.error(sender, "Solo jugadores.");
                return;
            }
            Kit target = args.length < 3 ? null : plugin.kits().get(args[2]);
            if (args.length >= 3 && target == null) Text.error(sender, "No existe ese kit.");
            else if (target == null) AdminMenus.kitList(plugin, p);
            else AdminMenus.kitRules(plugin, p, target);
            return;
        }
        if (sub.equals("list")) {
            for (Kit k : plugin.kits().all()) {
                Text.info(sender, "<white>" + k.name() + "</white> " + (k.hasItems() ? "<green>con items" : "<red>sin items")
                        + (plugin.events().isEventKit(k.name()) ? " <gold>(kit de evento)" : ""));
            }
            return;
        }
        if (args.length < 3) {
            Text.error(sender, "Falta el nombre del kit.");
            return;
        }
        String name = args[2];
        Kit kit = plugin.kits().get(name);

        switch (sub) {
            case "save" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                boolean isNew = kit == null;
                plugin.kits().saveItems(name, p);
                Text.ok(sender, "Items del kit <white>" + name + "</white> guardados desde tu inventario, armadura y offhand."
                        + (isNew ? " (kit nuevo: ajusta sus atributos con /practice kit set)" : ""));
            }
            case "delete" -> {
                if (plugin.kits().delete(name)) Text.ok(sender, "Kit eliminado.");
                else Text.error(sender, "No existe ese kit.");
            }
            case "give" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (kit == null) {
                    Text.error(sender, "No existe ese kit.");
                    return;
                }
                kit.apply(p, null);
                Text.ok(sender, "Kit entregado.");
            }
            case "info" -> {
                if (kit == null) {
                    Text.error(sender, "No existe ese kit.");
                    return;
                }
                Text.info(sender, "<white>" + kit.name() + "</white> | display: " + kit.display());
                Text.info(sender, "icon: " + kit.icon() + " | gamemode: " + kit.gamemode());
                Text.info(sender, "natural-regen: " + kit.naturalRegen() + " | hunger: " + kit.hunger()
                        + " | placeable: " + (kit.placeableSetting() == null ? "auto(" + kit.canPlace() + ")" : kit.placeableSetting()));
                Text.info(sender, "breakable: " + kit.breakable().describe() + " | explodable: " + kit.explodable().describe()
                        + " | protect-border: " + kit.protectBorder());
                List<String> unb = new ArrayList<>();
                for (Material m : kit.unbreakable()) unb.add(m.name());
                Text.info(sender, "unbreakable-blocks: " + (unb.isEmpty() ? "-" : String.join(", ", unb)));
                Text.info(sender, "ender-pearls: " + kit.enderPearls() + " | fall-damage: " + kit.fallDamage() + " | item-drop: " + kit.itemDrop()
                        + " | stun: " + (kit.stunSetting() == null ? "auto(" + plugin.getConfig().getBoolean("stun.por-defecto", true) + ")" : kit.stunSetting()));
                Text.info(sender, "death-drops: " + kit.deathDrops().name() + " (" + kit.deathDrops().label() + ")");
                String g = ArenaManager.groupOf(kit);
                Text.info(sender, "arena-group: " + g + (plugin.arenas().anyTagged(g) ? "" : " (ninguna arena con ese grupo: usa las generales)"));
                Text.info(sender, "items: " + (kit.hasItems() ? "<green>configurados" : "<red>faltan (usa /practice kit save " + kit.name() + ")"));
            }
            case "preset" -> {
                if (kit == null) {
                    Text.error(sender, "No existe ese kit.");
                    return;
                }
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice kit preset " + kit.name() + " nobuild|build|crystal|crystal-placed");
                    return;
                }
                switch (args[3].toLowerCase(Locale.ROOT)) {
                    case "nobuild" -> {
                        kit.setPlaceable(false);
                        kit.setBreakable(BlockRule.NONE);
                        kit.setExplodable(BlockRule.NONE);
                    }
                    case "build" -> {
                        kit.setPlaceable(true);
                        kit.setBreakable(BlockRule.PLACED);
                        kit.setExplodable(BlockRule.NONE);
                    }
                    case "crystal" -> {
                        // se rompe y explota TODA la arena, menos el borde del cuboide (y bedrock/barrier)
                        kit.setPlaceable(true);
                        kit.setBreakable(BlockRule.ALL);
                        kit.setExplodable(BlockRule.ALL);
                        kit.setProtectBorder(true);
                    }
                    case "crystal-placed" -> {
                        kit.setPlaceable(true);
                        kit.setBreakable(BlockRule.PLACED);
                        kit.setExplodable(BlockRule.PLACED);
                    }
                    default -> {
                        Text.error(sender, "Presets: nobuild, build, crystal, crystal-placed.");
                        return;
                    }
                }
                plugin.kits().save();
                Text.ok(sender, "Kit <white>" + kit.name() + "</white> configurado como <white>" + args[3].toLowerCase(Locale.ROOT)
                        + "</white> (los items no se tocan).");
            }
            case "set" -> {
                if (kit == null) {
                    Text.error(sender, "No existe ese kit.");
                    return;
                }
                if (args.length < 5) {
                    Text.error(sender, "Uso: /practice kit set <kit> <atributo> <valor>. Atributos: " + String.join(", ", KIT_ATTRIBUTES));
                    return;
                }
                String attr = args[3].toLowerCase(Locale.ROOT);
                String value = String.join(" ", Arrays.copyOfRange(args, 4, args.length));
                if (!setAttribute(sender, kit, attr, value)) return;
                plugin.kits().save();
                Text.ok(sender, "Kit <white>" + kit.name() + "</white> actualizado (" + attr + ").");
            }
            default -> Text.error(sender, "Subcomando desconocido.");
        }
    }

    private boolean setAttribute(CommandSender sender, Kit kit, String attr, String value) {
        switch (attr) {
            case "display" -> kit.setDisplay(value);
            case "icon" -> {
                Material m = Material.matchMaterial(value);
                if (m == null) {
                    Text.error(sender, "Material invalido.");
                    return false;
                }
                kit.setIcon(m);
            }
            case "gamemode" -> {
                try {
                    kit.setGamemode(GameMode.valueOf(value.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ex) {
                    Text.error(sender, "Usa SURVIVAL o ADVENTURE.");
                    return false;
                }
            }
            case "natural-regen" -> kit.setNaturalRegen(Boolean.parseBoolean(value));
            case "hunger" -> kit.setHunger(Boolean.parseBoolean(value));
            case "placeable" -> kit.setPlaceable(value.equalsIgnoreCase("auto") ? null : Boolean.parseBoolean(value));
            case "breakable", "breakable-blocks" -> kit.setBreakable(BlockRule.fromString(value));
            case "explodable", "explodable-blocks" -> kit.setExplodable(BlockRule.fromString(value));
            case "arena-group", "group" -> kit.setArenaGroup(value.equalsIgnoreCase("none") || value.equalsIgnoreCase("auto") ? null : value);
            case "protect-border" -> kit.setProtectBorder(Boolean.parseBoolean(value));
            case "unbreakable", "unbreakable-blocks" -> kit.setUnbreakable(value.equalsIgnoreCase("none") ? List.of()
                    : com.lostworld.practice.kit.KitManager.materials(Arrays.asList(value.split("[, ]+"))));
            case "ender-pearls" -> kit.setEnderPearls(Boolean.parseBoolean(value));
            case "fall-damage" -> kit.setFallDamage(Boolean.parseBoolean(value));
            case "item-drop" -> kit.setItemDrop(Boolean.parseBoolean(value));
            case "stun" -> kit.setStun(value.equalsIgnoreCase("auto") ? null : Boolean.parseBoolean(value));
            case "death-drops" -> {
                DeathDrops d = DeathDrops.parse(value);
                if (d == null) {
                    Text.error(sender, "Usa NEVER, PARTY o ALWAYS.");
                    return false;
                }
                kit.setDeathDrops(d);
            }
            default -> {
                Text.error(sender, "Atributo desconocido.");
                return false;
            }
        }
        return true;
    }

    /** /practice tops [refresh|TABLA]: tablas disponibles y sus placeholders para hologramas. */
    private void tops(CommandSender sender, String[] args) {
        com.lostworld.practice.stats.Leaderboards lb = plugin.leaderboards();
        if (args.length >= 2 && args[1].equalsIgnoreCase("refresh")) {
            lb.refresh();
            Text.ok(sender, "Tops recalculados.");
            return;
        }
        if (lb.lastRefresh() == 0L) lb.refresh();
        if (args.length >= 2) {
            String board = args[1].toLowerCase(Locale.ROOT);
            if (!lb.exists(board)) {
                Text.error(sender, "No existe la tabla '" + Text.escape(board) + "'. Tablas: " + String.join(", ", lb.boardNames()));
                return;
            }
            List<com.lostworld.practice.stats.Leaderboards.Entry> list = lb.board(board);
            Text.info(sender, "<gold>Top " + board + "</gold> <gray>(" + list.size() + " jugadores)");
            for (int i = 0; i < Math.min(lb.size(), list.size()); i++) {
                Text.info(sender, "<white>#" + (i + 1) + " " + Text.escape(list.get(i).name()) + " <gray>- <yellow>" + list.get(i).value());
            }
            Text.info(sender, "<gray>Placeholders: <white>%lwpractice_top_" + board + "_1_name%</white> y <white>%lwpractice_top_" + board + "_1_value%");
            return;
        }
        Text.info(sender, "<gold>Tablas de tops</gold> <gray>(se recalculan cada " + plugin.getConfig().getLong("leaderboards.refresh-seconds", 60) + "s):");
        for (String b : lb.boardNames()) Text.info(sender, " <white>" + b + "</white> <gray>(" + lb.board(b).size() + " jugadores)");
        Text.info(sender, "<gray>Holograma: <white>%lwpractice_top_TABLA_N_name%</white>, <white>_value</white>, o <white>%lwpractice_top_TABLA_N%</white> (\"Nombre - valor\").");
        Text.info(sender, "<gray>Del jugador (LeaderHeads): <white>%lwpractice_elo_KIT%</white>, <white>_elo</white>, <white>_wins</white>, <white>_sw_wins</white>, <white>_sw_kills</white>, <white>_rank_TABLA</white>.");
        Text.info(sender, "<gray>Ver una tabla: <white>/practice tops TABLA</white> | recalcular ya: <white>/practice tops refresh</white>");
    }

    private void holoHelp(CommandSender s) {
        Text.info(s, "<gold>Hologramas de tops</gold> <gray>(TABLAS: global, elo_KIT, wins, sw_wins... o grupos all-elo, elo, sw, all; separadas por coma)");
        Text.info(s, "<white>/practice holo create NOMBRE [TABLAS]</white> - lo pone donde estas (por defecto all-elo)");
        Text.info(s, "<white>/practice holo tables NOMBRE TABLAS</white> | <white>rotate NOMBRE SEG</white> | <white>size NOMBRE N</white>");
        Text.info(s, "<white>/practice holo movehere|tp|remove NOMBRE</white> | <white>list</white>");
    }

    /** /practice holo ...: hologramas de tops propios (TextDisplay), sin plugins externos. */
    private void holo(CommandSender sender, String[] args) {
        com.lostworld.practice.board.TopHolograms holos = plugin.holograms();
        if (args.length < 2) {
            holoHelp(sender);
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            if (holos.all().isEmpty()) {
                Text.info(sender, "No hay hologramas. Crea uno con <white>/practice holo create NOMBRE all-elo</white>");
                return;
            }
            for (var h : holos.all()) {
                Text.info(sender, " <white>" + h.id() + "</white> <gray>" + h.loc().world() + " " + (int) h.loc().x() + " " + (int) h.loc().y() + " "
                        + (int) h.loc().z() + " | tablas: <white>" + String.join(",", h.boards()) + "</white> | rota cada " + h.rotateSeconds() + "s | " + h.size() + " puestos");
            }
            return;
        }
        if (args.length < 3) {
            holoHelp(sender);
            return;
        }
        String id = args[2];
        var h = holos.get(id);
        switch (sub) {
            case "create" -> {
                if (!(sender instanceof Player p)) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (h != null) {
                    Text.error(sender, "Ya existe '" + Text.escape(id) + "'. Usa movehere o tables, o borralo con remove.");
                    return;
                }
                if (!id.matches("[A-Za-z0-9_\\-]{1,32}")) {
                    Text.error(sender, "Nombre invalido (letras, numeros, _ y -).");
                    return;
                }
                List<String> boards = parseBoards(sender, args.length >= 4 ? args[3] : "all-elo");
                if (boards == null) return;
                if (plugin.leaderboards().lastRefresh() == 0L) plugin.leaderboards().refresh();
                holos.create(id, p.getLocation().add(0, 2.2, 0), boards);
                Text.ok(sender, "Holograma <white>" + Text.escape(id) + "</white> creado con <white>" + String.join(", ", boards)
                        + "</white>. Ajustalo con <white>/practice holo rotate|size|tables</white>.");
            }
            case "remove", "delete" -> {
                if (holos.remove(id)) Text.ok(sender, "Holograma borrado.");
                else Text.error(sender, "No existe ese holograma.");
            }
            case "movehere", "move" -> {
                if (h == null || !(sender instanceof Player p)) {
                    Text.error(sender, h == null ? "No existe ese holograma." : "Solo jugadores.");
                    return;
                }
                holos.move(h, p.getLocation().add(0, 2.2, 0));
                Text.ok(sender, "Holograma movido.");
            }
            case "tp" -> {
                if (h == null || !(sender instanceof Player p)) {
                    Text.error(sender, h == null ? "No existe ese holograma." : "Solo jugadores.");
                    return;
                }
                org.bukkit.Location l = h.loc().toLocation();
                if (l == null) {
                    Text.error(sender, "El mundo de ese holograma no esta cargado.");
                    return;
                }
                p.teleport(l.subtract(0, 2.2, 0));
            }
            case "tables", "boards", "tablas" -> {
                if (h == null || args.length < 4) {
                    Text.error(sender, h == null ? "No existe ese holograma." : "Uso: /practice holo tables NOMBRE global,elo_uhc,sw");
                    return;
                }
                List<String> boards = parseBoards(sender, args[3]);
                if (boards == null) return;
                holos.setBoards(h, boards);
                Text.ok(sender, "Tablas: <white>" + String.join(", ", boards));
            }
            case "rotate" -> {
                Integer n = holoInt(sender, h, args, "rotate NOMBRE SEGUNDOS (0 = no rota)");
                if (n == null) return;
                holos.setRotate(h, n);
                Text.ok(sender, n == 0 ? "Ya no rota (muestra solo la primera tabla)." : "Rota cada " + n + "s.");
            }
            case "size" -> {
                Integer n = holoInt(sender, h, args, "size NOMBRE PUESTOS (1-20)");
                if (n == null) return;
                holos.setSize(h, n);
                Text.ok(sender, "Muestra " + h.size() + " puestos.");
            }
            default -> holoHelp(sender);
        }
    }

    private Integer holoInt(CommandSender sender, Object holo, String[] args, String usage) {
        if (holo == null) {
            Text.error(sender, "No existe ese holograma.");
            return null;
        }
        try {
            return Integer.parseInt(args[3]);
        } catch (Exception ex) {
            Text.error(sender, "Uso: /practice holo " + usage);
            return null;
        }
    }

    private List<String> parseBoards(CommandSender sender, String raw) {
        List<String> out = new ArrayList<>();
        for (String b : raw.split(",")) {
            String t = b.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty()) continue;
            if (!plugin.leaderboards().validSpec(t)) {
                Text.error(sender, "No existe la tabla '" + Text.escape(t) + "'. Mira las tablas con /practice tops");
                return null;
            }
            out.add(t);
        }
        if (out.isEmpty()) out.add("all-elo");
        return out;
    }

    private static final List<String> KIT_ATTRIBUTES = List.of("display", "icon", "gamemode", "natural-regen", "hunger",
            "placeable", "breakable", "explodable", "protect-border", "unbreakable-blocks", "arena-group", "ender-pearls", "stun",
            "fall-damage", "item-drop", "death-drops");

    // =====================================================================
    //  Tab
    // =====================================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("practice.admin")) return List.of();
        if (args.length == 1 && "mundos".startsWith(args[0].toLowerCase(Locale.ROOT))) return List.of("mundos");
        if (args.length == 2 && args[0].equalsIgnoreCase("mundos")) return List.of("info", "arenas", "reiniciar", "lobby", "ir");
        if (sender instanceof Player tp && !plugin.isPracticeWorld(tp.getWorld())) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("setlobby", "mundos", "arena", "kit", "doctor", "elo", "eventos", "skywars", "forceend", "matches", "reload", "tops", "holo", "armas", "ffa", "almas"));
        } else if (args[0].equalsIgnoreCase("ffa")) {
            out.addAll(plugin.ffaCommands().adminTab(args));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "arena" -> out.addAll(List.of("menu", "create", "delete", "list", "info", "set", "wand", "show", "group", "drops", "tp", "enable", "disable"));
                case "tops", "leaderboards" -> {
                    out.add("refresh");
                    out.addAll(plugin.leaderboards().boardNames());
                }
                case "holo" -> out.addAll(List.of("create", "remove", "movehere", "tp", "tables", "rotate", "size", "list"));
                case "armas", "guns" -> out.addAll(List.of("info", "menu", "item", "quitar"));
                case "kit" -> out.addAll(List.of("menu", "save", "delete", "list", "info", "give", "set", "preset"));
                case "forceend" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                case "elo" -> out.addAll(List.of("info", "set", "add", "remove", "reset"));
                case "eventos", "events" -> out.addAll(List.of("create", "delete", "list", "info", "check", "arena", "set", "team", "kit", "spawn", "objective"));
                default -> { }
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("holo") && !args[1].equalsIgnoreCase("create")) {
                plugin.holograms().all().forEach(h -> out.add(h.id()));
            } else if (args[0].equalsIgnoreCase("arena") && !args[1].equalsIgnoreCase("create") && !args[1].equalsIgnoreCase("list")) {
                plugin.arenas().all().forEach(a -> out.add(a.name()));
            } else if (args[0].equalsIgnoreCase("kit") && !args[1].equalsIgnoreCase("list")) {
                plugin.kits().all().forEach(k -> out.add(k.name()));
            }
        } else if (args.length == 4) {
            if (args[0].equalsIgnoreCase("holo") && (args[1].equalsIgnoreCase("create") || args[1].equalsIgnoreCase("tables"))) {
                out.addAll(List.of("all-elo", "elo", "sw", "all"));
                out.addAll(plugin.leaderboards().boardNames());
            } else if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("set")) {
                out.addAll(Arena.POINTS);
                out.addAll(List.of("corner1", "corner2"));
            } else if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("group")) {
                out.addAll(List.of("add", "remove", "clear", "list"));
            } else if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("drops")) {
                out.addAll(List.of("default", "never", "party", "always"));
            } else if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("preset")) {
                out.addAll(List.of("nobuild", "build", "crystal", "crystal-placed"));
            } else if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")) {
                out.addAll(KIT_ATTRIBUTES);
            }
        } else if (args.length == 5 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")
                && args[3].equalsIgnoreCase("death-drops")) {
            out.addAll(List.of("NEVER", "PARTY", "ALWAYS"));
        } else if (args.length == 5 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("group")) {
            plugin.kits().all().forEach(k -> out.add(ArenaManager.groupOf(k)));
        }
        if (args[0].equalsIgnoreCase("eventos") || args[0].equalsIgnoreCase("events")) {
            String esub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
            if (esub.equals("spawn")) {
                if (args.length == 3) out.addAll(List.of("add", "remove", "list", "clear", "tp"));
                else if (args.length == 4) plugin.events().all().forEach(d -> out.add(d.id));
                else if (args.length == 5) out.addAll(List.of("blue", "red"));
            } else if (args.length == 3 && !esub.equals("create") && !esub.equals("list")) {
                plugin.events().all().forEach(d -> out.add(d.id));
            } else if (args.length == 4) {
                switch (esub) {
                    case "arena" -> plugin.arenas().all().forEach(ar -> out.add(ar.name()));
                    case "team", "kit" -> out.addAll(List.of("blue", "red"));
                    case "set" -> out.addAll(List.of("display", "respawns", "respawn-delay", "protection", "time-limit", "min-players",
                            "max-players", "spawn-radius", "on-timeout", "hunger", "natural-regen", "blue-respawns", "red-respawns"));
                    case "objective" -> out.addAll(List.of("destroyblock", "eliminate", "list", "clear"));
                    default -> { }
                }
            } else if (args.length == 5) {
                switch (esub) {
                    case "kit" -> plugin.kits().all().forEach(k -> out.add(k.name()));
                    case "team" -> out.add("name");
                    case "objective" -> out.addAll(List.of("blue", "red"));
                    default -> { }
                }
            }
        }
        if (args.length >= 2 && (args[0].equalsIgnoreCase("skywars") || args[0].equalsIgnoreCase("sw"))) {
            out.clear();
            out.addAll(new com.lostworld.practice.skywars.SkyWarsAdmin(plugin).tab(args));
        }
        if (args[0].equalsIgnoreCase("elo")) {
            if (args.length == 3) {
                Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            } else if (args.length == 4) {
                out.add("all");
                plugin.kits().all().forEach(k -> out.add(k.name()));
            } else if (args.length == 5 && args[1].equalsIgnoreCase("set")) {
                plugin.tiers().all().forEach(t -> out.add(t.id()));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
