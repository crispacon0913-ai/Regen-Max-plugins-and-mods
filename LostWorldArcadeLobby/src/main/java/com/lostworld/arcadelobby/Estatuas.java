package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Estatuas 3D volumetricas (360 grados). Cada personaje se esculpe de frente (+z) con los pies en y=0 y se pega
 * en su pedestal con el giro que mire a la plaza. Misma escala de familia: 13 a 18 bloques de alto.
 */
public final class Estatuas {
    private Estatuas() {}

    /** Solo para previsualizar de frente: ignora el giro de las estatuas. */
    public static boolean sinGiro = false;
    static final String PIEL = "cherry_planks";
    static final String CELESTE = "light_blue_concrete";
    static final String ZAPATO = "dark_oak_planks";
    static final String PELO = "brown_concrete";
    static final String AZUL_OSC = "blue_terracotta";
    static final String AMARILLO_OSC = "yellow_terracotta";

    private record Est(String clave, String nombre, Consumer<Lienzo> f) implements Modulo {
        public void construir(Lienzo l) { f.accept(l); }
    }

    public static List<Modulo> modulos() {
        List<Modulo> r = new ArrayList<>();
        r.add(new Est("pacman", "E1 Pac-Man y Blinky", Estatuas::escenaPacman));
        r.add(new Est("mario", "E2 Mario", l -> estacion(l, 30, -8, 5, 5, -40, ROJO, t -> fontanero(t, false))));
        r.add(new Est("luigi", "E3 Luigi", l -> estacion(l, -31, -6, 5, 5, 40, VERDE, t -> fontanero(t, true))));
        r.add(new Est("sonic", "E4 Sonic", l -> estacion(l, 34, 10, 5, 5, -55, AZUL, Estatuas::sonic)));
        r.add(new Est("toad", "E5 Toad", l -> estacion(l, -36, 12, 4.5, 4.5, 30, ROJO, Estatuas::toad)));
        r.add(new Est("pinky", "E6 Pinky", l -> estacion(l, 20, 29, 5, 5, -150, ROSA, t -> fantasma(t, ROSA))));
        r.add(new Est("inky", "E7 Inky", l -> estacion(l, 0, 33, 5, 5, 180, CELESTE, t -> fantasma(t, CELESTE))));
        r.add(new Est("clyde", "E8 Clyde", l -> estacion(l, -20, 30, 5, 5, 150, NARANJA, t -> fantasma(t, NARANJA))));
        return r;
    }

    // ---------- pedestal, placa y colocacion ----------

    /** Pedestal de 3 de alto (y1..y3) con anillo de luz propio en la tapa. Sin nombres. */
    static void pedestal(Lienzo l, double cx, double cz, double rx, double rz, String lado) {
        Forma.discoEl(l, cx, cz, 1, 1, rx + 0.8, rz + 0.8, ROBLE_OSC);
        Forma.discoEl(l, cx, cz, 2, 2, rx + 0.2, rz + 0.2, lado);
        Forma.discoEl(l, cx, cz, 3, 3, rx, rz, NEGRO);
        for (int z = (int) Math.floor(cz - rz); z <= Math.ceil(cz + rz); z++)
            for (int x = (int) Math.floor(cx - rx); x <= Math.ceil(cx + rx); x++) {
                double a = (x - cx) / rx, d = (z - cz) / rz, q = a * a + d * d;
                double ancho = 1.1 / Math.min(rx, rz);
                if (q <= (1 - 1.0 * ancho) * (1 - 1.0 * ancho) && q >= (1 - 2.2 * ancho) * (1 - 2.2 * ancho)) l.poner(x, 3, z, LUZ);
            }
    }

    static void estacion(Lienzo l, int cx, int cz, double rx, double rz, double giro, String color, Consumer<Lienzo> construir) {
        pedestal(l, cx, cz, rx, rz, color);
        Lienzo t = new Lienzo();
        construir.accept(t);
        Forma.pegar(l, t, cx, 4, cz, sinGiro ? 0 : giro);
    }

    // ---------- Pac-Man y Blinky ----------
    static void escenaPacman(Lienzo l) {
        int cx = 0, cz = -21;
        pedestal(l, cx, cz, 18, 6, AMARILLO);
        Lienzo pac = new Lienzo();
        pacman(pac);
        Forma.pegar(l, pac, -10, 4, cz, 90);
        Lienzo f = new Lienzo();
        fantasma(f, ROJO);
        Forma.pegar(l, f, 10, 4, cz, 90);
        for (int px : new int[]{-1, 2, 5}) l.caja(px - 1, 10, cz - 1, px, 11, cz, BLANCO);
    }

