package com.lostworld.ww2.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.LinkedHashMap;
import java.util.Map;

/** Un lugar guardado por nombre de mundo (el mundo del mapa puede no estar cargado al arrancar). */
public record Spot(String world, double x, double y, double z, float yaw, float pitch) {
    public static Spot of(Location l) {
        return new Spot(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    /** El bloque (esquina de abajo) de ese lugar. */
    public static Spot block(Location l) {
        return new Spot(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ(), 0, 0);
    }

    /** null si el mundo no esta cargado. */
    public Location location() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x, y, z, yaw, pitch);
    }

    public Map<String, Object> save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mundo", world);
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        if (yaw != 0) m.put("yaw", (double) yaw);
        if (pitch != 0) m.put("pitch", (double) pitch);
        return m;
    }

    public static Spot load(Object o) {
        // al releer el yml, un mapa guardado suelto vuelve como seccion; dentro de una lista vuelve como mapa
        if (o instanceof org.bukkit.configuration.ConfigurationSection cs) o = cs.getValues(false);
        if (!(o instanceof Map<?, ?> m) || m.get("mundo") == null) return null;
        return new Spot(String.valueOf(m.get("mundo")), num(m.get("x")), num(m.get("y")), num(m.get("z")),
                (float) num(m.get("yaw")), (float) num(m.get("pitch")));
    }

    static double num(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        try {
            return o == null ? 0 : Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public String text() {
        return world + " " + Math.round(x) + " " + Math.round(y) + " " + Math.round(z);
    }
}
