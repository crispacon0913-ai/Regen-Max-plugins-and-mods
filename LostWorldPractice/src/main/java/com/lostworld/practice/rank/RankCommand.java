package com.lostworld.practice.rank;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** /rango: administra rangos y permisos (reemplazo de /lp). Funciona desde consola (para Tebex). */
public class RankCommand implements TabExecutor {

    private static final List<String> SUBS = List.of("lista", "info", "crear", "borrar", "editar", "heredar", "noheredar",
            "permiso", "jugador", "dar", "quitar", "poner", "permjugador", "verificar", "importar", "recargar");
    private static final List<String> EDIT_FIELDS = List.of("prefijo", "sufijo", "nombre", "color", "colorchat", "peso", "defecto");

    private final PracticePlugin plugin;
    private final RankManager ranks;

    public RankCommand(PracticePlugin plugin, RankManager ranks) {
        this.plugin = plugin;
        this.ranks = ranks;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("ayuda")) {
            help(s);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "lista" -> list(s);
            case "info" -> {
                Rank r = need(s, a, 1);
                if (r != null) info(s, r);
            }
            case "crear" -> {
                if (a.length < 2) {
                    Text.error(s, "Uso: /rango crear <rango> [peso]");
                    return true;
                }
                if (ranks.rank(a[1]) != null) {
                    Text.error(s, "Ese rango ya existe.");
                    return true;
                }
                int w = a.length > 2 ? parseInt(a[2], 0) : 0;
                Rank r = ranks.createRank(a[1], w);
                Text.ok(s, "Rango " + r.id() + " creado (peso " + w + "). Ponle prefijo: /rango editar " + r.id() + " prefijo <texto>");
            }
            case "borrar" -> {
                Rank r = need(s, a, 1);
                if (r == null) return true;
                if (r.isDefault()) {
                    Text.error(s, "No puedes borrar el rango por defecto.");
                    return true;
                }
                if (a.length < 3 || !a[2].equalsIgnoreCase("confirmar")) {
                    Text.info(s, "Esto quita el rango " + r.id() + " a todos. Escribe <white>/rango borrar " + r.id() + " confirmar");
                    return true;
                }
                ranks.deleteRank(r);
                Text.ok(s, "Rango " + r.id() + " borrado.");
            }
            case "editar" -> edit(s, a);
            case "heredar", "noheredar" -> {
                Rank r = need(s, a, 1);
                if (r == null) return true;
                Rank parent = a.length > 2 ? ranks.rank(a[2]) : null;
                if (parent == null) {
                    Text.error(s, "Uso: /rango " + sub + " <rango> <rango-padre>");
                    return true;
                }
                if (sub.equals("heredar")) {
                    if (parent == r || inheritsFrom(parent, r.id(), new java.util.HashSet<>())) {
                        Text.error(s, "Eso crearia un ciclo de herencia.");
                        return true;
                    }
                    if (!r.inherits.contains(parent.id())) r.inherits.add(parent.id());
                    Text.ok(s, r.id() + " ahora hereda los permisos de " + parent.id() + ".");
                } else {
                    r.inherits.remove(parent.id());
                    Text.ok(s, r.id() + " ya no hereda de " + parent.id() + ".");
                }
                ranks.rankEdited();
            }
            case "permiso" -> {
                Rank r = need(s, a, 1);
                if (r == null) return true;
                if (a.length < 4) {
                    Text.error(s, "Uso: /rango permiso <rango> add|quitar <permiso>  (-permiso = negado, practice.* = todos)");
                    return true;
                }
                String perm = a[3];
                if (a[2].equalsIgnoreCase("add") || a[2].equalsIgnoreCase("dar")) {
                    r.permissions.remove(perm);
                    r.permissions.add(perm);
                    Text.ok(s, "Permiso " + perm + " agregado a " + r.id() + ".");
                } else {
                    if (!r.permissions.remove(perm)) {
                        Text.error(s, r.id() + " no tenia " + perm + " (mira /rango info " + r.id() + ").");
                        return true;
                    }
                    Text.ok(s, "Permiso " + perm + " quitado de " + r.id() + ".");
                }
                ranks.rankEdited();
            }
            case "jugador" -> {
                if (a.length < 2) {
                    Text.error(s, "Uso: /rango jugador <nick>");
                    return true;
                }
                resolve(s, a[1], (id, name) -> playerInfo(s, id, name));
            }
            case "dar" -> {
                if (a.length < 3) {
                    Text.error(s, "Uso: /rango dar <nick> <rango> [tiempo: 30d, 12h, 1w, perm]");
                    return true;
                }
                Rank r = need(s, a, 2);
                if (r == null) return true;
                long dur = a.length > 3 ? RankManager.parseDuration(a[3]) : 0L;
                if (dur < 0) {
                    Text.error(s, "Tiempo invalido: " + a[3] + " (ejemplos: 30d, 12h, 1w, 1d12h, perm)");
                    return true;
                }
                resolve(s, a[1], (id, name) -> {
                    long exp = ranks.grant(id, name, r, dur);
                    Text.ok(s, name + " ahora tiene " + r.id() + " (" + RankManager.remaining(exp) + ").");
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && p != s) Text.ok(p, "Recibiste el rango " + r.display() + " <green>(" + RankManager.remaining(exp) + ").");
                });
            }
            case "quitar" -> {
                if (a.length < 3) {
                    Text.error(s, "Uso: /rango quitar <nick> <rango>");
                    return true;
                }
                Rank r = need(s, a, 2);
                if (r == null) return true;
                resolve(s, a[1], (id, name) -> {
                    if (ranks.revoke(id, r)) Text.ok(s, "Rango " + r.id() + " quitado a " + name + ".");
                    else Text.error(s, name + " no tenia " + r.id() + ".");
                });
            }
            case "poner" -> {
                if (a.length < 3) {
                    Text.error(s, "Uso: /rango poner <nick> <rango>  (le quita los demas y deja solo ese)");
                    return true;
                }
                Rank r = need(s, a, 2);
                if (r == null) return true;
                resolve(s, a[1], (id, name) -> {
                    ranks.set(id, name, r);
                    Text.ok(s, name + " ahora es solo " + r.id() + ".");
                });
            }
            case "permjugador" -> {
                if (a.length < 4) {
                    Text.error(s, "Uso: /rango permjugador <nick> add|quitar <permiso>");
                    return true;
                }
                boolean add = a[2].equalsIgnoreCase("add") || a[2].equalsIgnoreCase("dar");
                String perm = a[3];
                resolve(s, a[1], (id, name) -> {
                    if (add) {
                        ranks.addPlayerPermission(id, name, perm);
                        Text.ok(s, "Permiso " + perm + " dado a " + name + ".");
                    } else if (ranks.removePlayerPermission(id, perm)) {
                        Text.ok(s, "Permiso " + perm + " quitado a " + name + ".");
                    } else {
                        Text.error(s, name + " no tenia ese permiso suelto.");
                    }
                });
            }
            case "verificar" -> {
                if (a.length < 3) {
                    Text.error(s, "Uso: /rango verificar <nick conectado> <permiso>");
                    return true;
                }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) {
                    Text.error(s, "Ese jugador no esta conectado.");
                    return true;
                }
                boolean has = p.hasPermission(a[2]);
                Text.info(s, p.getName() + " " + (has ? "<green>SI" : "<red>NO") + " <gray>tiene " + Text.escape(a[2])
                        + (p.isOp() ? " <yellow>(es OP: los OP tienen casi todo)" : ""));
            }
            case "importar" -> importLp(s, a);
            case "recargar" -> {
                ranks.load();
                ranks.refreshAll();
                Text.ok(s, "rangos.yml y rangos-jugadores.yml recargados (" + ranks.ranks().size() + " rangos).");
            }
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        s.sendMessage(Text.mm("<gold><bold>Rangos</bold> <gray>(sistema propio, reemplaza a LuckPerms)"));
        String[] lines = {
                "/rango lista <dark_gray>- todos los rangos",
                "/rango info <rango> <dark_gray>- prefijo, permisos, herencia",
                "/rango crear <rango> [peso] <dark_gray>/ borrar <rango>",
                "/rango editar <rango> prefijo|sufijo|nombre|color|colorchat|peso|defecto <valor>",
                "/rango permiso <rango> add|quitar <permiso>",
                "/rango heredar|noheredar <rango> <padre>",
                "/rango dar <nick> <rango> [30d|12h|perm] <dark_gray>- suma tiempo si ya lo tiene",
                "/rango quitar <nick> <rango> <dark_gray>/ poner <nick> <rango>",
                "/rango jugador <nick> <dark_gray>/ permjugador <nick> add|quitar <permiso>",
                "/rango verificar <nick> <permiso>",
                "/rango importar luckperms <archivo> <dark_gray>- de /lp export",
                "/rango recargar"};
        for (String l : lines) s.sendMessage(Text.mm("<yellow>" + l));
    }

    private void list(CommandSender s) {
        s.sendMessage(Text.mm("<gold><bold>Rangos</bold> <gray>(de mayor a menor peso)"));
        for (Rank r : ranks.sortedRanks()) {
            long count = ranks.allPlayers().values().stream().filter(pr -> pr.grants().containsKey(r.id())).count();
            s.sendMessage(Text.mm("<gray>" + r.weight() + " <white>" + r.id() + " <dark_gray>» </dark_gray>")
                    .append(r.prefix()).append(net.kyori.adventure.text.Component.text("Nick", r.nameColor()))
                    .append(r.suffix())
                    .append(Text.mm(" <dark_gray>(" + (r.isDefault() ? "por defecto" : count + " jugadores") + ", "
                            + r.permissions().size() + " permisos)")));
        }
    }

    private void info(CommandSender s, Rank r) {
        s.sendMessage(Text.mm("<gold><bold>Rango " + r.id() + "</bold>" + (r.isDefault() ? " <gray>(por defecto)" : "")));
        s.sendMessage(Text.mm("<gray>Nombre: ").append(r.displayComponent()).append(Text.mm(" <gray>Peso: <white>" + r.weight())));
        s.sendMessage(Text.mm("<gray>Se ve asi: ").append(r.prefix())
                .append(net.kyori.adventure.text.Component.text("Nick", r.nameColor())).append(r.suffix()));
        s.sendMessage(Text.mm("<gray>Prefijo: <white>" + Text.escape(r.prefixRaw()) + " <gray>Color: <white>" + r.nameColorRaw()
                + (r.chatColorRaw().isEmpty() ? "" : " <gray>Chat: <white>" + r.chatColorRaw())));
        s.sendMessage(Text.mm("<gray>Hereda de: <white>" + (r.inherits().isEmpty() ? "-" : String.join(", ", r.inherits()))));
        s.sendMessage(Text.mm("<gray>Permisos (" + r.permissions().size() + "):"));
        for (String p : r.permissions()) {
            s.sendMessage(Text.mm((p.startsWith("-") ? " <red>✘ " : " <green>✔ ") + "<white>" + Text.escape(p.startsWith("-") ? p.substring(1) : p)));
        }
    }

    private void playerInfo(CommandSender s, UUID id, String name) {
        Rank primary = ranks.primary(id);
        s.sendMessage(Text.mm("<gold><bold>" + Text.escape(name) + "</bold> <gray>se muestra como ").append(primary.prefix())
                .append(net.kyori.adventure.text.Component.text(name, primary.nameColor())).append(primary.suffix()));
        RankManager.PlayerRanks pr = ranks.data(id);
        if (pr == null || pr.grants().isEmpty()) {
            s.sendMessage(Text.mm("<gray>Rangos: <white>solo el por defecto"));
        } else {
            SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy HH:mm");
            for (Map.Entry<String, Long> g : pr.grants().entrySet()) {
                String when = g.getValue() == 0L ? "permanente"
                        : RankManager.remaining(g.getValue()) + " <dark_gray>(vence " + f.format(new Date(g.getValue())) + ")";
                s.sendMessage(Text.mm(" <yellow>" + g.getKey() + " <gray>" + when + (ranks.rank(g.getKey()) == null ? " <red>(rango borrado)" : "")));
            }
        }
        if (pr != null && !pr.permissions().isEmpty()) {
            s.sendMessage(Text.mm("<gray>Permisos sueltos: <white>" + Text.escape(String.join(", ", pr.permissions()))));
        }
    }

    private void edit(CommandSender s, String[] a) {
        Rank r = need(s, a, 1);
        if (r == null) return;
        if (a.length < 4 && !(a.length == 3 && a[2].equalsIgnoreCase("defecto"))) {
            Text.error(s, "Uso: /rango editar <rango> prefijo|sufijo|nombre|color|colorchat|peso|defecto <valor>  (\"-\" = vacio)");
            return;
        }
        String field = a[2].toLowerCase(Locale.ROOT);
        String value = a.length > 3 ? String.join(" ", Arrays.copyOfRange(a, 3, a.length)) : "";
        // las comillas permiten un espacio al final: "&c[VIP] "
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1);
        if (value.equals("-")) value = "";
        switch (field) {
            case "prefijo" -> r.prefix = value;
            case "sufijo" -> r.suffix = value;
            case "nombre" -> r.display = value.isEmpty() ? r.id() : value;
            case "color" -> {
                if (Rank.parseColor(value, null) == null) {
                    Text.error(s, "Color invalido. Usa green, gold, &a o #55ff55.");
                    return;
                }
                r.nameColor = value;
            }
            case "colorchat" -> r.chatColor = value;
            case "peso" -> r.weight = parseInt(value, r.weight);
            case "defecto" -> {
                for (Rank o : ranks.ranks()) o.isDefault = false;
                r.isDefault = true;
            }
            default -> {
                Text.error(s, "Campo invalido. Usa: " + String.join(", ", EDIT_FIELDS));
                return;
            }
        }
        ranks.rankEdited();
        s.sendMessage(Text.mm(Text.PREFIX + "<green>Listo. Ahora se ve: ").append(r.prefix())
                .append(net.kyori.adventure.text.Component.text("Nick", r.nameColor())).append(r.suffix()));
    }

    private void importLp(CommandSender s, String[] a) {
        if (a.length < 3 || !a[1].equalsIgnoreCase("luckperms")) {
            Text.error(s, "Uso: /rango importar luckperms <archivo>. Antes, con LuckPerms instalado: /lp export lwp");
            return;
        }
        String name = a[2];
        File[] candidates = {
                new File(plugin.getDataFolder().getParentFile(), "LuckPerms/" + name),
                new File(plugin.getDataFolder().getParentFile(), "LuckPerms/" + name + ".json.gz"),
                new File(plugin.getDataFolder(), name),
                new File(plugin.getDataFolder(), name + ".json.gz")};
        File file = null;
        for (File f : candidates) if (f.isFile()) { file = f; break; }
        if (file == null) {
            Text.error(s, "No encontre " + name + ".json.gz en plugins/LuckPerms/ ni en plugins/LostWorldPractice/.");
            return;
        }
        boolean replace = a.length > 3 && a[3].equalsIgnoreCase("reemplazar");
        File f = file;
        Text.info(s, "Leyendo " + f.getName() + "...");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            LuckPermsImport.Result res;
            try {
                res = LuckPermsImport.read(f);
            } catch (Exception ex) {
                Bukkit.getScheduler().runTask(plugin, () -> Text.error(s, "No se pudo leer: " + ex));
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> applyImport(s, res, replace));
        });
    }

    @SuppressWarnings("unchecked")
    private void applyImport(CommandSender s, LuckPermsImport.Result res, boolean replace) {
        int newRanks = 0;
        int updated = 0;
        for (Rank imp : res.ranks) {
            Rank cur = ranks.rank(imp.id());
            if (cur == null) {
                cur = ranks.createRank(imp.id(), imp.weight);
                newRanks++;
            } else if (!replace) {
                // ya existia: solo le sumamos los permisos que le falten
                for (String p : imp.permissions) if (!cur.permissions.contains(p)) cur.permissions.add(p);
                for (String h : imp.inherits) if (!cur.inherits.contains(h)) cur.inherits.add(h);
                updated++;
                continue;
            } else {
                cur.permissions.clear();
                cur.inherits.clear();
                updated++;
            }
            cur.display = imp.display;
            cur.weight = imp.weight;
            cur.prefix = imp.prefix;
            cur.suffix = imp.suffix;
            cur.nameColor = imp.nameColor;
            cur.permissions.addAll(imp.permissions);
            cur.inherits.addAll(imp.inherits);
            if (imp.isDefault) {
                for (Rank o : ranks.ranks()) o.isDefault = false;
                cur.isDefault = true;
            }
        }
        // las herencias que apunten a grupos inexistentes se descartan
        for (Rank r : ranks.ranks()) r.inherits.removeIf(h -> ranks.rank(h) == null);
        ranks.saveRanks();

        int users = 0;
        for (Object[] u : res.users) {
            UUID id = (UUID) u[0];
            String name = (String) u[1];
            Map<String, Long> grants = (Map<String, Long>) u[2];
            List<String> perms = (List<String>) u[3];
            RankManager.PlayerRanks pr = ranks.dataOrCreate(id, name);
            for (Map.Entry<String, Long> g : grants.entrySet()) {
                if (ranks.rank(g.getKey()) == null) continue;
                Long prev = pr.grants.get(g.getKey());
                if (prev == null || (prev != 0L && (g.getValue() == 0L || g.getValue() > prev))) pr.grants.put(g.getKey(), g.getValue());
            }
            for (String p : perms) if (!pr.permissions.contains(p)) pr.permissions.add(p);
            users++;
        }
        ranks.savePlayers();
        ranks.refreshAll();
        Text.ok(s, "Importado: " + newRanks + " rangos nuevos, " + updated + " actualizados, " + users + " jugadores.");
        if (res.skippedContext > 0) {
            Text.info(s, res.skippedContext + " permisos eran solo para un mundo/servidor y no se importaron.");
        }
        Text.info(s, "Revisa /rango lista. Cuando todo se vea bien, borra LuckPerms de plugins/.");
    }

    // ------------------------------------------------------------------ util

    private Rank need(CommandSender s, String[] a, int idx) {
        if (a.length <= idx) {
            Text.error(s, "Falta el rango. Mira /rango lista");
            return null;
        }
        Rank r = ranks.rank(a[idx]);
        if (r == null) Text.error(s, "No existe el rango " + a[idx] + ". Mira /rango lista");
        return r;
    }

    private boolean inheritsFrom(Rank r, String target, java.util.Set<String> seen) {
        if (!seen.add(r.id())) return false;
        for (String h : r.inherits) {
            if (h.equals(target)) return true;
            Rank hr = ranks.rank(h);
            if (hr != null && inheritsFrom(hr, target, seen)) return true;
        }
        return false;
    }

    /** Busca al jugador (conectado, en cache, en nuestros datos o, si no, preguntando a Mojang en otro hilo). */
    private void resolve(CommandSender s, String name, BiConsumer<UUID, String> then) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            then.accept(online.getUniqueId(), online.getName());
            return;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            then.accept(cached.getUniqueId(), cached.getName() == null ? name : cached.getName());
            return;
        }
        for (Map.Entry<UUID, RankManager.PlayerRanks> e : ranks.allPlayers().entrySet()) {
            if (name.equalsIgnoreCase(e.getValue().name())) {
                then.accept(e.getKey(), e.getValue().name());
                return;
            }
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            @SuppressWarnings("deprecation")
            OfflinePlayer op = Bukkit.getOfflinePlayer(name);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (op == null || op.getUniqueId() == null) {
                    Text.error(s, "No encontre al jugador " + name + ".");
                    return;
                }
                then.accept(op.getUniqueId(), op.getName() == null ? name : op.getName());
            });
        });
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(SUBS);
        } else {
            String sub = a[0].toLowerCase(Locale.ROOT);
            boolean playerFirst = List.of("jugador", "dar", "quitar", "poner", "permjugador", "verificar").contains(sub);
            if (a.length == 2) {
                if (playerFirst) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
                else if (sub.equals("importar")) out.add("luckperms");
                else for (Rank r : ranks.ranks()) out.add(r.id());
            } else if (a.length == 3) {
                if (List.of("dar", "quitar", "poner", "heredar", "noheredar").contains(sub)) for (Rank r : ranks.ranks()) out.add(r.id());
                else if (sub.equals("editar")) out.addAll(EDIT_FIELDS);
                else if (sub.equals("permiso") || sub.equals("permjugador")) out.addAll(List.of("add", "quitar"));
            } else if (a.length == 4) {
                if (sub.equals("dar")) out.addAll(List.of("30d", "7d", "1d", "12h", "perm"));
                else if (sub.equals("permiso")) {
                    Rank r = ranks.rank(a[1]);
                    if (r != null && a[2].equalsIgnoreCase("quitar")) out.addAll(r.permissions());
                    else for (var p : Bukkit.getPluginManager().getPermissions()) out.add(p.getName());
                } else if (sub.equals("importar")) out.add("reemplazar");
            }
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        if (out.size() > 80) return out.subList(0, 80);
        return out;
    }
}
