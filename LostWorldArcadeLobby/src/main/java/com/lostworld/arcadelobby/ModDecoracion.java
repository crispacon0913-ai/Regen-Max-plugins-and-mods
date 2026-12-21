package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

/** Modulo OPCIONAL: monedas flotantes, estrellas sobre postes y globos de colores sobre la isla. */
public final class ModDecoracion implements Modulo {
    public String clave() { return "decoracion"; }
    public String nombre() { return "Extra Decoracion (opcional)"; }
    public boolean opcional() { return true; }

    public void construir(Lienzo l) {
        int[][] m = {{-9, 9, 2}, {-5, 12, 0}, {-1, 14, -1}, {3, 12, 0}, {7, 9, 2}, {12, 11, 5}, {-14, 12, 6}};
        for (int[] c : m) moneda(l, c[0], c[1], c[2]);
        poste(l, -16, -4);
        poste(l, 17, 16);
        poste(l, -8, 20);
        globo(l, 24, 14, 24, ROJO);
        globo(l, -24, 16, 22, AZUL);
        globo(l, 8, 18, -10, AMARILLO);
        globo(l, -12, 15, -8, LIMA);
    }

    private static void moneda(Lienzo l, int cx, int cy, int cz) {
        Forma.elipsoideSi(l, cx, cy, cz, 1.9, 2.7, 0.8, NARANJA, (x, y, z) -> true);
        Forma.elipsoideSi(l, cx, cy, cz, 1.4, 2.2, 1.2, AMARILLO, (x, y, z) -> true);
    }

    /** Estrella de bloques sobre un poste. */
    private static void poste(Lienzo l, int cx, int cz) {
        for (int y = 1; y <= 12; y++) l.poner(cx, y, cz, y % 4 == 0 ? NEGRO : GRIS);
        String[] f = {"..X..", "..X..", "XXXXX", ".XXX.", ".X.X."};
        for (int r = 0; r < f.length; r++)
            for (int c = 0; c < 5; c++)
                if (f[r].charAt(c) == 'X') { l.poner(cx + c - 2, 18 - r, cz, AMARILLO); l.poner(cx + c - 2, 18 - r, cz + 1, NARANJA); }
        l.caja(cx, 13, cz, cx, 14, cz, GRIS);
    }

    private static void globo(Lienzo l, int cx, int cy, int cz, String col) {
        Forma.elipsoideSi(l, cx, cy, cz, 2.4, 3.0, 2.4, col, (x, y, z) -> true);
        Forma.tubo(l, cx, cy - 3, cz, cx, 2, cz, 0.4, 0.4, GRIS);
    }
}
