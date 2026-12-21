package com.lostworld.arcadelobby;

import static com.lostworld.arcadelobby.Paleta.*;

import java.util.Random;

/** M0 v4: isla flotante abierta de 89x89 (aire libre, sin techo ni paredes): plaza turquesa, anillo morado, borde de tablones, baranda baja con lamparas y base de roca. */
public final class ModCascaron implements Modulo {
    public String clave() { return "cascaron"; }
    public String nombre() { return "M0 Isla"; }

    public void construir(Lienzo l) {
        final int H = 44;
        for (int x = -H; x <= H; x++)
            for (int z = -H; z <= H; z++) {
                int m = Math.max(Math.abs(x), Math.abs(z));
                String b;
                if (m <= 37) b = TURQUESA;
                else if (m == 38) b = MORADO;
                else if (m <= 42) b = ((m + (x + z > 0 ? 0 : 1)) & 1) == 0 ? ROBLE_OSC : ABETO;
                else if (m == 43) b = GRIS;
                else b = NEGRO;
                l.poner(x, 0, z, b);
            }
        // baranda baja con postes y lamparas cada 8
        for (int t = -H; t <= H; t++)
            for (int lado = 0; lado < 4; lado++) {
                int x = lado < 2 ? t : (lado == 2 ? H : -H), z = lado >= 2 ? t : (lado == 0 ? H : -H);
                l.poner(x, 1, z, ABETO);
                l.poner(x, 2, z, ROBLE_OSC);
                if (Math.floorMod(t, 8) == 0) { l.poner(x, 3, z, ROBLE_OSC); l.poner(x, 4, z, LUZ); }
            }
        // base de roca que se afila hacia abajo (isla flotante)
        Random r = new Random(44);
        for (int k = 1; k <= 14; k++) {
            int h = H - 3 * k + (k > 3 ? r.nextInt(3) - 1 : 0);
            if (h < 0) break;
            String c = k == 1 ? ROBLE_OSC : (k <= 3 ? MARRON : (r.nextInt(5) == 0 ? GRIS : PIZARRA));
            l.caja(-h, -k, -h, h, -k, h, c);
        }
    }
}
