package com.lostworld.practice.event;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.LocRef;
import com.lostworld.practice.util.Text;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Locale;
import java.util.Map;

/** /event set lancha EVENTO ... y /event set bomba EVENTO ... */
public final class EventLandingCommands {

    private EventLandingCommands() {}

    public static void helpLancha(Player p) {
        Text.info(p, "<gold><bold>Lanchas de desembarco</bold></gold> <gray>(N = numero de la lancha: 1, 2, 3...)");
        Text.info(p, "<white>/event set lancha EVENTO N esquina1</white> y <white>esquina2</white> - mirando un bloque de cada esquina opuesta del molde");
        Text.info(p, "<white>/event set lancha EVENTO N llegada</white> - parado donde debe quedar el CENTRO de la lancha en la playa (la altura no cambia)");
        Text.info(p, "<white>/event set lancha EVENTO N boton</white> - mirando el bloque que trae una lancha nueva");
        Text.info(p, "<white>/event set lancha EVENTO N equipo blue|red</white> | <white>ver</white> | <white>test</white> | <white>remove</white> | <white>/event set lancha EVENTO list</white>");
        Text.info(p, "Los asientos son los bloques de " + "<white>events.landing.seat-block</white> (escaleras de andesita pulida) dentro del molde.");
    }

    public static void helpBomba(Player p) {
        Text.info(p, "<gold><bold>Bombardeo</bold></gold> <gray>(no rompe bloques)");
        Text.info(p, "<white>/event set bomba EVENTO add</white> - punto donde caen bombas (donde estas parado) | <white>list</white> | <white>remove N</white> | <white>clear</white> | <white>tp N</white>");
        Text.info(p, "<white>/event set bomba EVENTO cada 17 30</white> - segundos entre bombardeos (al azar entre los dos)");
        Text.info(p, "<white>/event set bomba EVENTO dano 2</white> (corazones maximo) | <white>cantidad 1</white> | <white>dispersion 3</white> | <white>radio 4</white>");
    }

    // =====================================================================
    //  lanchas
    // =====================================================================

