package com.lostworld.arcadelobby;

/** Primitivas para esculpir: esferas, tubos, curvas, elipses, pintado de superficies y pegado con giro libre. */
public final class Forma {
    private Forma() {}

    @FunctionalInterface
    public interface P3 { boolean ok(int x, int y, int z); }

    public static void esfera(Lienzo l, double cx, double cy, double cz, double r, String b) {
        l.elipsoide(cx, cy, cz, r, r, r, b);
    }

    /** Elipsoide macizo, solo donde el predicado lo permite. */
    public static void elipsoideSi(Lienzo l, double cx, double cy, double cz, double rx, double ry, double rz, String b, P3 p) {
        for (int y = (int) Math.floor(cy - ry); y <= Math.ceil(cy + ry); y++)
            for (int z = (int) Math.floor(cz - rz); z <= Math.ceil(cz + rz); z++)
                for (int x = (int) Math.floor(cx - rx); x <= Math.ceil(cx + rx); x++) {
                    double a = (x - cx) / rx, c = (y - cy) / ry, d = (z - cz) / rz;
                    if (a * a + c * c + d * d <= 1.0 && p.ok(x, y, z)) l.poner(x, y, z, b);
                }
    }

    /** Tubo redondeado de un punto a otro con radio que cambia. */
    public static void tubo(Lienzo l, double x1, double y1, double z1, double x2, double y2, double z2, double r1, double r2, String b) {
        double d = Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
        int n = (int) Math.ceil(d * 2) + 1;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            esfera(l, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, z1 + (z2 - z1) * t, r1 + (r2 - r1) * t, b);
        }
    }

    /** Curva de Bezier cuadratica con grosor decreciente (puas, colas). */
    public static void curva(Lienzo l, double[] p0, double[] c, double[] p1, double r0, double r1, String b) {
        int n = 28;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, u = 1 - t;
            double x = u * u * p0[0] + 2 * u * t * c[0] + t * t * p1[0];
            double y = u * u * p0[1] + 2 * u * t * c[1] + t * t * p1[1];
            double z = u * u * p0[2] + 2 * u * t * c[2] + t * t * p1[2];
            esfera(l, x, y, z, r0 + (r1 - r0) * t, b);
        }
    }

    /** Disco elipticio (pedestales ovalados). */
    public static void discoEl(Lienzo l, double cx, double cz, int y1, int y2, double rx, double rz, String b) {
        for (int z = (int) Math.floor(cz - rz); z <= Math.ceil(cz + rz); z++)
            for (int x = (int) Math.floor(cx - rx); x <= Math.ceil(cx + rx); x++) {
                double a = (x - cx) / rx, d = (z - cz) / rz;
                if (a * a + d * d <= 1.0) for (int y = y1; y <= y2; y++) l.poner(x, y, z, b);
            }
    }

    /** Pinta el bloque mas al frente (+z) de la columna (x, y). */
    public static void pintarFrente(Lienzo l, int x, int y, String b) {
        for (int z = Lienzo.Z1; z >= Lienzo.Z0; z--)
            if (l.solido(x, y, z)) { l.poner(x, y, z, b); return; }
    }

    /** Cambia el color de los bloques cuyo color es 'desde' (null = cualquiera) y cumplen el predicado. */
    public static void reemplazarSi(Lienzo l, String desde, String a, P3 p) {
        for (int y = Lienzo.Y0; y <= Lienzo.Y1; y++)
            for (int z = Lienzo.Z0; z <= Lienzo.Z1; z++)
                for (int x = Lienzo.X0; x <= Lienzo.X1; x++) {
                    String o = l.obtener(x, y, z);
                    if (o == null || o.equals(Lienzo.AIRE)) continue;
                    if ((desde == null || o.equals(desde)) && p.ok(x, y, z)) l.poner(x, y, z, a);
                }
    }

    /**
     * Pega 'src' en 'dest' con el origen de src en (dx, dy, dz), girado 'grados' alrededor del eje vertical
     * (positivo: el frente +z gira hacia +x). Muestreo inverso: sin huecos. No pega aire como tal.
     */
    public static void pegar(Lienzo dest, Lienzo src, int dx, int dy, int dz, double grados) {
        double a = Math.toRadians(grados), c = Math.cos(a), s = Math.sin(a);
        int R = 46;
        for (int zr = -R; zr <= R; zr++)
            for (int xr = -R; xr <= R; xr++) {
                int xs = (int) Math.round(xr * c - zr * s);
                int zs = (int) Math.round(xr * s + zr * c);
                if (xs < Lienzo.X0 || xs > Lienzo.X1 || zs < Lienzo.Z0 || zs > Lienzo.Z1) continue;
                for (int y = Lienzo.Y0; y <= Lienzo.Y1; y++) {
                    String b = src.obtener(xs, y, zs);
                    if (b == null) continue;
                    dest.poner(dx + xr, dy + y, dz + zr, b);
                }
            }
    }
}
