package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

/** M1: fachada norte con puerta, marquesina de focos, joy-cons y letrero 3D "LOST WORLD ARCADE". */
public final class ModFachada implements Modulo {
    public String clave() { return "fachada"; }
    public String nombre() { return "M1 Fachada"; }

    public void construir(Lienzo dest) {
        Lienzo l = new Lienzo();
        final int zf = -24; // plano frontal de la fachada (mira al sur, +z)
        // masa marron
        l.caja(-21, 1, -28, 21, 21, zf, MARRON);
        // base amarilla escalonada
        l.caja(-21, 1, -28, 21, 6, zf, AMARILLO);
        l.caja(-22, 1, zf + 1, 22, 2, zf + 1, AMARILLO);
        l.caja(-21, 7, zf, 21, 7, zf, ROBLE_OSC);
        l.caja(-21, 7, zf + 1, 21, 7, zf + 1, ROBLE_OSC);
        // puerta recesada, corrida a la derecha para romper la simetria
        final int dc = 7;
        l.caja(dc - 2, 1, -27, dc + 2, 5, zf, AIRE);
        l.caja(dc - 2, 1, -28, dc + 2, 5, -28, NEGRO);
        l.caja(dc - 2, 1, -27, dc - 2, 5, -27, NEGRO);
        l.caja(dc + 2, 1, -27, dc + 2, 5, -27, NEGRO);
        l.caja(dc - 2, 5, -27, dc + 2, 5, -27, NEGRO);
        l.caja(dc - 2, 1, -27, dc + 2, 1, zf, NEGRO);
        for (int y = 1; y <= 6; y++) { l.poner(dc - 3, y, zf, ROBLE_OSC); l.poner(dc + 3, y, zf, ROBLE_OSC); l.poner(dc - 3, y, zf + 1, ROBLE_OSC); l.poner(dc + 3, y, zf + 1, ROBLE_OSC); }
        l.caja(dc - 3, 6, zf, dc + 3, 6, zf + 1, ROBLE_OSC);
        l.poner(dc - 2, 5, zf, AMARILLO); l.poner(dc + 2, 5, zf, AMARILLO);
        l.poner(dc, 6, zf + 1, LUZ);
        // ventana redonda a la izquierda como contrapeso
        l.cilindro(-9, -24, 1, 1, 0, AMARILLO);
        for (int y = 3; y <= 5; y++) for (int x = -12; x <= -8; x++) if (Math.hypot(x + 10, y - 4) <= 2.1) l.poner(x, y, zf, y == 4 ? LUZ : NEGRO);
        // tablero negro con marquesina de focos
        l.caja(-20, 8, zf, 20, 21, zf, NEGRO);
        for (int x = -20; x <= 20; x++) {
            l.poner(x, 8, zf + 1, (x & 1) == 0 ? LUZ : AMARILLO);
            l.poner(x, 21, zf + 1, (x & 1) == 0 ? AMARILLO : LUZ);
        }
        for (int y = 9; y <= 20; y++) { l.poner(-20, y, zf + 1, y % 2 == 0 ? LUZ : AMARILLO); l.poner(20, y, zf + 1, y % 2 == 0 ? LUZ : AMARILLO); }
        // letrero: LOST WORLD (3x5, amarillo con sombra morada) y ARCADE (5x7 multicolor)
        Letras.texto(l, "LOST WORLD", false, -19, 20, zf + 1, 1, new String[]{MORADO});
        Letras.texto(l, "LOST WORLD", false, -19, 20, zf + 2, 1, new String[]{AMARILLO});
        String[] col = {ROJO, NARANJA, AMARILLO, LIMA, AZUL, ROSA};
        Letras.texto(l, "ARCADE", true, -17, 14, zf + 1, 1, new String[]{NEGRO});
        Letras.texto(l, "ARCADE", true, -17, 14, zf + 2, 2, col);
        // joy-cons a los lados del ARCADE
        l.caja(-20, 9, zf + 1, -19, 15, zf + 1, AZUL);
        l.caja(19, 9, zf + 1, 20, 15, zf + 1, ROJO);
        l.poner(-19, 13, zf + 2, GRIS); l.poner(19, 11, zf + 2, GRIS);
        l.poner(-19, 11, zf + 2, BLANCO); l.poner(20, 13, zf + 2, BLANCO);
        // freestanding en el borde norte de la isla
        Forma.pegar(dest, l, 0, 0, -15, 0);
    }
}
