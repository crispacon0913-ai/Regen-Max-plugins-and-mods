package com.lostworld.carros;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Construye en el mundo los planos de {@link Planos}: los pone poco a poco para no trabar el servidor
 * y guarda lo que habia antes para poder deshacer.
 */
final class Obras implements TabExecutor {

    private final LostWorldCarros plugin;
    private final Map<String, BlockData> cache = new HashMap<>();
    private final Deque<Deshacer> historial = new ArrayDeque<>();
    private BukkitTask tarea;
    private String consejo;

    private record Deshacer(World world, Map<Long, BlockData> antes, String nombre) {}

    Obras(LostWorldCarros plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    private static long clave(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
    }

    private BlockData datos(String material) {
        return cache.computeIfAbsent(material, m -> {
            Material mat = Material.matchMaterial(m);
            if (mat == null) {
                plugin.getLogger().warning("Bloque desconocido en el plano: " + m);
                mat = Material.STONE;
            }
            return mat.createBlockData();
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("lwcarros.admin")) {
            sender.sendMessage(c("&cNo tienes permiso."));
            return true;
        }
        String sub = args.length == 0 ? "ayuda" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("deshacer")) {
            deshacer(sender);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Solo en el juego.");
            return true;
        }
        if (tarea != null && !tarea.isCancelled()) {
            sender.sendMessage(c("&cEspera: hay una construccion en curso."));
            return true;
        }
        switch (sub) {
            case "cancha" -> {
                final int largo = Math.max(30, Math.min(120, entero(args, 1, 60)));
                final int ancho = Math.max(20, Math.min(90, entero(args, 2, 40)));
                final int filas = Math.max(2, Math.min(20, entero(args, 3, 8)));
                construir(p, "cancha de futbol", s -> Planos.cancha(s, largo, ancho, filas, "RED_WOOL", "WHITE_WOOL"), null);
            }
            case "carretera", "via", "calle" -> {
                final int largo = Math.max(5, Math.min(200, entero(args, 1, 40)));
                final int ancho = impar(Math.max(7, Math.min(31, entero(args, 2, 11))));
                construir(p, "carretera", s -> Planos.carretera(s, largo, ancho), null,
                        Planos.finCarretera(largo), 0f);
            }
            case "curva" -> {
                final int lado = args.length > 1 && args[1].toLowerCase(Locale.ROOT).startsWith("izq") ? 1 : -1;
                final int radio = Math.max(6, Math.min(60, entero(args, 2, 14)));
                final int ancho = impar(Math.max(7, Math.min(31, entero(args, 3, 11))));
                construir(p, "curva a la " + (lado > 0 ? "izquierda" : "derecha"),
                        s -> Planos.curva(s, radio, ancho, lado), null,
                        Planos.finCurva(radio, lado), -lado * 90f);
            }
            case "cruce" -> {
                final int ancho = impar(Math.max(7, Math.min(31, entero(args, 1, 11))));
                construir(p, "cruce", s -> Planos.cruce(s, ancho), null,
                        new Planos.Punto("fin", ancho / 2 + 5, 1, 0), 0f);
            }
            case "rompoy", "glorieta" -> {
                final int radio = Math.max(8, Math.min(60, entero(args, 1, 14)));
                final int ancho = impar(Math.max(7, Math.min(31, entero(args, 2, 11))));
                construir(p, "rompoy", s -> Planos.rompoy(s, radio, ancho), null,
                        new Planos.Punto("fin", radio + ancho / 2 + 6, 1, 0), 0f);
            }
            case "lobby" -> {
                final int radio = Math.max(25, Math.min(80, entero(args, 1, 45)));
                final int hondo = Math.max(6, Math.min(40, entero(args, 2, 14)));
                construir(p, "lobby", s -> Planos.lobby(s, radio, hondo), Planos.puntosLobby(radio));
            }
            case "arena" -> {
                final int largo = Math.max(40, Math.min(140, entero(args, 1, 80)));
                final int ancho = Math.max(30, Math.min(100, entero(args, 2, 56)));
                final int alto = Math.max(8, Math.min(40, entero(args, 3, 14)));
                final int filas = Math.max(2, Math.min(20, entero(args, 4, 6)));
                consejo = "&7Para usarla en partidos: parate en el centro mirando a un arco y escribe "
                        + "&f/rl arena crear <nombre> " + largo + " " + ancho + " " + alto;
                construir(p, "arena de Rocket League", s -> Planos.arena(s, largo, ancho, alto, filas), null);
            }
            default -> {
                sender.sendMessage(c("&6&lConstruir"));
                sender.sendMessage(c("&e/construir carretera [largo ancho] &7- tramo recto (40 11). Te deja al final para seguir"));
                sender.sendMessage(c("&e/construir curva [izq|der radio ancho] &7- giro de 90 grados (der 14 11)"));
                sender.sendMessage(c("&e/construir cruce [ancho] &7- cruce de 4 vias con cebras"));
                sender.sendMessage(c("&e/construir rompoy [radio ancho] &7- glorieta con 4 salidas"));
                sender.sendMessage(c("&e/construir lobby [radio hondo] &7- lobby central de la red (45 14)"));
                sender.sendMessage(c("&e/construir cancha [largo ancho filas] &7- estadio de futbol (60 40 8)"));
                sender.sendMessage(c("&e/construir arena [largo ancho alto filas] &7- arena de Rocket League (80 56 14 6)"));
                sender.sendMessage(c("&e/construir deshacer &7- devuelve el terreno como estaba"));
                sender.sendMessage(c("&7Se construye delante de ti, mirando hacia donde miras. Parate en terreno plano."));
            }
        }
        return true;
    }

    private static int impar(int n) { return n % 2 == 0 ? n + 1 : n; }

    private static int entero(String[] args, int i, int def) {
        if (args.length <= i) return def;
        try {
            return Integer.parseInt(args[i]);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private void construir(Player p, String nombre, java.util.function.Consumer<Planos.Salida> plano,
                           List<Planos.Punto> puntos) {
        construir(p, nombre, plano, puntos, null, 0f);
    }

    /**
     * @param destino a donde se teletransporta el jugador al terminar (coordenadas del plano), o null
     * @param giro    cuanto gira al jugador al terminar (para seguir pegando piezas despues de una curva)
     */
    private void construir(Player p, String nombre, java.util.function.Consumer<Planos.Salida> plano,
                           List<Planos.Punto> puntos, Planos.Punto salida, float giro) {
        World world = p.getWorld();
        Location centro = p.getLocation().getBlock().getLocation();
        // ejes: el largo del plano va hacia donde mira el jugador
        final float yaw0 = p.getLocation().getYaw();
        int dir = Math.floorMod(Math.round(yaw0 / 90f), 4);
        int fx = switch (dir) { case 1 -> -1; case 3 -> 1; default -> 0; };
        int fz = switch (dir) { case 0 -> 1; case 2 -> -1; default -> 0; };
        int px = fz, pz = -fx;

        Map<Long, BlockData> destino = new LinkedHashMap<>();
        Map<Long, int[]> coords = new HashMap<>();
        int minY = world.getMinHeight() + 1, maxY = world.getMaxHeight() - 1;
        int[] fuera = {0};
        plano.accept((x, y, z, material) -> {
            int wx = centro.getBlockX() + x * fx + z * px;
            int wy = centro.getBlockY() + y;
            int wz = centro.getBlockZ() + x * fz + z * pz;
            if (wy < minY || wy > maxY) { fuera[0]++; return; }
            long k = clave(wx, wy, wz);
            destino.put(k, datos(material));
            coords.put(k, new int[]{wx, wy, wz});
        });
        if (fuera[0] > 0) p.sendMessage(c("&eOjo: &f" + fuera[0] + " &ebloques quedaban fuera de la altura del mundo y no se pusieron."));

        List<Long> llaves = new ArrayList<>(destino.keySet());
        Map<Long, BlockData> antes = new HashMap<>();
        p.sendMessage(c("&aConstruyendo la &f" + nombre + " &a(&f" + llaves.size() + "&a bloques)..."));
        int porTick = Math.max(500, plugin.getConfig().getInt("construir.bloques-por-tick", 4000));
        int[] i = {0};
        tarea = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int fin = Math.min(llaves.size(), i[0] + porTick);
            for (; i[0] < fin; i[0]++) {
                long k = llaves.get(i[0]);
                int[] c = coords.get(k);
                Block b = world.getBlockAt(c[0], c[1], c[2]);
                BlockData nueva = destino.get(k);
                BlockData vieja = b.getBlockData();
                if (vieja.matches(nueva)) continue;
                antes.put(k, vieja);
                b.setBlockData(nueva, false);
            }
            if (i[0] >= llaves.size()) {
                tarea.cancel();
                tarea = null;
                historial.push(new Deshacer(world, antes, nombre));
                while (historial.size() > 3) historial.removeLast();
                p.sendMessage(c("&a¡Lista la &f" + nombre + "&a! &7(" + antes.size() + " bloques cambiados)"));
                p.sendMessage(c("&7Si no te gusta, &f/construir deshacer&7."));
                if (consejo != null) { p.sendMessage(c(consejo)); consejo = null; }
                if (puntos != null) {
                    p.sendMessage(c("&6Puntos del lobby &7(para el spawn y los NPC):"));
                    for (Planos.Punto pt : puntos) {
                        int wx = centro.getBlockX() + pt.x() * fx + pt.z() * px;
                        int wy = centro.getBlockY() + pt.y();
                        int wz = centro.getBlockZ() + pt.x() * fz + pt.z() * pz;
                        p.sendMessage(c("  &e" + pt.nombre() + "&7: &f" + wx + " " + wy + " " + wz));
                    }
                    // dejar los puestos del lobby listos: holograma + clic derecho
                    java.util.Map<String, org.bukkit.Location> sitios = new java.util.HashMap<>();
                    org.bukkit.Location spawnLobby = null;
                    for (Planos.Punto pt : puntos) {
                        org.bukkit.Location donde = new org.bukkit.Location(world,
                                centro.getBlockX() + pt.x() * fx + pt.z() * px + 0.5,
                                centro.getBlockY() + pt.y(),
                                centro.getBlockZ() + pt.x() * fz + pt.z() * pz + 0.5, yaw0, 0f);
                        String id = switch (pt.nombre().toLowerCase(Locale.ROOT)) {
                            case "pvp" -> "pvp";
                            case "ww2" -> "ww2";
                            case "futbol" -> "futbol";
                            case "rocket league" -> "rocket";
                            case "minijuegos" -> "minijuegos";
                            default -> "";
                        };
                        if (pt.nombre().equals("spawn")) spawnLobby = donde;
                        else if (!id.isEmpty()) sitios.put(id, donde);
                    }
                    if (spawnLobby != null && plugin.lobby() != null) {
                        plugin.lobby().registrarDesdeConstruccion(spawnLobby, sitios);
                        p.sendMessage(c("&aLos puestos ya quedaron funcionando&7: cada uno tiene su holograma y se abre con clic derecho."));
                        p.sendMessage(c("&7El menu tambien se abre con la brujula o con &f/lobby&7. Si quieres NPC encima, pon uno en cada punto."));
                    }
                    p.sendMessage(c("&7El spawn del mundo se pone con &f/setworldspawn&7 parado en el punto 'spawn'."));
                }
                Location medio = centro.clone().add(0, 2, 0);
                Planos.Punto pt = salida != null ? salida
                        : (puntos != null && !puntos.isEmpty() ? puntos.get(0) : null);
                if (pt != null) {
                    medio = new Location(world, centro.getBlockX() + pt.x() * fx + pt.z() * px + 0.5,
                            centro.getBlockY() + pt.y(), centro.getBlockZ() + pt.x() * fz + pt.z() * pz + 0.5,
                            yaw0 + giro, 0f);
                }
                if (p.isOnline()) p.teleport(medio);
            }
        }, 1L, 1L);
    }

    private void deshacer(CommandSender sender) {
        if (tarea != null && !tarea.isCancelled()) {
            sender.sendMessage(c("&cEspera a que termine la construccion."));
            return;
        }
        Deshacer d = historial.poll();
        if (d == null) {
            sender.sendMessage(c("&cNo hay nada que deshacer."));
            return;
        }
        List<Long> llaves = new ArrayList<>(d.antes().keySet());
        int porTick = Math.max(500, plugin.getConfig().getInt("construir.bloques-por-tick", 4000));
        int[] i = {0};
        sender.sendMessage(c("&eDeshaciendo la &f" + d.nombre() + " &e(&f" + llaves.size() + "&e bloques)..."));
        tarea = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int fin = Math.min(llaves.size(), i[0] + porTick);
            for (; i[0] < fin; i[0]++) {
                long k = llaves.get(i[0]);
                int x = (int) (k >> 38);
                int y = (int) ((k >> 26) & 0xFFF);
                int z = (int) (k & 0x3FFFFFF);
                if (x > 0x1FFFFFF) x -= 0x4000000;
                if (z > 0x1FFFFFF) z -= 0x4000000;
                if (y > 0x7FF) y -= 0x1000;
                d.world().getBlockAt(x, y, z).setBlockData(d.antes().get(k), false);
            }
            if (i[0] >= llaves.size()) {
                tarea.cancel();
                tarea = null;
                sender.sendMessage(c("&aListo, el terreno quedo como estaba."));
            }
        }, 1L, 1L);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1)
            for (String s : List.of("carretera", "curva", "cruce", "rompoy", "lobby", "cancha", "arena", "deshacer"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        return out;
    }
}
