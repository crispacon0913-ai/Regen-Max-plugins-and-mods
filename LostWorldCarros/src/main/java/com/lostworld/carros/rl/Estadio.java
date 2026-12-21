package com.lostworld.carros.rl;

import com.lostworld.carros.Planos;
import com.lostworld.carros.Planos.Salida;

/**
 * Estadio grande de Rocket League: campo ancho rectangular (esquinas rectas, sin rombo), paredes de vidrio con base de color, techo, arcos con red, pads de turbo,
 * lineas y gradas por fuera. Mismas coordenadas que ArenaRL: el centro del piso es (0, 0, 0) y el largo va por X.
 */
final class Estadio {

    private Estadio() {}

    /** Esta (x,z) dentro del campo (margen 0) o dentro del campo mas las paredes (margen 1)? */
    private static boolean dentro(int x, int z, int hl, int hw, int corte, int margen) {
        int ax = Math.abs(x), az = Math.abs(z);
        return ax <= hl + margen && az <= hw + margen && (hl + margen - ax) + (hw + margen - az) >= corte;
    }

    /** Nombres de los 8 estadios y del parque libre (tema 8). */
    static final String[] NOMBRES = {"Clasico", "Noche", "Nieve", "Desierto", "Nether", "Ciudad", "Oceano", "End", "Pasto"};

    /**
     * Materiales de un tema: pisoA1, pisoA2 (mitad azul), pisoB1, pisoB2 (mitad naranja), linea, cristal, viga, luz,
     * relleno, relleno2, grada, grada2, gradaTop, suelo. Los arcos y la base de las paredes siguen azul/naranja.
     */
    private static final String[][] TEMAS = {
        {"BLUE_TERRACOTTA", "CYAN_TERRACOTTA", "ORANGE_TERRACOTTA", "YELLOW_TERRACOTTA", "WHITE_CONCRETE", "GLASS", "WHITE_CONCRETE", "SEA_LANTERN", "GRAY_CONCRETE", "DEEPSLATE_BRICKS", "SMOOTH_STONE", "DEEPSLATE_BRICKS", "GRAY_CONCRETE", "STONE"},
        {"BLUE_CONCRETE", "BLACK_CONCRETE", "ORANGE_CONCRETE", "BLACK_CONCRETE", "LIGHT_BLUE_CONCRETE", "BLACK_STAINED_GLASS", "BLACK_CONCRETE", "SHROOMLIGHT", "BLACK_CONCRETE", "POLISHED_BLACKSTONE_BRICKS", "BLACKSTONE", "POLISHED_BLACKSTONE_BRICKS", "BLACK_CONCRETE", "DEEPSLATE"},
        {"LIGHT_BLUE_CONCRETE", "SNOW_BLOCK", "ORANGE_CONCRETE", "SNOW_BLOCK", "WHITE_CONCRETE", "LIGHT_BLUE_STAINED_GLASS", "PACKED_ICE", "SEA_LANTERN", "PACKED_ICE", "BLUE_ICE", "SNOW_BLOCK", "PACKED_ICE", "WHITE_CONCRETE", "PACKED_ICE"},
        {"CYAN_TERRACOTTA", "SMOOTH_SANDSTONE", "ORANGE_TERRACOTTA", "SMOOTH_RED_SANDSTONE", "WHITE_CONCRETE", "YELLOW_STAINED_GLASS", "CUT_SANDSTONE", "GLOWSTONE", "SANDSTONE", "CUT_RED_SANDSTONE", "SMOOTH_SANDSTONE", "RED_SANDSTONE", "TERRACOTTA", "SANDSTONE"},
        {"WARPED_PLANKS", "WARPED_WART_BLOCK", "CRIMSON_PLANKS", "NETHER_WART_BLOCK", "GOLD_BLOCK", "RED_STAINED_GLASS", "NETHER_BRICKS", "SHROOMLIGHT", "NETHERRACK", "RED_NETHER_BRICKS", "NETHER_BRICKS", "RED_NETHER_BRICKS", "BLACKSTONE", "NETHERRACK"},
        {"BLUE_CONCRETE", "LIGHT_GRAY_CONCRETE", "ORANGE_CONCRETE", "LIGHT_GRAY_CONCRETE", "WHITE_CONCRETE", "GRAY_STAINED_GLASS", "BLACK_CONCRETE", "OCHRE_FROGLIGHT", "LIGHT_GRAY_CONCRETE", "GRAY_CONCRETE", "STONE_BRICKS", "POLISHED_ANDESITE", "GRAY_CONCRETE", "STONE"},
        {"PRISMARINE", "DARK_PRISMARINE", "ORANGE_TERRACOTTA", "PRISMARINE_BRICKS", "WHITE_CONCRETE", "CYAN_STAINED_GLASS", "PRISMARINE_BRICKS", "SEA_LANTERN", "DARK_PRISMARINE", "PRISMARINE_BRICKS", "PRISMARINE", "DARK_PRISMARINE", "CYAN_CONCRETE", "PRISMARINE"},
        {"PURPLE_TERRACOTTA", "PURPLE_CONCRETE", "YELLOW_TERRACOTTA", "END_STONE", "WHITE_CONCRETE", "PURPLE_STAINED_GLASS", "PURPUR_BLOCK", "SEA_LANTERN", "OBSIDIAN", "END_STONE_BRICKS", "END_STONE", "PURPUR_BLOCK", "OBSIDIAN", "END_STONE"},
        {"GREEN_CONCRETE", "LIME_CONCRETE", "GREEN_CONCRETE", "LIME_CONCRETE", "WHITE_CONCRETE", "GLASS", "WHITE_CONCRETE", "SEA_LANTERN", "MOSS_BLOCK", "STONE_BRICKS", "SMOOTH_STONE", "STONE_BRICKS", "GRAY_CONCRETE", "DIRT"},
    };

