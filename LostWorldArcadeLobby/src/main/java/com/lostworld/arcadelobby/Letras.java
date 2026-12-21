package com.lostworld.arcadelobby;

import java.util.HashMap;
import java.util.Map;

/** Fuentes de bloques: pequena 3x5 y grande 5x7. Se dibujan en un plano (x, y) a profundidad z. */
public final class Letras {
    private Letras() {}
    private static final Map<Character, String[]> P = new HashMap<>(); // 3x5
    private static final Map<Character, String[]> G = new HashMap<>(); // 5x7

    static {
        P.put('L', new String[]{"X..", "X..", "X..", "X..", "XXX"});
        P.put('O', new String[]{"XXX", "X.X", "X.X", "X.X", "XXX"});
        P.put('S', new String[]{"XXX", "X..", "XXX", "..X", "XXX"});
        P.put('T', new String[]{"XXX", ".X.", ".X.", ".X.", ".X."});
        P.put('W', new String[]{"X.X", "X.X", "X.X", "XXX", "X.X"});
        P.put('R', new String[]{"XXX", "X.X", "XXX", "XX.", "X.X"});
        P.put('D', new String[]{"XX.", "X.X", "X.X", "X.X", "XX."});
        P.put('A', new String[]{".X.", "X.X", "XXX", "X.X", "X.X"});
        P.put('B', new String[]{"XX.", "X.X", "XX.", "X.X", "XX."});
        P.put('C', new String[]{"XXX", "X..", "X..", "X..", "XXX"});
        P.put('E', new String[]{"XXX", "X..", "XX.", "X..", "XXX"});
        P.put('G', new String[]{"XXX", "X..", "X.X", "X.X", "XXX"});
        P.put('H', new String[]{"X.X", "X.X", "XXX", "X.X", "X.X"});
        P.put('I', new String[]{"XXX", ".X.", ".X.", ".X.", "XXX"});
        P.put('K', new String[]{"X.X", "X.X", "XX.", "X.X", "X.X"});
        P.put('M', new String[]{"X.X", "XXX", "XXX", "X.X", "X.X"});
        P.put('N', new String[]{"XX.", "X.X", "X.X", "X.X", "X.X"});
        P.put('P', new String[]{"XXX", "X.X", "XXX", "X..", "X.."});
        P.put('U', new String[]{"X.X", "X.X", "X.X", "X.X", "XXX"});
        P.put('Y', new String[]{"X.X", "X.X", ".X.", ".X.", ".X."});
        P.put('1', new String[]{".X.", "XX.", ".X.", ".X.", "XXX"});
        P.put('2', new String[]{"XX.", "..X", ".X.", "X..", "XXX"});
        P.put('-', new String[]{"...", "...", "XXX", "...", "..."});
        P.put('?', new String[]{"XXX", "..X", ".XX", "...", ".X."});
        G.put('A', new String[]{".XXX.", "X...X", "X...X", "XXXXX", "X...X", "X...X", "X...X"});
        G.put('R', new String[]{"XXXX.", "X...X", "X...X", "XXXX.", "X.X..", "X..X.", "X...X"});
        G.put('C', new String[]{".XXXX", "X....", "X....", "X....", "X....", "X....", ".XXXX"});
        G.put('D', new String[]{"XXXX.", "X...X", "X...X", "X...X", "X...X", "X...X", "XXXX."});
        G.put('E', new String[]{"XXXXX", "X....", "X....", "XXXX.", "X....", "X....", "XXXXX"});
    }

    public static int ancho(String t, boolean grande) { return t.length() * ((grande ? 5 : 3) + 1) - 1; }

    /** Dibuja el texto con la esquina superior izquierda en (x0, yTop), a lo largo de +x. Cada letra con su color. */
    public static void texto(Lienzo l, String txt, boolean grande, int x0, int yTop, int z, int profundidad, String[] colores) {
        int ancho = grande ? 5 : 3;
        int x = x0, n = 0;
        for (char c : txt.toCharArray()) {
            String[] g = (grande ? G : P).get(c);
            if (g != null) {
                String col = colores[n % colores.length];
                for (int fila = 0; fila < g.length; fila++)
                    for (int k = 0; k < ancho; k++)
                        if (g[fila].charAt(k) == 'X')
                            for (int d = 0; d < profundidad; d++) l.poner(x + k, yTop - fila, z + d, col);
            }
            x += ancho + 1;
            n++;
        }
    }
}