    static void lancha(PracticePlugin plugin, EventManager em, Player p, EventDef d, String[] args) {
        // args: lancha EVENTO (list | N accion ...)
        if (args.length < 3) {
            helpLancha(p);
            return;
        }
        if (args[2].equalsIgnoreCase("list")) {
            listLanes(plugin, p, d);
            return;
        }
        Integer n = number(args[2]);
        if (n == null || n < 1 || args.length < 4) {
            helpLancha(p);
            return;
        }
        String action = args[3].toLowerCase(Locale.ROOT);
        if (action.equals("remove")) {
            if (d.lanes.remove(n) != null) {
                em.save();
                Text.ok(p, "Lancha " + n + " eliminada.");
            } else {
                Text.error(p, "Esa lancha no existe.");
            }
            return;
        }
        EventDef.Lane lane = d.lanes.computeIfAbsent(n, k -> new EventDef.Lane());
        switch (action) {
            case "esquina1", "esquina2", "corner1", "corner2" -> {
                Block b = target(p);
                if (b == null) return;
                LocRef r = LocRef.of(b.getLocation());
                if (action.endsWith("1")) lane.corner1 = r;
                else lane.corner2 = r;
                em.save();
                Text.ok(p, "Esquina " + action.charAt(action.length() - 1) + " del molde de la lancha " + n + ": " + b.getX() + " " + b.getY() + " " + b.getZ());
                if (lane.corner1 != null && lane.corner2 != null) {
                    int[] s = size(lane);
                    int seats = countSeats(plugin, lane);
                    int blocks = countBlocks(lane);
                    Text.info(p, "Molde: " + s[0] + " x " + s[1] + " x " + s[2] + " | bloques: <white>" + blocks + "</white> | asientos: <white>" + seats + "</white>"
                            + (blocks > 400 ? " <yellow>(muchos bloques: puede dar lag al moverse)</yellow>" : ""));
                    outline(plugin, p, lane, false);
                }
            }
            case "llegada", "landing" -> {
                if (lane.corner1 == null || lane.corner2 == null) {
                    Text.error(p, "Primero marca las dos esquinas del molde.");
                    return;
                }
                lane.landing = LocRef.of(p.getLocation().getBlock().getLocation());
                em.save();
                Text.ok(p, "Llegada de la lancha " + n + " guardada. Viaja en linea recta, sin girar, a la misma altura que en el barco.");
                outline(plugin, p, lane, true);
            }
            case "boton", "button" -> {
                Block b = target(p);
                if (b == null) return;
                lane.button = LocRef.of(b.getLocation());
                em.save();
                Text.ok(p, "Boton de la lancha " + n + ": " + b.getType().name().toLowerCase(Locale.ROOT) + " en " + b.getX() + " " + b.getY() + " " + b.getZ());
            }
            case "equipo", "team" -> {
                if (args.length < 5 || d.team(args[4]) == null) {
                    Text.error(p, "El equipo es blue o red.");
                    return;
                }
                lane.team = args[4].toLowerCase(Locale.ROOT);
                em.save();
                Text.ok(p, "La lancha " + n + " la usa el equipo " + lane.team + ".");
            }
            case "test", "probar" -> {
                com.lostworld.practice.match.LandingRuntime running = com.lostworld.practice.match.LandingRuntime.testOf(p.getUniqueId());
                if (running != null) {
                    running.endTest();
                    return;
                }
                if (plugin.matches().isInMatch(p.getUniqueId()) || plugin.events().isWaiting(p.getUniqueId())) {
                    Text.error(p, "Sal de la partida o del evento para probar la lancha.");
                    return;
                }
                if (plugin.events().arenaInUse(d)) {
                    Text.error(p, "La arena del evento esta en uso: prueba cuando no haya un evento corriendo.");
                    return;
                }
                String err = com.lostworld.practice.match.LandingRuntime.startTest(plugin, d, n, p);
                if (err != null) {
                    Text.error(p, err);
                    return;
                }
                Text.ok(p, "Prueba de la lancha " + n + ": te sentaste en el primer asiento. Zarpa en "
                        + plugin.getConfig().getInt("events.landing.boarding-seconds", 10) + " s (bajate con shift antes para cancelar el viaje).");
                Text.info(p, "Para terminar la prueba en cualquier momento repite el comando.");
            }
            case "ver", "show" -> {
                if (lane.corner1 == null || lane.corner2 == null) {
                    Text.error(p, "Esa lancha no tiene molde todavia.");
                    return;
                }
                outline(plugin, p, lane, false);
                if (lane.landing != null) outline(plugin, p, lane, true);
                Text.info(p, "Verde = molde, naranja = donde queda varada (10 s).");
            }
            default -> helpLancha(p);
        }
    }

    private static void listLanes(PracticePlugin plugin, Player p, EventDef d) {
        if (d.lanes.isEmpty()) {
            Text.info(p, "No hay lanchas. Empieza con <white>/event set lancha " + d.id + " 1 esquina1</white>");
            return;
        }
        for (Map.Entry<Integer, EventDef.Lane> e : d.lanes.entrySet()) {
            EventDef.Lane l = e.getValue();
            String seats = l.corner1 != null && l.corner2 != null ? String.valueOf(countSeats(plugin, l)) : "-";
            Text.info(p, " <yellow>" + e.getKey() + ".</yellow> equipo <white>" + l.team + "</white> | molde " + ok(l.corner1 != null && l.corner2 != null)
                    + " llegada " + ok(l.landing != null) + " boton " + ok(l.button != null) + " | asientos <white>" + seats + "</white>");
        }
    }

    private static String ok(boolean b) { return b ? "<green>✔</green>" : "<red>✘</red>"; }

    private static Block target(Player p) {
        Block b = p.getTargetBlockExact(10);
        if (b == null || b.getType().isAir()) {
            Text.error(p, "Mira directamente al bloque (a menos de 10 bloques).");
            return null;
        }
        return b;
    }

    private static int[] size(EventDef.Lane l) {
        return new int[]{(int) Math.abs(Math.floor(l.corner1.x()) - Math.floor(l.corner2.x())) + 1,
                (int) Math.abs(Math.floor(l.corner1.y()) - Math.floor(l.corner2.y())) + 1,
                (int) Math.abs(Math.floor(l.corner1.z()) - Math.floor(l.corner2.z())) + 1};
    }

