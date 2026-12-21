package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.arena.Arena;
import com.lostworld.practicelite.queue.QueueType;
import com.lostworld.practicelite.util.LocRef;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Chest;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /practice skywars ... (permiso practice.admin). */
public class SkyWarsAdmin {

    public static final List<String> SUBS = List.of("create", "center", "region", "addspawn", "removespawn", "clearspawns",
            "addchest", "removechest", "scanchests", "savechests", "clearchests", "setvoid", "info", "list", "tp", "kit", "testloot", "forcestart");

    private final PracticePlugin plugin;

    public SkyWarsAdmin(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    private SkyWarsManager sw() { return plugin.skywars(); }

    public void help(CommandSender s) {
        Text.info(s, "<gold><bold>SkyWars</bold></gold> <gray>(parado en el mapa, en el mundo de arenas)");
        Text.info(s, "<white>/practice skywars create MAPA</white> - crea el mapa (parado en la isla del centro)");
        Text.info(s, "<white>/practice skywars region MAPA 1|2</white> - esquinas del mapa (limite y regeneracion)");
        Text.info(s, "<white>/practice skywars addspawn MAPA</white> - parado en cada isla (una por jugador)");
        Text.info(s, "<white>/practice skywars removespawn|clearspawns MAPA</white>");
        Text.info(s, "<white>/practice skywars scanchests MAPA</white> - busca todos los cofres dentro de la region");
        Text.info(s, "<white>/practice skywars savechests MAPA</white> - guarda lo que pusiste a mano en los cofres (se repone en cada partida)");
        Text.info(s, "<white>/practice skywars clearchests MAPA</white> - vuelve al botin al azar de loot.yml");
        Text.info(s, "<white>/practice skywars addchest|removechest MAPA</white> - mirando un cofre");
        Text.info(s, "<white>/practice skywars center MAPA</white> | <white>setvoid MAPA [auto]</white> | <white>info MAPA</white> | <white>list</white> | <white>tp MAPA [isla]</white>");
        Text.info(s, "<white>/practice skywars kit save|clear|info</white> - items iniciales (vacio = sin nada)");
        Text.info(s, "<white>/practice skywars testloot island|middle</white> - llena el cofre que miras para probar el botin");
        Text.info(s, "<white>/practice skywars forcestart</white> - arranca ya la cola de SkyWars (minimo 2 jugadores)");
    }

    public void handle(CommandSender sender, String[] args) {
        if (args.length < 2) {
            help(sender);
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                list(sender);
                return;
            }
            case "kit" -> {
                kit(sender, args);
                return;
            }
            case "testloot" -> {
                testLoot(sender, args);
                return;
            }
            case "forcestart" -> {
                if (plugin.queues().forceStart(QueueType.SKYWARS)) Text.ok(sender, "La cola de SkyWars arranca en el proximo segundo.");
                else Text.error(sender, "No hay al menos 2 jugadores en la cola de SkyWars.");
                return;
            }
            default -> { }
        }
        if (!SUBS.contains(sub)) {
            help(sender);
            return;
        }
        if (args.length < 3) {
            Text.error(sender, "Falta el nombre del mapa. Ej: /practice skywars " + sub + " islas1");
            return;
        }
        String name = args[2];
        Arena a = plugin.arenas().get(name);

        if (sub.equals("create")) {
            Player p = player(sender);
            if (p == null) return;
            if (a != null && !a.isSkyWars()) {
                Text.error(sender, "Ya existe una arena normal con ese nombre. Usa otro nombre para el mapa de SkyWars.");
                return;
            }
            if (a == null) a = plugin.arenas().createSkyWars(name);
            if (a == null) {
                plugin.pro().limitReached(sender, (plugin.arenas().skyWarsCount() == 0 ? "Ya tienes " + com.lostworld.practicelite.lite.Limits.MAX_ARENAS_TOTAL + " arenas (duelo + FFA + SkyWars), el maximo de la version Lite." : "La version Lite tiene 1 mapa de SkyWars (y ya existe).") + " Mapas ilimitados con rotacion: version Pro.");
                return;
            }
            a.setSkyWars(true);
            a.setPoint("center", LocRef.of(p.getLocation()));
            plugin.arenas().save();
            Text.ok(sender, "Mapa de SkyWars <white>" + a.name() + "</white> creado con el centro aqui.");
            Text.info(sender, "Siguiente: <white>/practice skywars region " + a.name() + " 1</white> y <white>2</white> (esquinas opuestas),"
                    + " luego <white>addspawn</white> en cada isla y <white>scanchests</white>.");
            warnWorld(p);
            return;
        }
        if (a == null || !a.isSkyWars()) {
            Text.error(sender, "No existe un mapa de SkyWars llamado '" + name + "'. Crealo con /practice skywars create " + name);
            return;
        }
        if (a.busy() && !sub.equals("info") && !sub.equals("tp")) {
            Text.error(sender, "Ese mapa tiene una partida en curso. Espera a que termine para editarlo.");
            return;
        }
        switch (sub) {
            case "center" -> {
                Player p = player(sender);
                if (p == null) return;
                a.setPoint("center", LocRef.of(p.getLocation()));
                plugin.arenas().save();
                Text.ok(sender, "Centro de <white>" + a.name() + "</white> guardado.");
            }
            case "region" -> {
                Player p = player(sender);
                if (p == null) return;
                if (args.length < 4 || !(args[3].equals("1") || args[3].equals("2"))) {
                    Text.error(sender, "Uso: /practice skywars region " + a.name() + " 1|2");
                    return;
                }
                a.setPoint("region" + args[3], LocRef.of(p.getLocation()));
                plugin.arenas().save();
                Text.ok(sender, "Esquina " + args[3] + " de <white>" + a.name() + "</white> guardada.");
                Location c = a.centerLocation();
                if (a.hasRegion() && c != null && !a.inRegion(c)) {
                    Text.error(sender, "Ojo: el centro del mapa quedo FUERA de la region. Revisa las esquinas.");
                }
            }
            case "addspawn" -> {
                Player p = player(sender);
                if (p == null) return;
                Location l = p.getLocation();
                for (LocRef r : a.islands()) {
                    if (r.world().equals(l.getWorld().getName()) && dist2(r, l) < 9) {
                        Text.error(sender, "Ya hay un spawn a menos de 3 bloques de aqui.");
                        return;
                    }
                }
                a.islands().add(new LocRef(l.getWorld().getName(), l.getBlockX() + 0.5, l.getBlockY(), l.getBlockZ() + 0.5,
                        l.getYaw(), 0f));
                plugin.arenas().save();
                Text.ok(sender, "Isla <white>#" + a.islands().size() + "</white> guardada en <white>" + a.name()
                        + "</white>. Jugadores maximos de este mapa: <white>" + Math.min(a.islands().size(), sw().maxPlayers()) + "</white>.");
                if (a.hasRegion() && !a.inRegion(l)) Text.error(sender, "Ojo: este spawn esta FUERA de la region del mapa.");
                Text.info(sender, "La jaula de cristal se arma alrededor de este punto: parate sobre la isla, con 3 bloques de aire encima.");
            }
            case "removespawn" -> {
                Player p = player(sender);
                if (p == null) return;
                LocRef nearest = null;
                double best = 25;
                for (LocRef r : a.islands()) {
                    if (!r.world().equals(p.getWorld().getName())) continue;
                    double d = dist2(r, p.getLocation());
                    if (d < best) {
                        best = d;
                        nearest = r;
                    }
                }
                if (nearest == null) {
                    Text.error(sender, "No hay ningun spawn a menos de 5 bloques.");
                    return;
                }
                a.islands().remove(nearest);
                plugin.arenas().save();
                Text.ok(sender, "Spawn borrado. Quedan " + a.islands().size() + ".");
            }
            case "clearspawns" -> {
                a.islands().clear();
                plugin.arenas().save();
                Text.ok(sender, "Se borraron todos los spawns de " + a.name() + ".");
            }
            case "addchest", "removechest" -> {
                Player p = player(sender);
                if (p == null) return;
                Block b = p.getTargetBlockExact(6);
                if (b == null || !(b.getState(false) instanceof Container)) {
                    Text.error(sender, "Mira un cofre (o barril) a menos de 6 bloques.");
                    return;
                }
                LocRef ref = blockRef(b);
                boolean exists = a.chests().stream().anyMatch(r -> sameBlock(r, ref));
                if (sub.equals("addchest")) {
                    if (exists) {
                        Text.error(sender, "Ese cofre ya estaba guardado.");
                        return;
                    }
                    a.chests().add(ref);
                    Text.ok(sender, "Cofre guardado (" + kind(a, ref) + "). Total: " + a.chests().size());
                } else {
                    if (!exists) {
                        Text.error(sender, "Ese cofre no estaba guardado.");
                        return;
                    }
                    a.chests().removeIf(r -> sameBlock(r, ref));
                    Text.ok(sender, "Cofre quitado. Total: " + a.chests().size());
                }
                plugin.arenas().save();
            }
            case "scanchests" -> scanChests(sender, a);
            case "savechests" -> saveChests(sender, a);
            case "clearchests" -> {
                sw().chests().clear(a.name());
                Text.ok(sender, "Los cofres de <white>" + a.name() + "</white> vuelven a usar el botin al azar de loot.yml.");
            }
            case "setvoid" -> {
                if (args.length >= 4 && args[3].equalsIgnoreCase("auto")) {
                    a.setVoidY(null);
                    plugin.arenas().save();
                    Text.ok(sender, "Altura de muerte automatica: Y " + Math.round(sw().voidY(a)));
                    return;
                }
                Player p = player(sender);
                if (p == null) return;
                a.setVoidY((double) p.getLocation().getBlockY());
                plugin.arenas().save();
                Text.ok(sender, "Quien baje de Y " + p.getLocation().getBlockY() + " en este mapa muere al instante.");
            }
            case "info" -> info(sender, a);
            case "tp" -> {
                Player p = player(sender);
                if (p == null) return;
                Location l = a.centerLocation();
                if (args.length >= 4) {
                    try {
                        int i = Integer.parseInt(args[3]);
                        if (i >= 1 && i <= a.islands().size()) l = a.islands().get(i - 1).toLocation();
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (l == null) {
                    Text.error(sender, "El mundo del mapa no esta cargado.");
                    return;
                }
                p.teleport(l);
            }
            default -> help(sender);
        }
    }

    // =====================================================================

    private void list(CommandSender s) {
        List<Arena> maps = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.isSkyWars()) maps.add(a);
        if (maps.isEmpty()) {
            Text.info(s, "No hay mapas de SkyWars. Crea uno con /practice skywars create NOMBRE");
            return;
        }
        Text.info(s, "Mapas de SkyWars (" + maps.size() + "), listos: " + sw().readyMaps().size()
                + " <dark_gray>(recomendado: 3 o mas para rotar)");
        for (Arena a : maps) {
            List<String> problems = sw().problems(a);
            Text.info(s, "<white>" + a.name() + "</white> " + (problems.isEmpty() ? "<green>listo" : "<red>incompleto")
                    + (a.busy() ? " <yellow>(en partida)" : "") + " <dark_gray>|</dark_gray> <gray>islas " + a.islands().size()
                    + ", cofres " + a.chests().size());
        }
    }

    private void info(CommandSender s, Arena a) {
        Text.info(s, "<gold>SkyWars</gold> <white>" + a.name() + "</white> " + (a.enabled() ? "<green>activo" : "<red>desactivado")
                + (a.busy() ? " <yellow>(en partida)" : ""));
        Text.info(s, "Centro: " + (a.getPoint("center") == null ? "<red>sin definir" : "<green>ok")
                + " <gray>| Region: " + (a.hasRegion() ? "<green>ok" : "<red>sin definir"));
        int middle = 0;
        for (LocRef r : a.chests()) if (kind(a, r).equals("centro")) middle++;
        Text.info(s, "Islas (spawns): <white>" + a.islands().size() + "</white> <gray>| Jugadores maximos:</gray> <white>"
                + Math.min(a.islands().size(), sw().maxPlayers()));
        Text.info(s, "Cofres: <white>" + a.chests().size() + "</white> <gray>(" + (a.chests().size() - middle) + " de isla, "
                + middle + " del centro; radio del centro " + Math.round(sw().middleRadius()) + ")");
        int saved = sw().chests().count(a.name());
        Text.info(s, "Cofres guardados a mano: <white>" + saved + "</white> <gray>(" + (saved == 0 ? "todos usan loot.yml"
                : "los demas usan loot.yml") + ")");
        if (sw().borderEnabled()) {
            Text.info(s, "Borde: empieza en <white>" + (int) sw().borderInitialSize(a) + "</white> bloques y se cierra hasta <white>"
                    + (int) sw().borderFinalSize() + "</white> <gray>(centrado en el centro del mapa)");
        }
        Text.info(s, "Muerte por vacio bajo Y <white>" + Math.round(sw().voidY(a)) + "</white> "
                + (a.voidYSetting() == null ? "<gray>(automatico)" : "<gray>(fijado a mano)"));
        List<String> problems = sw().problems(a);
        if (problems.isEmpty()) Text.ok(s, "Listo para jugar.");
        else for (String p : problems) Text.error(s, "Falta: " + p);
    }

    /** Guarda el contenido actual de los cofres del mapa (los vacios siguen con loot.yml). */
    private void saveChests(CommandSender s, Arena a) {
        if (a.chests().isEmpty()) {
            Text.error(s, "El mapa no tiene cofres. Usa primero /practice skywars scanchests " + a.name());
            return;
        }
        java.util.Map<Location, org.bukkit.inventory.Inventory> invs = new java.util.LinkedHashMap<>();
        int missing = 0;
        for (LocRef r : a.chests()) {
            Location l = r.toLocation();
            BlockState st = l == null ? null : l.getBlock().getState(false);
            if (!(st instanceof Container c)) {
                missing++;
                continue;
            }
            invs.put(l, st instanceof Chest ch ? ch.getBlockInventory() : c.getInventory());
        }
        int saved = sw().chests().save(a.name(), invs);
        Text.ok(s, "Guardados <white>" + saved + "</white> cofres con items. En cada partida (y en cada refill) vuelven a tener exactamente eso.");
        int empty = invs.size() - saved;
        if (empty > 0) Text.info(s, empty + " cofres estaban vacios: esos seguiran usando el botin al azar de loot.yml.");
        if (missing > 0) Text.error(s, missing + " cofres guardados ya no son cofres. Vuelve a usar scanchests.");
    }

    private void scanChests(CommandSender s, Arena a) {
        if (!a.hasRegion()) {
            Text.error(s, "Primero define la region: /practice skywars region " + a.name() + " 1 y 2");
            return;
        }
        LocRef r1 = a.getPoint("region1");
        LocRef r2 = a.getPoint("region2");
        World w = org.bukkit.Bukkit.getWorld(r1.world());
        if (w == null) {
            Text.error(s, "El mundo del mapa no esta cargado.");
            return;
        }
        int minCx = (int) Math.floor(Math.min(r1.x(), r2.x())) >> 4;
        int maxCx = (int) Math.floor(Math.max(r1.x(), r2.x())) >> 4;
        int minCz = (int) Math.floor(Math.min(r1.z(), r2.z())) >> 4;
        int maxCz = (int) Math.floor(Math.max(r1.z(), r2.z())) >> 4;
        if ((long) (maxCx - minCx + 1) * (maxCz - minCz + 1) > 1024) {
            Text.error(s, "La region es demasiado grande (mas de 1024 chunks). Revisa las esquinas.");
            return;
        }
        List<LocRef> found = new ArrayList<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                Chunk c = w.getChunkAt(cx, cz);
                for (BlockState st : c.getTileEntities()) {
                    if (!(st instanceof Container)) continue;
                    if (!(st instanceof Chest) && st.getType() != org.bukkit.Material.BARREL) continue;
                    if (!a.inRegion(st.getLocation())) continue;
                    found.add(blockRef(st.getBlock()));
                }
            }
        }
        a.chests().clear();
        a.chests().addAll(found);
        plugin.arenas().save();
        int middle = 0;
        for (LocRef r : found) if (kind(a, r).equals("centro")) middle++;
        Text.ok(s, "Se encontraron <white>" + found.size() + "</white> cofres: " + (found.size() - middle) + " de isla y "
                + middle + " del centro.");
        if (found.isEmpty()) Text.error(s, "No hay cofres dentro de la region. Pon cofres en las islas y vuelve a escanear.");
    }

    private void kit(CommandSender s, String[] args) {
        String op = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "info";
        switch (op) {
            case "save" -> {
                Player p = player(s);
                if (p == null) return;
                sw().saveKit(p);
                Text.ok(s, "Kit inicial de SkyWars guardado con tu inventario.");
            }
            case "clear" -> {
                sw().clearKit();
                Text.ok(s, "Kit inicial de SkyWars borrado: se empieza sin items.");
            }
            default -> Text.info(s, "Kit inicial de SkyWars: " + (sw().kit().hasItems() ? "<green>con items" : "<yellow>vacio (se empieza sin nada)")
                    + "<gray>. Usa /practice skywars kit save (con tu inventario) o kit clear.");
        }
    }

    private void testLoot(CommandSender s, String[] args) {
        Player p = player(s);
        if (p == null) return;
        boolean middle = args.length > 2 && args[2].equalsIgnoreCase("middle");
        Block b = p.getTargetBlockExact(6);
        if (b == null || !(b.getState(false) instanceof Container container)) {
            Text.error(s, "Mira un cofre a menos de 6 bloques (fuera de un mapa en uso).");
            return;
        }
        if (plugin.matches().getMatchAt(b.getLocation()) != null) {
            Text.error(s, "Ese cofre esta en un mapa con partida en curso.");
            return;
        }
        BlockState st = b.getState(false);
        Inventory inv = st instanceof Chest chest ? chest.getBlockInventory() : container.getInventory();
        sw().loot().fill(inv, middle);
        Text.ok(s, "Cofre llenado con el botin <white>" + (middle ? "middle" : "island") + "</white>. Recuerda vaciarlo si es de un mapa.");
    }

    // =====================================================================

    private Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        Text.error(s, "Solo jugadores (parado en el mapa).");
        return null;
    }

    private void warnWorld(Player p) {
        if (!plugin.isArenaWorld(p.getWorld())) {
            Text.error(p, "Ojo: este mundo (" + p.getWorld().getName() + ") no es un mundo de PvP. Los mapas de SkyWars van en "
                    + plugin.arenaWorldName() + " o en un mundo de la lista worlds.skywars del config.yml (agregalo ahi y usa /practice reload).");
        }
    }

    private String kind(Arena a, LocRef chest) {
        LocRef c = a.getPoint("center");
        if (c == null) return "isla";
        double dx = c.x() - chest.x();
        double dz = c.z() - chest.z();
        double r = sw().middleRadius();
        return dx * dx + dz * dz <= r * r ? "centro" : "isla";
    }

    private static LocRef blockRef(Block b) {
        return new LocRef(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), 0f, 0f);
    }

    private static boolean sameBlock(LocRef a, LocRef b) {
        return a.world().equals(b.world()) && (int) Math.floor(a.x()) == (int) Math.floor(b.x())
                && (int) Math.floor(a.y()) == (int) Math.floor(b.y()) && (int) Math.floor(a.z()) == (int) Math.floor(b.z());
    }

    private static double dist2(LocRef r, Location l) {
        double dx = r.x() - l.getX();
        double dy = r.y() - l.getY();
        double dz = r.z() - l.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    public List<String> tab(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            out.addAll(SUBS);
        } else if (args.length == 3) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("kit")) out.addAll(List.of("save", "clear", "info"));
            else if (sub.equals("testloot")) out.addAll(List.of("island", "middle"));
            else if (!sub.equals("list") && !sub.equals("forcestart")) {
                for (Arena a : plugin.arenas().all()) if (a.isSkyWars()) out.add(a.name());
            }
        } else if (args.length == 4) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("region")) out.addAll(List.of("1", "2"));
            else if (sub.equals("setvoid")) out.add("auto");
        }
        return out;
    }
}
