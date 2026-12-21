package com.lostworld.practicelite.ffa;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.kit.Kit;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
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

/** /ffa (jugadores) y /practice ffa ... (admins). */
public class FfaCommands implements CommandExecutor, TabCompleter {

    private final PracticePlugin plugin;

    public FfaCommands(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    private FfaManager ffa() { return plugin.ffa(); }

    // =====================================================================
    //  /ffa
    // =====================================================================

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Text.error(sender, "Solo jugadores.");
            return true;
        }
        if (args.length == 0) {
            FfaMenus.select(plugin, p);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "salir", "leave" -> {
                if (!ffa().leave(p, true)) Text.error(p, "No estas en ninguna arena FFA.");
            }
            case "stats", "estadisticas" -> {
                FfaStats.Row r = ffa().stats().peek(p.getUniqueId());
                int k = r == null ? 0 : r.kills, d = r == null ? 0 : r.deaths;
                Text.info(p, "FFA: <green>" + k + "</green> kills, <red>" + d + "</red> muertes, KDR <white>"
                        + String.format(Locale.ROOT, "%.2f", d == 0 ? k : k / (double) d) + "</white>, mejor racha <gold>"
                        + (r == null ? 0 : r.bestStreak) + "</gold>.");
            }
            case "list", "lista" -> {
                for (FfaArena a : ffa().all()) {
                    if (!a.enabled()) continue;
                    Text.info(p, a.display() + " <gray>(" + a.name() + ") - jugando: <white>" + a.players().size());
                }
            }
            default -> {
                FfaArena a = ffa().get(args[0]);
                if (a == null || !a.enabled()) {
                    Text.error(p, "No hay una arena FFA abierta con ese nombre. Usa <white>/ffa</white> para ver el menu.");
                    return true;
                }
                ffa().join(p, a);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("salir", "stats", "list"));
            for (FfaArena a : ffa().all()) if (a.enabled()) out.add(a.name());
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }

    // =====================================================================
    //  /practice ffa ...
    // =====================================================================

    public static final List<String> ADMIN_SUBS = List.of("menu", "create", "delete", "list", "info", "wand", "set", "spawn",
            "kit", "display", "opcion", "reset", "enable", "disable", "tp", "recargar");

    public static final List<String> OPTIONS = List.of("modo", "botin", "renovar-kit", "curar", "romper", "poner", "explosiones",
            "soltar-bloques", "proteger-borde", "desaparecer", "reset", "destino-reset", "renovar-en-reset", "proteccion",
            "combate", "al-morir", "max-jugadores", "hambre", "regeneracion", "caida", "perlas", "tirar-items", "irrompible");

    private void help(CommandSender s) {
        Text.info(s, "<white>/practice ffa create NOMBRE crystal|nethpot|uhc</white> - crea la arena con los valores del modo");
        Text.info(s, "<white>/practice ffa menu [NOMBRE]</white> - menu para configurar todo con clics");
        Text.info(s, "<white>/practice ffa wand NOMBRE</white> | <white>set NOMBRE corner1|corner2|center</white> - cuboide y centro");
        Text.info(s, "<white>/practice ffa spawn NOMBRE add|remove N|list|clear|tp N</white>");
        Text.info(s, "<white>/practice ffa kit NOMBRE KIT|aqui|quitar</white> (aqui = tu inventario como kit propio)");
        Text.info(s, "<white>/practice ffa opcion NOMBRE OPCION VALOR</white> - ej: reset 10m, botin asesino, romper todo");
        Text.info(s, "<white>/practice ffa display NOMBRE TEXTO</white> | <white>reset|enable|disable|tp|info|delete NOMBRE</white> | <white>list</white> | <white>recargar</white>");
    }

