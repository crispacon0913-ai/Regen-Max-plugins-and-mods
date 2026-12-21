package com.lostworld.practicelite.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Ubicacion guardada por NOMBRE de mundo. Se resuelve a Location recien cuando hace falta,
 * asi no falla si Multiverse todavia no cargo el mundo cuando arranca el plugin.
 */
public record LocRef(String world, double x, double y, double z, float yaw, float pitch) {

    public static LocRef of(Location l) {
        return new LocRef(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    public Location toLocation() {
        World w = Bukkit.getWorld(world);
        if (w == null) return null;
        return new Location(w, x, y, z, yaw, pitch);
    }

    public void save(ConfigurationSection s) {
        s.set("world", world);
        s.set("x", x);
        s.set("y", y);
        s.set("z", z);
        s.set("yaw", (double) yaw);
        s.set("pitch", (double) pitch);
    }

    public static LocRef load(ConfigurationSection s) {
        if (s == null) return null;
        String w = s.getString("world");
        if (w == null) return null;
        return new LocRef(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }
}
