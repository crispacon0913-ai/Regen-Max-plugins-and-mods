package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

import java.util.Random;

/** M5: zona de espera en la esquina sureste: banco, maquina de premios, pinball, ficha gigante y monedas. */
public final class ModEspera implements Modulo {
    public String clave() { return "espera"; }
    public String nombre() { return "M5 Espera"; }

    public void construir(Lienzo l) {
        final int bx = 31, bz = 22;
        l.caja(bx, 0, bz, bx + 12, 0, bz + 10, MORADO);
        for (int x = bx; x <= bx + 12; x++) { l.poner(x, 0, bz, AMARILLO); l.poner(x, 0, bz + 10, AMARILLO); }
        premios(l, bx + 2, bz + 10, ROJO, 1);
        banco(l, bx + 5, bz + 4, 90);
        pinball(l, bx + 10, bz, 0, ROSA);
        ficha(l, bx + 9, bz + 14);
        for (int i = 0; i < 4; i++) l.cilindro(bx + 1, bz - 4, 1 + i, 1 + i, 1.6, i == 3 ? AMARILLO : NARANJA);
        for (int i = 0; i < 2; i++) l.cilindro(bx + 4, bz - 5, 1 + i, 1 + i, 1.6, AMARILLO);
    }

    private static void banco(Lienzo dest, int x, int z, double giro) {
        Lienzo t = new Lienzo();
        t.caja(-4, 2, 0, 4, 2, 1, ROBLE_OSC);
        t.caja(-4, 3, 1, 4, 5, 1, ABETO);
        for (int px : new int[]{-4, 4}) t.caja(px, 1, 0, px, 1, 1, NEGRO);
        Forma.pegar(dest, t, x, 0, z, giro);
    }

    private static void premios(Lienzo dest, int x, int z, String color, long semilla) {
        Lienzo t = new Lienzo();
        t.caja(-2, 0, 0, 2, 3, 4, color);
        t.caja(-2, 4, 0, 2, 9, 4, "glass");
        for (int ex : new int[]{-2, 2}) for (int ez : new int[]{0, 4}) t.caja(ex, 4, ez, ex, 9, ez, color);
        t.caja(-2, 10, 0, 2, 11, 4, color);
        t.caja(-1, 10, 1, 1, 10, 3, LUZ);
        Random r = new Random(semilla);
        String[] pz = {ROSA, AMARILLO, LIMA, AZUL, NARANJA, BLANCO};
        for (int px = -1; px <= 1; px++) for (int pz2 = 1; pz2 <= 3; pz2++) for (int y = 4; y <= 5; y++)
            if (r.nextInt(3) != 0) t.poner(px, y, pz2, pz[r.nextInt(pz.length)]);
        t.caja(0, 8, 2, 0, 9, 2, GRIS); t.caja(-1, 7, 2, 1, 7, 2, GRIS);
        t.caja(-2, 3, 4, 2, 3, 5, NEGRO);
        t.poner(1, 3, 5, ROJO); t.poner(-1, 3, 5, AMARILLO);
        Forma.pegar(dest, t, x, 1, z, 180);
    }

    private static void pinball(Lienzo dest, int x, int z, double giro, String color) {
        Lienzo t = new Lienzo();
        for (int px : new int[]{-2, 2}) for (int pz : new int[]{0, 8}) t.caja(px, 0, pz, px, 2, pz, ROBLE_OSC);
        t.caja(-3, 3, -1, 3, 4, 9, NEGRO);
        t.caja(-2, 5, 0, 2, 5, 8, MORADO);
        Forma.esfera(t, -1, 6, 3, 0.9, ROJO); Forma.esfera(t, 1, 6, 2, 0.9, AMARILLO); Forma.esfera(t, 0, 6, 4.5, 0.9, LIMA);
        t.caja(-1, 6, 7, 0, 6, 7, BLANCO);
        t.caja(-3, 5, 9, 3, 11, 9, color);
        t.caja(-2, 6, 9, 2, 10, 9, NEGRO);
        Letras.texto(t, "GO", false, -3, 9, 10, 1, new String[]{AMARILLO});
        t.caja(-1, 11, 8, 1, 11, 9, LUZ);
        Forma.pegar(dest, t, x, 1, z, giro);
    }

    private static void ficha(Lienzo l, int cx, int cz) {
        Forma.elipsoideSi(l, cx, 6, cz, 4.8, 4.8, 0.9, NARANJA, (x, y, z) -> y >= 1);
        Forma.elipsoideSi(l, cx, 6, cz, 3.6, 3.6, 1.2, AMARILLO, (x, y, z) -> y >= 1);
        for (int dz : new int[]{-1, 1}) for (int y = 5; y <= 7; y++) l.poner(cx, y, cz + dz, NARANJA);
    }
}
