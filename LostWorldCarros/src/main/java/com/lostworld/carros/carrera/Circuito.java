package com.lostworld.carros.carrera;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/** Una pista ya ubicada en el mundo: su semilla, sus numeros y el bloque de la meta. */
public final class Circuito {

    public final String nombre;
    public final String mundo;
    public final int ox, oy, oz;
    public final long semilla;
    public final double minutos;
    public final int ancho;
    public final String tema;
    public final float yaw;
    public final double desnivel;
    public final double bps;
    public int vueltas;
    public boolean construida;
    private Pista pista;

    public Circuito(String nombre, String mundo, int ox, int oy, int oz, long semilla, double minutos, int ancho,
                    String tema, float yaw, double desnivel, double bps, int vueltas) {
        this.nombre = nombre;
        this.mundo = mundo;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.semilla = semilla;
        this.minutos = minutos;
        this.ancho = ancho;
        this.tema = tema;
        this.yaw = yaw;
        this.desnivel = desnivel;
        this.bps = bps;
        this.vueltas = vueltas;
    }

    /** La geometria (se calcula una vez, siempre igual para la misma semilla). */
    public Pista pista() {
        if (pista == null) pista = Pista.generar(semilla, minutos, ancho, tema, bps, yaw, desnivel);
        return pista;
    }

    public void usar(Pista p) { this.pista = p; }

    public World world() { return Bukkit.getWorld(mundo); }

    /** Punto del mundo en la muestra i, corrido "lat" bloques a la izquierda, "dy" sobre el piso. */
    public Location punto(int i, double lat, double dy) {
        Pista p = pista();
        i = p.mod(i);
        double x = p.x[i] + p.nx(i) * lat, z = p.z[i] + p.nz(i) * lat;
        return new Location(world(), ox + 0.5 + x, oy + p.h[i] + dy, oz + 0.5 + z, p.yawEn(i), 0f);
    }

    public double localX(double worldX) { return worldX - ox - 0.5; }

    public double localZ(double worldZ) { return worldZ - oz - 0.5; }

    public void guardar(ConfigurationSection s) {
        s.set("mundo", mundo);
        s.set("x", ox);
        s.set("y", oy);
        s.set("z", oz);
        s.set("semilla", semilla);
        s.set("minutos", minutos);
        s.set("ancho", ancho);
        s.set("tema", tema);
        s.set("yaw", (double) yaw);
        s.set("desnivel", desnivel);
        s.set("bloques-por-segundo", bps);
        s.set("vueltas", vueltas);
        s.set("construida", construida);
    }

    public static Circuito leer(String nombre, ConfigurationSection s) {
        Circuito c = new Circuito(nombre, s.getString("mundo", "world"), s.getInt("x"), s.getInt("y"), s.getInt("z"),
                s.getLong("semilla"), s.getDouble("minutos", 3), s.getInt("ancho", 15), s.getString("tema", "clasica"),
                (float) s.getDouble("yaw"), s.getDouble("desnivel", 6), s.getDouble("bloques-por-segundo", 20), s.getInt("vueltas", 3));
        c.construida = s.getBoolean("construida", false);
        return c;
    }
}