    static void pacman(Lienzo t) {
        double cy = 7.2, r = 7.0;
        Forma.esfera(t, 0, cy, 0, r, AMARILLO);
        Forma.reemplazarSi(t, AMARILLO, AMARILLO_OSC, (x, y, z) -> y <= 3 || (y <= 4 && (x + z) % 3 == 0));
        // boca en cuña hacia +z
        for (int y = 0; y <= 15; y++)
            for (int z = 0; z <= 8; z++)
                for (int x = -8; x <= 8; x++)
                    if (z > 0 && Math.abs(y - cy) < z * 0.78 && Math.hypot(Math.hypot(x, y - cy), z) <= r + 0.5) t.poner(x, y, z, Lienzo.AIRE);
        // interior de la boca mas oscuro
        Forma.reemplazarSi(t, AMARILLO, AMARILLO_OSC, (x, y, z) -> z >= 0 && Math.abs(y - cy) < (z + 1.5) * 0.78 + 0.8 && Math.abs(y - cy) > z * 0.78 && z <= 5);
        // ojos negros a los lados
        for (int s = -1; s <= 1; s += 2)
            for (int y = 11; y <= 13; y++)
                for (int z = 1; z <= 2; z++)
                    for (int x = 8 * s; Math.abs(x) >= 0; x -= s) {
                        if (t.solido(x, y, z)) { t.poner(x, y, z, NEGRO); break; }
                        if (Math.abs(x) < 3) break;
                    }
    }

    // ---------- fantasma ----------
    static void fantasma(Lienzo t, String col) {
        double r = 6.3;
        Forma.elipsoideSi(t, 0, 8, 0, r, r, r, col, (x, y, z) -> y >= 8);
        t.cilindro(0, 0, 2, 7, r, col);
        for (int z = -7; z <= 7; z++)
            for (int x = -7; x <= 7; x++) {
                if (Math.hypot(x, z) > r) continue;
                int m = Math.floorMod(x + 7, 5);          // pies y muescas
                boolean pie = m <= 2 && Math.abs(x) <= 6;
                for (int y = 0; y <= 1; y++) if (pie || y == 1) t.poner(x, y, z, col);
            }
        // ojos blancos con pupilas azules
        for (int y = 9; y <= 12; y++) for (int x : new int[]{-4, -3, -2, 1, 2, 3}) Forma.pintarFrente(t, x, y, BLANCO);
        for (int y = 9; y <= 10; y++) for (int x : new int[]{-3, -2, 2, 3}) Forma.pintarFrente(t, x, y, AZUL);
    }