    public void admin(CommandSender sender, String[] args) {
        if (args.length < 2) {
            help(sender);
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        Player p = sender instanceof Player pl ? pl : null;
        switch (sub) {
            case "menu" -> {
                if (p == null) {
                    Text.error(sender, "Solo jugadores.");
                    return;
                }
                if (args.length >= 3) {
                    FfaArena a = need(sender, args[2]);
                    if (a != null) FfaMenus.arenaPage(plugin, p, a);
                } else {
                    FfaMenus.adminList(plugin, p);
                }
                return;
            }
            case "list" -> {
                if (ffa().all().isEmpty()) Text.info(sender, "No hay arenas FFA.");
                for (FfaArena a : ffa().all()) {
                    String problem = a.problem(ffa().kitOf(a));
                    Text.info(sender, "<white>" + a.name() + "</white> " + a.display() + " <gray>| " + a.mode().display() + " | "
                            + (!a.enabled() ? "<red>cerrada" : problem != null ? "<red>" + problem : "<green>abierta")
                            + " <gray>| jugando: <white>" + a.players().size());
                }
                return;
            }
            case "recargar", "reload" -> {
                ffa().reload();
                Text.ok(sender, "ffa.yml recargado (" + ffa().all().size() + " arenas).");
                return;
            }
            case "create" -> {
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice ffa create NOMBRE crystal|nethpot|uhc");
                    return;
                }
                if (ffa().get(args[2]) != null) {
                    Text.error(sender, "Ya existe una arena FFA con ese nombre.");
                    return;
                }
                if (!args[2].matches("[A-Za-z0-9_-]{1,32}")) {
                    Text.error(sender, "Nombre invalido (solo letras, numeros, _ y -).");
                    return;
                }
                FfaMode mode = FfaMode.parse(args[3]);
                if (mode == null) {
                    Text.error(sender, "Modo invalido: crystal, nethpot o uhc.");
                    return;
                }
                FfaArena a = ffa().create(args[2], mode);
                if (a == null) {
                    plugin.pro().limitReached(sender, (plugin.ffa().all().isEmpty() ? "Ya tienes " + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL + " arenas (duelo + FFA + SkyWars), el maximo de la version Lite." : "La version Lite tiene 1 arena FFA (y ya existe).") + " Borra una o pasate a la Pro para tener todas las que quieras.");
                    return;
                }
                Text.ok(sender, "Arena FFA <white>" + a.name() + "</white> creada (" + mode.display() + ").");
                Text.info(sender, "Ahora: esquinas (<white>/practice ffa wand " + a.name() + "</white>), spawns y kit. Todo esta en <white>/practice ffa menu " + a.name() + "</white>.");
                if (p != null) FfaMenus.arenaPage(plugin, p, a);
                return;
            }
            default -> { }
        }
        if (args.length < 3) {
            help(sender);
            return;
        }
        FfaArena a = need(sender, args[2]);
        if (a == null) return;
        switch (sub) {
            case "delete" -> {
                ffa().delete(a.name());
                Text.ok(sender, "Arena FFA " + a.name() + " borrada (los bloques cambiados se regeneraron).");
            }
            case "info" -> info(sender, a);
            case "wand" -> {
                if (p == null) return;
                p.getInventory().addItem(FfaMenus.wand(a));
                Text.ok(p, "Varita en tu inventario: clic izquierdo = esquina 1, derecho = esquina 2.");
            }
            case "set" -> {
                if (p == null || args.length < 4) {
                    Text.error(sender, "Uso (en el juego): /practice ffa set NOMBRE corner1|corner2|center");
                    return;
                }
                LocRef here = LocRef.of(p.getLocation());
                switch (args[3].toLowerCase(Locale.ROOT)) {
                    case "corner1", "region1", "esquina1" -> a.region1 = LocRef.of(p.getLocation().getBlock().getLocation());
                    case "corner2", "region2", "esquina2" -> a.region2 = LocRef.of(p.getLocation().getBlock().getLocation());
                    case "center", "centro" -> a.center = here;
                    default -> {
                        Text.error(p, "Punto invalido: corner1, corner2 o center.");
                        return;
                    }
                }
                ffa().save();
                Text.ok(p, "Guardado " + args[3] + " de " + a.name() + ".");
            }
            case "spawn" -> spawn(sender, p, a, args);
            case "kit" -> {
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice ffa kit NOMBRE KIT|aqui|quitar");
                    return;
                }
                String v = args[3];
                if (v.equalsIgnoreCase("aqui") || v.equalsIgnoreCase("here")) {
                    if (p == null) return;
                    Kit own = new Kit("ffa-" + a.name());
                    own.setItems(p.getInventory().getStorageContents(), p.getInventory().getArmorContents(), p.getInventory().getItemInOffHand());
                    if (!own.hasItems()) {
                        Text.error(p, "Tu inventario esta vacio.");
                        return;
                    }
                    a.ownKit = own;
                    Text.ok(p, "Tu inventario es ahora el kit propio de " + a.name() + ".");
                } else if (v.equalsIgnoreCase("quitar") || v.equalsIgnoreCase("none")) {
                    a.ownKit = null;
                    Text.ok(sender, "Kit propio quitado. Kit de kits.yml: " + (a.kitName == null ? "ninguno" : a.kitName));
                } else {
                    Kit k = plugin.kits().get(v);
                    if (k == null || !k.hasItems()) {
                        Text.error(sender, "No existe ese kit (o no tiene items).");
                        return;
                    }
                    a.kitName = k.name();
                    a.ownKit = null;
                    Text.ok(sender, a.name() + " usa ahora el kit " + k.name() + ".");
                }
                ffa().save();
            }
            case "display" -> {
                if (args.length < 4) {
                    Text.error(sender, "Uso: /practice ffa display NOMBRE TEXTO (admite <colores>)");
                    return;
                }
                a.display = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                ffa().save();
                Text.ok(sender, "Nombre visible: " + a.display);
            }
            case "opcion", "option", "set-option" -> option(sender, a, args);
            case "reset" -> {
                ffa().resetMap(a, true);
                Text.ok(sender, "Reset del mapa de " + a.name() + " en marcha (" + a.blocks().size() + " bloques).");
            }
            case "enable", "disable" -> {
                a.enabled = sub.equals("enable");
                if (!a.enabled) ffa().kickAll(a, "<red>La arena FFA se cerro.");
                ffa().save();
                Text.ok(sender, a.name() + (a.enabled ? " abierta." : " cerrada."));
            }
            case "tp" -> {
                if (p == null) return;
                Location l = a.center() != null ? a.center().toLocation() : a.spawns().isEmpty() ? null : a.spawns().get(0).toLocation();
                if (l == null) Text.error(p, "No tiene centro ni spawns.");
                else p.teleport(l);
            }
            default -> help(sender);
        }
    }

    private FfaArena need(CommandSender s, String name) {
        FfaArena a = ffa().get(name);
        if (a == null) Text.error(s, "No existe la arena FFA '" + Text.escape(name) + "'. Mira /practice ffa list.");
        return a;
    }

    private void info(CommandSender s, FfaArena a) {
        String problem = a.problem(ffa().kitOf(a));
        Text.info(s, "<white>" + a.name() + "</white> " + a.display() + " <gray>(" + a.mode().display() + ")");
        Text.info(s, "Estado: " + (!a.enabled() ? "<red>cerrada" : problem != null ? "<red>" + problem : "<green>abierta")
                + " <gray>| jugando: <white>" + a.players().size() + " <gray>| kit: <white>" + a.kitLabel());
        Text.info(s, "Cuboide: <white>" + (a.hasRegion() ? (a.maxX() - a.minX() + 1) + "x" + (a.maxY() - a.minY() + 1) + "x" + (a.maxZ() - a.minZ() + 1) : "no")
                + " <gray>| spawns: <white>" + a.spawns().size() + " <gray>| centro: <white>" + (a.center() != null ? "si" : "no"));
        Text.info(s, "Botin: <white>" + a.loot().label() + " <gray>| renovar kit al matar: <white>" + a.refillOnKill()
                + " <gray>| curar al matar: <white>" + a.healOnKill());
        Text.info(s, "Romper: <white>" + a.breakRule().label() + " <gray>| poner: <white>" + a.canPlace() + " <gray>| explosiones: <white>" + a.explosions()
                + " <gray>| desaparecen: <white>" + (a.decaySeconds() > 0 ? a.decaySeconds() + "s" : "no"));
        Text.info(s, "Reset: <white>" + (a.resetSeconds() > 0 ? a.resetSeconds() / 60 + " min " + a.resetSeconds() % 60 + "s" : "no")
                + " <gray>| destino: <white>" + a.resetTarget().name().toLowerCase(Locale.ROOT) + " <gray>| bloques cambiados: <white>" + a.blocks().size());
        if (!a.hasRegion() && (a.canPlace() || a.breakRule() != FfaArena.BreakRule.NADA || a.resetSeconds() > 0)) {
            Text.error(s, "Sin cuboide no se puede romper/poner ni resetear: marca las esquinas con la varita.");
        }
    }

    private void spawn(CommandSender sender, Player p, FfaArena a, String[] args) {
        String action = args.length >= 4 ? args[3].toLowerCase(Locale.ROOT) : "list";
        switch (action) {
            case "add" -> {
                if (p == null) return;
                a.spawns.add(LocRef.of(p.getLocation()));
                ffa().save();
                Text.ok(p, "Spawn #" + a.spawns().size() + " agregado.");
            }
            case "remove" -> {
                int n = args.length >= 5 ? parseInt(args[4]) : a.spawns().size();
                if (n < 1 || n > a.spawns().size()) {
                    Text.error(sender, "Numero invalido (1-" + a.spawns().size() + ").");
                    return;
                }
                a.spawns.remove(n - 1);
                ffa().save();
                Text.ok(sender, "Spawn #" + n + " borrado.");
            }
            case "clear" -> {
                a.spawns.clear();
                ffa().save();
                Text.ok(sender, "Spawns borrados.");
            }
            case "tp" -> {
                if (p == null) return;
                int n = args.length >= 5 ? parseInt(args[4]) : 1;
                if (n < 1 || n > a.spawns().size()) {
                    Text.error(p, "Numero invalido.");
                    return;
                }
                Location l = a.spawns().get(n - 1).toLocation();
                if (l != null) p.teleport(l);
            }
            default -> {
                Text.info(sender, "Spawns de " + a.name() + ": " + a.spawns().size());
                for (int i = 0; i < a.spawns().size(); i++) {
                    LocRef r = a.spawns().get(i);
                    Text.info(sender, String.format(Locale.ROOT, " #%d %s %.1f %.1f %.1f", i + 1, r.world(), r.x(), r.y(), r.z()));
                }
            }
        }
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Boolean bool(String v) {
        return switch (v.toLowerCase(Locale.ROOT)) {
            case "si", "sí", "true", "on", "yes", "1" -> true;
            case "no", "false", "off", "0" -> false;
            default -> null;
        };
    }

    private static int seconds(String v) {
        String s = v.trim().toLowerCase(Locale.ROOT);
        if (s.equals("no") || s.equals("off") || s.equals("nunca")) return 0;
        if (s.endsWith("min")) return Integer.parseInt(s.substring(0, s.length() - 3)) * 60;
        if (s.endsWith("m")) return Integer.parseInt(s.substring(0, s.length() - 1)) * 60;
        if (s.endsWith("s")) return Integer.parseInt(s.substring(0, s.length() - 1));
        return Integer.parseInt(s);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String v) {
        try {
            return Enum.valueOf(type, v.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void option(CommandSender s, FfaArena a, String[] args) {
        if (args.length < 5) {
            Text.error(s, "Uso: /practice ffa opcion NOMBRE OPCION VALOR");
            Text.info(s, "Opciones: <white>" + String.join(", ", OPTIONS));
            return;
        }
        String key = args[3].toLowerCase(Locale.ROOT);
        String v = args[4];
        Boolean b = bool(v);
        try {
            switch (key) {
                case "modo", "mode" -> {
                    FfaMode m = FfaMode.parse(v);
                    if (m == null) throw new IllegalArgumentException("crystal, nethpot o uhc");
                    a.mode = m;
                    m.applyDefaults(a);
                }
                case "botin", "loot" -> {
                    FfaArena.Loot l = parseEnum(FfaArena.Loot.class, v);
                    if (l == null) throw new IllegalArgumentException("nada, suelo o asesino");
                    a.loot = l;
                }
                case "romper", "break" -> {
                    FfaArena.BreakRule r = parseEnum(FfaArena.BreakRule.class, v);
                    if (r == null) throw new IllegalArgumentException("nada, puestos o todo");
                    a.breakRule = r;
                }
                case "destino-reset", "reset-target" -> {
                    FfaArena.ResetTarget t = parseEnum(FfaArena.ResetTarget.class, v);
                    if (t == null) throw new IllegalArgumentException("superficie, centro, spawns o ninguno");
                    a.resetTarget = t;
                }
                case "al-morir", "on-death" -> {
                    FfaArena.OnDeath d = parseEnum(FfaArena.OnDeath.class, v);
                    if (d == null) throw new IllegalArgumentException("reaparecer o lobby");
                    a.onDeath = d;
                }
                case "reset" -> {
                    a.resetSeconds = Math.max(0, seconds(v));
                    a.nextResetAt = a.resetSeconds > 0 ? System.currentTimeMillis() + a.resetSeconds * 1000L : 0L;
                }
                case "desaparecer", "decay" -> a.decaySeconds = Math.max(0, seconds(v));
                case "proteccion", "protection" -> a.spawnProtection = Math.max(0, seconds(v));
                case "combate", "combat" -> a.combatSeconds = Math.max(0, seconds(v));
                case "max-jugadores", "max-players" -> a.maxPlayers = Math.max(0, Integer.parseInt(v));
                case "irrompible", "unbreakable" -> {
                    // irrompible NOMBRE add|remove MATERIAL
                    if (args.length < 6) throw new IllegalArgumentException("add|remove MATERIAL");
                    Material m = Material.matchMaterial(args[5]);
                    if (m == null || !m.isBlock()) throw new IllegalArgumentException("material de bloque valido");
                    if (v.equalsIgnoreCase("add")) a.unbreakable.add(m);
                    else a.unbreakable.remove(m);
                }
                default -> {
                    if (b == null) throw new IllegalArgumentException("si o no");
                    switch (key) {
                        case "renovar-kit", "refill" -> a.refillOnKill = b;
                        case "curar", "heal" -> a.healOnKill = b;
                        case "poner", "place" -> a.place = b;
                        case "explosiones", "explosions" -> a.explosions = b;
                        case "soltar-bloques", "drop-blocks" -> a.dropBlocks = b;
                        case "proteger-borde", "protect-border" -> a.protectBorder = b;
                        case "renovar-en-reset" -> a.refillOnReset = b;
                        case "hambre", "hunger" -> a.hunger = b;
                        case "regeneracion", "natural-regen" -> a.naturalRegen = b;
                        case "caida", "fall-damage" -> a.fallDamage = b;
                        case "perlas", "pearls" -> a.enderPearls = b;
                        case "tirar-items", "item-drop" -> a.itemDrop = b;
                        default -> {
                            Text.error(s, "Opcion desconocida. Opciones: <white>" + String.join(", ", OPTIONS));
                            return;
                        }
                    }
                }
            }
        } catch (NumberFormatException e) {
            Text.error(s, "Valor invalido: usa un numero o tiempo (ej. 10m, 30s).");
            return;
        } catch (IllegalArgumentException e) {
            Text.error(s, "Valor invalido: " + e.getMessage() + ".");
            return;
        }
        ffa().save();
        Text.ok(s, a.name() + ": " + key + " = " + String.join(" ", Arrays.copyOfRange(args, 4, args.length)));
    }

    public List<String> adminTab(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) out.addAll(ADMIN_SUBS);
        else if (args.length == 3 && !args[1].equalsIgnoreCase("create") && !args[1].equalsIgnoreCase("list")) {
            for (FfaArena a : ffa().all()) out.add(a.name());
        } else if (args.length == 4) {
            switch (args[1].toLowerCase(Locale.ROOT)) {
                case "create" -> out.addAll(List.of("crystal", "nethpot", "uhc"));
                case "set" -> out.addAll(List.of("corner1", "corner2", "center"));
                case "spawn" -> out.addAll(List.of("add", "remove", "list", "clear", "tp"));
                case "kit" -> {
                    out.addAll(List.of("aqui", "quitar"));
                    plugin.kits().all().forEach(k -> out.add(k.name()));
                }
                case "opcion" -> out.addAll(OPTIONS);
                default -> { }
            }
        } else if (args.length == 5 && args[1].equalsIgnoreCase("opcion")) {
            switch (args[3].toLowerCase(Locale.ROOT)) {
                case "modo" -> out.addAll(List.of("crystal", "nethpot", "uhc"));
                case "botin" -> out.addAll(List.of("nada", "suelo", "asesino"));
                case "romper" -> out.addAll(List.of("nada", "puestos", "todo"));
                case "destino-reset" -> out.addAll(List.of("superficie", "centro", "spawns", "ninguno"));
                case "al-morir" -> out.addAll(List.of("reaparecer", "lobby"));
                case "reset" -> out.addAll(List.of("no", "5m", "10m", "15m"));
                case "desaparecer" -> out.addAll(List.of("no", "30s", "60s"));
                case "irrompible" -> out.addAll(List.of("add", "remove"));
                default -> out.addAll(List.of("si", "no"));
            }
        }
        return out;
    }
}
