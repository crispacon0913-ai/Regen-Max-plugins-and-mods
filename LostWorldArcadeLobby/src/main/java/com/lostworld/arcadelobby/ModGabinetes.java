package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

import java.util.Random;

/** M3: gabinetes gigantes en las paredes, dos torres junto a la fachada y gabinetes chicos con colores variados. */
public final class ModGabinetes implements Modulo {
    public String clave() { return "gabinetes"; }
    public String nombre() { return "M3 Gabinetes"; }

    public void construir(Lienzo l) {
        // Cuatro gigantes sueltos en las esquinas, distinto alto y color; los del sur miran al norte
        gigante(l, -39, -43, 0, 19, AMARILLO, LIMA, AZUL, "OP");
        gigante(l, 39, -43, 0, 17, NARANJA, AZUL, ROJO, "GO");
        gigante(l, -38, 43, 180, 18, LIMA, AMARILLO, NARANJA, "1UP");
        gigante(l, 38, 43, 180, 20, ROSA, NEGRO, AZUL, "HI");
        // Torres junto a la fachada, distinta altura y color
        torre(l, -25, -39, 180, 21, ROSA, 11);
        torre(l, 25, -39, 180, 17, AZUL, 5);
        // Gabinetes chicos delante de la fachada (la puerta queda libre)
        mini(l, -17, -36, 0, ROJO, 12);
        mini(l, -13, -36, 0, AZUL, 40);
        mini(l, 14, -36, 0, LIMA, 55);
        mini(l, 18, -36, 0, NARANJA, 80);
    }

    // ---------- gabinete grande (9 de ancho) ----------
    private static void gigante(Lienzo dest, int wx, int wz, double giro, int alto, String marco, String pantalla, String base, String texto) {
        Lienzo t = new Lienzo();
        t.caja(-4, 0, 0, 4, alto - 1, 4, MARRON);
        t.caja(-4, 0, 0, 4, 3, 5, base);
        t.caja(-4, 3, 0, 4, 3, 5, NEGRO);
        // pupitre con joystick y botones
        t.caja(-4, 4, 0, 4, 4, 6, NEGRO);
        t.caja(-4, 5, 0, 4, 5, 5, NEGRO);
        t.caja(-2, 5, 5, -2, 6, 5, GRIS);
        t.poner(-2, 7, 5, ROJO);
        t.poner(1, 5, 5, ROJO); t.poner(2, 5, 5, AMARILLO); t.poner(3, 5, 5, AZUL);
        t.poner(2, 5, 6, LIMA);
        // marco y pantalla hundida
        int sup = 6 + (alto - 18) + 9; // fila donde acaba el marco
        t.caja(-4, 6, 4, 4, sup, 4, marco);
        t.caja(-3, 7, 4, 3, sup - 1, 4, Lienzo.AIRE);
        t.caja(-3, 7, 3, 3, sup - 1, 3, pantalla);
        int yTope = 7 + (sup - 1 - 7) / 2 + 2;
        String letra = pantalla.equals(NEGRO) ? LIMA : (pantalla.equals(AMARILLO) || pantalla.equals(LIMA) ? BLANCO : AMARILLO);
        int w = Letras.ancho(texto, false);
        Letras.texto(t, texto, false, -w / 2, yTope, 3, 1, new String[]{letra});
        t.caja(-3, 7, 3, 3, 7, 3, NEGRO); // franja inferior de la pantalla
        // marquesina
        t.caja(-4, sup + 1, 4, 4, sup + 2, 5, AMARILLO);
        for (int xx = -3; xx <= 3; xx += 2) t.poner(xx, sup + 2, 5, ROJO);
        t.caja(-4, sup + 3, 0, 4, alto - 1, 5, ROBLE_OSC);
        t.caja(-3, sup + 1, 3, 3, sup + 1, 3, LUZ);
        // vetas laterales del color del marco
        for (int y = 6; y <= sup; y++) { t.poner(-4, y, 5, marco); t.poner(4, y, 5, marco); }
        Forma.pegar(dest, t, wx, 1, wz, giro);
    }

    // ---------- torre delgada (5 de ancho) con puerta de color y pantalla de bloques ----------
    private static void torre(Lienzo dest, int wx, int wz, double giro, int alto, String puerta, long semilla) {
        Lienzo t = new Lienzo();
        t.caja(-2, 0, 0, 2, alto - 1, 4, GRIS);
        t.caja(-2, 0, 4, 2, 1, 4, NEGRO);
        t.caja(-1, 2, 4, 1, 12, 4, puerta);
        t.poner(1, 7, 5, BLANCO); t.poner(1, 6, 5, GRIS); // picaporte
        // cabeza con pantalla negra de piezas
        t.caja(-2, 13, 3, 2, alto - 2, 4, BLANCO);
        t.caja(-1, 14, 4, 1, alto - 3, 4, NEGRO);
        String[] pz = {ROJO, AMARILLO, LIMA, AZUL, NARANJA, ROSA};
        Random r = new Random(semilla);
        for (int y = 14; y <= alto - 3; y++)
            for (int x = -1; x <= 1; x++)
                if (r.nextInt(3) == 0) t.poner(x, y, 4, pz[r.nextInt(pz.length)]);
        t.caja(-2, alto - 1, 0, 2, alto - 1, 5, ROBLE_OSC);
        t.caja(-1, alto - 2, 3, 1, alto - 2, 3, LUZ);
        Forma.pegar(dest, t, wx, 1, wz, giro);
    }

    // ---------- gabinete chico (3 de ancho) ----------
    private static void mini(Lienzo dest, int wx, int wz, double giro, String color, long semilla) {
        Lienzo t = new Lienzo();
        t.caja(-1, 0, 0, 1, 6, 2, color);
        t.caja(-1, 3, 3, 1, 3, 3, NEGRO);       // pupitre
        t.poner(0, 4, 3, GRIS); t.poner(1, 4, 3, ROJO); t.poner(-1, 4, 3, AMARILLO);
        t.caja(-1, 4, 2, 1, 5, 2, NEGRO);       // pantalla
        Random r = new Random(semilla);
        String[] pz = {ROJO, AMARILLO, LIMA, AZUL, BLANCO};
        for (int x = -1; x <= 1; x++) for (int y = 4; y <= 5; y++) if (r.nextInt(2) == 0) t.poner(x, y, 2, pz[r.nextInt(pz.length)]);
        t.caja(-1, 6, 2, 1, 6, 3, AMARILLO);
        t.poner(0, 6, 3, LUZ);
        Forma.pegar(dest, t, wx, 1, wz, giro);
    }
}