    static void construir(Salida s, int largo, int ancho, int alto, int tema) {
        final String[] t = TEMAS[Math.floorMod(tema, TEMAS.length)];
        final int hl = largo / 2, hw = ancho / 2;
        final int corte = 0;   // 0 = cancha rectangular (sin esquinas cortadas en diagonal: los carros suben por las esquinas)
        final int arcoAncho = Math.max(7, ancho / 8);
        final int arcoAlto = Math.max(6, Math.min(16, alto / 2));
        final int arcoFondo = 7;
        final int techo = alto + 1;
        final int base = 3;
        final int filas = 6;
        final String azul = "BLUE_CONCRETE", naranja = "ORANGE_CONCRETE", blanco = "WHITE_CONCRETE";

        // 1. piso: tablero de dos tonos por mitad, lineas blancas y areas de color
        for (int x = -hl - 1; x <= hl + 1; x++)
            for (int z = -hw - 1; z <= hw + 1; z++) {
                if (!dentro(x, z, hl, hw, corte, 1)) continue;
                boolean claro = (Math.floorDiv(x + 1000, 8) + Math.floorDiv(z + 1000, 8)) % 2 == 0;
                String mat;
                if (x < 0) mat = claro ? t[0] : t[1];
                else mat = claro ? t[2] : t[3];
                if (x == 0) mat = t[4];
                s.bloque(x, 0, z, mat);
                s.bloque(x, -1, z, t[13]);
            }
        Planos.circulo(s, 0, 0, 14, 0, blanco);
        Planos.circulo(s, 0, 0, 2, 0, blanco);
        s.bloque(0, 0, 0, blanco);
        // area de cada arco
        for (int lado = -1; lado <= 1; lado += 2) {
            String color = lado > 0 ? naranja : azul;
            int xa = lado * (hl - 1), xb = lado * (hl - 24);
            Planos.caja(s, xa, 0, -arcoAncho - 6, xa, 0, arcoAncho + 6, blanco);
            Planos.caja(s, xb, 0, -arcoAncho - 6, xb, 0, arcoAncho + 6, blanco);
            Planos.caja(s, xa, 0, -arcoAncho - 6, xb, 0, -arcoAncho - 6, blanco);
            Planos.caja(s, xa, 0, arcoAncho + 6, xb, 0, arcoAncho + 6, blanco);
            Planos.caja(s, lado * (hl - 2), 0, -arcoAncho - 1, lado * (hl - 8), 0, arcoAncho + 1, color);
        }

        // 2. pads de turbo: 6 grandes (esquinas y medios) y 8 chicos por el campo
        int[][] grandes = {{hl - 6, hw - 18}, {hl - 6, -hw + 18}, {-hl + 6, hw - 18}, {-hl + 6, -hw + 18},
                {0, hw - 3}, {0, -hw + 3}};
        for (int[] p : grandes) pad(s, p[0], p[1], 2);
        int[][] chicos = {{hl / 2, 0}, {-hl / 2, 0}, {hl / 2, hw / 2}, {hl / 2, -hw / 2}, {-hl / 2, hw / 2},
                {-hl / 2, -hw / 2}, {hl - 30, 0}, {-hl + 30, 0}};
        for (int[] p : chicos) pad(s, p[0], p[1], 1);

        // 3. paredes (rectas por los lados, diagonales en las esquinas): base de color, vidrio arriba
        for (int x = -hl - 1; x <= hl + 1; x++)
            for (int z = -hw - 1; z <= hw + 1; z++) {
                if (!dentro(x, z, hl, hw, corte, 1) || dentro(x, z, hl, hw, corte, 0)) continue;
                boolean columna = (Math.abs(x) + Math.abs(z)) % 8 == 0;
                boolean fondoArco = Math.abs(x) == hl + 1;
                for (int y = 1; y <= alto; y++) {
                    if (fondoArco && Math.abs(z) <= arcoAncho && y <= arcoAlto) continue;   // boca del arco
                    String mat;
                    if (y <= base) mat = x < -hl / 3 ? azul : x > hl / 3 ? naranja : blanco;
                    else if (y == alto || columna) mat = blanco;
                    else if (y == base + 1) mat = x < 0 ? "LIGHT_BLUE_STAINED_GLASS" : "ORANGE_STAINED_GLASS";
                    else mat = t[5];
                    s.bloque(x, y, z, mat);
                }
            }

        // 4. techo de vidrio con vigas y luces
        for (int x = -hl - 1; x <= hl + 1; x++)
            for (int z = -hw - 1; z <= hw + 1; z++) {
                if (!dentro(x, z, hl, hw, corte, 1)) continue;
                boolean viga = Math.abs(x) % 20 == 0 || !dentro(x, z, hl, hw, corte, 0);
                s.bloque(x, techo, z, viga ? t[6] : t[5]);
            }
        for (int x = -hl + 10; x <= hl - 10; x += 20)
            for (int z = -hw + 10; z <= hw - 10; z += 20) s.bloque(x, techo, z, t[7]);

        // 5. arcos metidos en la pared, con red de vidrio
        for (int lado = -1; lado <= 1; lado += 2) {
            String color = lado > 0 ? naranja : azul;
            String vidrio = lado > 0 ? "ORANGE_STAINED_GLASS" : "BLUE_STAINED_GLASS";
            int x0 = lado * (hl + 1), x1 = lado * (hl + arcoFondo);
            Planos.caja(s, x0, 0, -arcoAncho, x1, 0, arcoAncho, color);
            Planos.caja(s, x0, 1, -arcoAncho, x1, arcoAlto, arcoAncho, Planos.AIRE);
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
                for (int y = 1; y <= arcoAlto; y++) {
                    s.bloque(x, y, -arcoAncho - 1, vidrio);
                    s.bloque(x, y, arcoAncho + 1, vidrio);
                }
                for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++) s.bloque(x, arcoAlto + 1, z, vidrio);
            }
            int fondoX = lado * (hl + arcoFondo + 1);
            for (int y = 1; y <= arcoAlto + 1; y++)
                for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++)
                    s.bloque(fondoX, y, z, (y + z) % 2 == 0 ? color : blanco);
            // marco luminoso de la boca
            for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++) s.bloque(x0, arcoAlto + 1, z, t[7]);
            for (int y = 1; y <= arcoAlto + 1; y++) {
                s.bloque(x0, y, -arcoAncho - 1, t[7]);
                s.bloque(x0, y, arcoAncho + 1, t[7]);
            }
        }

        // 6. relleno oscuro detras de las esquinas cortadas y gradas por fuera del rectangulo
        int pieX = hl + 2, pieZ = hw + 2, bordeX = pieX + filas, bordeZ = pieZ + filas;
        for (int x = -pieX; x <= pieX; x++)
            for (int z = -pieZ; z <= pieZ; z++) {
                if (dentro(x, z, hl, hw, corte, 1)) continue;
                if (Math.abs(x) <= hl + arcoFondo + 1 && Math.abs(z) <= arcoAncho + 1) continue;   // dentro del arco
                for (int y = 0; y <= alto; y++) s.bloque(x, y, z, y > base ? t[8] : t[9]);
            }
        for (int x = -bordeX; x <= bordeX; x++)
            for (int z = -bordeZ; z <= bordeZ; z++) {
                int fueraX = Math.abs(x) - pieX, fueraZ = Math.abs(z) - pieZ;
                int fuera = Math.max(fueraX, fueraZ);
                if (fuera <= 0 || fuera > filas) continue;
                if (Math.abs(x) <= hl + arcoFondo + 1 && Math.abs(z) <= arcoAncho + 2) continue; // paso a los arcos
                int altura = base + fuera * 2;
                boolean ladoA = (fueraZ > fueraX) ? z < 0 : x < 0;
                for (int y = 0; y < altura; y++) {
                    String mat = fuera == filas && (Math.abs(x) + Math.abs(z)) % 5 == 0 ? t[11] : t[10];
                    s.bloque(x, y, z, mat);
                }
                s.bloque(x, altura, z, fuera % 2 == 1 ? (ladoA ? "BLUE_WOOL" : "ORANGE_WOOL") : t[12]);
            }
        Planos.marco(s, -bordeX, -bordeZ, bordeX, bordeZ, base + filas * 2 + 1, blanco);
        for (int x = -bordeX; x <= bordeX; x += 9) {
            s.bloque(x, base + filas * 2 + 2, -bordeZ, t[7]);
            s.bloque(x, base + filas * 2 + 2, bordeZ, t[7]);
        }
        for (int z = -bordeZ; z <= bordeZ; z += 9) {
            s.bloque(-bordeX, base + filas * 2 + 2, z, t[7]);
            s.bloque(bordeX, base + filas * 2 + 2, z, t[7]);
        }
    }

    /** Pad de turbo: centro de oro y aro amarillo; radio 2 = grande, 1 = chico. */
    private static void pad(Salida s, int cx, int cz, int radio) {
        for (int dx = -radio; dx <= radio; dx++)
            for (int dz = -radio; dz <= radio; dz++)
                if (Math.abs(dx) + Math.abs(dz) <= radio) s.bloque(cx + dx, 0, cz + dz, "YELLOW_CONCRETE");
        s.bloque(cx, 0, cz, "GOLD_BLOCK");
    }
}