    // ---------- Mario y Luigi ----------
    static void fontanero(Lienzo t, boolean luigi) {
        final String gorra = luigi ? VERDE : ROJO, camisa = gorra, overol = luigi ? AZUL_OSC : AZUL;
        final double sx = luigi ? 0.9 : 1.0, sy = luigi ? 1.03 : 1.0, m = luigi ? -1 : 1;
        // helpers escalados
        java.util.function.Function<Double, Double> X = v -> v * sx, Y = v -> v * sy;
        // pies y piernas: salto con una pierna doblada
        Forma.elipsoideSi(t, X.apply(-2.5 * m), Y.apply(1.4), X.apply(1.2), 2.3 * sx, 1.4 * sy, 3.0 * sx, ZAPATO, (x, y, z) -> true);
        Forma.tubo(t, X.apply(-2.2 * m), Y.apply(6.4), 0, X.apply(-2.4 * m), Y.apply(2.6), X.apply(0.4), 1.7 * sx, 1.6 * sx, overol);
        Forma.tubo(t, X.apply(2.2 * m), Y.apply(6.4), 0, X.apply(3.8 * m), Y.apply(5.2), X.apply(2.6), 1.7 * sx, 1.6 * sx, overol);
        Forma.tubo(t, X.apply(3.8 * m), Y.apply(5.2), X.apply(2.6), X.apply(3.2 * m), Y.apply(3.0), X.apply(0.6), 1.6 * sx, 1.5 * sx, overol);
        Forma.elipsoideSi(t, X.apply(3.2 * m), Y.apply(2.1), X.apply(1.9), 2.3 * sx, 1.4 * sy, 3.0 * sx, ZAPATO, (x, y, z) -> true);
        // torso: camisa y overol
        Forma.elipsoideSi(t, 0, Y.apply(7.0), 0, 3.6 * sx, 2.1 * sy, 3.0 * sx, overol, (x, y, z) -> true);
        Forma.elipsoideSi(t, 0, Y.apply(9.6), 0, 3.6 * sx, 2.7 * sy, 2.9 * sx, camisa, (x, y, z) -> true);
        final double corte = Y.apply(9.0);
        Forma.reemplazarSi(t, camisa, overol, (x, y, z) -> y <= corte || (Math.abs(x) >= 1 && Math.abs(x) <= 2 && z >= 0 && y <= Y.apply(11.2)));
        for (int s = -1; s <= 1; s += 2) Forma.pintarFrente(t, (int) Math.round(2 * s * sx), (int) Math.round(Y.apply(9.2)), AMARILLO);
        // brazos y guantes: uno arriba, otro adelante
        Forma.tubo(t, X.apply(3.8 * m), Y.apply(10.3), 0, X.apply(6.5 * m), Y.apply(11.8), X.apply(1.2), 1.5 * sx, 1.4 * sx, camisa);
        Forma.tubo(t, X.apply(6.5 * m), Y.apply(11.8), X.apply(1.2), X.apply(6.6 * m), Y.apply(14.0), X.apply(1.6), 1.4 * sx, 1.4 * sx, camisa);
        Forma.esfera(t, X.apply(6.6 * m), Y.apply(14.8), X.apply(1.6), 1.9 * sx, BLANCO);
        Forma.tubo(t, X.apply(-3.8 * m), Y.apply(10.3), 0, X.apply(-6.2 * m), Y.apply(8.6), X.apply(1.5), 1.5 * sx, 1.4 * sx, camisa);
        Forma.tubo(t, X.apply(-6.2 * m), Y.apply(8.6), X.apply(1.5), X.apply(-5.0 * m), Y.apply(7.2), X.apply(3.2), 1.4 * sx, 1.4 * sx, camisa);
        Forma.esfera(t, X.apply(-5.0 * m), Y.apply(7.0), X.apply(3.6), 1.9 * sx, BLANCO);
        // cabeza
        double hy = Y.apply(13.2);
        Forma.elipsoideSi(t, 0, Y.apply(13.4), X.apply(-1.4), 3.9 * sx, 3.3 * sy, 3.0 * sx, PELO, (x, y, z) -> true);
        Forma.elipsoideSi(t, 0, hy, X.apply(0.4), 3.9 * sx, 3.6 * sy, 3.7 * sx, PIEL, (x, y, z) -> z >= X.apply(-0.6));
        Forma.esfera(t, X.apply(4.0), Y.apply(13.0), X.apply(-0.4), 1.1 * sx, PIEL);
        Forma.esfera(t, X.apply(-4.0), Y.apply(13.0), X.apply(-0.4), 1.1 * sx, PIEL);
        Forma.esfera(t, 0, Y.apply(12.5), X.apply(4.1), 1.5 * sx, PIEL);
        Forma.elipsoideSi(t, X.apply(-1.8), Y.apply(11.5), X.apply(3.3), 2.0 * sx, 0.9 * sy, 1.4 * sx, PELO, (x, y, z) -> true);
        Forma.elipsoideSi(t, X.apply(1.8), Y.apply(11.5), X.apply(3.3), 2.0 * sx, 0.9 * sy, 1.4 * sx, PELO, (x, y, z) -> true);
        Forma.esfera(t, X.apply(3.4), Y.apply(12.4), X.apply(0.6), 1.0 * sx, PELO);
        Forma.esfera(t, X.apply(-3.4), Y.apply(12.4), X.apply(0.6), 1.0 * sx, PELO);
        int ey = (int) Math.round(Y.apply(13.8));
        for (int s = -1; s <= 1; s += 2) { Forma.pintarFrente(t, s, ey, BLANCO); Forma.pintarFrente(t, s, ey - 1, AZUL); }
        // gorra con visera y emblema
        final double gy = Y.apply(14.0);
        Forma.elipsoideSi(t, 0, Y.apply(14.7), X.apply(-0.2), 4.2 * sx, 2.8 * sy, 4.1 * sx, gorra, (x, y, z) -> y >= gy);
        Forma.elipsoideSi(t, 0, Y.apply(13.9), X.apply(3.8), 3.3 * sx, 0.8 * sy, 2.6 * sx, gorra, (x, y, z) -> true);
        int cy = (int) Math.round(Y.apply(16.0));
        for (int y = cy - 2; y <= cy + 2; y++) for (int x = -2; x <= 2; x++) if (Math.hypot(x, y - cy) <= 2.0) Forma.pintarFrente(t, x, y, BLANCO);
        String letra = luigi ? "L" : "M";
        String[] gl = luigi ? new String[]{"X..", "X..", "XXX"} : new String[]{"X.X", "XXX", "X.X"};
        for (int fila = 0; fila < 3; fila++) for (int k = 0; k < 3; k++) if (gl[fila].charAt(k) == 'X') Forma.pintarFrente(t, k - 1, cy + 1 - fila, gorra);
    }

