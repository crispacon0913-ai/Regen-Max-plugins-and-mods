package com.lostworld.arcadelobby;

import java.util.function.Consumer;

/**
 * Lienzo de bloques 3D relativo al origen (centro del piso). Sin dependencia de Bukkit:
 * lo usan tanto el plugin (para pegar) como la previsualizacion (imagenes).
 * null = sin tocar, "air" = vaciar.
 */
public final class Lienzo {
    public static final int X0 = -44, X1 = 44, Y0 = -14, Y1 = 34, Z0 = -44, Z1 = 44;
    public static final int AX = X1 - X0 + 1, AY = Y1 - Y0 + 1, AZ = Z1 - Z0 + 1;
    public static final String AIRE = "air";

    private final String[] datos = new String[AX * AY * AZ];

    public record Entrada(int x, int y, int z, String bloque) {}

    private static int idx(int x, int y, int z) {
        return ((y - Y0) * AZ + (z - Z0)) * AX + (x - X0);
    }

    public static boolean dentro(int x, int y, int z) {
        return x >= X0 && x <= X1 && y >= Y0 && y <= Y1 && z >= Z0 && z <= Z1;
    }

    public void poner(int x, int y, int z, String b) {
        if (dentro(x, y, z)) datos[idx(x, y, z)] = b;
    }

    public String obtener(int x, int y, int z) {
        return dentro(x, y, z) ? datos[idx(x, y, z)] : null;
    }

    public boolean solido(int x, int y, int z) {
        String b = obtener(x, y, z);
        return b != null && !b.equals(AIRE);
    }

    public void caja(int x1, int y1, int z1, int x2, int y2, int z2, String b) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                    poner(x, y, z, b);
    }

    /** Cilindro vertical de radio r (decimal) centrado en el bloque (cx, cz). */
    public void cilindro(int cx, int cz, int y1, int y2, double r, String b) {
        anillo(cx, cz, y1, y2, 0, r, b);
    }

    /** Anillo: puntos con r0 < distancia <= r1 (r0 negativo = incluye el centro). */
    public void anillo(int cx, int cz, int y1, int y2, double r0, double r1, String b) {
        int R = (int) Math.ceil(r1);
        for (int dz = -R; dz <= R; dz++)
            for (int dx = -R; dx <= R; dx++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= r1 && (r0 <= 0 || d > r0))
                    for (int y = y1; y <= y2; y++) poner(cx + dx, y, cz + dz, b);
            }
    }

    /** Elipsoide macizo con centro decimal. */
    public void elipsoide(double cx, double cy, double cz, double rx, double ry, double rz, String b) {
        for (int y = (int) Math.floor(cy - ry); y <= Math.ceil(cy + ry); y++)
            for (int z = (int) Math.floor(cz - rz); z <= Math.ceil(cz + rz); z++)
                for (int x = (int) Math.floor(cx - rx); x <= Math.ceil(cx + rx); x++) {
                    double a = (x - cx) / rx, c = (y - cy) / ry, d = (z - cz) / rz;
                    if (a * a + c * c + d * d <= 1.0) poner(x, y, z, b);
                }
    }

    public void paraCada(Consumer<Entrada> f) {
        for (int y = Y0; y <= Y1; y++)
            for (int z = Z0; z <= Z1; z++)
                for (int x = X0; x <= X1; x++) {
                    String b = datos[idx(x, y, z)];
                    if (b != null) f.accept(new Entrada(x, y, z, b));
                }
    }

    public int contar() {
        int n = 0;
        for (String s : datos) if (s != null && !s.equals(AIRE)) n++;
        return n;
    }

    /** Copia lo no nulo de otro lienzo encima de este. */
    public void mezclar(Lienzo otro) {
        for (int i = 0; i < datos.length; i++) if (otro.datos[i] != null) datos[i] = otro.datos[i];
    }
}
