package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Casas y barrios. Cada casa se guarda sola con sus puntos fijos (spawn, puerta, buzon...).
 * Un barrio se calcula en una zona: calles en cuadricula, manzanas con dos filas de casas espalda con espalda
 * mirando a la calle, y cada casa queda como un lote que se le asigna a un jugador.
 */
public final class Neighborhoods {

    private static List<String> leerLista(ConstructorPlugin plugin, String res) {
        List<String> out = new ArrayList<>();
        try (java.io.InputStream in = plugin.getResource(res)) {
            if (in != null) for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) if (!l.isBlank()) out.add(l.trim());
        } catch (IOException ignored) {
        }
        return out;
    }

    /** Casas y edificios incluidos en el plugin (casas/indice.txt). */
    static List<String> catalogo(ConstructorPlugin plugin) {
        return leerLista(plugin, "casas/indice.txt");
    }

    /** Arboles, farolas, bancas, fuente y arcos que usa la ciudad (casas/decor.txt). */
    static List<String> decoraciones(ConstructorPlugin plugin) {
        return leerLista(plugin, "casas/decor.txt");
    }

    /** Ciudad: registra las casas reclamables de un barrio ya construido. */
    public void addBarrio(String name, String world, List<LotRec> lots, int[] area) {
        Barrio b = new Barrio();
        b.name = name;
        b.world = world;
        b.area = area;
        b.lots.addAll(lots);
        barrios.put(name.toLowerCase(Locale.ROOT), b);
        save();
    }

    static final List<String> POINTS = List.of("spawn", "puerta", "buzon", "cofre", "garaje");

    // =====================================================================
    //  Calculo del barrio (sin servidor: se prueba fuera del juego)
    // =====================================================================

    public static final class Params {
        public int street = 7, length = 48, gap = 2, setback = 2;
        public long seed;
        public boolean mirrorRandom = true;
    }

    public static final class Lot {
        public int house;
        public Frame frame;
        /** x1, z1, x2, z2 del terreno que ocupa */
        public int[] box;
    }

    public static final class Plan {
        public final List<int[]> streets = new ArrayList<>(), blocks = new ArrayList<>();
        public final List<Lot> lots = new ArrayList<>();
        public int y, depth;
    }

    /** Profundidad (hacia la calle) y ancho de una casa. */
    static int depth(Shape s) {
        return s.maxZ - s.minZ + 1;
    }

    static int width(Shape s) {
        return s.maxX - s.minX + 1;
    }

    public static Plan plan(List<Shape> houses, int x1, int z1, int x2, int z2, int y, Params p) {
        Plan plan = new Plan();
        plan.y = y;
        if (houses.isEmpty()) return plan;
        int lx = Math.min(x1, x2), hx = Math.max(x1, x2), lz = Math.min(z1, z2), hz = Math.max(z1, z2);
        int D = 0, minW = Integer.MAX_VALUE;
        for (Shape s : houses) {
            D = Math.max(D, depth(s));
            minW = Math.min(minW, width(s));
        }
        plan.depth = D;
        int S = Math.max(1, p.street);
        int BD = 2 * (D + p.setback) + 1; // dos filas espalda con espalda + 1 de patio
        int L = Math.max(minW + 2, p.length);
        int nz = 0, nx = 0;
        while (lz + S + (nz + 1) * (BD + S) - 1 <= hz) nz++;
        while (lx + S + (nx + 1) * (L + S) - 1 <= hx) nx++;
        if (nz == 0 || nx == 0) return plan;
        int ex = lx + S + nx * (L + S) - 1, ez = lz + S + nz * (BD + S) - 1;
        // calles: a lo largo de X (filas) y de Z (columnas)
        for (int i = 0; i <= nz; i++) {
            int z = lz + i * (BD + S);
            plan.streets.add(new int[]{lx, z, ex, z + S - 1});
        }
        for (int i = 0; i <= nx; i++) {
            int x = lx + i * (L + S);
            plan.streets.add(new int[]{x, lz, x + S - 1, ez});
        }
        Random r = new Random(p.seed);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < houses.size(); i++) order.add(i);
        Collections.shuffle(order, r);
        int next = 0;
        for (int iz = 0; iz < nz; iz++) {
            for (int ix = 0; ix < nx; ix++) {
                int mx1 = lx + S + ix * (L + S), mz1 = lz + S + iz * (BD + S);
                int mx2 = mx1 + L - 1, mz2 = mz1 + BD - 1;
                plan.blocks.add(new int[]{mx1, mz1, mx2, mz2});
                for (int row = 0; row < 2; row++) {
                    boolean north = row == 0;
                    int cx = mx1 + 1;
                    while (true) {
                        int pick = -1;
                        for (int k = 0; k < order.size(); k++) {
                            int idx = (next + k) % order.size();
                            int h = order.get(idx);
                            if (cx + width(houses.get(h)) - 1 <= mx2 - 1) {
                                pick = h;
                                // la que no entro se queda adelante para la proxima fila (asi salen todas)
                                Collections.swap(order, next, idx);
                                next = (next + 1) % order.size();
                                break;
                            }
                        }
                        if (pick < 0) break;
                        Shape s = houses.get(pick);
                        Frame f = new Frame(0, 0, 0, north ? 2 : 0, p.mirrorRandom && r.nextBoolean());
                        int[] b = s.worldBounds(f);
                        f.ox = cx - b[0];
                        f.oy = y + 1;
                        f.oz = north ? (mz1 + p.setback) - b[2] : (mz2 - p.setback) - b[5];
                        Lot lot = new Lot();
                        lot.house = pick;
                        lot.frame = f;
                        int[] w = s.worldBounds(f);
                        lot.box = new int[]{w[0], north ? mz1 : w[2], w[3], north ? w[5] : mz2};
                        plan.lots.add(lot);
                        cx += (b[3] - b[0] + 1) + p.gap;
                    }
                }
            }
        }
        return plan;
    }

    // =====================================================================
    //  Barrios guardados
    // =====================================================================

    public static final class LotRec {
        public String id, house;
        public Frame frame;
        public UUID owner;
        public String ownerName;
    }

    public static final class Barrio {
        public String name, world;
        public long seed;
        public final List<LotRec> lots = new ArrayList<>();
        int[] area;
    }

    private final ConstructorPlugin plugin;
    private final File file;
    private final Map<String, Barrio> barrios = new LinkedHashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();

    private record Pending(String name, World world, List<Shape> houses, int[] area, int y, Params params, String profile, Plan plan) {}

    public Neighborhoods(ConstructorPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "barrios.yml");
    }

    public void load() {
        barrios.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("barrios");
        if (root == null) return;
        for (String k : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(k);
            if (s == null) continue;
            Barrio b = new Barrio();
            b.name = k;
            b.world = s.getString("mundo");
            b.seed = s.getLong("sorteo");
            List<Integer> a = s.getIntegerList("zona");
            if (a.size() == 5) b.area = a.stream().mapToInt(Integer::intValue).toArray();
            for (Map<?, ?> m : s.getMapList("lotes")) {
                LotRec l = new LotRec();
                l.id = String.valueOf(m.get("id"));
                l.house = String.valueOf(m.get("casa"));
                l.frame = new Frame(num(m.get("x")), num(m.get("y")), num(m.get("z")), num(m.get("giro")), Boolean.TRUE.equals(m.get("espejo")));
                Object o = m.get("dueno");
                if (o != null) {
                    try {
                        l.owner = UUID.fromString(String.valueOf(o));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                Object on = m.get("dueno-nombre");
                l.ownerName = on == null ? null : String.valueOf(on);
                b.lots.add(l);
            }
            barrios.put(k.toLowerCase(Locale.ROOT), b);
        }
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Barrio b : barrios.values()) {
            String base = "barrios." + b.name + ".";
            y.set(base + "mundo", b.world);
            y.set(base + "sorteo", b.seed);
            if (b.area != null) y.set(base + "zona", List.of(b.area[0], b.area[1], b.area[2], b.area[3], b.area[4]));
            List<Map<String, Object>> ls = new ArrayList<>();
            for (LotRec l : b.lots) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", l.id);
                m.put("casa", l.house);
                m.put("x", l.frame.ox);
                m.put("y", l.frame.oy);
                m.put("z", l.frame.oz);
                m.put("giro", l.frame.turns);
                m.put("espejo", l.frame.mirror);
                if (l.owner != null) {
                    m.put("dueno", l.owner.toString());
                    m.put("dueno-nombre", l.ownerName);
                }
                ls.add(m);
            }
            y.set(base + "lotes", ls);
        }
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("No se pudo guardar barrios.yml: " + e.getMessage());
        }
    }

    // =====================================================================
    //  API para otros plugins: la casa y los puntos fijos de un jugador
    // =====================================================================

    public LotRec lotOf(UUID player) {
        for (Barrio b : barrios.values()) for (LotRec l : b.lots) if (player.equals(l.owner)) return l;
        return null;
    }

    private Barrio barrioOf(LotRec lot) {
        for (Barrio b : barrios.values()) if (b.lots.contains(lot)) return b;
        return null;
    }

    /** Un punto fijo de la casa del jugador (spawn, puerta, buzon...) en el mundo, o null. */
    public Location point(UUID player, String type) {
        LotRec l = lotOf(player);
        if (l == null) return null;
        Barrio b = barrioOf(l);
        Shape h = plugin.shapes().get(l.house);
        World w = b == null ? null : Bukkit.getWorld(b.world);
        if (h == null || w == null) return null;
        Shape.Point pt = type == null ? null : h.point(type);
        if (pt == null) pt = h.point("spawn");
        if (pt == null && !h.points.isEmpty()) pt = h.points.get(0);
        if (pt == null) {
            // sin puntos: frente de la casa, en el medio
            int[] bb = h.worldBounds(l.frame);
            return new Location(w, (bb[0] + bb[3]) / 2.0 + 0.5, l.frame.oy, (bb[2] + bb[5]) / 2.0 + 0.5);
        }
        double[] a = l.frame.pointToWorld(pt.x, pt.y, pt.z);
        return new Location(w, a[0], a[1], a[2], l.frame.yawToWorld(pt.yaw), 0);
    }

    // =====================================================================
    //  /casa
    // =====================================================================

    public void houseCommand(Player p, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : (p.hasPermission("constructor.admin") ? "ayuda" : "mia");
        boolean admin = p.hasPermission("constructor.admin");
        switch (sub) {
            case "ir", "home" -> {
                Location l = point(p.getUniqueId(), args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "spawn");
                if (l == null) {
                    Text.error(p, "No tienes casa." + (plugin.getConfig().getBoolean("casas.reclamar", true) ? " Usa <white>/casa reclamar</white>." : ""));
                    return;
                }
                p.teleport(l);
                Text.ok(p, "Bienvenido a tu casa.");
            }
            case "mia", "info-mia" -> {
                LotRec l = lotOf(p.getUniqueId());
                if (l == null) {
                    Text.info(p, "No tienes casa." + (plugin.getConfig().getBoolean("casas.reclamar", true) ? " <white>/casa reclamar</white> te da una libre." : ""));
                    return;
                }
                Shape h = plugin.shapes().get(l.house);
                Text.info(p, "Tu casa: lote <white>" + l.id + "</white> (" + l.house + "). Puntos: <white>"
                        + (h == null || h.points.isEmpty() ? "spawn" : String.join(", ", h.points.stream().map(x -> x.type).distinct().toList()))
                        + "</white>. <white>/casa ir [punto]");
            }
            case "reclamar" -> {
                if (!plugin.getConfig().getBoolean("casas.reclamar", true) && !admin) {
                    Text.error(p, "Las casas las reparte un admin.");
                    return;
                }
                if (lotOf(p.getUniqueId()) != null) {
                    Text.error(p, "Ya tienes casa: /casa ir");
                    return;
                }
                LotRec free = firstFree(args.length > 1 ? args[1] : null);
                if (free == null) {
                    Text.error(p, "No quedan casas libres.");
                    return;
                }
                give(free, p.getUniqueId(), p.getName());
                Text.ok(p, "Ahora el lote <white>" + free.id + "</white> es tuyo. <white>/casa ir");
            }
            default -> {
                if (!admin) {
                    Text.info(p, "<white>/casa ir [punto]</white> · <white>/casa mia</white> · <white>/casa reclamar");
                    return;
                }
                houseAdmin(p, sub, args);
            }
        }
    }

    private void houseAdmin(Player p, String sub, String[] args) {
        String name = args.length > 1 ? args[1] : null;
        switch (sub) {
            case "crear" -> {
                if (!ShapeStore.validName(name)) {
                    Text.error(p, "/casa crear <nombre> [grupo]  <gray>(mirando hacia la CALLE, desde el frente de la casa)");
                    return;
                }
                Selections.Sel sel = plugin.selections().need(p);
                if (sel == null) return;
                Shape old = plugin.shapes().get(name);
                if (old != null && !old.type.equals(Shape.CASA)) {
                    Text.error(p, "Ya hay una forma con ese nombre que no es casa.");
                    return;
                }
                int[] b = sel.box();
                // el frente de la casa mira hacia la calle: el jugador mira desde la casa hacia la calle
                int turns = Frame.turnsFor(Frame.cardinal(p.getLocation().getYaw()));
                Shape s;
                try {
                    s = Shape.capture(name, sel.world(), b[0], b[1], b[2], b[3], b[4], b[5], turns, true, plugin.getConfig().getInt("forma.max-bloques", 600000));
                } catch (Shape.TooBig e) {
                    Text.error(p, e.getMessage());
                    return;
                }
                s.type = Shape.CASA;
                s.group = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : (old != null ? old.group : "");
                if (old != null && old.origin != null && s.origin != null && old.originWorld != null && old.originWorld.equals(s.originWorld)
                        && old.origin.ox == s.origin.ox && old.origin.oy == s.origin.oy && old.origin.oz == s.origin.oz && old.origin.turns == s.origin.turns)
                    s.points.addAll(old.points);
                try {
                    plugin.shapes().save(s);
                } catch (IOException e) {
                    Text.error(p, "No se pudo guardar: " + e.getMessage());
                    return;
                }
                Text.ok(p, "Casa <white>" + name + "</white> guardada: " + width(s) + " de frente x " + depth(s) + " de fondo x " + (s.maxY - s.minY + 1) + " de alto"
                        + (s.group.isEmpty() ? "" : " · grupo " + s.group) + ".");
                Text.info(p, "Ahora sus puntos fijos, parado en cada lugar: <white>/casa punto " + name + " spawn</white> (y puerta, buzon, cofre, garaje...).");
            }
            case "punto" -> {
                if (args.length < 3) {
                    Text.error(p, "/casa punto <casa> <tipo> [quitar]  <gray>tipos: " + String.join(", ", POINTS) + " (o cualquier nombre)");
                    return;
                }
                Shape h = house(p, name);
                if (h == null) return;
                String type = args[2].toLowerCase(Locale.ROOT);
                if (!type.matches("[a-z0-9_-]{1,24}")) {
                    Text.error(p, "Tipo invalido.");
                    return;
                }
                if (args.length > 3 && args[3].toLowerCase(Locale.ROOT).startsWith("quit")) {
                    h.points.removeIf(x -> x.type.equals(type));
                    meta(p, h);
                    Text.ok(p, "Punto " + type + " quitado.");
                    return;
                }
                if (h.origin == null || !p.getWorld().getName().equals(h.originWorld)) {
                    Text.error(p, "Los puntos se marcan sobre la casa original (mundo " + h.originWorld + ").");
                    return;
                }
                Location l = p.getLocation();
                double[] loc = h.origin.pointToLocal(l.getX(), l.getY(), l.getZ());
                if (loc[0] < h.minX - 1 || loc[0] > h.maxX + 2 || loc[2] < h.minZ - 1 || loc[2] > h.maxZ + 2)
                    Text.info(p, "<yellow>Ojo: ese punto queda fuera de la casa.");
                h.points.removeIf(x -> x.type.equals(type));
                h.points.add(new Shape.Point(type, loc[0], loc[1], loc[2], h.origin.yawToLocal(l.getYaw())));
                meta(p, h);
                Text.ok(p, "Punto <white>" + type + "</white> de la casa <white>" + h.name + "</white> guardado (cada dueno tendra el suyo).");
            }
            case "grupo" -> {
                Shape h = house(p, name);
                if (h == null) return;
                h.group = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
                meta(p, h);
                Text.ok(p, "Casa " + h.name + " en el grupo <white>" + (h.group.isEmpty() ? "(ninguno)" : h.group));
            }
            case "instalar" -> {
                String which = args.length > 1 ? args[1] : null;
                boolean replace = args.length > 2 && args[2].equalsIgnoreCase("reemplazar");
                if (which == null) {
                    Text.raw(p, "<gold><bold>Casas incluidas</bold> <gray>(60 casas y 60 edificios de ciudad con variantes de color, vacios por dentro, con puertas de hierro)");
                    for (String n : catalogo(plugin)) Text.raw(p, " <dark_gray>• <white>" + n + "</white> <gray>" + (plugin.shapes().get(n) == null ? "sin instalar" : "instalada"));
                    Text.raw(p, "<white>/casa instalar todas|casas|ciudad</white> <gray>(o un nombre, ej. casa03-tudor) · agrega <white>reemplazar</white> para rehacerlas");
                    return;
                }
                java.io.File dir = new java.io.File(plugin.getDataFolder(), "formas");
                if (!dir.exists() && !dir.mkdirs()) {
                    Text.error(p, "No se pudo crear la carpeta formas.");
                    return;
                }
                List<String> done = new ArrayList<>();
                for (String n : catalogo(plugin)) {
                    boolean pick = which.equalsIgnoreCase("todas") || which.equalsIgnoreCase("todos") || n.equalsIgnoreCase(which)
                            || (which.matches("\\d{1,2}") && n.startsWith("casa" + String.format("%02d", Integer.parseInt(which)) + "-"))
                            || which.equalsIgnoreCase("ciudad") && n.startsWith("ciudad")
                            || which.equalsIgnoreCase("casas") && n.startsWith("casa");
                    if (!pick) continue;
                    if (new java.io.File(dir, n + ".forma").exists() && !replace) continue;
                    try {
                        for (String ext : new String[]{".forma", ".yml"}) {
                            try (java.io.InputStream in = plugin.getResource("casas/" + n + ext)) {
                                if (in == null) throw new IOException("falta casas/" + n + ext);
                                java.nio.file.Files.copy(in, new java.io.File(dir, n + ext).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                        done.add(n);
                    } catch (IOException e) {
                        Text.error(p, n + ": " + e.getMessage());
                    }
                }
                plugin.shapes().loadAll();
                Text.ok(p, done.isEmpty() ? "Nada nuevo (ya estaban; usa <white>reemplazar</white>)." : "Instaladas: <white>" + String.join(", ", done) + "</white>. Pegar una: <white>/forma pegar NOMBRE</white> · barrio: <white>/barrio plan ... todas</white>");
            }
            case "lista" -> {
                Map<String, List<String>> by = new LinkedHashMap<>();
                for (Shape s : plugin.shapes().all().values())
                    if (s.type.equals(Shape.CASA)) by.computeIfAbsent(s.group.isEmpty() ? "sin grupo" : s.group, k -> new ArrayList<>())
                            .add(s.name + " <dark_gray>(" + width(s) + "x" + depth(s) + ")</dark_gray>");
                if (by.isEmpty()) Text.info(p, "No hay casas. /casa crear <nombre>");
                for (var e : by.entrySet()) Text.raw(p, "<gold>" + e.getKey() + ":</gold> <white>" + String.join("<gray>, </gray>", e.getValue()));
            }
            case "info" -> {
                Shape h = house(p, name);
                if (h == null) return;
                Text.info(p, "<white>" + h.name + "</white>: " + width(h) + " frente x " + depth(h) + " fondo · grupo " + (h.group.isEmpty() ? "-" : h.group)
                        + " · puntos: " + (h.points.isEmpty() ? "ninguno (falta spawn)" : String.join(", ", h.points.stream().map(x -> x.type).toList())));
            }
            default -> {
                Text.raw(p, "<gold><bold>Casas</bold>");
                Text.raw(p, "<white>/casa crear <nombre> [grupo]</white> <gray>seleccion de la casa, mirando hacia la calle");
                Text.raw(p, "<white>/casa punto <casa> spawn|puerta|buzon|cofre|garaje</white> <gray>parado en el lugar");
                Text.raw(p, "<white>/casa grupo <casa> <grupo> · lista · info <casa>");
                Text.raw(p, "<gray>Jugadores: /casa ir [punto] · mia · reclamar · Barrios: /barrio");
            }
        }
    }

    private Shape house(Player p, String name) {
        Shape h = plugin.shapes().get(name);
        if (h == null || !h.type.equals(Shape.CASA)) {
            Text.error(p, "No existe la casa " + Text.esc(name) + ". /casa lista");
            return null;
        }
        return h;
    }

    private void meta(Player p, Shape h) {
        try {
            plugin.shapes().saveMeta(h);
        } catch (IOException e) {
            Text.error(p, "No se pudo guardar: " + e.getMessage());
        }
    }

    // =====================================================================
    //  /barrio
    // =====================================================================

    public void barrioCommand(Player p, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "ayuda";
        switch (sub) {
            case "plan", "calcular" -> plan(p, args);
            case "sorteo", "otro" -> {
                Pending pd = pending.get(p.getUniqueId());
                if (pd == null) {
                    Text.error(p, "Primero /barrio plan ...");
                    return;
                }
                pd.params.seed = new Random().nextLong();
                Plan pl = plan(pd.houses, pd.area[0], pd.area[2], pd.area[3], pd.area[5], pd.y, pd.params);
                Pending np = new Pending(pd.name, pd.world, pd.houses, pd.area, pd.y, pd.params, pd.profile, pl);
                pending.put(p.getUniqueId(), np);
                summary(p, np);
            }
            case "generar", "confirmar" -> generate(p);
            case "cancelar" -> {
                pending.remove(p.getUniqueId());
                Text.info(p, "Plan descartado.");
            }
            case "lista" -> {
                if (barrios.isEmpty()) {
                    Text.info(p, "No hay barrios.");
                    return;
                }
                for (Barrio b : barrios.values()) {
                    long used = b.lots.stream().filter(l -> l.owner != null).count();
                    Text.raw(p, " <dark_gray>• <white>" + b.name + "</white> <gray>" + b.world + " · " + b.lots.size() + " casas · " + used + " con dueno "
                            + "<click:run_command:'/barrio lotes " + b.name + "'><aqua>[lotes]</aqua></click>");
                }
            }
            case "lotes" -> {
                Barrio b = barrio(p, args.length > 1 ? args[1] : null);
                if (b == null) return;
                for (LotRec l : b.lots)
                    Text.raw(p, " <dark_gray>• <white>" + l.id + "</white> <gray>" + l.house + " · "
                            + (l.owner == null ? "<green>libre</green>" : "<yellow>" + Text.esc(l.ownerName) + "</yellow>")
                            + " <click:run_command:'/barrio tp " + l.id + "'><aqua>[ir]</aqua></click>");
            }
            case "tp" -> {
                LotRec l = lot(args.length > 1 ? args[1] : null);
                if (l == null) {
                    Text.error(p, "No existe ese lote.");
                    return;
                }
                Barrio b = barrioOf(l);
                World w = b == null ? null : Bukkit.getWorld(b.world);
                Shape h = plugin.shapes().get(l.house);
                if (w == null || h == null) return;
                Shape.Point sp = h.point("spawn");
                double[] a = sp != null ? l.frame.pointToWorld(sp.x, sp.y, sp.z) : new double[]{l.frame.ox + 0.5, l.frame.oy, l.frame.oz + 0.5};
                p.teleport(new Location(w, a[0], a[1], a[2], sp != null ? l.frame.yawToWorld(sp.yaw) : p.getLocation().getYaw(), 0));
            }
            case "asignar" -> {
                if (args.length < 2) {
                    Text.error(p, "/barrio asignar <jugador> [lote|barrio]");
                    return;
                }
                org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (op == null) {
                    Text.error(p, "Ese jugador nunca entro al servidor.");
                    return;
                }
                LotRec target = args.length > 2 ? lot(args[2]) : null;
                if (target == null) target = firstFree(args.length > 2 ? args[2] : null);
                if (target == null) {
                    Text.error(p, "No hay lote libre (o no existe ese lote/barrio).");
                    return;
                }
                if (target.owner != null && !target.owner.equals(op.getUniqueId())) {
                    Text.error(p, "Ese lote ya es de " + target.ownerName + ". /barrio liberar " + target.ownerName);
                    return;
                }
                give(target, op.getUniqueId(), op.getName() == null ? args[1] : op.getName());
                Text.ok(p, "Lote <white>" + target.id + "</white> asignado a <white>" + Text.esc(args[1]) + "</white>.");
            }
            case "liberar" -> {
                if (args.length < 2) {
                    Text.error(p, "/barrio liberar <jugador|lote>");
                    return;
                }
                LotRec l = lot(args[1]);
                if (l == null) {
                    org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(args[1]);
                    if (op != null) l = lotOf(op.getUniqueId());
                }
                if (l == null || l.owner == null) {
                    Text.error(p, "No encontre una casa con dueno con ese nombre.");
                    return;
                }
                String who = l.ownerName;
                l.owner = null;
                l.ownerName = null;
                save();
                Text.ok(p, "Lote " + l.id + " libre (era de " + who + ").");
            }
            case "quitar" -> {
                Barrio b = barrio(p, args.length > 1 ? args[1] : null);
                if (b == null) return;
                boolean blocks = args.length > 2 && args[2].toLowerCase(Locale.ROOT).startsWith("bloq");
                barrios.remove(b.name.toLowerCase(Locale.ROOT));
                save();
                if (blocks) {
                    World w = Bukkit.getWorld(b.world);
                    if (w != null) {
                        Paster.Ops ops = new Paster.Ops();
                        BlockData air = Material.AIR.createBlockData();
                        int[] o = new int[3];
                        for (LotRec l : b.lots) {
                            Shape h = plugin.shapes().get(l.house);
                            if (h == null) continue;
                            for (int k = 0; k < h.size(); k++) {
                                if (h.isAir(k)) continue;
                                l.frame.toWorld(h.xs[k], h.ys[k], h.zs[k], o);
                                ops.add(o[0], o[1], o[2], air);
                            }
                        }
                        plugin.paster().submit(w, ops, p, "Borrar barrio " + b.name, null);
                    }
                }
                Text.ok(p, "Barrio " + b.name + " quitado" + (blocks ? " y borrando sus casas (se puede deshacer; calles y suelo quedan)." : " (los bloques quedan)."));
            }
            default -> {
                Text.raw(p, "<gold><bold>Barrios</bold> <gray>(calles + manzanas + una casa por jugador)");
                Text.raw(p, "<white>1)</white> <gray>Marca con la varita el terreno (2 esquinas a la altura del suelo)");
                Text.raw(p, "<white>2) /barrio plan <nombre> <todas|grupo:X|casa1,casa2> [calle N] [largo N] [separacion N] [retiro N] [perfil P]");
                Text.raw(p, "<white>3) /barrio sorteo</white> <gray>(otra mezcla) ·</gray> <white>/barrio generar");
                Text.raw(p, "<white>/barrio lista · lotes <b> · tp <lote> · asignar <jugador> [lote|barrio] · liberar <jugador|lote> · quitar <b> [bloques]");
            }
        }
    }

    private Barrio barrio(Player p, String name) {
        Barrio b = name == null ? null : barrios.get(name.toLowerCase(Locale.ROOT));
        if (b == null) Text.error(p, "No existe ese barrio. /barrio lista");
        return b;
    }

    private LotRec lot(String id) {
        if (id == null) return null;
        for (Barrio b : barrios.values()) for (LotRec l : b.lots) if (l.id.equalsIgnoreCase(id)) return l;
        return null;
    }

    private LotRec firstFree(String barrio) {
        for (Barrio b : barrios.values()) {
            if (barrio != null && !b.name.equalsIgnoreCase(barrio)) continue;
            for (LotRec l : b.lots) if (l.owner == null) return l;
        }
        return null;
    }

    private void give(LotRec l, UUID owner, String name) {
        LotRec old = lotOf(owner);
        if (old != null && old != l) {
            old.owner = null;
            old.ownerName = null;
        }
        l.owner = owner;
        l.ownerName = name;
        save();
    }

    private List<Shape> pickHouses(Player p, String sel) {
        List<Shape> out = new ArrayList<>();
        String s = sel.toLowerCase(Locale.ROOT);
        for (Shape h : plugin.shapes().all().values()) {
            if (!h.type.equals(Shape.CASA)) continue;
            if (s.equals("todas")) out.add(h);
            else if (s.startsWith("grupo:") && h.group.equalsIgnoreCase(s.substring(6))) out.add(h);
        }
        if (!s.equals("todas") && !s.startsWith("grupo:")) {
            for (String n : sel.split(",")) {
                Shape h = plugin.shapes().get(n.trim());
                if (h == null || !h.type.equals(Shape.CASA)) {
                    Text.error(p, "No existe la casa " + Text.esc(n) + ".");
                    return null;
                }
                out.add(h);
            }
        }
        if (out.isEmpty()) Text.error(p, "No hay casas para eso. /casa lista");
        return out.isEmpty() ? null : out;
    }

    private void plan(Player p, String[] args) {
        if (args.length < 3 || !ShapeStore.validName(args[1])) {
            Text.error(p, "/barrio plan <nombre> <todas|grupo:X|casa1,casa2> [calle N] [largo N] [separacion N] [retiro N] [perfil P]");
            return;
        }
        if (barrios.containsKey(args[1].toLowerCase(Locale.ROOT))) {
            Text.error(p, "Ya existe el barrio " + args[1] + ".");
            return;
        }
        Selections.Sel sel = plugin.selections().need(p);
        if (sel == null) return;
        List<Shape> houses = pickHouses(p, args[2]);
        if (houses == null) return;
        Params pr = new Params();
        pr.street = plugin.getConfig().getInt("barrio.calle", 7);
        pr.length = plugin.getConfig().getInt("barrio.largo-manzana", 48);
        pr.gap = plugin.getConfig().getInt("barrio.separacion", 2);
        pr.setback = plugin.getConfig().getInt("barrio.retiro", 2);
        pr.mirrorRandom = plugin.getConfig().getBoolean("barrio.espejo-al-azar", true);
        pr.seed = new Random().nextLong();
        String profile = null;
        try {
            for (int i = 3; i + 1 < args.length; i += 2) {
                String k = args[i].toLowerCase(Locale.ROOT), v = args[i + 1];
                switch (k) {
                    case "calle" -> pr.street = Integer.parseInt(v);
                    case "largo" -> pr.length = Integer.parseInt(v);
                    case "separacion" -> pr.gap = Integer.parseInt(v);
                    case "retiro" -> pr.setback = Integer.parseInt(v);
                    case "perfil" -> profile = v;
                    default -> { }
                }
            }
        } catch (NumberFormatException e) {
            Text.error(p, "Numeros enteros, ej: calle 7 largo 48");
            return;
        }
        if (profile != null) {
            Shape pf = plugin.shapes().get(profile);
            if (pf == null || !pf.type.equals(Shape.PERFIL)) {
                Text.error(p, "No existe el perfil " + profile + ". /camino lista");
                return;
            }
            pr.street = pf.maxX - pf.minX + 1;
        }
        pr.setback = Math.max(1, pr.setback);
        int[] b = sel.box();
        Plan pl = plan(houses, b[0], b[2], b[3], b[5], b[1], pr);
        if (pl.lots.isEmpty()) {
            Text.error(p, "No entra ninguna manzana. La zona necesita al menos " + (2 * pr.street + pr.length) + " x "
                    + (2 * pr.street + 2 * (pl.depth + pr.setback) + 1) + " (o baja largo/calle).");
            return;
        }
        Pending pd = new Pending(args[1], sel.world(), houses, b, b[1], pr, profile, pl);
        pending.put(p.getUniqueId(), pd);
        summary(p, pd);
    }

    private void summary(Player p, Pending pd) {
        Plan pl = pd.plan;
        Map<String, Integer> count = new HashMap<>();
        for (Lot l : pl.lots) count.merge(pd.houses.get(l.house).name, 1, Integer::sum);
        Text.ok(p, "Plan <white>" + pd.name + "</white>: " + pl.blocks.size() + " manzanas, " + pl.lots.size() + " casas, calles de " + pd.params.street
                + (pd.profile != null ? " (perfil " + pd.profile + ")" : "") + ". Casas distintas usadas: " + count.size() + "/" + pd.houses.size() + ".");
        Text.raw(p, "<gray>Mira las particulas (verde = casas, gris = calles). "
                + "<click:run_command:'/barrio generar'><green><bold>[GENERAR]</bold></green></click> "
                + "<click:run_command:'/barrio sorteo'><yellow>[OTRA MEZCLA]</yellow></click> "
                + "<click:run_command:'/barrio cancelar'><red>[CANCELAR]</red></click>");
        new BukkitRunnable() {
            int n;

            @Override
            public void run() {
                if (!p.isOnline() || n++ > 30 || pending.get(p.getUniqueId()) != pd) {
                    cancel();
                    return;
                }
                int y = pl.y + 1;
                for (int[] s : pl.streets) Tools.outline(p, s[0], pl.y, s[1], s[2], pl.y, s[3], Tools.dust(0x777777, 1.2f), 80);
                for (Lot l : pl.lots) Tools.outline(p, l.box[0], y, l.box[1], l.box[2], y, l.box[3], Tools.dust(0x55FF55, 1.0f), 40);
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void generate(Player p) {
        Pending pd = pending.remove(p.getUniqueId());
        if (pd == null) {
            Text.error(p, "No hay plan. /barrio plan ...");
            return;
        }
        if (barrios.containsKey(pd.name.toLowerCase(Locale.ROOT))) {
            Text.error(p, "Ya existe el barrio " + pd.name + ".");
            return;
        }
        World w = pd.world;
        Plan pl = pd.plan;
        Paster.Ops ops = new Paster.Ops();
        int clear = plugin.getConfig().getInt("barrio.limpiar-altura", 0);
        BlockData air = Material.AIR.createBlockData();
        BlockData street = mat("barrio.material-calle", Material.GRAY_CONCRETE);
        BlockData walk = mat("barrio.material-acera", Material.SMOOTH_STONE);
        BlockData ground = mat("barrio.material-manzana", Material.GRASS_BLOCK);
        int y = pl.y;
        // 1) limpiar encima (opcional)
        if (clear > 0) {
            int[] a = pd.area;
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++)
                    for (int k = 1; k <= clear; k++) ops.add(x, y + k, z, air);
        }
        // 2) suelo de manzanas con acera alrededor
        for (int[] b : pl.blocks)
            for (int x = b[0]; x <= b[2]; x++)
                for (int z = b[1]; z <= b[3]; z++) {
                    boolean edge = x == b[0] || x == b[2] || z == b[1] || z == b[3];
                    ops.add(x, y, z, edge ? walk : ground);
                }
        // 3) calles: con perfil (carretera de verdad) o con material
        Shape prof = pd.profile == null ? null : plugin.shapes().get(pd.profile);
        for (int[] s : pl.streets) {
            if (prof != null) {
                boolean alongX = (s[2] - s[0]) >= (s[3] - s[1]);
                List<int[]> nodes = new ArrayList<>();
                if (alongX) {
                    int cz = (s[1] + s[3]) / 2;
                    nodes.add(new int[]{s[0], y, cz});
                    nodes.add(new int[]{s[2], y, cz});
                } else {
                    int cx = (s[0] + s[2]) / 2;
                    nodes.add(new int[]{cx, y, s[1]});
                    nodes.add(new int[]{cx, y, s[3]});
                }
                Map<Long, BlockData> m = Roads.compute(prof, nodes, false, false, 2_000_000, Roads::slabOf);
                for (var e : m.entrySet()) ops.add(Roads.kx(e.getKey()), Roads.ky(e.getKey()), Roads.kz(e.getKey()), e.getValue());
            } else {
                for (int x = s[0]; x <= s[2]; x++) for (int z = s[1]; z <= s[3]; z++) ops.add(x, y, z, street);
            }
        }
        // 4) casas
        Barrio b = new Barrio();
        b.name = pd.name;
        b.world = w.getName();
        b.seed = pd.params.seed;
        b.area = new int[]{pd.area[0], pd.area[2], pd.area[3], pd.area[5], y};
        int n = 0;
        for (Lot l : pl.lots) {
            Shape h = pd.houses.get(l.house);
            ConstructorPlugin.addOps(h, l.frame, w, ops);
            LotRec r = new LotRec();
            r.id = pd.name + "-" + (++n);
            r.house = h.name;
            r.frame = l.frame;
            b.lots.add(r);
        }
        int max = plugin.getConfig().getInt("barrio.max-bloques", 3_000_000);
        if (ops.n > max) {
            Text.error(p, "El barrio son " + ops.n + " cambios de bloque (maximo barrio.max-bloques = " + max + "). Usa una zona mas chica.");
            return;
        }
        barrios.put(b.name.toLowerCase(Locale.ROOT), b);
        save();
        plugin.paster().submit(w, ops, p, "Barrio " + b.name, () -> {
            if (p.isOnline()) Text.ok(p, "Barrio <white>" + b.name + "</white> listo: " + b.lots.size() + " casas. Reparte con <white>/barrio asignar <jugador></white> o deja que usen <white>/casa reclamar</white>.");
        });
        Text.info(p, "Generando " + b.lots.size() + " casas (" + ops.n + " bloques). Se puede deshacer con /forma deshacer.");
    }

    private BlockData mat(String key, Material def) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(key, def.name()));
        if (m == null) m = def;
        return m.createBlockData();
    }
}