    // ---------- Sonic ----------
    static void sonic(Lienzo t) {
        final String cuerpo = AZUL;
        // puas curvadas hacia atras
        Forma.curva(t, new double[]{0, 13, -2}, new double[]{0, 17.5, -6.5}, new double[]{0, 11.5, -11}, 2.4, 0.5, cuerpo);
        Forma.curva(t, new double[]{-2.8, 12.4, -1.5}, new double[]{-5.5, 15.5, -6.5}, new double[]{-5.2, 9.5, -10.5}, 2.2, 0.5, cuerpo);
        Forma.curva(t, new double[]{2.8, 12.4, -1.5}, new double[]{5.8, 14.3, -6.0}, new double[]{5.0, 8.5, -9.5}, 2.2, 0.5, cuerpo);
        Forma.curva(t, new double[]{-3.5, 9.4, -2}, new double[]{-6.8, 10.0, -7}, new double[]{-6.0, 5.2, -10}, 2.0, 0.5, cuerpo);
        Forma.curva(t, new double[]{3.5, 9.4, -2}, new double[]{6.8, 9.0, -6.5}, new double[]{6.0, 4.2, -9}, 2.0, 0.5, cuerpo);
        // cabeza, orejas, hocico
        Forma.elipsoideSi(t, 0, 10.6, 0, 5.0, 4.4, 4.6, cuerpo, (x, y, z) -> true);
        Forma.elipsoideSi(t, -3.4, 14.4, 0, 1.2, 1.7, 1.2, cuerpo, (x, y, z) -> true);
        Forma.elipsoideSi(t, 3.4, 14.4, 0, 1.2, 1.7, 1.2, cuerpo, (x, y, z) -> true);
        Forma.elipsoideSi(t, 0, 9.0, 3.6, 3.0, 2.3, 2.4, PIEL, (x, y, z) -> true);
        Forma.esfera(t, 0, 10.2, 5.9, 0.9, NEGRO);
        for (int[] p : new int[][]{{-2, 8}, {-1, 7}, {0, 7}, {1, 7}, {2, 8}}) Forma.pintarFrente(t, p[0], p[1], NEGRO);
        // ojos grandes con iris verdes
        for (int y = 12; y <= 14; y++) for (int x : new int[]{-3, -2, -1, 1, 2, 3}) Forma.pintarFrente(t, x, y, BLANCO);
        for (int y = 12; y <= 13; y++) for (int x : new int[]{-2, -1, 1, 2}) Forma.pintarFrente(t, x, y, VERDE);
        for (int x : new int[]{-1, 1}) Forma.pintarFrente(t, x, 13, NEGRO);
        // torso y barriga
        Forma.elipsoideSi(t, 0, 5.6, -0.2, 2.8, 3.4, 2.5, cuerpo, (x, y, z) -> true);
        Forma.elipsoideSi(t, 0, 5.3, 1.6, 2.0, 2.6, 1.3, PIEL, (x, y, z) -> true);
        // brazos: una mano en la cadera, otra senalando
        Forma.tubo(t, -2.8, 7.3, 0, -5.8, 5.6, -0.3, 1.2, 1.1, PIEL);
        Forma.tubo(t, -5.8, 5.6, -0.3, -3.2, 4.0, 1.4, 1.1, 1.1, PIEL);
        Forma.esfera(t, -3.2, 3.9, 1.6, 1.7, BLANCO);
        Forma.tubo(t, 2.8, 7.3, 0, 5.6, 8.2, 1.3, 1.2, 1.1, PIEL);
        Forma.tubo(t, 5.6, 8.2, 1.3, 6.8, 10.0, 3.0, 1.1, 1.1, PIEL);
        Forma.esfera(t, 7.0, 10.3, 3.3, 1.8, BLANCO);
        // piernas y zapatos rojos con franja blanca
        Forma.tubo(t, -1.5, 3.6, 0, -1.9, 1.6, 0.3, 1.2, 1.1, cuerpo);
        Forma.tubo(t, 1.5, 3.6, 0, 2.0, 2.6, 2.8, 1.2, 1.1, cuerpo);
        Forma.elipsoideSi(t, -1.9, 1.3, 1.2, 2.0, 1.3, 3.1, ROJO, (x, y, z) -> true);
        Forma.elipsoideSi(t, 2.3, 1.4, 3.0, 2.0, 1.3, 3.1, ROJO, (x, y, z) -> true);
        Forma.elipsoideSi(t, -1.9, 1.3, 1.2, 2.1, 1.4, 3.2, BLANCO, (x, y, z) -> Math.abs(z - 0.2) <= 0.7 && y >= 1);
        Forma.elipsoideSi(t, 2.3, 1.4, 3.0, 2.1, 1.4, 3.2, BLANCO, (x, y, z) -> Math.abs(z - 2.0) <= 0.7 && y >= 1);
    }

