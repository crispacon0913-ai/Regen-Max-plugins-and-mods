package com.lostworld.carros.lobby;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Un puesto del lobby: el sitio donde el jugador elige una modalidad. */
public final class Puesto {

    /** Una opcion dentro del puesto (por ejemplo "2 vs 2"). */
    public static final class Opcion {
        public String nombre = "Jugar";
        public String descripcion = "";
        public String icono = "PAPER";
        public String comando = "";

        public Map<String, Object> aMapa() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nombre", nombre);
            m.put("descripcion", descripcion);
            m.put("icono", icono);
            m.put("comando", comando);
            return m;
        }

        public static Opcion de(Map<?, ?> m) {
            Opcion o = new Opcion();
            if (m.get("nombre") != null) o.nombre = String.valueOf(m.get("nombre"));
            if (m.get("descripcion") != null) o.descripcion = String.valueOf(m.get("descripcion"));
            if (m.get("icono") != null) o.icono = String.valueOf(m.get("icono"));
            if (m.get("comando") != null) o.comando = String.valueOf(m.get("comando"));
            return o;
        }
    }

    public final String id;
    public String nombre;
    public String descripcion = "";
    public String icono = "PAPER";
    public String mundo = "";
    public double x, y, z;
    public float yaw;
    /** Si no tiene opciones, el clic manda este comando directo. */
    public String comando = "";
    public final List<Opcion> opciones = new ArrayList<>();

    public Puesto(String id, String nombre) {
        this.id = id;
        this.nombre = nombre;
    }

    public boolean ubicado() { return !mundo.isBlank() && Bukkit.getWorld(mundo) != null; }

    public Location donde() {
        return ubicado() ? new Location(Bukkit.getWorld(mundo), x, y, z, yaw, 0f) : null;
    }

    public void ponerEn(Location l) {
        mundo = l.getWorld().getName();
        x = l.getX();
        y = l.getY();
        z = l.getZ();
        yaw = l.getYaw();
    }

    public void guardar(ConfigurationSection s) {
        s.set("nombre", nombre);
        s.set("descripcion", descripcion);
        s.set("icono", icono);
        s.set("mundo", mundo);
        s.set("x", x);
        s.set("y", y);
        s.set("z", z);
        s.set("yaw", yaw);
        s.set("comando", comando);
        List<Map<String, Object>> ops = new ArrayList<>();
        for (Opcion o : opciones) ops.add(o.aMapa());
        s.set("opciones", ops);
    }

    public static Puesto leer(String id, ConfigurationSection s) {
        Puesto p = new Puesto(id, s.getString("nombre", id));
        p.descripcion = s.getString("descripcion", "");
        p.icono = s.getString("icono", "PAPER");
        p.mundo = s.getString("mundo", "");
        p.x = s.getDouble("x");
        p.y = s.getDouble("y");
        p.z = s.getDouble("z");
        p.yaw = (float) s.getDouble("yaw");
        p.comando = s.getString("comando", "");
        for (Map<?, ?> m : s.getMapList("opciones")) p.opciones.add(Opcion.de(m));
        return p;
    }
}
