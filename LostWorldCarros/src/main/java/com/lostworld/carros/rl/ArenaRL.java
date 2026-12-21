package com.lostworld.carros.rl;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Una arena de Rocket League, con las mismas medidas que &#47;construir arena.
 * El eje "largo" va de arco a arco; el centro es el punto del piso en la mitad de la cancha.
 */
public final class ArenaRL {

    public final String nombre;
    public String mundo;
    public double cx, cy, cz;
    public int largo = 80, ancho = 56, alto = 14;
    /** 'X' si el largo va por el eje X del mundo, 'Z' si va por el eje Z. */
    public char eje = 'X';

    public ArenaRL(String nombre) { this.nombre = nombre; }

    public World world() { return Bukkit.getWorld(mundo); }

    public boolean lista() { return world() != null; }

    public double medioLargo() { return largo / 2.0; }

    public double medioAncho() { return ancho / 2.0; }

    /** Medio ancho de la boca del arco, igual que en /construir arena. */
    public double arcoAncho() { return Math.max(7, ancho / 8); }

    public double arcoAlto() { return Math.max(6, Math.min(16, alto / 2)); }

    // ------------------------------------------------- coordenadas de la arena

    /** Distancia al centro por el eje largo (de arco a arco). */
    public double u(double x, double z) { return eje == 'X' ? x - cx : z - cz; }

    /** Distancia al centro por el eje ancho. */
    public double v(double x, double z) { return eje == 'X' ? z - cz : -(x - cx); }

    public Location punto(double u, double y, double v, float yaw) {
        World w = world();
        if (eje == 'X') return new Location(w, cx + u, cy + y, cz + v, yaw, 0f);
        return new Location(w, cx - v, cy + y, cz + u, yaw, 0f);
    }

    /** Yaw para mirar hacia +u (dir=1) o hacia -u (dir=-1). */
    public float yaw(int dir) {
        if (eje == 'X') return dir > 0 ? -90f : 90f;
        return dir > 0 ? 0f : 180f;
    }

    public Location centro() { return punto(0, 1, 0, yaw(1)); }

    /** El balon arranca en el centro del campo, justo encima del piso (el piso termina en cy + 1). */
    public Location saque(double radioBalon) { return punto(0, 1 + radioBalon + 0.3, 0, 0f); }

    /**
     * Donde sale cada carro al empezar o despues de un gol.
     *
     * @param e      equipo
     * @param indice puesto dentro del equipo (0, 1, 2...)
     */
    public Location salida(Equipo e, int indice) {
        double u = e.lado * medioLargo() * 0.62;
        double[] v = {0, -medioAncho() * 0.45, medioAncho() * 0.45, -medioAncho() * 0.8, medioAncho() * 0.8};
        return punto(u, 1, v[Math.min(indice, v.length - 1)] * -e.lado, yaw(-e.lado));
    }

    /** Si el balon esta dentro de un arco, devuelve el equipo que anoto; si no, null. */
    public Equipo gol(Location b) {
        if (b.getWorld() == null || !b.getWorld().getName().equals(mundo)) return null;
        double u = u(b.getX(), b.getZ()), v = v(b.getX(), b.getZ()), y = b.getY() - cy;
        if (Math.abs(v) > arcoAncho() + 0.8) return null;
        if (y < -1.5 || y > arcoAlto() + 0.5) return null;
        if (u > medioLargo() + 1.2) return Equipo.AZUL;       // entro en el arco naranja
        if (u < -medioLargo() - 1.2) return Equipo.NARANJA;
        return null;
    }

    /** Si el jugador se salio de la arena (para devolverlo). */
    public boolean fuera(Location l) {
        if (l.getWorld() == null || !l.getWorld().getName().equals(mundo)) return true;
        double u = Math.abs(u(l.getX(), l.getZ())), v = Math.abs(v(l.getX(), l.getZ()));
        return u > medioLargo() + 12 || v > medioAncho() + 12 || l.getY() < cy - 6 || l.getY() > cy + alto + 14;
    }

    // --------------------------------------------------------------- guardado

    public void guardar(ConfigurationSection s) {
        s.set("mundo", mundo);
        s.set("x", cx);
        s.set("y", cy);
        s.set("z", cz);
        s.set("largo", largo);
        s.set("ancho", ancho);
        s.set("alto", alto);
        s.set("eje", String.valueOf(eje));
    }

    public static ArenaRL leer(String nombre, ConfigurationSection s) {
        ArenaRL a = new ArenaRL(nombre);
        a.mundo = s.getString("mundo", "world");
        a.cx = s.getDouble("x");
        a.cy = s.getDouble("y");
        a.cz = s.getDouble("z");
        a.largo = s.getInt("largo", 80);
        a.ancho = s.getInt("ancho", 56);
        a.alto = s.getInt("alto", 14);
        a.eje = s.getString("eje", "X").charAt(0) == 'Z' ? 'Z' : 'X';
        return a;
    }
}