    // ---------- Toad ----------
    static void toad(Lienzo t) {
        // zapatos, piernas, chaleco azul
        for (int s = -1; s <= 1; s += 2) {
            Forma.elipsoideSi(t, 1.6 * s, 1.2, 0.8, 1.7, 1.2, 2.3, ZAPATO, (x, y, z) -> true);
            Forma.tubo(t, 1.6 * s, 3.0, 0, 1.6 * s, 1.6, 0.2, 1.3, 1.2, BLANCO);
        }
        Forma.elipsoideSi(t, 0, 4.0, 0, 2.9, 2.2, 2.3, BLANCO, (x, y, z) -> true);
        Forma.elipsoideSi(t, 0, 4.3, 0, 3.0, 2.0, 2.4, AZUL, (x, y, z) -> Math.abs(x) >= 1.3 || y <= 4);
        Forma.pintarFrente(t, -1, 5, AMARILLO); Forma.pintarFrente(t, 1, 5, AMARILLO);
        // brazos: uno saludando
        Forma.tubo(t, 3.0, 4.8, 0, 5.4, 6.8, 0.8, 1.2, 1.1, BLANCO);
        Forma.esfera(t, 5.7, 7.3, 1.0, 1.4, PIEL);
        Forma.tubo(t, -3.0, 4.6, 0, -4.2, 3.0, 0.9, 1.2, 1.1, BLANCO);
        Forma.esfera(t, -4.3, 2.6, 1.0, 1.4, PIEL);
        // cara
        Forma.elipsoideSi(t, 0, 6.1, 0.5, 3.3, 2.8, 3.0, PIEL, (x, y, z) -> true);
        for (int s = -1; s <= 1; s += 2) { Forma.pintarFrente(t, s, 6, NEGRO); Forma.pintarFrente(t, s, 7, NEGRO); }
        // sombrero de hongo con manchas
        Forma.elipsoideSi(t, 0, 9.4, 0, 6.2, 4.0, 6.2, BLANCO, (x, y, z) -> y >= 7);
        double[][] manchas = {{0, 13, 0, 2.0}, {0, 9.6, 6.2, 2.2}, {6.2, 9.6, 0, 2.2}, {-6.2, 9.6, 0, 2.2}, {0, 9.6, -6.2, 2.2},
                {3.6, 11.6, 3.6, 1.7}, {-3.6, 11.6, 3.6, 1.7}, {3.6, 11.6, -3.6, 1.7}, {-3.6, 11.6, -3.6, 1.7}};
        for (double[] m : manchas)
            Forma.reemplazarSi(t, BLANCO, ROJO, (x, y, z) -> y >= 7 && Math.hypot(Math.hypot(x - m[0], y - m[1]), z - m[2]) < m[3]);
    }
}