    private static int countSeats(PracticePlugin plugin, EventDef.Lane l) {
        Material seat = Material.matchMaterial(plugin.getConfig().getString("events.landing.seat-block", "POLISHED_ANDESITE_STAIRS"));
        if (seat == null) seat = Material.POLISHED_ANDESITE_STAIRS;
        final Material s = seat;
        return scan(l, b -> b.getType() == s);
    }

    private static int countBlocks(EventDef.Lane l) {
        return scan(l, b -> !b.getType().isAir() && b.getType() != Material.WATER && b.getType() != Material.SEAGRASS
                && b.getType() != Material.TALL_SEAGRASS && b.getType() != Material.KELP && b.getType() != Material.KELP_PLANT
                && b.getType() != Material.BUBBLE_COLUMN);
    }

    private static int scan(EventDef.Lane l, java.util.function.Predicate<Block> test) {
        World w = org.bukkit.Bukkit.getWorld(l.corner1.world());
        if (w == null || !l.corner1.world().equals(l.corner2.world())) return 0;
        int x1 = (int) Math.floor(Math.min(l.corner1.x(), l.corner2.x())), x2 = (int) Math.floor(Math.max(l.corner1.x(), l.corner2.x()));
        int y1 = (int) Math.floor(Math.min(l.corner1.y(), l.corner2.y())), y2 = (int) Math.floor(Math.max(l.corner1.y(), l.corner2.y()));
        int z1 = (int) Math.floor(Math.min(l.corner1.z(), l.corner2.z())), z2 = (int) Math.floor(Math.max(l.corner1.z(), l.corner2.z()));
        int c = 0;
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) if (test.test(w.getBlockAt(x, y, z))) c++;
        return c;
    }

    /** Muestra con particulas el molde (verde) o donde queda varada (naranja) durante 10 s. */
    private static void outline(PracticePlugin plugin, Player p, EventDef.Lane l, boolean landing) {
        World w = org.bukkit.Bukkit.getWorld(l.corner1.world());
        if (w == null || !w.equals(p.getWorld())) return;
        double x1 = Math.floor(Math.min(l.corner1.x(), l.corner2.x())), x2 = Math.floor(Math.max(l.corner1.x(), l.corner2.x())) + 1;
        double y1 = Math.floor(Math.min(l.corner1.y(), l.corner2.y())), y2 = Math.floor(Math.max(l.corner1.y(), l.corner2.y())) + 1;
        double z1 = Math.floor(Math.min(l.corner1.z(), l.corner2.z())), z2 = Math.floor(Math.max(l.corner1.z(), l.corner2.z())) + 1;
        if (landing && l.landing != null) {
            double dx = Math.floor(l.landing.x()) - Math.floorDiv((int) x1 + (int) x2 - 1, 2);
            double dz = Math.floor(l.landing.z()) - Math.floorDiv((int) z1 + (int) z2 - 1, 2);
            x1 += dx; x2 += dx; z1 += dz; z2 += dz;
        }
        final double ax = x1, bx = x2, ay = y1, by = y2, az = z1, bz = z2;
        final Particle.DustOptions dust = new Particle.DustOptions(landing ? Color.ORANGE : Color.LIME, 1.3f);
        new BukkitRunnable() {
            int runs = 0;

            @Override
            public void run() {
                if (!p.isOnline() || runs++ >= 20) {
                    cancel();
                    return;
                }
                for (double x = ax; x <= bx; x += 1) {
                    for (double y : new double[]{ay, by}) {
                        p.spawnParticle(Particle.DUST, new Location(w, x, y, az), 1, dust);
                        p.spawnParticle(Particle.DUST, new Location(w, x, y, bz), 1, dust);
                    }
                }
                for (double z = az; z <= bz; z += 1) {
                    for (double y : new double[]{ay, by}) {
                        p.spawnParticle(Particle.DUST, new Location(w, ax, y, z), 1, dust);
                        p.spawnParticle(Particle.DUST, new Location(w, bx, y, z), 1, dust);
                    }
                }
                for (double y = ay; y <= by; y += 1) {
                    for (double[] c : new double[][]{{ax, az}, {ax, bz}, {bx, az}, {bx, bz}}) {
                        p.spawnParticle(Particle.DUST, new Location(w, c[0], y, c[1]), 1, dust);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    // =====================================================================
    //  bombardeo
    // =====================================================================

    static void bomba(PracticePlugin plugin, EventManager em, Player p, EventDef d, String[] args) {
        if (args.length < 3) {
            helpBomba(p);
            return;
        }
        String a = args[2].toLowerCase(Locale.ROOT);
        try {
            switch (a) {
                case "add" -> {
                    if (!plugin.isPracticeWorld(p.getWorld())) {
                        Text.error(p, "El punto tiene que estar en el mundo de arenas.");
                        return;
                    }
                    d.bombPoints.add(LocRef.of(p.getLocation()));
                    em.save();
                    Text.ok(p, "Punto de bombardeo " + d.bombPoints.size() + " agregado.");
                }
                case "list" -> {
                    Text.info(p, "Bombardeo cada <white>" + d.bombMinSeconds + "-" + d.bombMaxSeconds + "s</white> | dano max <white>" + d.bombHearts
                            + " corazones</white> | <white>" + d.bombCount + "</white> bomba(s) | dispersion " + d.bombSpread + " | radio " + d.bombRadius);
                    if (d.bombPoints.isEmpty()) Text.info(p, "Sin puntos: el bombardeo esta apagado.");
                    for (int i = 0; i < d.bombPoints.size(); i++) {
                        LocRef r = d.bombPoints.get(i);
                        Text.info(p, " " + (i + 1) + ". " + r.world() + " " + Math.round(r.x()) + " " + Math.round(r.y()) + " " + Math.round(r.z()));
                    }
                }
                case "remove" -> {
                    int n = Integer.parseInt(args[3]);
                    if (n < 1 || n > d.bombPoints.size()) {
                        Text.error(p, "Ese punto no existe.");
                        return;
                    }
                    d.bombPoints.remove(n - 1);
                    em.save();
                    Text.ok(p, "Punto " + n + " eliminado.");
                }
                case "clear" -> {
                    d.bombPoints.clear();
                    em.save();
                    Text.ok(p, "Puntos de bombardeo borrados (bombardeo apagado).");
                }
                case "tp" -> {
                    int n = Integer.parseInt(args[3]);
                    Location l = n >= 1 && n <= d.bombPoints.size() ? d.bombPoints.get(n - 1).toLocation() : null;
                    if (l == null) Text.error(p, "Ese punto no existe.");
                    else p.teleport(l);
                }
                case "cada", "every" -> {
                    int min = Integer.parseInt(args[3].replace("s", ""));
                    int max = args.length > 4 ? Integer.parseInt(args[4].replace("s", "")) : min;
                    d.bombMinSeconds = Math.max(1, Math.min(min, max));
                    d.bombMaxSeconds = Math.max(d.bombMinSeconds, Math.max(min, max));
                    em.save();
                    Text.ok(p, "Bombardeo cada " + d.bombMinSeconds + "-" + d.bombMaxSeconds + " s.");
                }
                case "dano", "daño", "damage" -> {
                    d.bombHearts = Math.max(0.0, Math.min(10.0, Double.parseDouble(args[3])));
                    em.save();
                    Text.ok(p, "Dano maximo: " + d.bombHearts + " corazones (en el centro; menos mientras mas lejos).");
                }
                case "cantidad", "count" -> {
                    d.bombCount = Math.max(1, Math.min(10, Integer.parseInt(args[3])));
                    em.save();
                    Text.ok(p, "Bombas por bombardeo: " + d.bombCount + ".");
                }
                case "dispersion", "spread" -> {
                    d.bombSpread = Math.max(0.0, Double.parseDouble(args[3]));
                    em.save();
                    Text.ok(p, "Dispersion: " + d.bombSpread + " bloques alrededor de cada punto.");
                }
                case "radio", "radius" -> {
                    d.bombRadius = Math.max(1.0, Double.parseDouble(args[3]));
                    em.save();
                    Text.ok(p, "Radio de dano: " + d.bombRadius + " bloques.");
                }
                default -> helpBomba(p);
            }
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ex) {
            Text.error(p, "Falta un numero o no es valido.");
            helpBomba(p);
        }
    }

    private static Integer number(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
