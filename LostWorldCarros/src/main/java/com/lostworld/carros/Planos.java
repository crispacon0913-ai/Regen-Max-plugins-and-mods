package com.lostworld.carros;

/**
 * Planos de las construcciones (cancha de futbol y arena de Rocket League).
 * No usa nada de Bukkit: son solo coordenadas y nombres de bloque, para poder dibujarlas
 * y revisarlas fuera del servidor antes de construirlas de verdad.
 *
 * Ejes: X = largo (de arco a arco), Z = ancho, Y = alto. El 0,0,0 es el centro de la cancha,
 * a la altura del piso donde se juega (el bloque de pasto es y=0, el balon va en y=1).
 */
public final class Planos {

    /** Recibe cada bloque del plano. */
    public interface Salida {
        void bloque(int x, int y, int z, String material);
    }

    public static final String AIRE = "AIR";

    private Planos() {}

    // ================================================================= ayudas

    public static void caja(Salida s, int x0, int y0, int z0, int x1, int y1, int z1, String mat) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                    s.bloque(x, y, z, mat);
    }

    /** Borde de un rectangulo (sin relleno) a una altura. */
    public static void marco(Salida s, int x0, int z0, int x1, int z1, int y, String mat) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
            s.bloque(x, y, z0, mat);
            s.bloque(x, y, z1, mat);
        }
        for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
            s.bloque(x0, y, z, mat);
            s.bloque(x1, y, z, mat);
        }
    }

    /** Circulo solo de borde. */
    public static void circulo(Salida s, int cx, int cz, double r, int y, String mat) {
        int n = (int) Math.ceil(r);
        for (int x = cx - n - 1; x <= cx + n + 1; x++)
            for (int z = cz - n - 1; z <= cz + n + 1; z++) {
                double d = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
                if (Math.abs(d - r) <= 0.5) s.bloque(x, y, z, mat);
            }
    }

    /** Arco de circulo entre dos angulos (grados, 0 = +X, sentido hacia +Z). */
    private static void arco(Salida s, int cx, int cz, double r, int y, double a0, double a1, String mat) {
        for (double ang = a0; ang <= a1; ang += 1.5) {
            double rad = Math.toRadians(ang);
            s.bloque((int) Math.round(cx + Math.cos(rad) * r), y, (int) Math.round(cz + Math.sin(rad) * r), mat);
        }
    }

    // ========================================================== cancha futbol

    /**
     * Estadio de futbol: cancha con rayas de corte, lineas reglamentarias, arcos con red,
     * gradas escalonadas en los cuatro lados y torres de luz en las esquinas.
     *
     * @param largo  largo de la cancha jugable (X), p.ej. 60
     * @param ancho  ancho de la cancha jugable (Z), p.ej. 40
     * @param filas  filas de gradas
     * @param colorA color de los asientos de un lado
     * @param colorB color de los asientos del otro
     */
    public static void cancha(Salida s, int largo, int ancho, int filas, String colorA, String colorB) {
        int hl = largo / 2, hw = ancho / 2;
        int margen = 3;                       // borde de pasto fuera de la raya
        int pie = hl + margen;                // donde empiezan las gradas (en X)
        int pieZ = hw + margen;
        int fondo = filas;                    // las gradas suben 1 y se corren 1 (bien empinadas)
        int bordeX = pie + fondo, bordeZ = pieZ + fondo;
        int techoY = filas + 5;

        // 1. base: plataforma para que no quede flotando ni con huecos
        caja(s, -bordeX - 2, -2, -bordeZ - 2, bordeX + 2, -1, bordeZ + 2, "STONE");

        // 2. despejar el aire encima de la cancha (arboles, cerros)
        caja(s, -pie - 1, 1, -pieZ - 1, pie + 1, 12, pieZ + 1, AIRE);

        // 3. pasto con rayas de corte
        for (int x = -pie; x <= pie; x++)
            for (int z = -pieZ; z <= pieZ; z++) {
                boolean raya = Math.floorDiv(x + 1000, 5) % 2 == 0;
                s.bloque(x, 0, z, raya ? "GRASS_BLOCK" : "MOSS_BLOCK");
            }

        // 4. lineas blancas
        String linea = "WHITE_CONCRETE";
        marco(s, -hl, -hw, hl, hw, 0, linea);                       // raya lateral y de fondo
        for (int z = -hw; z <= hw; z++) s.bloque(0, 0, z, linea);   // mitad
        circulo(s, 0, 0, 7, 0, linea);                              // circulo central
        s.bloque(0, 0, 0, linea);
        for (int lado = -1; lado <= 1; lado += 2) {
            int gl = lado * hl;                                     // linea de gol
            int area = gl - lado * 10;                              // area grande
            int chica = gl - lado * 4;                              // area chica
            for (int z = -12; z <= 12; z++) s.bloque(area, 0, z, linea);
            for (int x = Math.min(gl, area); x <= Math.max(gl, area); x++) {
                s.bloque(x, 0, -12, linea);
                s.bloque(x, 0, 12, linea);
            }
            for (int z = -6; z <= 6; z++) s.bloque(chica, 0, z, linea);
            for (int x = Math.min(gl, chica); x <= Math.max(gl, chica); x++) {
                s.bloque(x, 0, -6, linea);
                s.bloque(x, 0, 6, linea);
            }
            s.bloque(gl - lado * 7, 0, 0, linea);                   // punto penal
            arco(s, gl, -hw, 2, 0, lado > 0 ? 90 : 0, lado > 0 ? 180 : 90, linea);
            arco(s, gl, hw, 2, 0, lado > 0 ? 180 : 270, lado > 0 ? 270 : 360, linea);
        }

        // 5. arcos (10 de ancho, 4 de alto) con red
        for (int lado = -1; lado <= 1; lado += 2) {
            int gl = lado * hl;
            int fondoArco = gl + lado * 3;
            for (int z = -5; z <= 5; z++) {
                s.bloque(gl, 4, z, "WHITE_CONCRETE");               // travesano
                for (int y = 1; y <= 4; y++) s.bloque(fondoArco, y, z, "WHITE_STAINED_GLASS_PANE");
            }
            for (int y = 1; y <= 4; y++) {                          // palos
                s.bloque(gl, y, -5, "WHITE_CONCRETE");
                s.bloque(gl, y, 5, "WHITE_CONCRETE");
                for (int x = Math.min(gl, fondoArco); x <= Math.max(gl, fondoArco); x++) {
                    s.bloque(x, y, -5, "WHITE_STAINED_GLASS_PANE");
                    s.bloque(x, y, 5, "WHITE_STAINED_GLASS_PANE");
                }
            }
            for (int x = Math.min(gl, fondoArco); x <= Math.max(gl, fondoArco); x++)
                for (int z = -5; z <= 5; z++) s.bloque(x, 5, z, "WHITE_STAINED_GLASS_PANE");
        }

        // 6. gradas empinadas (suben 1 por cada bloque hacia afuera) con rayas de asientos
        for (int x = -bordeX; x <= bordeX; x++)
            for (int z = -bordeZ; z <= bordeZ; z++) {
                int fueraX = Math.abs(x) - pie;
                int fueraZ = Math.abs(z) - pieZ;
                int fuera = Math.max(fueraX, fueraZ);               // distancia hacia afuera del pasto
                if (fuera <= 0 || fuera > fondo) continue;
                int alto = fuera;                                   // una grada por bloque
                // fachada: columnas claras cada 6 bloques sobre piedra lisa
                for (int y = 0; y < alto; y++) {
                    boolean columna = (fuera == fondo) && ((Math.abs(x) + Math.abs(z)) % 6 == 0);
                    s.bloque(x, y, z, columna ? "WHITE_CONCRETE" : "SMOOTH_STONE");
                }
                boolean rayaAsiento = fuera % 2 == 1;               // franjas de color en las gradas
                s.bloque(x, alto, z, rayaAsiento ? colorA : colorB);
            }
        // muro bajo entre el pasto y la primera grada, y baranda arriba
        marco(s, -pie, -pieZ, pie, pieZ, 1, "WHITE_CONCRETE");
        marco(s, -bordeX, -bordeZ, bordeX, bordeZ, fondo + 1, "WHITE_CONCRETE");
        marco(s, -bordeX, -bordeZ, bordeX, bordeZ, fondo + 2, "WHITE_CONCRETE");

        // 7. techo volado sobre las gradas, con soportes
        for (int x = -bordeX - 1; x <= bordeX + 1; x++)
            for (int z = -bordeZ - 1; z <= bordeZ + 1; z++) {
                int fueraX = Math.abs(x) - pie;
                int fueraZ = Math.abs(z) - pieZ;
                int fuera = Math.max(fueraX, fueraZ);
                if (fuera < fondo / 2 || fuera > fondo + 1) continue;
                s.bloque(x, techoY, z, "DEEPSLATE_BRICKS");
                if (fuera == fondo + 1 && (Math.abs(x) + Math.abs(z)) % 8 == 0)
                    caja(s, x, fondo + 3, z, x, techoY - 1, z, "DEEPSLATE_BRICKS");
                if (fuera == fondo / 2 + 1 && (Math.abs(x) + Math.abs(z)) % 10 == 0)
                    s.bloque(x, techoY - 1, z, "SEA_LANTERN");
            }

        // 8. torres de luz en las cuatro esquinas
        int altoTorre = techoY + 6;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) {
                int tx = sx * (bordeX + 2), tz = sz * (bordeZ + 2);
                caja(s, tx, -1, tz, tx + sx, altoTorre, tz + sz, "DEEPSLATE_BRICKS");
                caja(s, tx - sx, altoTorre + 1, tz - sz, tx + sx * 2, altoTorre + 3, tz + sz * 2, "DEEPSLATE_BRICKS");
                for (int y = altoTorre + 1; y <= altoTorre + 3; y++)
                    for (int dx = -1; dx <= 2; dx++)
                        for (int dz = -1; dz <= 2; dz++) {
                            int lx = tx + sx * dx, lz = tz + sz * dz;
                            boolean haciaCancha = Math.abs(lx) < Math.abs(tx) || Math.abs(lz) < Math.abs(tz);
                            if (haciaCancha) s.bloque(lx, y, lz, "SEA_LANTERN");
                        }
            }
    }

    // ==================================================== arena rocket league

    /**
     * Arena de Rocket League: cancha cerrada con paredes rectas (para poder subirse con el carro),
     * techo de vidrio, dos arcos metidos en la pared, pads de turbo marcados y gradas por fuera.
     *
     * @param largo largo del campo (X), p.ej. 80
     * @param ancho ancho del campo (Z), p.ej. 56
     * @param alto  alto de las paredes, p.ej. 14
     * @param filas filas de gradas por fuera
     */
    public static void arena(Salida s, int largo, int ancho, int alto, int filas) {
        int hl = largo / 2, hw = ancho / 2;
        int arcoAncho = Math.max(7, ancho / 8);       // medio ancho de la boca del arco
        int arcoAlto = Math.max(6, Math.min(16, alto / 2));   // en canchas muy altas el arco no crece sin fin
        int arcoFondo = 7;
        int techo = alto + 1;
        int base = 3;                                 // parte solida de abajo de la pared
        int pieX = hl + 2, pieZ = hw + 2;             // donde empiezan las gradas
        int bordeX = pieX + filas, bordeZ = pieZ + filas;
        String azul = "BLUE_CONCRETE", naranja = "ORANGE_CONCRETE";

        // 1. base y despeje
        caja(s, -bordeX - 2, -2, -bordeZ - 2, bordeX + 2, -1, bordeZ + 2, "STONE");
        caja(s, -hl - arcoFondo - 2, -2, -hw - 2, hl + arcoFondo + 2, -1, hw + 2, "STONE");
        caja(s, -hl - arcoFondo - 2, 1, -hw - 2, hl + arcoFondo + 2, techo + 2, hw + 2, AIRE);

        // 2. piso: rayas, lineas y areas de cada equipo
        for (int x = -hl; x <= hl; x++)
            for (int z = -hw; z <= hw; z++) {
                boolean raya = Math.floorDiv(x + 1000, 6) % 2 == 0;
                s.bloque(x, 0, z, raya ? "GRASS_BLOCK" : "MOSS_BLOCK");
            }
        String linea = "WHITE_CONCRETE";
        for (int x = -hl + 1; x <= -hl + 7; x++)
            for (int z = -arcoAncho - 3; z <= arcoAncho + 3; z++) s.bloque(x, 0, z, azul);
        for (int x = hl - 7; x <= hl - 1; x++)
            for (int z = -arcoAncho - 3; z <= arcoAncho + 3; z++) s.bloque(x, 0, z, naranja);
        for (int z = -hw; z <= hw; z++) s.bloque(0, 0, z, linea);
        circulo(s, 0, 0, 8, 0, linea);
        s.bloque(0, 0, 0, linea);
        marco(s, -hl, -hw, hl, hw, 0, linea);

        // 3. paredes rectas (para subirse con el carro): base de color, vidrio arriba,
        //    columnas al ras para que la cara interior quede lisa
        for (int y = 1; y <= alto; y++)
            for (int x = -hl - 1; x <= hl + 1; x++)
                for (int z = -hw - 1; z <= hw + 1; z++) {
                    boolean esPared = Math.abs(x) == hl + 1 || Math.abs(z) == hw + 1;
                    if (!esPared) continue;
                    boolean fondoArco = Math.abs(x) == hl + 1;
                    if (fondoArco && Math.abs(z) <= arcoAncho && y <= arcoAlto) continue;  // boca del arco
                    boolean columna = (Math.abs(x) + Math.abs(z)) % 8 == 0;
                    String mat;
                    if (y <= base) mat = x < -hl / 3 ? azul : x > hl / 3 ? naranja : "WHITE_CONCRETE";
                    else if (y == alto || columna) mat = "WHITE_CONCRETE";
                    else mat = "GLASS";
                    s.bloque(x, y, z, mat);
                }

        // 4. techo de vidrio con vigas blancas
        for (int x = -hl - 1; x <= hl + 1; x++)
            for (int z = -hw - 1; z <= hw + 1; z++) {
                boolean viga = Math.abs(x) % 16 == 0 || Math.abs(x) >= hl || Math.abs(z) >= hw;
                s.bloque(x, techo, z, viga ? "WHITE_CONCRETE" : "GLASS");
            }
        for (int x = -hl + 8; x <= hl - 8; x += 16)
            for (int z = -hw + 6; z <= hw - 6; z += 12) s.bloque(x, techo, z, "SEA_LANTERN");

        // 5. arcos metidos en la pared
        for (int lado = -1; lado <= 1; lado += 2) {
            String color = lado > 0 ? naranja : azul;
            int x0 = lado * (hl + 1), x1 = lado * (hl + arcoFondo);
            caja(s, x0, 0, -arcoAncho, x1, 0, arcoAncho, color);
            caja(s, x0, 1, -arcoAncho, x1, arcoAlto, arcoAncho, AIRE);
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
                for (int y = 1; y <= arcoAlto; y++) {
                    s.bloque(x, y, -arcoAncho - 1, color);
                    s.bloque(x, y, arcoAncho + 1, color);
                }
                for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++) s.bloque(x, arcoAlto + 1, z, color);
            }
            int fondoX = lado * (hl + arcoFondo + 1);
            for (int y = 1; y <= arcoAlto + 1; y++)
                for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++) s.bloque(fondoX, y, z, color);
            // marco luminoso de la boca
            for (int z = -arcoAncho - 1; z <= arcoAncho + 1; z++) s.bloque(x0, arcoAlto + 1, z, "SEA_LANTERN");
            for (int y = 1; y <= arcoAlto + 1; y++) {
                s.bloque(x0, y, -arcoAncho - 1, "SEA_LANTERN");
                s.bloque(x0, y, arcoAncho + 1, "SEA_LANTERN");
            }
        }

        // 6. pads de turbo (por ahora decorativos)
        int[][] pads = {{hl - 12, 0}, {-hl + 12, 0}, {0, hw - 9}, {0, -hw + 9},
                {hl - 12, hw - 11}, {hl - 12, -hw + 11}, {-hl + 12, hw - 11}, {-hl + 12, -hw + 11}};
        for (int[] p : pads) {
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (Math.abs(dx) + Math.abs(dz) <= 1) s.bloque(p[0] + dx, 0, p[1] + dz, "YELLOW_CONCRETE");
            s.bloque(p[0], 0, p[1], "GOLD_BLOCK");
        }

        // 7. gradas por fuera: empiezan arriba de la parte solida, asi ven por el vidrio
        for (int x = -bordeX; x <= bordeX; x++)
            for (int z = -bordeZ; z <= bordeZ; z++) {
                int fueraX = Math.abs(x) - pieX;
                int fueraZ = Math.abs(z) - pieZ;
                int fuera = Math.max(fueraX, fueraZ);
                if (fuera <= 0 || fuera > filas) continue;
                if (Math.abs(x) <= hl + arcoFondo + 1 && Math.abs(z) <= arcoAncho + 2) continue; // paso a los arcos
                int alturaGrada = base + fuera;
                boolean ladoA = (fueraZ > fueraX) ? z < 0 : x < 0;
                for (int y = 0; y < alturaGrada; y++) {
                    String mat = "WHITE_CONCRETE";
                    if (fuera == filas) {
                        boolean columna = (Math.abs(x) + Math.abs(z)) % 5 == 0;
                        if (columna) mat = "DEEPSLATE_BRICKS";
                        else if (y >= alturaGrada - 2) mat = ladoA ? azul : naranja;
                        else if (y == 1 || y == 2) mat = "GLASS";
                    } else mat = "SMOOTH_STONE";
                    s.bloque(x, y, z, mat);
                }
                s.bloque(x, alturaGrada, z, fuera % 2 == 1 ? (ladoA ? "BLUE_WOOL" : "ORANGE_WOOL") : "GRAY_CONCRETE");
            }
        marco(s, -bordeX, -bordeZ, bordeX, bordeZ, base + filas + 1, "WHITE_CONCRETE");
        marco(s, -bordeX, -bordeZ, bordeX, bordeZ, base + filas + 2, "WHITE_CONCRETE");
        // luces en el borde de afuera
        for (int x = -bordeX; x <= bordeX; x += 9) {
            s.bloque(x, base + filas + 3, -bordeZ, "SEA_LANTERN");
            s.bloque(x, base + filas + 3, bordeZ, "SEA_LANTERN");
        }
        for (int z = -bordeZ; z <= bordeZ; z += 9) {
            s.bloque(-bordeX, base + filas + 3, z, "SEA_LANTERN");
            s.bloque(bordeX, base + filas + 3, z, "SEA_LANTERN");
        }
    }

    /** Material de la pared de la arena segun la altura: base de color y vidrio arriba. */
    private static String pared(int x, int y, int alto, String azul, String naranja, int hl) {
        if (y <= 3) {
            if (x < -hl / 3) return azul;
            if (x > hl / 3) return naranja;
            return "WHITE_CONCRETE";
        }
        if (y == alto) return "WHITE_CONCRETE";
        return "GLASS";
    }

    // ================================================================== lobby

    /** Un punto marcado del lobby (spawn o sitio de NPC). */
    public record Punto(String nombre, int x, int y, int z) {}

    /** Modos del lobby: nombre, color claro, color oscuro, alfombra. */
    private static final String[][] MODOS = {
            {"PvP",           "RED_CONCRETE",    "NETHER_BRICKS",      "RED_CARPET"},
            {"WW2",           "GREEN_CONCRETE",  "POLISHED_BLACKSTONE","GREEN_CARPET"},
            {"Futbol",        "WHITE_CONCRETE",  "LIME_CONCRETE",      "LIME_CARPET"},
            {"Rocket League", "BLUE_CONCRETE",   "ORANGE_CONCRETE",    "LIGHT_BLUE_CARPET"},
    };
    /** Direcciones de los cuatro puestos: +X, -X, +Z, -Z. */
    private static final int[][] LADOS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** true si (x,z) esta dentro de la isla octogonal de radio r. */
    private static boolean isla(int x, int z, double r) {
        return Math.abs(x) <= r && Math.abs(z) <= r && Math.abs(x) + Math.abs(z) <= r * 1.42;
    }

    /** Ruido fijo (siempre da lo mismo) para variar materiales sin que quede plano. */
    private static int ruido(int x, int z, int sal) {
        int h = x * 374761393 + z * 668265263 + sal * 362437;
        h = (h ^ (h >> 13)) * 1274126177;
        return Math.abs(h ^ (h >> 16));
    }

    /**
     * Lobby central de la red: isla flotante octogonal con plaza, obelisco, cuatro puestos
     * con pedestal de NPC (uno por modalidad), caminos, faroles, arboles y muro de borde.
     *
     * @param radio radio de la isla (45 = 90x90 bloques)
     * @param hondo cuanto baja la roca por debajo
     */
    public static void lobby(Salida s, int radio, int hondo) {
        int dist = Math.max(22, radio - 12);      // distancia del centro a cada puesto
        double rPlaza = Math.max(12, radio * 0.30);

        // ---- despejar el aire de arriba
        for (int x = -radio - 2; x <= radio + 2; x++)
            for (int z = -radio - 2; z <= radio + 2; z++)
                if (isla(x, z, radio + 1))
                    for (int y = 1; y <= 18; y++) s.bloque(x, y, z, AIRE);

        // ---- piso y roca
        for (int x = -radio - 1; x <= radio + 1; x++)
            for (int z = -radio - 1; z <= radio + 1; z++) {
                if (!isla(x, z, radio)) continue;
                double r = Math.sqrt(x * (double) x + z * (double) z);
                boolean camino = esCamino(x, z, rPlaza, dist);
                String suelo;
                if (r <= rPlaza) {
                    if (r >= rPlaza - 1.2) suelo = "SMOOTH_QUARTZ";
                    else suelo = ((x + z) & 1) == 0 ? "POLISHED_ANDESITE" : "POLISHED_DIORITE";
                } else if (camino) {
                    suelo = "STONE_BRICKS";
                } else {
                    int n = ruido(x, z, 1) % 100;
                    suelo = n < 8 ? "MOSS_BLOCK" : n < 12 ? "PODZOL" : "GRASS_BLOCK";
                }
                s.bloque(x, 0, z, suelo);
                s.bloque(x, -1, z, r <= rPlaza || camino ? "STONE" : "DIRT");
                s.bloque(x, -2, z, "STONE");
            }

        // raya de color en el centro de cada camino
        for (int m = 0; m < 4; m++) {
            int dx = LADOS[m][0], dz = LADOS[m][1];
            for (int u = (int) rPlaza - 1; u <= dist - 6; u++)
                s.bloque(dx * u, 0, dz * u, MODOS[m][1]);
        }

        // ---- roca de abajo (cono hueco)
        for (int d = 3; d <= hondo; d++) {
            double r0 = radio - (d - 2) * 1.35, r1 = radio - (d - 1) * 1.35;
            if (r0 <= 1) break;
            for (int x = -radio; x <= radio; x++)
                for (int z = -radio; z <= radio; z++) {
                    if (!isla(x, z, r0)) continue;
                    if (isla(x, z, r1) && d < hondo) continue;
                    int n = ruido(x, z, d) % 100;
                    s.bloque(x, -d, z, d < 6 ? (n < 25 ? "COBBLESTONE" : "STONE")
                            : n < 30 ? "DEEPSLATE" : n < 35 ? "ANDESITE" : "STONE");
                }
        }
        // estalactitas de piedra para que no quede plano por debajo
        for (int i = 0; i < 10; i++) {
            int ang = i * 36;
            double rr = radio * (0.25 + (i % 3) * 0.12);
            int x = (int) Math.round(Math.cos(Math.toRadians(ang)) * rr);
            int z = (int) Math.round(Math.sin(Math.toRadians(ang)) * rr);
            double rr2 = Math.sqrt(x * (double) x + z * (double) z);
            int base = Math.min(hondo, (int) (2 + (radio - rr2) / 1.35));
            int largo = 4 + ruido(x, z, 7) % 7;
            for (int d = 0; d < largo; d++)
                caja(s, x - (d < largo / 2 ? 1 : 0), -base - d, z - (d < largo / 2 ? 1 : 0),
                        x + (d < largo / 2 ? 1 : 0), -base - d, z + (d < largo / 2 ? 1 : 0), "DEEPSLATE");
        }

        // ---- plaza central: tarima redonda y obelisco
        int rDais = 7;
        for (int x = -rDais - 1; x <= rDais + 1; x++)
            for (int z = -rDais - 1; z <= rDais + 1; z++) {
                double r = Math.sqrt(x * (double) x + z * (double) z);
                if (r > rDais + 0.5) continue;
                s.bloque(x, 1, z, r > rDais - 0.6 ? "SMOOTH_QUARTZ"
                        : ((x + z) & 1) == 0 ? "QUARTZ_BLOCK" : "SMOOTH_QUARTZ");
            }
        circulo(s, 0, 0, rDais - 2, 1, "CHISELED_QUARTZ_BLOCK");
        // obelisco
        caja(s, -1, 2, -1, 1, 11, 1, "SMOOTH_QUARTZ");
        caja(s, -1, 2, -1, 1, 2, 1, "CHISELED_QUARTZ_BLOCK");
        for (int y = 4; y <= 10; y += 3) {
            s.bloque(2, y, 0, "SEA_LANTERN");
            s.bloque(-2, y, 0, "SEA_LANTERN");
            s.bloque(0, y, 2, "SEA_LANTERN");
            s.bloque(0, y, -2, "SEA_LANTERN");
        }
        caja(s, -1, 12, -1, 1, 12, 1, "SEA_LANTERN");
        caja(s, 0, 13, 0, 0, 14, 0, "GOLD_BLOCK");
        // agua en las cuatro esquinas de la plaza (entre camino y camino)
        for (int x = -(int) rPlaza; x <= rPlaza; x++)
            for (int z = -(int) rPlaza; z <= rPlaza; z++) {
                double r = Math.sqrt(x * (double) x + z * (double) z);
                if (r < rDais + 2 || r > rPlaza - 2) continue;
                if (Math.abs(x) <= 3 || Math.abs(z) <= 3) continue;
                s.bloque(x, 0, z, "WATER");
            }

        // ---- puestos de cada modalidad
        for (int m = 0; m < 4; m++) puesto(s, LADOS[m][0], LADOS[m][1], dist, MODOS[m]);

        // ---- jardines de las esquinas: estanque y pergola
        for (int q = 0; q < 4; q++) {
            double ang = 45 + q * 90, rr = (rPlaza + dist) / 2.0;
            int gx = (int) Math.round(Math.cos(Math.toRadians(ang)) * rr);
            int gz = (int) Math.round(Math.sin(Math.toRadians(ang)) * rr);
            for (int dx = -5; dx <= 5; dx++)
                for (int dz = -5; dz <= 5; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > 5.2) continue;
                    s.bloque(gx + dx, 0, gz + dz, d > 4.2 ? "STONE_BRICKS" : d > 3.2 ? "SMOOTH_QUARTZ" : "WATER");
                }
            for (int lado = 0; lado < 4; lado++) {
                int px2 = gx + (lado < 2 ? 5 : -5), pz2 = gz + (lado % 2 == 0 ? 5 : -5);
                caja(s, px2, 1, pz2, px2, 4, pz2, "OAK_LOG");
                s.bloque(px2, 5, pz2, "SEA_LANTERN");
            }
            for (int dx = -5; dx <= 5; dx++)
                for (int dz = -5; dz <= 5; dz++)
                    if (Math.abs(dx) == 5 || Math.abs(dz) == 5) s.bloque(gx + dx, 5, gz + dz, "OAK_LEAVES");
        }

        // ---- faroles a lo largo de los caminos
        for (int m = 0; m < 4; m++) {
            int dx = LADOS[m][0], dz = LADOS[m][1];
            for (int u = (int) rPlaza + 3; u <= dist - 8; u += 7)
                for (int lado = -1; lado <= 1; lado += 2) {
                    int x = dx * u + dz * lado * 5, z = dz * u - dx * lado * 5;
                    caja(s, x, 1, z, x, 3, z, "POLISHED_BLACKSTONE");
                    s.bloque(x, 4, z, "SEA_LANTERN");
                    s.bloque(x, 5, z, "POLISHED_BLACKSTONE");
                }
        }

        // ---- postes de color en el anillo, frente a cada puesto
        for (int m = 0; m < 4; m++) {
            int dx = LADOS[m][0], dz = LADOS[m][1];
            for (int lado = -1; lado <= 1; lado += 2) {
                int x = dx * (dist - 8) + dz * lado * 6, z = dz * (dist - 8) - dx * lado * 6;
                caja(s, x, 1, z, x, 5, z, "DEEPSLATE_BRICKS");
                caja(s, x, 6, z, x, 8, z, MODOS[m][1]);
                s.bloque(x, 9, z, "SEA_LANTERN");
            }
        }

        // ---- arboles en las zonas verdes
        for (int i = 0; i < 26; i++) {
            double ang = i * 137.5, rr = radio * (0.45 + (i % 5) * 0.1);
            int x = (int) Math.round(Math.cos(Math.toRadians(ang)) * rr);
            int z = (int) Math.round(Math.sin(Math.toRadians(ang)) * rr);
            if (!isla(x, z, radio - 4)) continue;
            if (esCamino(x, z, rPlaza, dist) || Math.sqrt(x * (double) x + z * (double) z) < rPlaza + 4) continue;
            if (cercaDePuesto(x, z, dist)) continue;
            arbol(s, x, z, 4 + ruido(x, z, 3) % 3);
        }

        // ---- muro del borde con faroles
        for (int x = -radio - 1; x <= radio + 1; x++)
            for (int z = -radio - 1; z <= radio + 1; z++) {
                if (!isla(x, z, radio) || isla(x, z, radio - 1)) continue;
                boolean poste = (Math.abs(x) + Math.abs(z)) % 9 == 0;
                if (poste) {
                    caja(s, x, 1, z, x, 3, z, "POLISHED_BLACKSTONE");
                    s.bloque(x, 4, z, "SEA_LANTERN");
                } else {
                    s.bloque(x, 1, z, "STONE_BRICK_WALL");
                }
            }
    }

    private static boolean esCamino(int x, int z, double rPlaza, int dist) {
        double r = Math.sqrt(x * (double) x + z * (double) z);
        if (r <= rPlaza) return false;
        if ((Math.abs(z) <= 3 && Math.abs(x) <= dist + 7) || (Math.abs(x) <= 3 && Math.abs(z) <= dist + 7)) return true;
        if (Math.abs(r - dist) <= 2.5) return true;                      // anillo que une los puestos
        return Math.abs(Math.abs(x) - Math.abs(z)) <= 2 && r <= dist + 2; // diagonales a los jardines
    }

    private static boolean cercaDePuesto(int x, int z, int dist) {
        for (int[] l : LADOS) {
            int u = l[0] * x + l[1] * z, v = l[1] * x - l[0] * z;
            if (u >= dist - 10 && u <= dist + 10 && Math.abs(v) <= 11) return true;
        }
        return false;
    }

    private static void arbol(Salida s, int x, int z, int alto) {
        for (int y = 1; y <= alto; y++) s.bloque(x, y, z, "OAK_LOG");
        double r = 2.6;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = -1; dy <= 2; dy++) {
                    double d = Math.sqrt(dx * dx + dz * dz + dy * dy * 1.6);
                    if (d > r || (dx == 0 && dz == 0 && dy <= 0)) continue;
                    s.bloque(x + dx, alto + dy, z + dz, "OAK_LEAVES");
                }
    }

    /** Un puesto (quiosco) con su pedestal de NPC, mirando hacia la plaza. */
    private static void puesto(Salida s, int dx, int dz, int dist, String[] modo) {
        String color = modo[1], oscuro = modo[2], alfombra = modo[3];
        for (int u = dist - 6; u <= dist + 6; u++)
            for (int v = -7; v <= 7; v++) {
                boolean borde = u == dist - 6 || u == dist + 6 || Math.abs(v) == 7;
                pon(s, dx, dz, u, 0, v, borde ? "POLISHED_BLACKSTONE" : (u + v & 1) == 0 ? "STONE_BRICKS" : "POLISHED_ANDESITE");
            }
        // pared del fondo
        for (int v = -7; v <= 7; v++)
            for (int y = 1; y <= 6; y++) {
                String mat = (Math.abs(v) <= 4 && y >= 2 && y <= 5) ? oscuro : color;
                if (Math.abs(v) == 7) mat = "DEEPSLATE_BRICKS";
                pon(s, dx, dz, dist + 6, y, v, mat);
            }
        for (int v = -4; v <= 4; v += 4) pon(s, dx, dz, dist + 6, 6, v, "SEA_LANTERN");
        // paredes laterales y columnas
        for (int u = dist + 1; u <= dist + 5; u++)
            for (int y = 1; y <= 5; y++)
                for (int lado = -1; lado <= 1; lado += 2)
                    pon(s, dx, dz, u, y, lado * 7, y >= 4 ? color : "DEEPSLATE_BRICKS");
        for (int u = dist - 6; u <= dist + 6; u += 6)
            for (int lado = -1; lado <= 1; lado += 2)
                for (int y = 1; y <= 6; y++) pon(s, dx, dz, u, y, lado * 7, "DEEPSLATE_BRICKS");
        // techo
        for (int u = dist - 7; u <= dist + 7; u++)
            for (int v = -8; v <= 8; v++) pon(s, dx, dz, u, 7, v, "DEEPSLATE_BRICKS");
        for (int u = dist - 5; u <= dist + 5; u++)
            for (int v = -6; v <= 6; v++) pon(s, dx, dz, u, 8, v, color);
        for (int u = dist - 4; u <= dist + 4; u += 4)
            for (int v = -4; v <= 4; v += 4) pon(s, dx, dz, u, 6, v, "SEA_LANTERN");
        // pedestal del NPC
        for (int u = dist - 1; u <= dist + 1; u++)
            for (int v = -1; v <= 1; v++) {
                pon(s, dx, dz, u, 1, v, "SMOOTH_QUARTZ");
                pon(s, dx, dz, u, 2, v, alfombra);
            }
        // faroles a los lados del pedestal
        for (int lado = -1; lado <= 1; lado += 2) {
            pon(s, dx, dz, dist, 1, lado * 4, "POLISHED_BLACKSTONE");
            pon(s, dx, dz, dist, 2, lado * 4, "POLISHED_BLACKSTONE");
            pon(s, dx, dz, dist, 3, lado * 4, "SEA_LANTERN");
        }
    }

    /** Pone un bloque en coordenadas locales del puesto (u = hacia afuera, v = a los lados). */
    private static void pon(Salida s, int dx, int dz, int u, int y, int v, String mat) {
        s.bloque(dx * u + dz * v, y, dz * u - dx * v, mat);
    }

    /** Puntos marcados del lobby: donde va el spawn y donde va cada NPC. */
    public static java.util.List<Punto> puntosLobby(int radio) {
        int dist = Math.max(22, radio - 12);
        java.util.List<Punto> out = new java.util.ArrayList<>();
        out.add(new Punto("spawn", 0, 2, 6));
        for (int m = 0; m < 4; m++) {
            int dx = LADOS[m][0], dz = LADOS[m][1];
            out.add(new Punto(MODOS[m][0], dx * dist, 3, dz * dist));
        }
        out.add(new Punto("Minijuegos", 0, 2, -6));
        return out;
    }

    // =============================================================== ciudad

    private static final String ASFALTO = "GRAY_CONCRETE";
    private static final String LINEA = "WHITE_CONCRETE";
    private static final String ANDEN = "SMOOTH_STONE";
    private static final String SARDINEL = "POLISHED_ANDESITE";

    /**
     * Una columna de la calzada segun la distancia al eje de la via.
     *
     * @param d    distancia al centro de la via (0 = la mitad)
     * @param asf  hasta donde llega el asfalto
     * @param half hasta donde llega el anden
     * @param raya material de la raya pintada, o null
     */
    private static void calzada(Salida s, int x, int z, double d, int asf, int half, String raya) {
        double ad = Math.abs(d);
        if (ad > half + 0.5) return;
        if (ad <= asf + 0.5) {
            s.bloque(x, 0, z, raya != null ? raya : ASFALTO);
            for (int y = 1; y <= 8; y++) s.bloque(x, y, z, AIRE);
        } else {
            s.bloque(x, 0, z, "STONE");
            s.bloque(x, 1, z, ad <= asf + 1.5 ? SARDINEL : ANDEN);
            for (int y = 2; y <= 8; y++) s.bloque(x, y, z, AIRE);
        }
        s.bloque(x, -1, z, "STONE");
        s.bloque(x, -2, z, "STONE");
    }

    private static void farol(Salida s, int x, int z) {
        for (int y = 2; y <= 4; y++) s.bloque(x, y, z, "POLISHED_BLACKSTONE");
        s.bloque(x, 5, z, "SEA_LANTERN");
    }

    /**
     * Tramo recto de carretera. Empieza en el 0,0,0 (donde estas parado) y se alarga hacia +X,
     * para poder pegar un tramo detras de otro.
     *
     * @param largo cuantos bloques de largo
     * @param ancho ancho total con andenes (impar, p.ej. 11)
     */
    public static void carretera(Salida s, int largo, int ancho) {
        int half = ancho / 2, asf = Math.max(2, half - 2);
        for (int u = 0; u < largo; u++)
            for (int v = -half; v <= half; v++) {
                String raya = null;
                if (v == 0 && u % 6 < 3) raya = LINEA;              // raya partida del centro
                else if (Math.abs(v) == asf) raya = LINEA;          // rayas de los bordes
                calzada(s, u, v, v, asf, half, raya);
            }
        for (int u = 5; u < largo; u += 10) farol(s, u, (u / 10) % 2 == 0 ? half : -half);
    }

    /** Cruce de cuatro vias con cebras en las cuatro bocas. */
    public static void cruce(Salida s, int ancho) {
        int half = ancho / 2, asf = Math.max(2, half - 2);
        int L = half + 4;
        for (int u = -L; u <= L; u++)
            for (int v = -L; v <= L; v++) {
                boolean brazo = Math.abs(u) <= asf || Math.abs(v) <= asf;
                if (!brazo) {
                    if (Math.abs(u) > half && Math.abs(v) > half) continue;   // fuera del cruce
                    s.bloque(u, 0, v, "STONE");
                    s.bloque(u, 1, v, Math.abs(u) == asf + 1 || Math.abs(v) == asf + 1 ? SARDINEL : ANDEN);
                    for (int y = 2; y <= 8; y++) s.bloque(u, y, v, AIRE);
                } else {
                    boolean cebra = (Math.abs(u) >= L - 2 && Math.abs(u) <= L - 1 && Math.abs(v) <= asf && Math.floorMod(v, 2) == 0)
                            || (Math.abs(v) >= L - 2 && Math.abs(v) <= L - 1 && Math.abs(u) <= asf && Math.floorMod(u, 2) == 0);
                    boolean raya = Math.abs(u) == asf && Math.abs(v) <= asf || Math.abs(v) == asf && Math.abs(u) <= asf;
                    s.bloque(u, 0, v, cebra || raya ? LINEA : ASFALTO);
                    for (int y = 1; y <= 8; y++) s.bloque(u, y, v, AIRE);
                }
                s.bloque(u, -1, v, "STONE");
                s.bloque(u, -2, v, "STONE");
            }
        for (int lu = -1; lu <= 1; lu += 2)
            for (int lv = -1; lv <= 1; lv += 2) farol(s, lu * (asf + 2), lv * (asf + 2));
    }

    /**
     * Rompoy (glorieta) con cuatro salidas y una isla central con monumento.
     *
     * @param radio radio del eje de la calzada circular (p.ej. 14)
     * @param ancho ancho de la via, igual al de las carreteras que llegan
     */
    public static void rompoy(Salida s, int radio, int ancho) {
        int half = ancho / 2, asf = Math.max(2, half - 2);
        int n = radio + half + 6;
        for (int x = -n; x <= n; x++)
            for (int z = -n; z <= n; z++) {
                double r = Math.sqrt(x * (double) x + z * (double) z);
                double d = r - radio;
                // salidas: corredor recto en los cuatro ejes, desde el anillo hacia afuera
                boolean salida = false;
                double dSal = 0;
                if (r > radio - half && (Math.abs(z) <= half + 0.5 || Math.abs(x) <= half + 0.5)) {
                    if (Math.abs(x) >= Math.abs(z) && Math.abs(z) <= half + 0.5 && Math.abs(x) <= n) { salida = true; dSal = z; }
                    else if (Math.abs(z) > Math.abs(x) && Math.abs(x) <= half + 0.5 && Math.abs(z) <= n) { salida = true; dSal = x; }
                }
                if (Math.abs(d) <= half + 0.5) {
                    String raya = (Math.abs(d) <= 0.5 && ((int) Math.round(Math.toDegrees(Math.atan2(z, x))) % 8) < 4) ? LINEA
                            : Math.abs(Math.abs(d) - asf) <= 0.5 ? LINEA : null;
                    calzada(s, x, z, d, asf, half, raya);
                } else if (salida && r > radio) {
                    calzada(s, x, z, dSal, asf, half, Math.abs(Math.abs(dSal) - asf) <= 0.5 ? LINEA : null);
                } else if (r < radio - half) {
                    // isla central
                    double ri = radio - half;
                    s.bloque(x, 0, z, r > ri - 1.5 ? SARDINEL : (ruido(x, z, 2) % 100 < 10 ? "MOSS_BLOCK" : "GRASS_BLOCK"));
                    s.bloque(x, -1, z, "DIRT");
                    s.bloque(x, -2, z, "STONE");
                    for (int y = 1; y <= 8; y++) s.bloque(x, y, z, AIRE);
                }
            }
        // monumento de la isla
        int rIsla = radio - half;
        if (rIsla >= 5) {
            circulo(s, 0, 0, rIsla - 3.0, 1, "SMOOTH_QUARTZ");
            caja(s, -1, 1, -1, 1, 1, 1, "SMOOTH_QUARTZ");
            caja(s, 0, 2, 0, 0, 6, 0, "SMOOTH_QUARTZ");
            s.bloque(0, 7, 0, "SEA_LANTERN");
            s.bloque(0, 8, 0, "GOLD_BLOCK");
            for (int i = 0; i < 4; i++) {
                double a = 45 + i * 90;
                int tx = (int) Math.round(Math.cos(Math.toRadians(a)) * (rIsla - 2.5));
                int tz = (int) Math.round(Math.sin(Math.toRadians(a)) * (rIsla - 2.5));
                arbol(s, tx, tz, 4);
            }
        }
        for (int i = 0; i < 4; i++) {
            double a = 45 + i * 90;
            int fx = (int) Math.round(Math.cos(Math.toRadians(a)) * (radio + half));
            int fz = (int) Math.round(Math.sin(Math.toRadians(a)) * (radio + half));
            farol(s, fx, fz);
        }
    }

    /**
     * Curva de 90 grados. Entra en el 0,0,0 yendo hacia +X y sale yendo hacia +Z (lado=1)
     * o hacia -Z (lado=-1).
     *
     * @param radio radio del eje de la curva
     */
    public static void curva(Salida s, int radio, int ancho, int lado) {
        int half = ancho / 2, asf = Math.max(2, half - 2);
        int cz = radio * lado;
        for (int x = -half - 1; x <= radio + half + 1; x++)
            for (int z = Math.min(0, cz) - half - 1; z <= Math.max(0, cz) + half + 1; z++) {
                double dx = x, dz = z - cz;
                double r = Math.sqrt(dx * dx + dz * dz);
                if (Math.abs(r - radio) > half + 0.5) continue;
                if (x < 0 || (lado > 0 ? z > cz : z < cz)) continue;   // solo el cuarto de vuelta
                double d = r - radio;
                String raya = Math.abs(Math.abs(d) - asf) <= 0.5 ? LINEA
                        : (Math.abs(d) <= 0.5 && (((int) Math.toDegrees(Math.atan2(dz, dx)) + 360) % 8) < 4) ? LINEA : null;
                calzada(s, x, z, d, asf, half, raya);
            }
        farol(s, 0, cz > 0 ? -half : half);
        farol(s, radio + half, cz);
    }

    /** Donde termina cada pieza, para poder seguir pegando la siguiente. */
    public static Punto finCarretera(int largo) { return new Punto("fin", largo, 1, 0); }
    public static Punto finCurva(int radio, int lado) { return new Punto("fin", radio, 1, radio * lado); }
}
