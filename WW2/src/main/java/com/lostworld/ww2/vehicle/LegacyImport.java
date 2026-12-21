package com.lostworld.ww2.vehicle;

import com.lostworld.ww2.model.BdEngine;
import com.lostworld.ww2.model.BlockCapture;
import com.lostworld.ww2.model.Model;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pasa los modelos (modelos/) y tipos de torreta (torretas/) de la v0.2 al formato nuevo de vehiculos.
 * No borra nada de lo viejo.
 */
final class LegacyImport {
    private record Old(String name, YamlConfiguration y, Model model, Matrix4f base) {}

    private final JavaPlugin plugin;
    private final DefStore store;
    private final Map<String, Old> models = new HashMap<>();

    LegacyImport(JavaPlugin plugin, DefStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    int run() throws IOException {
        File mdir = new File(plugin.getDataFolder(), "modelos");
        File[] files = mdir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files == null) return 0;
        for (File f : files) {
            String name = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
            try {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
                Model m = new Model();
                String src = y.getString("fuente", "bloques");
                if (src.equals("bloques")) {
                    m.parts.addAll(BlockCapture.parse(y.getStringList("bloques"), (float) y.getDouble("frente-captura", 0)));
                } else {
                    m.parts.addAll(BdEngine.parse(Files.readString(new File(mdir, src).toPath(), StandardCharsets.UTF_8)));
                }
                Matrix4f base = new Matrix4f().translate(vec(y.getDoubleList("mover"), new Vector3f()))
                        .rotateY((float) Math.toRadians(y.getDouble("girar", 0))).scale((float) y.getDouble("escala", 1));
                m.bake(base);
                models.put(name, new Old(name, y, m, base));
            } catch (Exception e) {
                plugin.getLogger().warning("Modelo viejo " + f.getName() + " no se pudo pasar: " + e.getMessage());
            }
        }
        int n = 0;
        for (Old o : models.values()) {
            if ("pieza".equals(o.y.getString("tipo"))) continue;
            if (new File(store.dir(), o.name + ".yml").exists()) continue;
            plane(o, mdir);
            n++;
        }
        File tdir = new File(plugin.getDataFolder(), "torretas");
        File[] tfiles = tdir.listFiles((d, nm) -> nm.endsWith(".yml"));
        if (tfiles != null) {
            for (File f : tfiles) {
                String name = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
                String target = new File(store.dir(), name + ".yml").exists() || models.containsKey(name) && !"pieza".equals(models.get(name).y.getString("tipo"))
                        ? name + "-torreta" : name;
                if (new File(store.dir(), target + ".yml").exists()) continue;
                if (turret(target, YamlConfiguration.loadConfiguration(f))) n++;
            }
        }
        return n;
    }

    private void plane(Old o, File mdir) throws IOException {
        VehicleDef d = new VehicleDef(o.name, Kind.AVION);
        d.scale = o.y.getDouble("escala", 1);
        d.turn = o.y.getDouble("girar", 0);
        d.offset.set(vec(o.y.getDoubleList("mover"), new Vector3f()));
        d.health = o.y.getDouble("vida", 0);
        d.hitWidth = o.y.getDouble("hitbox.ancho", 0);
        d.hitHeight = o.y.getDouble("hitbox.alto", 0);
        VehicleDef.PartData p = new VehicleDef.PartData("cuerpo");
        String src = o.y.getString("fuente", "bloques");
        if (src.equals("bloques")) {
            p.face = (float) o.y.getDouble("frente-captura", 0);
            p.blocks = o.y.getStringList("bloques");
        } else {
            Files.copy(new File(mdir, src).toPath(), new File(store.dir(), src).toPath(), StandardCopyOption.REPLACE_EXISTING);
            p.bdengine = src;
        }
        store.buildModel(null, p);
        d.parts.put("cuerpo", p);
        d.bake();
        // los asientos viejos estaban en espacio final
        Vector3f pi = vec(o.y.getDoubleList("piloto"), null);
        Vector3f gu = vec(o.y.getDoubleList("artillero"), null);
        if (pi != null) d.points.put("piloto", d.toRaw(pi));
        if (gu != null) d.points.put("artillero", d.toRaw(gu));
        store.save(d);
    }

    private boolean turret(String name, YamlConfiguration y) throws IOException {
        Old gun = models.get(String.valueOf(y.getString("canon")).toLowerCase(Locale.ROOT));
        if (gun == null) return false;
        Old base = y.getString("base") == null ? null : models.get(y.getString("base").toLowerCase(Locale.ROOT));
        Old body = y.getString("cuerpo") == null ? null : models.get(y.getString("cuerpo").toLowerCase(Locale.ROOT));
        float baseTop = base == null || base.model.bounds.empty() ? 0f : Math.max(0f, base.model.bounds.maxY);
        Vector3f pivot = vec(y.getDoubleList("pivote"), null);
        if (pivot == null) {
            float py = baseTop;
            if (body != null && !body.model.bounds.empty()) py += Math.max(0f, body.model.bounds.maxY - 0.5f);
            pivot = new Vector3f(0, py, 0);
        }
        VehicleDef d = new VehicleDef(name, Kind.TORRETA);
        d.turretClass = "mg".equals(y.getString("tipo")) ? "mg" : "aa";
        d.health = y.getDouble("vida", 0);
        d.arc = y.getDouble("arco", 0);
        d.hitWidth = y.getDouble("hitbox.ancho", 0);
        d.hitHeight = y.getDouble("hitbox.alto", 0);
        if (base != null) d.parts.put("base", part("base", base, new Matrix4f()));
        if (body != null) d.parts.put("cuerpo", part("cuerpo", body, new Matrix4f().translate(pivot.x, baseTop, pivot.z)));
        d.parts.put("canon", part("canon", gun, new Matrix4f().translate(pivot)));
        d.points.put("pivote", new Vector3f(pivot));
        d.points.put("giro", new Vector3f(pivot));
        float nose = gun.model.bounds.empty() ? 0.5f : Math.max(0.5f, gun.model.bounds.maxZ);
        d.points.put("boca", new Vector3f(pivot).add(0, 0, nose + 0.3f));
        Vector3f seat = vec(y.getDoubleList("asiento"), null);
        if (seat != null) d.points.put("asiento", seat);
        d.bake();
        store.save(d);
        return true;
    }

    /** La pieza vieja con sus bloques tal cual, puesta en su lugar con "extra". */
    private VehicleDef.PartData part(String role, Old o, Matrix4f place) throws IOException {
        VehicleDef.PartData p = new VehicleDef.PartData(role);
        String src = o.y.getString("fuente", "bloques");
        if (src.equals("bloques")) {
            p.face = (float) o.y.getDouble("frente-captura", 0);
            p.blocks = o.y.getStringList("bloques");
        } else {
            File from = new File(new File(plugin.getDataFolder(), "modelos"), src);
            Files.copy(from.toPath(), new File(store.dir(), src).toPath(), StandardCopyOption.REPLACE_EXISTING);
            p.bdengine = src;
        }
        p.extra.set(new Matrix4f(place).mul(o.base));
        store.buildModel(null, p);
        return p;
    }

    private static Vector3f vec(List<Double> l, Vector3f def) {
        return DefStore.vec(l, def);
    }
}
