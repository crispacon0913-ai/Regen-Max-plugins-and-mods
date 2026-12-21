package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

/** M4: props gigantes: tuberia con planta piranha, bloques "?", hongo en maceta, nubes y bola de pinchos de ladrillo. */
public final class ModProps implements Modulo {
    public String clave() { return "props"; }
    public String nombre() { return "M4 Props"; }

    public void construir(Lienzo l) {
        tuberia(l, -36, -22, 3, 9, true);
        tuberia(l, 38, -22, 2, 4, false);
        interrogante(l, 26, 1, -28);
        interrogante(l, 29, 7, -26);
        hongo(l, -37, 26);
        nube(l, -38, 22, 2, 1.2);
        nube(l, 40, 24, -12, 1.4);
        nube(l, -6, 27, 41, 1.0);
        nube(l, 14, 25, -41, 1.1);
        arbusto(l, -31, -33);
        arbusto(l, 12, 40);
    }

    private static void tuberia(Lienzo l, int cx, int cz, int r, int alto, boolean piranha) {
        l.cilindro(cx, cz, 1, alto, r + 0.3, LIMA);
        for (int y = 1; y <= alto; y++)
            for (int dz = -r - 1; dz <= r + 1; dz++)
                for (int dx = -r - 1; dx <= r + 1; dx++) {
                    if (!l.solido(cx + dx, y, cz + dz)) continue;
                    if (dx >= r - 1 && dx <= r + 1) l.poner(cx + dx, y, cz + dz, VERDE);       // sombra a un lado
                    else if (dx == -r + 1 && dz > 0) l.poner(cx + dx, y, cz + dz, BLANCO);    // brillo
                }
        l.cilindro(cx, cz, alto + 1, alto + 2, r + 1.3, LIMA);
        l.anillo(cx, cz, alto + 1, alto + 2, r + 0.4, r + 1.3, VERDE);
        l.cilindro(cx, cz, alto + 2, alto + 2, r - 0.5, NEGRO);
        if (!piranha) return;
        double y0 = alto + 3;
        Forma.tubo(l, cx, y0, cz, cx + 0.5, y0 + 4, cz, 1.0, 0.9, LIMA);
        double hx = cx + 0.5, hy = y0 + 8, hz = cz;
        Forma.esfera(l, hx, hy, hz, 4.2, ROJO);
        // boca abierta hacia el frente
        Forma.reemplazarSi(l, ROJO, NEGRO, (x, y, z) -> z > hz + 0.5 && Math.abs(y - hy) <= 1.3 && Math.abs(x - hx) <= 3.5);
        for (int dx = -3; dx <= 3; dx += 2) { l.poner((int) hx + dx, (int) hy + 2, (int) hz + 3, BLANCO); l.poner((int) hx + dx + 1, (int) hy - 2, (int) hz + 3, BLANCO); }
        // manchas blancas
        for (double[] m : new double[][]{{-2.5, 3.5, 1.5}, {1.5, 4.2, 2.5}, {3.5, 2.5, -1.5}, {-3.0, 2.0, -2.5}, {0, 4.5, -2.5}})
            Forma.reemplazarSi(l, ROJO, BLANCO, (x, y, z) -> Math.hypot(Math.hypot(x - (hx + m[0]), y - (hy + m[1])), z - (hz + m[2])) < 1.5);
        Forma.elipsoideSi(l, cx - 4.5, alto + 3.5, cz, 2.6, 0.9, 1.6, LIMA, (x, y, z) -> true);
        Forma.elipsoideSi(l, cx + 4.8, alto + 4.5, cz + 0.5, 2.4, 0.9, 1.5, LIMA, (x, y, z) -> true);
    }

    /** Bloque "?" de 5x5x5 con el signo en las 4 caras y esquinas naranjas. */
    private static void interrogante(Lienzo dest, int cx, int y0, int cz) {
        Lienzo t = new Lienzo();
        t.caja(-2, 0, -2, 2, 4, 2, AMARILLO);
        for (int ex : new int[]{-2, 2}) for (int ey : new int[]{0, 4}) for (int ez : new int[]{-2, 2}) t.poner(ex, ey, ez, NARANJA);
        Letras.texto(t, "?", false, -1, 3, 2, 1, new String[]{BLANCO});
        Lienzo c = new Lienzo();
        for (int g : new int[]{0, 90, 180, 270}) Forma.pegar(c, t, 0, 0, 0, g);
        Forma.pegar(dest, c, cx, y0, cz, 0);
    }

    private static void hongo(Lienzo l, int cx, int cz) {
        l.cilindro(cx, cz, 1, 3, 3.0, ROJO);
        l.anillo(cx, cz, 3, 3, 2.2, 3.6, ROJO);
        l.cilindro(cx, cz, 4, 4, 2.3, NEGRO);
        l.cilindro(cx, cz, 4, 9, 1.8, BLANCO);
        Forma.elipsoideSi(l, cx, 10, cz, 4.6, 3.0, 4.6, ROJO, (x, y, z) -> y >= 9);
        for (double[] m : new double[][]{{0, 12.6, 0}, {-3.2, 11, 1.6}, {2.4, 11, 2.8}, {3.6, 10.5, -1.6}, {-2, 11.5, -3.2}})
            Forma.reemplazarSi(l, ROJO, BLANCO, (x, y, z) -> Math.hypot(Math.hypot(x - (cx + m[0]), y - m[1]), z - (cz + m[2])) < 1.5);
        // carita en el tallo
        l.poner(cx - 1, 7, cz + 2, NEGRO); l.poner(cx + 1, 7, cz + 2, NEGRO); l.poner(cx - 1, 6, cz + 2, NEGRO); l.poner(cx + 1, 6, cz + 2, NEGRO);
        l.poner(cx - 1, 5, cz + 2, NEGRO); l.poner(cx, 5, cz + 2, NEGRO); l.poner(cx + 1, 5, cz + 2, NEGRO);
    }

    private static void nube(Lienzo l, int x, int y, int z, double esc) {
        Forma.elipsoideSi(l, x, y, z, 4.2 * esc, 2.0 * esc, 2.2 * esc, BLANCO, (a, b, c) -> true);
        Forma.elipsoideSi(l, x - 3 * esc, y - 0.5, z, 2.6 * esc, 1.8 * esc, 1.8 * esc, BLANCO, (a, b, c) -> true);
        Forma.elipsoideSi(l, x + 3.2 * esc, y - 0.4, z, 2.8 * esc, 1.6 * esc, 1.8 * esc, BLANCO, (a, b, c) -> true);
        Forma.elipsoideSi(l, x + 0.5, y + 1.6 * esc, z, 2.2 * esc, 1.6 * esc, 1.6 * esc, BLANCO, (a, b, c) -> true);
    }

    private static void arbusto(Lienzo l, int cx, int cz) {
        Forma.elipsoideSi(l, cx, 2.2, cz, 5.5, 2.6, 2.8, LIMA, (x, y, z) -> y >= 1);
        Forma.elipsoideSi(l, cx + 3.5, 2.0, cz + 0.5, 3.6, 2.2, 2.2, VERDE, (x, y, z) -> y >= 1);
        l.poner(cx - 1, 3, cz + 3, NEGRO); l.poner(cx - 1, 4, cz + 3, NEGRO);
        l.poner(cx + 1, 3, cz + 3, NEGRO); l.poner(cx + 1, 4, cz + 3, NEGRO);
    }
}
