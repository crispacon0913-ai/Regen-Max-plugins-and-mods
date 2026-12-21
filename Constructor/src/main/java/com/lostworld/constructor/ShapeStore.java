package com.lostworld.constructor;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;

/** plugins/Constructor/formas/NOMBRE.forma + NOMBRE.yml */
public final class ShapeStore {
    private final ConstructorPlugin plugin;
    private final File dir;
    private final Map<String, Shape> shapes = new TreeMap<>();

    public ShapeStore(ConstructorPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "formas");
    }

    public static boolean validName(String n) {
        return n != null && n.matches("[A-Za-z0-9_-]{1,32}");
    }

    public Shape get(String name) {
        return name == null ? null : shapes.get(name.toLowerCase(Locale.ROOT));
    }

    public Map<String, Shape> all() {
        return shapes;
    }

    public List<String> names(String type) {
        List<String> out = new ArrayList<>();
        for (Shape s : shapes.values()) if (type == null || s.type.equals(type)) out.add(s.name);
        return out;
    }

    public void loadAll() {
        shapes.clear();
        if (!dir.exists() && !dir.mkdirs()) return;
        File[] files = dir.listFiles((d, n) -> n.endsWith(".forma"));
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().substring(0, f.getName().length() - 6);
            try {
                Shape s = new Shape(name);
                s.readBlocks(f);
                readMeta(s, YamlConfiguration.loadConfiguration(new File(dir, name + ".yml")));
                shapes.put(name.toLowerCase(Locale.ROOT), s);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "No se pudo cargar la forma " + f.getName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Formas cargadas: " + shapes.size());
    }

    public void save(Shape s) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no se pudo crear " + dir);
        s.writeBlocks(new File(dir, s.name + ".forma"));
        saveMeta(s);
        shapes.put(s.name.toLowerCase(Locale.ROOT), s);
    }

    public void saveMeta(Shape s) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        y.set("tipo", s.type);
        y.set("tamano", s.dims());
        y.set("bloques", s.solidCount());
        if (s.type.equals(Shape.PERFIL)) y.set("filas-debajo", s.base);
        if (s.type.equals(Shape.ESTADIO)) {
            y.set("cancha-tipo", s.courtType);
            y.set("copias", s.copies);
            y.set("cola", s.queue);
            y.set("taller-lugar", s.slot);
        }
        if (s.type.equals(Shape.CASA)) y.set("grupo", s.group);
        if (s.origin != null && s.originWorld != null) {
            y.set("origen.mundo", s.originWorld);
            y.set("origen.x", s.origin.ox);
            y.set("origen.y", s.origin.oy);
            y.set("origen.z", s.origin.oz);
            y.set("origen.giro", s.origin.turns);
        }
        List<Map<String, Object>> zl = new ArrayList<>();
        for (Shape.Zone z : s.zones) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", z.type);
            m.put("desde", List.of(z.x1, z.y1, z.z1));
            m.put("hasta", List.of(z.x2, z.y2, z.z2));
            zl.add(m);
        }
        y.set("zonas", zl);
        List<Map<String, Object>> pl = new ArrayList<>();
        for (Shape.Point p : s.points) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", p.type);
            m.put("pos", List.of(r(p.x), r(p.y), r(p.z)));
            m.put("yaw", (double) Math.round(p.yaw * 10) / 10.0);
            pl.add(m);
        }
        y.set("puntos", pl);
        y.save(new File(dir, s.name + ".yml"));
    }

    private static double r(double d) {
        return Math.round(d * 1000.0) / 1000.0;
    }

    private void readMeta(Shape s, YamlConfiguration y) {
        s.type = y.getString("tipo", Shape.FORMA);
        s.base = y.getInt("filas-debajo", 0);
        s.courtType = y.getString("cancha-tipo", "partido");
        s.group = y.getString("grupo", "");
        s.copies = y.getInt("copias", 4);
        s.queue = y.getString("cola", "todos");
        s.slot = y.getInt("taller-lugar", -1);
        if (y.isConfigurationSection("origen")) {
            ConfigurationSection o = y.getConfigurationSection("origen");
            s.originWorld = o.getString("mundo");
            s.origin = new Frame(o.getInt("x"), o.getInt("y"), o.getInt("z"), o.getInt("giro"), false);
        }
        for (Map<?, ?> m : y.getMapList("zonas")) {
            List<?> a = (List<?>) m.get("desde"), b = (List<?>) m.get("hasta");
            if (a == null || b == null || a.size() < 3 || b.size() < 3) continue;
            s.zones.add(new Shape.Zone(String.valueOf(m.get("tipo")), i(a.get(0)), i(a.get(1)), i(a.get(2)), i(b.get(0)), i(b.get(1)), i(b.get(2))));
        }
        for (Map<?, ?> m : y.getMapList("puntos")) {
            List<?> a = (List<?>) m.get("pos");
            if (a == null || a.size() < 3) continue;
            Object yaw = m.get("yaw");
            s.points.add(new Shape.Point(String.valueOf(m.get("tipo")), d(a.get(0)), d(a.get(1)), d(a.get(2)),
                    yaw instanceof Number n ? n.floatValue() : 0f));
        }
    }

    private static int i(Object o) {
        return o instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(o));
    }

    private static double d(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(o));
    }

    public boolean delete(String name) {
        Shape s = shapes.remove(name.toLowerCase(Locale.ROOT));
        if (s == null) return false;
        new File(dir, s.name + ".forma").delete();
        new File(dir, s.name + ".yml").delete();
        return true;
    }
}
