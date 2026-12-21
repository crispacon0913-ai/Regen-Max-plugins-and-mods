package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.model.BdEngine;
import com.lostworld.ww2.Rules;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.BlockCapture;
import com.lostworld.ww2.model.BlockMerge;
import com.lostworld.ww2.model.Model;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;

/** Vehiculos en plugins/WW2/vehiculos/NOMBRE.yml (y los .txt de BDEngine en la misma carpeta). */
public final class DefStore {
    private final JavaPlugin plugin;
    private final File dir;
    private final Map<String, VehicleDef> defs = new TreeMap<>();

    public DefStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "vehiculos");
    }

    public File dir() {
        return dir;
    }

    public VehicleDef get(String name) {
        return name == null ? null : defs.get(name.toLowerCase(Locale.ROOT));
    }

    public Map<String, VehicleDef> all() {
        return defs;
    }

    public List<String> names(Kind kind) {
        List<String> out = new ArrayList<>();
        for (VehicleDef d : defs.values()) if (kind == null || d.kind == kind) out.add(d.name);
        return out;
    }

    public void loadAll() {
        defs.clear();
        if (!dir.exists() && !dir.mkdirs()) return;
        File marker = new File(dir, ".pasados-de-v02");
        if (!marker.exists()) {
            try {
                int n = new LegacyImport(plugin, this).run();
                if (n > 0) plugin.getLogger().info("Pase " + n + " modelos y torretas de la version vieja a vehiculos/.");
                Files.writeString(marker.toPath(), "Los modelos y torretas viejos ya se pasaron a vehiculos/. Borra este archivo para pasarlos otra vez.\n");
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "No se pudieron pasar los modelos viejos", e);
            }
            defs.clear();
        }
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
            try {
                VehicleDef d = load(name, YamlConfiguration.loadConfiguration(f));
                if (d != null) defs.put(name, d);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "No se pudo cargar el vehiculo " + f.getName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Vehiculos cargados: " + defs.size());
    }

    public VehicleDef create(String name, Kind kind) throws IOException {
        VehicleDef d = new VehicleDef(name, kind);
        d.bake();
        save(d);
        return d;
    }

    public boolean delete(String name) {
        VehicleDef d = defs.remove(name.toLowerCase(Locale.ROOT));
        if (d == null) return false;
        File f = new File(dir, d.name + ".yml");
        if (f.exists() && !f.delete()) plugin.getLogger().warning("No se pudo borrar " + f.getName());
        return true;
    }

    // ------------------------------------------------------------------ leer

    private VehicleDef load(String name, YamlConfiguration y) throws IOException {
        Kind kind = Kind.of(y.getString("tipo", ""));
        if (kind == null) {
            plugin.getLogger().warning("vehiculos/" + name + ".yml: falta 'tipo' (avion, helicoptero, tanque o torreta)");
            return null;
        }
        VehicleDef d = new VehicleDef(name, kind);
        ConfigurationSection a = y.getConfigurationSection("ancla");
        if (a != null) {
            d.anchored = true;
            d.world = a.getString("mundo");
            d.ax = a.getDouble("x");
            d.ay = a.getDouble("y");
            d.az = a.getDouble("z");
            d.face = (float) a.getDouble("frente");
        }
        d.scale = y.getDouble("escala", 1);
        d.turn = y.getDouble("girar", 0);
        d.offset.set(vec(y.getDoubleList("mover"), new Vector3f()));
        d.health = y.getDouble("vida", 0);
        d.hitWidth = y.getDouble("hitbox.ancho", 0);
        d.hitHeight = y.getDouble("hitbox.alto", 0);
        d.turretClass = "mg".equals(y.getString("torreta.clase")) ? "mg" : "aa";
        d.arc = y.getDouble("torreta.arco", 0);
        d.laser = y.getString("laser");
        d.speedFactor = y.getDouble("velocidad-factor", 1);
        d.fireFactor = y.getDouble("cadencia-factor", 1);
        String fu = y.getString("fusion");
        d.merge = fu == null ? null : BlockMerge.mode(fu);
        d.pack = y.getBoolean("pack", false);
        ConfigurationSection pts = y.getConfigurationSection("puntos");
        if (pts != null) {
            for (String k : pts.getKeys(false)) {
                Vector3f v = vec(pts.getDoubleList(k), null);
                if (v != null && kind.point(k) != null) d.points.put(kind.point(k), v);
            }
        }
        for (Object o : y.getList("pasajeros", List.of())) {
            if (o instanceof List<?> l && l.size() >= 3) {
                d.passengers.add(new Vector3f(f(l.get(0)), f(l.get(1)), f(l.get(2))));
            }
        }
        ConfigurationSection ps = y.getConfigurationSection("piezas");
        if (ps != null) {
            for (String role : ps.getKeys(false)) {
                String r = kind.part(role);
                ConfigurationSection s = ps.getConfigurationSection(role);
                if (r == null || s == null) continue;
                VehicleDef.PartData p = new VehicleDef.PartData(r);
                p.face = (float) s.getDouble("frente", 0);
                p.blocks = new ArrayList<>(s.getStringList("bloques"));
                p.bdengine = s.getString("bdengine");
                p.itemModel = s.getString("modelo");
                if (p.itemModel != null) {
                    p.itemScale = (float) s.getDouble("modelo-escala", 1);
                    p.itemCenter.set(vec(s.getDoubleList("modelo-centro"), new Vector3f()));
                    p.itemMin.set(vec(s.getDoubleList("modelo-min"), new Vector3f()));
                    p.itemMax.set(vec(s.getDoubleList("modelo-max"), new Vector3f()));
                }
                p.move.set(vec(s.getDoubleList("mover"), new Vector3f()));
                List<Double> ex = s.getDoubleList("extra");
                if (ex.size() == 16) {
                    float[] m = new float[16];
                    for (int k = 0; k < 16; k++) m[k] = ex.get(k).floatValue();
                    p.extra.set(m);
                }
                buildModel(d, p);
                d.parts.put(r, p);
            }
        }
        d.bake();
        return d;
    }

    /** Arma los displays de la pieza desde sus bloques o su archivo de BDEngine. */
    public void buildModel(VehicleDef d, VehicleDef.PartData p) throws IOException {
        Model m = new Model();
        if (p.itemModel != null) {
            List<Model.Part> own = rawParts(p);
            m.sourceParts = 1;
            m.parts.addAll(own);
            m.packPart = own.get(0);
            m.packMin = new Vector3f(p.itemMin);
            m.packMax = new Vector3f(p.itemMax);
            m.packStatus = "modelo propio (" + p.itemModel + ")";
            p.model = m;
            return;
        }
        List<Model.Part> raw = rawParts(p);
        m.sourceParts = raw.size();
        if (d != null && d.kind == Kind.BARCO && p.role.equals("colision")) {
            // no se dibuja: solo marca por donde se camina
            m.parts.addAll(raw);
            p.model = m;
            return;
        }
        WW2Plugin wp = (WW2Plugin) plugin;
        Rules r = wp.rules();
        String mode = d != null && d.merge != null ? d.merge : r == null ? "todos" : r.mergeMode;
        int mergeMax = r == null ? 0 : r.mergeMax;
        com.lostworld.ww2.pack.PackManager.Built packed = wp.packs() == null ? null : wp.packs().build(d, p.role, raw);
        if (packed != null && packed.parts() != null) {
            // el modelo del pack + lo que no se pudo pasar (juntado como siempre)
            m.parts.add(packed.packPart());
            m.parts.addAll(BlockMerge.merge(new java.util.ArrayList<>(packed.parts().subList(1, packed.parts().size())), mode, mergeMax));
            m.packPart = packed.packPart();
            m.packMin = packed.min();
            m.packMax = packed.max();
        } else {
            m.parts.addAll(BlockMerge.merge(raw, mode, mergeMax));
        }
        m.packStatus = packed == null ? null : packed.status();
        p.model = m;
    }

    /** Los bloques e items de una pieza tal como se guardaron (sin juntar). */
    public List<Model.Part> rawParts(VehicleDef.PartData p) throws IOException {
        if (p.itemModel != null) {
            boolean flip = plugin.getConfig().getBoolean("pack.girar-180", true);
            Matrix4f mx = new Matrix4f().translate(p.itemCenter).rotateY((float) Math.toRadians(flip ? 90 : -90)).scale(p.itemScale);
            List<Model.Part> one = new ArrayList<>();
            one.add(new Model.ItemPart(com.lostworld.ww2.pack.PackManager.item(p.itemModel), org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE, mx));
            return one;
        }
        if (p.bdengine != null) {
            File txt = new File(dir, p.bdengine);
            if (!txt.isFile()) throw new IOException("no existe vehiculos/" + p.bdengine);
            return BdEngine.parse(Files.readString(txt.toPath(), StandardCharsets.UTF_8));
        }
        return BlockCapture.parse(p.blocks, p.face);
    }

    /** Vuelve a armar todas las piezas (por ejemplo al cambiar la fusion de bloques). */
    public void rebuildAll(VehicleDef d) throws IOException {
        for (VehicleDef.PartData p : d.parts.values()) buildModel(d, p);
        d.bake();
    }

    // ------------------------------------------------------------------ guardar

    public void save(VehicleDef d) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no se pudo crear la carpeta vehiculos");
        YamlConfiguration y = new YamlConfiguration();
        y.set("tipo", d.kind.key);
        if (d.anchored) {
            y.set("ancla.mundo", d.world);
            y.set("ancla.x", d.ax);
            y.set("ancla.y", d.ay);
            y.set("ancla.z", d.az);
            y.set("ancla.frente", (double) d.face);
        }
        y.set("escala", d.scale);
        y.set("girar", d.turn);
        y.set("mover", list(d.offset));
        y.set("vida", d.health);
        y.set("hitbox.ancho", d.hitWidth);
        y.set("hitbox.alto", d.hitHeight);
        if (d.kind == Kind.TORRETA) {
            y.set("torreta.clase", d.turretClass);
            y.set("torreta.arco", d.arc);
        }
        if (d.merge != null) y.set("fusion", d.merge);
        if (d.laser != null) y.set("laser", d.laser);
        if (d.speedFactor != 1) y.set("velocidad-factor", d.speedFactor);
        if (d.fireFactor != 1) y.set("cadencia-factor", d.fireFactor);
        if (d.pack) y.set("pack", true);
        for (Map.Entry<String, Vector3f> e : d.points.entrySet()) y.set("puntos." + e.getKey(), list(e.getValue()));
        List<List<Double>> pas = new ArrayList<>();
        for (Vector3f v : d.passengers) pas.add(list(v));
        y.set("pasajeros", pas);
        for (VehicleDef.PartData p : d.parts.values()) {
            String base = "piezas." + p.role + ".";
            y.set(base + "frente", (double) p.face);
            if (p.move.lengthSquared() > 0) y.set(base + "mover", list(p.move));
            if (!p.extra.equals(new Matrix4f(), 1e-6f)) {
                float[] m = p.extra.get(new float[16]);
                List<Double> l = new ArrayList<>();
                for (float v : m) l.add(Math.round(v * 1e5) / 1e5);
                y.set(base + "extra", l);
            }
            if (p.itemModel != null) {
                y.set(base + "modelo", p.itemModel);
                y.set(base + "modelo-escala", (double) p.itemScale);
                y.set(base + "modelo-centro", list(p.itemCenter));
                y.set(base + "modelo-min", list(p.itemMin));
                y.set(base + "modelo-max", list(p.itemMax));
            } else if (p.bdengine != null) y.set(base + "bdengine", p.bdengine);
            else y.set(base + "bloques", p.blocks);
        }
        y.save(new File(dir, d.name + ".yml"));
        defs.put(d.name, d);
    }

    // ------------------------------------------------------------------ plantillas

    private YamlConfiguration templates;

    /** Los vehiculos ya hechos que vienen en el plugin (modelos del pack), de plantillas.yml. */
    public YamlConfiguration templates() {
        if (templates == null) {
            java.io.InputStream in = plugin.getResource("plantillas.yml");
            templates = in == null ? new YamlConfiguration()
                    : YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return templates;
    }

    /** Crea el vehiculo NAME desde la plantilla ID: piezas con modelo propio, puntos y hitbox ya puestos. */
    public VehicleDef createFromTemplate(String id, String name) throws IOException {
        ConfigurationSection t = templates().getConfigurationSection(id);
        if (t == null) throw new IllegalArgumentException("No existe la plantilla " + id);
        Kind kind = Kind.of(t.getString("tipo", ""));
        if (kind == null) throw new IllegalArgumentException("Plantilla " + id + " sin tipo valido");
        VehicleDef d = new VehicleDef(name, kind);
        d.hitWidth = t.getDouble("hitbox.ancho", 0);
        d.hitHeight = t.getDouble("hitbox.alto", 0);
        d.turretClass = "mg".equals(t.getString("clase")) ? "mg" : "aa";
        d.laser = t.getString("laser");
        d.arc = t.getDouble("arco", 0);
        d.speedFactor = t.getDouble("velocidad-factor", 1);
        d.fireFactor = t.getDouble("cadencia-factor", 1);
        ConfigurationSection pts = t.getConfigurationSection("puntos");
        if (pts != null) {
            for (String k : pts.getKeys(false)) {
                Vector3f v = vec(pts.getDoubleList(k), null);
                if (v == null) continue;
                if (k.startsWith("pasajero")) d.passengers.add(v);
                else if (kind.point(k) != null) d.points.put(kind.point(k), v);
            }
        }
        ConfigurationSection ps = t.getConfigurationSection("piezas");
        if (ps != null) {
            for (String role : ps.getKeys(false)) {
                String r = kind.part(role);
                ConfigurationSection s = ps.getConfigurationSection(role);
                if (r == null || s == null) continue;
                VehicleDef.PartData p = new VehicleDef.PartData(r);
                p.itemModel = s.getString("modelo");
                p.itemScale = (float) t.getDouble("escala", 1);
                p.itemCenter.set(vec(t.getDoubleList("centro"), new Vector3f()));
                p.itemMin.set(vec(s.getDoubleList("min"), new Vector3f()));
                p.itemMax.set(vec(s.getDoubleList("max"), new Vector3f()));
                buildModel(d, p);
                d.parts.put(r, p);
            }
        }
        d.bake();
        save(d);
        return d;
    }

    static Vector3f vec(List<Double> l, Vector3f def) {
        if (l == null || l.size() < 3) return def;
        return new Vector3f(l.get(0).floatValue(), l.get(1).floatValue(), l.get(2).floatValue());
    }

    static List<Double> list(Vector3f v) {
        return List.of(round(v.x), round(v.y), round(v.z));
    }

    private static double round(float f) {
        return Math.round(f * 1000.0) / 1000.0;
    }

    private static float f(Object o) {
        return o instanceof Number n ? n.floatValue() : 0f;
    }
}
