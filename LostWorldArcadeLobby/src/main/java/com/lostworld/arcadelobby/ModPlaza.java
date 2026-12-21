package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

/** M2: control de consola gigante incrustado en el piso turquesa (25x13). */
public final class ModPlaza implements Modulo {
    public String clave() { return "plaza"; }
    public String nombre() { return "M2 Plaza"; }

    public void construir(Lienzo l) {
        final int W = 25, H = 13;
        String[][] g = new String[H][W];
        // cuerpo: rectangulo redondeado central + dos empunaduras
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++) {
                boolean centro = r >= 1 && r <= 7 && c >= 2 && c <= 22;
                boolean arriba = r == 0 && c >= 4 && c <= 20;
                double dl = Math.hypot((c - 5.0) / 4.3, (r - 8.0) / 4.7);
                double dr = Math.hypot((c - 19.0) / 4.3, (r - 8.0) / 4.7);
                boolean grip = (r >= 7) && (dl <= 1.0 || dr <= 1.0);
                if (centro || arriba || grip) g[r][c] = NEGRO;
            }
        // borde gris claro del cuerpo
        String[][] h = new String[H][W];
        for (int r = 0; r < H; r++) for (int c = 0; c < W; c++) h[r][c] = g[r][c];
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++)
                if (g[r][c] != null && (r == 0 || c == 0 || r == H - 1 || c == W - 1 || g[r - (r > 0 ? 1 : 0)][c] == null
                        || (r < H - 1 && g[r + 1][c] == null) || g[r][c - (c > 0 ? 1 : 0)] == null || (c < W - 1 && g[r][c + 1] == null)))
                    h[r][c] = GRIS;
        g = h;
        // cruceta
        for (int k = -2; k <= 2; k++) { g[4][6 + k] = BLANCO; g[4 + k][6] = BLANCO; }
        g[4][6] = GRIS;
        // botones
        g[2][18] = AMARILLO; g[4][16] = AZUL; g[4][20] = ROJO; g[6][18] = LIMA;
        g[3][18] = AMARILLO; g[5][18] = LIMA; g[4][17] = AZUL; g[4][19] = ROJO;
        // palancas
        for (int[] p : new int[][]{{8, 8}, {8, 16}}) {
            g[p[0]][p[1]] = GRIS; g[p[0]][p[1] - 1] = GRIS; g[p[0]][p[1] + 1] = GRIS;
            g[p[0] - 1][p[1]] = GRIS; g[p[0] + 1][p[1]] = GRIS;
        }
        g[8][8] = BLANCO; g[8][16] = BLANCO;
        // centro: botones y logo
        g[3][11] = GRIS; g[3][13] = GRIS; g[5][12] = BLANCO; g[2][12] = ROJO;
        int ox = -12, oz = -4; // centrado en x, hacia el sur de la plaza
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++)
                if (g[r][c] != null) l.poner(ox + c, 0, oz + r, g[r][c]);
    }
}
