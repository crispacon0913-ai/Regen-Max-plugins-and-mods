package com.lostworld.practicelite.command;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.arena.Arena;
import com.lostworld.practicelite.arena.ArenaManager;
import com.lostworld.practicelite.listener.PracticeListener;
import com.lostworld.practicelite.util.Items;
import com.lostworld.practicelite.kit.BlockRule;
import com.lostworld.practicelite.kit.DeathDrops;
import com.lostworld.practicelite.kit.Kit;
import org.bukkit.block.Block;
import com.lostworld.practicelite.match.Match;
import com.lostworld.practicelite.stats.StatsManager;
import com.lostworld.practicelite.tier.Tier;
import org.bukkit.OfflinePlayer;
import java.util.UUID;
import com.lostworld.practicelite.match.MatchType;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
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
        if (args.length > 0 && args[0].equalsIgnoreCase("pro")) { // cualquiera puede verlo
            plugin.pro().info(sender);
            return true;
        }
        if (!sender.hasPermission("practice.admin")) {
            Text.error(sender, "No tienes permiso.");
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
            case "elo" -> elo(sender, args);
            case "pro" -> plugin.pro().info(sender);
            case "skywars", "sw" -> new com.lostworld.practicelite.skywars.SkyWarsAdmin(plugin).handle(sender, args);
            case "holo", "holograma", "hologram", "eventos", "events", "armas", "guns" ->
                    plugin.pro().locked(sender, args[0]);
            case "ffa" -> plugin.ffaCommands().admin(sender, args);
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
    //  ELO manual (version Lite: un solo ELO global)
    // =====================================================================

    private void elo(CommandSender sender, String[] args) {
        if (args.length < 3) {
            Text.info(sender, "<white>/practice elo info JUGADOR</white>");
            Text.info(sender, "<white>/practice elo set JUGADOR VALOR|TIER</white> (ej: set Steve LT3)");
            Text.info(sender, "<white>/practice elo add|remove JUGADOR CANTIDAD</white>");
            Text.info(sender, "<white>/practice elo reset JUGADOR</white> (vuelve al ELO inicial)");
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
            return;
        }
        if (!List.of("set", "add", "remove", "reset").contains(sub)) {
            Text.error(sender, "Subcomando desconocido. Usa info, set, add, remove o reset.");
            return;
        }
        int value = 0;
        if (!sub.equals("reset")) {
            if (args.length < 4) {
                Text.error(sender, sub.equals("set") ? "Falta el valor: un numero o un tier (IRON, GOLD, DIAMOND, LT5 ... HT1)."
                        : "Falta la cantidad.");
                return;
            }
            try {
                value = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                Tier t = sub.equals("set") ? plugin.tiers().byId(args[3]) : null;
                if (t == null) {
                    Text.error(sender, sub.equals("set") ? "Valor invalido: usa un numero o un tier (IRON, GOLD, DIAMOND, LT5 ... HT1)."
                            : "La cantidad debe ser un numero.");
                    return;
                }
                value = t.minElo();
            }
            if (!sub.equals("set") && value < 0) value = Math.abs(value);
        }
        int before = plugin.stats().globalElo(id);
        switch (sub) {
            case "set" -> plugin.stats().setElo(id, name, StatsManager.GLOBAL, value);
            case "add" -> plugin.stats().setElo(id, name, StatsManager.GLOBAL, before + value);
            case "remove" -> plugin.stats().setElo(id, name, StatsManager.GLOBAL, before - value);
            default -> plugin.stats().resetElo(id, name, StatsManager.GLOBAL);
        }
        plugin.stats().saveAsync();
        Player on = Bukkit.getPlayer(id);
        if (on != null) {
            plugin.tiers().refresh(on, null);
            plugin.boards().refresh(on);
        }
        Tier tier = plugin.tiers().tierOf(id);
        Text.ok(sender, "ELO de <white>" + Text.escape(name) + "</white>: " + before + " -> <yellow>" + plugin.stats().globalElo(id)
                + "</yellow>, rango " + tier.mini() + " " + tier.name());
        plugin.getLogger().info(sender.getName() + " ajusto el ELO de " + name + " (" + sub
                + (args.length > 3 ? " " + args[3] : "") + ")");
    }

    private UUID resolveId(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) return cached.getUniqueId();
        return plugin.stats().findIdByName(name);
    }

    private void doctor(CommandSender s) {
        Text.info(s, "<gold><bold>Diagnostico de PracticeArena Lite</bold></gold>");
        Text.info(s, "Mundo lobby '" + plugin.lobbyWorldName() + "' cargado: " + ok(Bukkit.getWorld(plugin.lobbyWorldName()) != null));
        Text.info(s, "Mundo arenas '" + plugin.arenaWorldName() + "' cargado: " + ok(Bukkit.getWorld(plugin.arenaWorldName()) != null));
        Text.info(s, "Spawn del lobby definido (/practice setlobby): " + ok(plugin.arenas().lobbyRef() != null));
        for (com.lostworld.practicelite.ffa.FfaArena fa : plugin.ffa().all()) {
            String problem = fa.problem(plugin.ffa().kitOf(fa));
            boolean needsRegion = fa.canPlace() || fa.breakRule() != com.lostworld.practicelite.ffa.FfaArena.BreakRule.NADA || fa.resetSeconds() > 0;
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
        for (Arena a : plugin.arenas().all()) {
            if (!a.enabled()) continue;
            enabled++;
            if (plugin.arenas().usable(a, MatchType.UNRANKED_1V1)) duel++;
        }
        Text.info(s, "Arenas en total (duelo + FFA + SkyWars): " + com.lostworld.practicelite.lite.Limits.arenasUsed(plugin) + "/" + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL
                + " <gray>| duelo activas " + enabled + ", usables " + duel + " " + ok(duel > 0) + " <gray>| FFA: " + plugin.ffa().all().size()
                + "/" + com.lostworld.practicelite.lite.Limits.MAX_FFA_ARENAS);
        Text.info(s, "Modalidades: " + plugin.kits().all().size() + "/" + com.lostworld.practicelite.lite.Limits.MAX_MODES
                + " <gray>| party: " + com.lostworld.practicelite.lite.Limits.MAX_PARTY_SIZE + " jugadores | trims: " + String.join(", ", plugin.trims().availablePatterns())
                + " | tintes: " + String.join(", ", plugin.trims().availableMaterials()));
        String problem1v1 = plugin.matches().arenaProblem(MatchType.UNRANKED_1V1);
        if (problem1v1 != null) Text.info(s, "  <red>1v1:</red> " + problem1v1);
        for (Arena a : plugin.arenas().all()) {
            if (!a.enabled()) continue;
            for (MatchType t : new MatchType[]{MatchType.UNRANKED_1V1}) {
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
            if (!k.hasItems()) continue;
            int n = 0;
            for (Arena a : plugin.arenas().all()) {
                if (plugin.arenas().usable(a, MatchType.UNRANKED_1V1) && plugin.arenas().allowsKit(a, k)) n++;
            }
            String g = ArenaManager.groupOf(k);
            Text.info(s, "  <white>" + k.name() + "</white> <gray>(grupo " + g + (plugin.arenas().anyTagged(g) ? "" : ", usa arenas generales")
                    + "):</gray> " + n + " " + ok(n > 0));
        }
        Text.info(s, "PlaceholderAPI presente: " + ok(Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null)
                + " (solo hace falta para usar el tier en TAB)");
        Text.info(s, "Forja: " + (plugin.forge().enabled() ? plugin.forge().stationCount() + " yunques, " + plugin.forge().altarCount() + " altares de fusion" : "<red>desactivada"));
        int swReady = plugin.skywars().readyMaps().size();
        Text.info(s, "SkyWars " + (plugin.skywars().enabled() ? "activado" : "<red>desactivado</red><gray>") + ": mapa "
                + plugin.arenas().skyWarsCount() + "/" + com.lostworld.practicelite.lite.Limits.MAX_SKYWARS_MAPS + ", listo " + ok(swReady >= 1));
        for (Arena a : plugin.arenas().all()) {
            if (!a.isSkyWars()) continue;
            List<String> problems = plugin.skywars().problems(a);
            if (!problems.isEmpty()) Text.info(s, "  <red>" + a.name() + ":</red> " + String.join("; ", problems));
        }
        Text.info(s, "Scoreboard propio de PvP: " + ok(plugin.boards().enabled()));
        Text.info(s, "Ocultar el scoreboard de TAB automaticamente: " + ok(plugin.boards().tabHookAvailable())
                + (plugin.boards().tabHookAvailable() ? "" : " (no disponible: oculta el de TAB en spawn/arenas desde la config de TAB)"));
        Text.info(s, "Partidas activas ahora: " + plugin.matches().all().size());
    }

    private void help(CommandSender s) {
        Text.info(s, "<gold><bold>PracticeArena Lite</bold></gold> <gray>v" + plugin.getPluginMeta().getVersion());
        Text.info(s, "<white>/practice setlobby</white> - guarda el spawn del lobby PvP");
        Text.info(s, "<white>/practice arena</white> create|delete|list|info|set|wand|show|group|tp|enable|disable <gray>(max " + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL + " en total)");
        Text.info(s, "<white>/practice kit</white> create|delete|save|reset|list|info|give|set|preset <gray>(max " + com.lostworld.practicelite.lite.Limits.MAX_MODES + " modos)");
        Text.info(s, "<white>/practice ffa</white> menu|create|wand|spawn|kit|opcion|reset|... <gray>(1 arena FFA)");
        Text.info(s, "<white>/practice skywars</white> create|region|addspawn|scanchests|info|kit|... <gray>(1 mapa)");
        Text.info(s, "<white>/practice doctor</white> - diagnostico de configuracion (mundos, kits, arenas)");
        Text.info(s, "<white>/practice tops</white> - top de ELO global");
        Text.info(s, "<white>/practice elo</white> info|set|add|remove|reset - ajustar el ELO global a mano");
        Text.info(s, "<white>/practice forceend <jugador></white> | <white>matches</white> | <white>reload</white>");
        Text.info(s, "<white>/practice pro</white> - que trae la version Pro");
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
            plugin.pro().locked(p, "menu de arenas");
            return;
        }
        if (sub.equals("list")) {
            if (plugin.arenas().all().isEmpty()) Text.info(sender, "No hay arenas todavia.");
            for (Arena a : plugin.arenas().all()) {
                Text.info(sender, "<white>" + a.name() + "</white> " + (a.enabled() ? "<green>activa" : "<red>desactivada")
                        + (a.busy() ? " <yellow>(en uso)" : "")
                        + " <dark_gray>|</dark_gray> <gray>grupos: <white>" + (a.isGeneral() ? "general" : String.join(", ", a.groups())) + "</white>"
                        + " <dark_gray>|</dark_gray> <gray>esquinas " + ok(a.hasRegion())
                        + " 1v1 " + ok(plugin.arenas().usable(a, MatchType.UNRANKED_1V1)));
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
                if (plugin.arenas().create(name) == null) {
                    plugin.pro().limitReached(sender, "Ya tienes " + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL
                            + " arenas (duelo + FFA + SkyWars), el maximo de la version Lite.");
                    return;
                }
                Text.ok(sender, "Arena <white>" + name + "</white> creada. Pasos:");
                Text.info(sender, "1. Esquinas (OBLIGATORIAS): <white>/practice arena wand " + name + "</white> y clic izquierdo en un bloque"
                        + " de una esquina de abajo, clic derecho en la esquina opuesta de arriba.");
                Text.info(sender, "2. Spawns: <white>/practice arena set " + name + " duel1</white> y <white>duel2</white> (opcional center).");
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
                Text.info(sender, "Modos disponibles: 1v1 " + ok(a.getPoint("duel1") != null && a.getPoint("duel2") != null));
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
                    Text.error(sender, "Uso: /practice arena drops " + a.name() + " <default|never|always>");
                    return;
                }
                DeathDrops d = DeathDrops.parse(args[3]);
                if (d == null && !args[3].equalsIgnoreCase("default")) {
                    Text.error(sender, "Usa default, never o always.");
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
            plugin.pro().locked(p, "editor de kits por menu");
            return;
        }
        if (sub.equals("list")) {
            for (Kit k : plugin.kits().all()) {
                Text.info(sender, "<white>" + k.name() + "</white> " + k.display() + " " + (plugin.kits().customItems(k.name())
                        ? "<yellow>(items personalizados)" : "<gray>(items por defecto)"));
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
                if (kit == null) {
                    Text.error(sender, "No existe el modo " + name + ". Crealo antes con <white>/practice kit create " + name + "</white>.");
                    return;
                }
                plugin.kits().saveItems(name, p);
                Text.ok(sender, "Items del modo <white>" + kit.name() + "</white> guardados desde tu inventario, armadura y offhand."
                        + " <gray>(/practice kit reset " + kit.name() + " vuelve a los de fabrica)");
            }
            case "create" -> {
                if (kit != null) {
                    Text.error(sender, "Ya existe el modo " + kit.name() + ".");
                    return;
                }
                if (!name.matches("[A-Za-z0-9_-]{1,24}")) {
                    Text.error(sender, "Nombre invalido: solo letras, numeros, - y _ (max 24).");
                    return;
                }
                String template = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : null;
                if (template != null && !com.lostworld.practicelite.kit.DefaultKits.IDS.contains(template)) {
                    Text.error(sender, "Plantillas: " + String.join(", ", com.lostworld.practicelite.kit.DefaultKits.IDS) + ".");
                    return;
                }
                Kit created = plugin.kits().create(name, template);
                if (created == null) {
                    plugin.pro().limitReached(sender, "Ya tienes " + com.lostworld.practicelite.lite.Limits.MAX_MODES
                            + " modalidades, el maximo de la version Lite. Borra una con /practice kit delete NOMBRE.");
                    return;
                }
                Text.ok(sender, "Modo <white>" + created.name() + "</white> creado (" + plugin.kits().all().size() + "/" + com.lostworld.practicelite.lite.Limits.MAX_MODES + ")."
                        + (created.hasItems() ? " Trae los items de la plantilla." : " Ponte los items y usa <white>/practice kit save " + created.name() + "</white>."));
            }
            case "delete" -> {
                if (kit == null) {
                    Text.error(sender, "No existe ese modo.");
                    return;
                }
                plugin.kits().delete(kit.name());
                Text.ok(sender, "Modo <white>" + kit.name() + "</white> borrado (" + plugin.kits().all().size() + "/" + com.lostworld.practicelite.lite.Limits.MAX_MODES + ").");
            }
            case "reset" -> {
                if (plugin.kits().resetItems(name)) Text.ok(sender, "El modo " + name + " volvio a sus items de fabrica.");
                else Text.error(sender, "No existe ese modo.");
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
                Text.info(sender, "ender-pearls: " + kit.enderPearls() + " | fall-damage: " + kit.fallDamage() + " | item-drop: " + kit.itemDrop());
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
                    : com.lostworld.practicelite.kit.KitManager.materials(Arrays.asList(value.split("[, ]+"))));
            case "ender-pearls" -> kit.setEnderPearls(Boolean.parseBoolean(value));
            case "fall-damage" -> kit.setFallDamage(Boolean.parseBoolean(value));
            case "item-drop" -> kit.setItemDrop(Boolean.parseBoolean(value));
            case "death-drops" -> {
                DeathDrops d = DeathDrops.parse(value);
                if (d == null) {
                    Text.error(sender, "Usa NEVER o ALWAYS.");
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
        com.lostworld.practicelite.stats.Leaderboards lb = plugin.leaderboards();
        if (args.length >= 2 && args[1].equalsIgnoreCase("refresh")) {
            lb.refresh();
            Text.ok(sender, "Top recalculado.");
            return;
        }
        if (lb.lastRefresh() == 0L) lb.refresh();
        List<com.lostworld.practicelite.stats.Leaderboards.Entry> list = lb.board("global");
        Text.info(sender, "<gold>Top ELO global</gold> <gray>(" + list.size() + " jugadores)");
        for (int i = 0; i < Math.min(lb.size(), list.size()); i++) {
            Text.info(sender, "<white>#" + (i + 1) + " " + Text.escape(list.get(i).name()) + " <gray>- <yellow>" + list.get(i).value());
        }
        Text.info(sender, "<gray>Placeholders: <white>%practicelite_top_global_1_name%</white> y <white>%practicelite_top_global_1_value%");
        Text.info(sender, "<gray>Tops por modo, de victorias y hologramas propios: version Pro (<white>/practice pro</white>).");
    }

    private static final List<String> KIT_ATTRIBUTES = List.of("display", "icon", "gamemode", "natural-regen", "hunger",
            "placeable", "breakable", "explodable", "protect-border", "unbreakable-blocks", "arena-group", "ender-pearls",
            "fall-damage", "item-drop", "death-drops");

    // =====================================================================
    //  Tab
    // =====================================================================

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("practice.admin")) return args.length == 1 ? List.of("pro") : List.of();
        if (sender instanceof Player tp && !plugin.isPracticeWorld(tp.getWorld())) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("setlobby", "arena", "kit", "doctor", "elo", "forceend", "matches", "reload", "tops", "ffa", "skywars", "pro"));
        } else if (args[0].equalsIgnoreCase("ffa")) {
            out.addAll(plugin.ffaCommands().adminTab(args));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "arena" -> out.addAll(List.of("create", "delete", "list", "info", "set", "wand", "show", "group", "drops", "tp", "enable", "disable"));
                case "tops", "leaderboards" -> out.add("refresh");
                case "kit" -> out.addAll(List.of("create", "delete", "save", "reset", "list", "info", "give", "set", "preset"));
                case "forceend" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                case "elo" -> out.addAll(List.of("info", "set", "add", "remove", "reset"));
                default -> { }
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("arena") && !args[1].equalsIgnoreCase("create") && !args[1].equalsIgnoreCase("list")) {
                plugin.arenas().all().forEach(a -> out.add(a.name()));
            } else if (args[0].equalsIgnoreCase("kit") && !args[1].equalsIgnoreCase("list")) {
                plugin.kits().all().forEach(k -> out.add(k.name()));
            }
        } else if (args.length == 4) {
            if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("set")) {
                out.addAll(Arena.POINTS);
                out.addAll(List.of("corner1", "corner2"));
            } else if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("group")) {
                out.addAll(List.of("add", "remove", "clear", "list"));
            } else if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("drops")) {
                out.addAll(List.of("default", "never", "always"));
            } else if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("preset")) {
                out.addAll(List.of("nobuild", "build", "crystal", "crystal-placed"));
            } else if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("create")) {
                out.addAll(com.lostworld.practicelite.kit.DefaultKits.IDS);
            } else if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")) {
                out.addAll(KIT_ATTRIBUTES);
            }
        } else if (args.length == 5 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")
                && args[3].equalsIgnoreCase("death-drops")) {
            out.addAll(List.of("NEVER", "ALWAYS"));
        } else if (args.length == 5 && args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("group")) {
            plugin.kits().all().forEach(k -> out.add(ArenaManager.groupOf(k)));
        }
        if (args.length >= 2 && (args[0].equalsIgnoreCase("skywars") || args[0].equalsIgnoreCase("sw"))) {
            out.clear();
            out.addAll(new com.lostworld.practicelite.skywars.SkyWarsAdmin(plugin).tab(args));
        }
        if (args[0].equalsIgnoreCase("elo")) {
            if (args.length == 3) {
                Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            } else if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                plugin.tiers().all().forEach(t -> out.add(t.id()));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
