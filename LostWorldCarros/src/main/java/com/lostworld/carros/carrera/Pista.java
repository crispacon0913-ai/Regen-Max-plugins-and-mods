package com.lostworld.carros.carrera;

import com.lostworld.carros.Planos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Pista de carreras generada a partir de una semilla. No usa nada de Bukkit: con la misma semilla
 * y los mismos numeros sale siempre la misma pista, asi se puede dibujar fuera del servidor,
 * previsualizar en el juego y despues construir exactamente lo que se vio.
 *
 * Coordenadas de la pista: el 0,0 es el centro del bloque donde estaba parado el admin (la linea de meta),
 * X/Z como en el mundo, y = altura de la superficie sobre ese bloque (0 = el piso donde estaba parado).
 */
public final class Pista {

    /** Bloques de cada estilo de pista. Los "losa" son la version en losa (para subir de medio en medio bloque). */
    public record Tema(String id, String nombre, String asfalto, String asfaltoLosa,
                       String bordeA, String bordeALosa, String bordeB, String bordeBLosa,
                       String muroA, String muroB, String suelo, String relleno, String deco) {}

    public static final Map<String, Tema> TEMAS = new LinkedHashMap<>();

    static {
        tema(new Tema("clasica", "Clasica", "POLISHED_BLACKSTONE", "POLISHED_BLACKSTONE_SLAB",
                "RED_NETHER_BRICKS", "RED_NETHER_BRICK_SLAB", "QUARTZ_BLOCK", "QUARTZ_SLAB",
                "WHITE_CONCRETE", "RED_CONCRETE", "GRASS_BLOCK", "DIRT", "arbol"));
        tema(new Tema("desierto", "Desierto", "SMOOTH_RED_SANDSTONE", "SMOOTH_RED_SANDSTONE_SLAB",
                "CUT_RED_SANDSTONE", "CUT_RED_SANDSTONE_SLAB", "SMOOTH_SANDSTONE", "SMOOTH_SANDSTONE_SLAB",
                "TERRACOTTA", "ORANGE_TERRACOTTA", "SAND", "SANDSTONE", "cactus"));
        tema(new Tema("nieve", "Nieve", "POLISHED_DEEPSLATE", "POLISHED_DEEPSLATE_SLAB",
                "PRISMARINE_BRICKS", "PRISMARINE_BRICK_SLAB", "SMOOTH_QUARTZ", "SMOOTH_QUARTZ_SLAB",
                "PACKED_ICE", "BLUE_ICE", "SNOW_BLOCK", "STONE", "abeto"));
        tema(new Tema("nether", "Nether", "POLISHED_BLACKSTONE_BRICKS", "POLISHED_BLACKSTONE_BRICK_SLAB",
                "RED_NETHER_BRICKS", "RED_NETHER_BRICK_SLAB", "NETHER_BRICKS", "NETHER_BRICK_SLAB",
                "NETHER_BRICKS", "SHROOMLIGHT", "NETHERRACK", "NETHERRACK", "farol"));
        tema(new Tema("volcan", "Volcan", "POLISHED_BLACKSTONE_BRICKS", "POLISHED_BLACKSTONE_BRICK_SLAB",
                "RED_NETHER_BRICKS", "RED_NETHER_BRICK_SLAB", "CUT_RED_SANDSTONE", "CUT_RED_SANDSTONE_SLAB",
                "BLACKSTONE", "MAGMA_BLOCK", "BASALT", "BLACKSTONE", "brasa"));
    }

    private static void tema(Tema t) { TEMAS.put(t.id(), t); }

    public static Tema tema(String id) {
        Tema t = id == null ? null : TEMAS.get(id.toLowerCase(Locale.ROOT));
        return t != null ? t : TEMAS.get("clasica");
    }

    /** Placa de turbo en el piso: de la muestra desde a hasta, centrada en ese lateral. */
    public record Turbo(int desde, int hasta, double lateral) {}

    /**
     * Salto sobre un foso de lava: una placa de salto (PAD muestras) y despues HUECO muestras sin pista.
     * El tramo de antes y de despues esta a la misma altura y recto.
     */
    public record Salto(int desde) {
        public int hueco0() { return desde + PAD_SALTO; }
        public int fin() { return desde + PAD_SALTO + HUECO_SALTO - 1; }
    }

    public static final int PAD_SALTO = 4;
    public static final int HUECO_SALTO = 14;
    public static final int PROFUNDO_FOSO = 8;

    public static final int ALTO_MURO = 3;
    public static final int MARGEN = 6;            // pasto/arena a cada lado despues del muro
    public static final int PORTICO = 4;           // muestra donde va el arco de meta

    public final long semilla;
    public final double minutos;
    public final int ancho;
    public final Tema tema;
    public final float yaw;
    public final double desnivelMax;

    public final int n;                    // muestras, una por bloque de recorrido
    public final double[] x, z, h;         // centro de la pista y altura de la superficie (multiplo de 0.5)
    public final double[] tx, tz;          // direccion de avance (unitaria)
    public final int[] checkpoints;        // indices de muestra (el 0 es la meta)
    public final int[] cajas;              // filas de cajas de poderes
    public final List<Turbo> turbos = new ArrayList<>();
    public final List<Salto> saltos = new ArrayList<>();
    public boolean volcan;                 // tema volcan: la pista rodea un cono con crater de lava
    public double vcx, vcz;                // centro del volcan (coordenadas de la pista)
    public double rIn, rOut;               // lo mas cerca y lo mas lejos del centro que pasa la pista
    public int zonaDesde = -1, zonaHasta = -1;   // zona de las rocas de lava rodando (-1 = no hay)
    public final double[] extra;                 // ancho extra a cada lado en cada muestra (la zona es mas ancha)
    public static final double EXTRA_ZONA = 8;
    public double radioMin;                // radio de la curva mas cerrada
    public double vueltasDeVolante;        // giro total / 360 (mas = mas curvas)

    private Pista(long semilla, double minutos, int ancho, Tema tema, float yaw, double desnivelMax, int n) {
        this.semilla = semilla;
        this.minutos = minutos;
        this.ancho = ancho;
        this.tema = tema;
        this.yaw = yaw;
        this.desnivelMax = desnivelMax;
        this.n = n;
        x = new double[n];
        z = new double[n];
        h = new double[n];
        tx = new double[n];
        tz = new double[n];
        extra = new double[n];
        int ncp = Math.max(6, (int) Math.round(n / 250.0));
        checkpoints = new int[ncp];
        for (int k = 0; k < ncp; k++) checkpoints[k] = (int) ((long) k * n / ncp);
        int filas = Math.max(4, (int) Math.round(n / 420.0));
        cajas = new int[filas];
        for (int k = 0; k < filas; k++) cajas[k] = (int) Math.round((k + 0.55) * n / filas) % n;
    }

    public double radioMedio() { return ancho / 2.0; }

    /** Mitad del ancho de la pista en la muestra i (en la zona de rocas es mas ancha). */
    public double semi(int i) { return ancho / 2.0 + extra[mod(i)]; }

    public boolean enZona(int i) { return zonaDesde >= 0 && i >= zonaDesde && i <= zonaHasta; }

    /** +1 si el centro del volcan queda a la izquierda de la pista en la muestra i, -1 si a la derecha. */
    public int ladoCentro(int i) {
        i = mod(i);
        return ((vcx - x[i]) * nx(i) + (vcz - z[i]) * nz(i)) >= 0 ? 1 : -1;
    }

    public int mod(int i) { return Math.floorMod(i, n); }

    /** Izquierda de la direccion de avance (en el mundo de Minecraft, mirando hacia adelante). */
    public double nx(int i) { return tz[mod(i)]; }

    public double nz(int i) { return -tx[mod(i)]; }

    // ================================================================ generar

    /**
     * @param minutos minutos que deberia tardar una vuelta
     * @param bps     bloques por segundo que hace un carro en promedio (para sacar el largo)
     * @param yaw     hacia donde arranca la pista (yaw de Minecraft del admin)
     */
    public static Pista generar(long semilla, double minutos, int ancho, String temaId, double bps, float yaw, double desnivel) {
        ancho = Math.max(9, Math.min(31, ancho | 1));
        double largo = Math.max(400, Math.min(12000, minutos * 60 * bps));
        int n = (int) Math.round(largo);
        Random r = new Random(semilla);
        double minRadio = Math.max(18, ancho * 1.4);
        double separacion = ancho + 2 * (2.5 + MARGEN) + 4;   // dos tramos nunca se tocan

        boolean volc = "volcan".equalsIgnoreCase(temaId);
        double rTot = ancho / 2.0 + 2.5 + MARGEN;
        double[][] mejor = null;
        double mejorPuntaje = -1, mejorRadio = 0, mejorGiro = 0;
        int validas = 0;
        for (int intento = 0; intento < 400 && validas < 10; intento++) {
            int kmax = volc ? 14 : 3 + r.nextInt(9);
            double[] amp = new double[kmax + 1], fase = new double[kmax + 1];
            for (int k = 2; k <= kmax && !volc; k++) {
                amp[k] = r.nextDouble() * 0.30 / Math.sqrt(k - 1);
                fase[k] = r.nextDouble() * Math.PI * 2;
            }
            double aspecto = 0.6 + r.nextDouble() * 0.8;
            boolean reves = r.nextBoolean();
            if (volc) {
                // lobulos: la pista sube hacia el crater y vuelve a bajar, 4 a 6 veces alrededor del cono
                int k0 = 4 + r.nextInt(3);
                amp[k0] = 0.36 + r.nextDouble() * 0.12;
                fase[k0] = Math.PI / 2;                 // la largada cae en una punta de abajo (la mas lejos del crater)
                amp[2 * k0] = r.nextDouble() * 0.06;
                fase[2 * k0] = r.nextDouble() * Math.PI * 2;
                aspecto = 1.0;
            }
            // deformaciones suaves (sin cortes): la vuelta se retuerce sin cruzarse nunca
            int capas = volc ? 0 : 1 + r.nextInt(3);
            double[] onda = new double[capas * 5];
            for (int q = 0; q < capas; q++) {
                double lambda = (q == 0 ? 0.22 : 0.09 + r.nextDouble() * 0.06) * (0.8 + r.nextDouble() * 0.5);
                onda[q * 5] = lambda;
                onda[q * 5 + 1] = lambda * (0.35 + r.nextDouble() * 0.4);
                onda[q * 5 + 2] = r.nextDouble() * Math.PI * 2;
                onda[q * 5 + 3] = r.nextDouble() * Math.PI * 2;
                onda[q * 5 + 4] = r.nextDouble() * Math.PI;
            }
            double[][] c = curva(amp, fase, aspecto, reves, onda, n);
            if (c == null) continue;
            double[] cx = c[0], cz = c[1];
            double radio = radioMinimo(cx, cz);
            if (radio < minRadio) continue;
            if (seCruza(cx, cz, separacion)) continue;
            double rMinC = Double.MAX_VALUE;
            if (volc) {
                for (int i = 0; i < n; i++) rMinC = Math.min(rMinC, Math.hypot(cx[i], cz[i]));
                if (rMinC < rTot + 42) continue;       // el cono tiene que caber adentro de la pista
            }
            validas++;
            double giro = giroTotal(cx, cz);
            // preferimos pistas con mas curvas, pero que no queden todas apretadas
            double puntaje = giro + Math.min(radio, 60) / 60.0 + (volc ? Math.min(rMinC, 160) / 160.0 : 0);
            if (puntaje > mejorPuntaje) {
                mejorPuntaje = puntaje;
                mejor = c;
                mejorRadio = radio;
                mejorGiro = giro;
            }
        }
        if (mejor == null) {
            // a la segura: un ovalo
            double[] amp = new double[3], fase = new double[3];
            mejor = curva(amp, fase, 0.6, false, new double[0], n);
            mejorRadio = radioMinimo(mejor[0], mejor[1]);
            mejorGiro = giroTotal(mejor[0], mejor[1]);
        }

        Pista p = new Pista(semilla, minutos, ancho, tema(temaId), yaw, desnivel, n);
        p.radioMin = mejorRadio;
        p.vueltasDeVolante = mejorGiro;
        // mover para que la muestra 0 quede en 0,0 y arranque hacia donde mira el admin
        double[] cx = mejor[0], cz = mejor[1];
        double t0x = cx[1] - cx[n - 1], t0z = cz[1] - cz[n - 1];
        double a0 = Math.atan2(t0z, t0x);
        double yr = Math.toRadians(yaw);
        double objetivo = Math.atan2(Math.cos(yr), -Math.sin(yr));
        double rot = objetivo - a0, cr = Math.cos(rot), sr = Math.sin(rot);
        for (int i = 0; i < n; i++) {
            double dx = cx[i] - cx[0], dz = cz[i] - cz[0];
            p.x[i] = dx * cr - dz * sr;
            p.z[i] = dx * sr + dz * cr;
        }
        if (volc) {
            // el centro de la curva (0,0) pasa por la misma vuelta que la muestra 0
            double dx = -cx[0], dz = -cz[0];
            p.vcx = dx * cr - dz * sr;
            p.vcz = dx * sr + dz * cr;
            p.volcan = true;
        }
        for (int i = 0; i < n; i++) {
            double dx = p.x[(i + 1) % n] - p.x[(i - 1 + n) % n], dz = p.z[(i + 1) % n] - p.z[(i - 1 + n) % n];
            double l = Math.hypot(dx, dz);
            p.tx[i] = dx / l;
            p.tz[i] = dz / l;
        }
        if (p.volcan) {
            double lo = Double.MAX_VALUE, hi = 0;
            for (int i = 0; i < n; i++) {
                double d = Math.hypot(p.x[i] - p.vcx, p.z[i] - p.vcz);
                lo = Math.min(lo, d);
                hi = Math.max(hi, d);
            }
            p.rIn = lo;
            p.rOut = hi;
        }
        p.alturas(r);
        p.ponerTurbos(r);
        if (p.volcan) p.ponerZona(bps);
        return p;
    }

    /** Curva cerrada en forma de estrella (nunca se cruza), remuestreada a 1 bloque. */
    private static double[][] curva(double[] amp, double[] fase, double aspecto, boolean reves, double[] onda, int n) {
        int m = 8192;
        double[] px = new double[m + 1], pz = new double[m + 1];
        double min = Double.MAX_VALUE;
        for (int j = 0; j <= m; j++) {
            double th = 2 * Math.PI * j / m * (reves ? -1 : 1);
            double rr = 1;
            for (int k = 2; k < amp.length; k++) rr += amp[k] * Math.sin(k * th + fase[k]);
            min = Math.min(min, rr);
            double ax = rr * Math.cos(th) * aspecto, az = rr * Math.sin(th);
            for (int q = 0; q + 4 < onda.length; q += 5) {
                double lam = onda[q], fuerza = onda[q + 1], giro = onda[q + 4];
                double cg = Math.cos(giro), sg = Math.sin(giro);
                double u = ax * cg - az * sg, v = ax * sg + az * cg;
                double du = fuerza * Math.sin(v / lam + onda[q + 2]), dv = fuerza * Math.sin(u / lam + onda[q + 3]);
                ax += du * cg + dv * sg;
                az += -du * sg + dv * cg;
            }
            px[j] = ax;
            pz[j] = az;
        }
        if (min < 0.35) return null;
        double[] acc = new double[m + 1];
        for (int j = 1; j <= m; j++) acc[j] = acc[j - 1] + Math.hypot(px[j] - px[j - 1], pz[j] - pz[j - 1]);
        double escala = n / acc[m];
        double[] ox = new double[n], oz = new double[n];
        int j = 0;
        for (int i = 0; i < n; i++) {
            double s = i / escala;
            while (j < m - 1 && acc[j + 1] < s) j++;
            double f = (s - acc[j]) / Math.max(1e-12, acc[j + 1] - acc[j]);
            ox[i] = (px[j] + (px[j + 1] - px[j]) * f) * escala;
            oz[i] = (pz[j] + (pz[j + 1] - pz[j]) * f) * escala;
        }
        return new double[][]{ox, oz};
    }

    private static double angulo(double[] x, double[] z, int i, int paso) {
        int n = x.length;
        int a = Math.floorMod(i - paso, n), b = Math.floorMod(i + paso, n);
        double ax = x[i] - x[a], az = z[i] - z[a], bx = x[b] - x[i], bz = z[b] - z[i];
        return Math.atan2(ax * bz - az * bx, ax * bx + az * bz);
    }

    private static double radioMinimo(double[] x, double[] z) {
        double min = Double.MAX_VALUE;
        int paso = 4;
        for (int i = 0; i < x.length; i++) {
            double ang = Math.abs(angulo(x, z, i, paso));
            if (ang < 1e-9) continue;
            min = Math.min(min, paso / ang);
        }
        return min;
    }

    private static double giroTotal(double[] x, double[] z) {
        double t = 0;
        for (int i = 0; i < x.length; i += 4) t += Math.abs(angulo(x, z, i, 2)) * 2;
        return t / (2 * Math.PI);
    }

    /** true si dos tramos que no son vecinos quedan mas cerca que la separacion. */
    private static boolean seCruza(double[] x, double[] z, double sep) {
        int n = x.length;
        Map<Long, List<Integer>> celdas = new java.util.HashMap<>();
        double cel = sep;
        for (int i = 0; i < n; i += 2) {
            long k = (long) Math.floor(x[i] / cel) * 1_000_003L + (long) Math.floor(z[i] / cel);
            celdas.computeIfAbsent(k, q -> new ArrayList<>()).add(i);
        }
        int vecinos = (int) Math.ceil(sep * 2.2);
        for (int i = 0; i < n; i += 2) {
            long gx = (long) Math.floor(x[i] / cel), gz = (long) Math.floor(z[i] / cel);
            for (long ax = gx - 1; ax <= gx + 1; ax++)
                for (long az = gz - 1; az <= gz + 1; az++) {
                    List<Integer> l = celdas.get(ax * 1_000_003L + az);
                    if (l == null) continue;
                    for (int j : l) {
                        int d = Math.abs(i - j);
                        d = Math.min(d, n - d);
                        if (d <= vecinos) continue;
                        double dx = x[i] - x[j], dz = z[i] - z[j];
                        if (dx * dx + dz * dz < sep * sep) return true;
                    }
                }
        }
        return false;
    }

    /** Subidas y bajadas suaves; la meta queda plana y a la altura del admin. */
    private void alturas(Random r) {
        double[] raw = new double[n];
        if (volcan) {
            // la pista sube hacia el crater (punta de adentro) y baja en la punta de afuera
            double tope = Math.max(18, Math.min(30, desnivelMax));
            for (int i = 0; i < n; i++) {
                double d = Math.hypot(x[i] - vcx, z[i] - vcz);
                double q = Math.max(0, Math.min(1, (rOut - d) / Math.max(1, rOut - rIn)));
                raw[i] = tope * q * q * (3 - 2 * q);
            }
            ponerSaltos(r, raw);
        } else {
            double[] c = new double[5], f = new double[5];
            for (int k = 1; k <= 4; k++) {
                c[k] = r.nextDouble() * desnivelMax / k;
                f[k] = r.nextDouble() * Math.PI * 2;
            }
            double min = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                double s = 2 * Math.PI * i / n;
                for (int k = 1; k <= 4; k++) raw[i] += c[k] * Math.sin(k * s + f[k]);
                min = Math.min(min, raw[i]);
            }
            double max = 0;
            for (int i = 0; i < n; i++) {
                raw[i] -= min;
                max = Math.max(max, raw[i]);
            }
            if (max > 0) for (int i = 0; i < n; i++) raw[i] = raw[i] / max * desnivelMax;
        }
        // la zona de largada (y el arco) plana en 0
        for (int i = 0; i < n; i++) {
            int d = Math.min(i, n - i);
            double w = Math.max(0, Math.min(1, (d - 50) / 80.0));
            w = w * w * (3 - 2 * w);
            raw[i] *= w;
        }
        // pendiente maxima: 1 bloque cada 8
        double pend = 1.0 / 8;
        for (int vuelta = 0; vuelta < 4; vuelta++) {
            for (int i = 1; i < n + 1; i++) raw[i % n] = Math.min(raw[i % n], raw[i - 1] + pend);
            for (int i = n - 1; i >= -1; i--) raw[Math.floorMod(i, n)] = Math.min(raw[Math.floorMod(i, n)], raw[(i + 1 + n) % n] + pend);
        }
        for (int i = 0; i < n; i++) h[i] = Math.round(raw[i] * 2) / 2.0;
        for (int i = -60; i <= 60; i++) h[mod(i)] = 0;
        // los fosos de los saltos quedan planos de verdad (la pendiente de arriba pudo moverlos medio bloque)
        for (Salto sa : saltos) {
            double nivel = h[mod(sa.desde() - 2)];
            for (int j = sa.desde() - 2; j <= sa.fin() + 2; j++) h[mod(j)] = nivel;
        }
    }

    /** Elige rectas parejas para los saltos y aplana el terreno ahi (antes de la pendiente final). */
    private void ponerSaltos(Random r, double[] raw) {
        int cuantos = Math.max(2, n / 1100);
        int largo = PAD_SALTO + HUECO_SALTO;
        List<Integer> cand = new ArrayList<>();
        for (int i = 160; i < n - 160 - largo - 30; i += 3) {
            boolean ok = true;
            for (int j = i - 10; j <= i + largo + 24 && ok; j++)
                if (Math.abs(angulo(x, z, mod(j), 3)) > 3 * 0.012) ok = false;
            if (ok && Math.abs(raw[i + largo] - raw[i]) > 1.6) ok = false;
            for (int caja : cajas) if (caja >= i - 10 && caja <= i + largo + 12) ok = false;
            if (ok) cand.add(i);
        }
        java.util.Collections.shuffle(cand, r);
        for (int i : cand) {
            if (saltos.size() >= cuantos) break;
            boolean lejos = true;
            for (Salto o : saltos) {
                int d = Math.abs(o.desde() - i);
                if (Math.min(d, n - d) < Math.max(250, n / (cuantos + 2))) lejos = false;
            }
            if (!lejos) continue;
            saltos.add(new Salto(i));
            // aplanar: nivel fijo en el salto y mezcla suave a los lados
            double nivel = raw[i + largo / 2];
            int a = i - 2, b = i + largo + 1, mezcla = 14;
            for (int j = a - mezcla; j <= b + mezcla; j++) {
                double w = j < a ? (double) (j - (a - mezcla)) / mezcla : j > b ? (double) ((b + mezcla) - j) / mezcla : 1.0;
                w = Math.max(0, Math.min(1, w));
                w = w * w * (3 - 2 * w);
                raw[j] = raw[j] * (1 - w) + nivel * w;
            }
        }
        saltos.sort(java.util.Comparator.comparingInt(Salto::desde));
    }

    /** Placas de turbo en las rectas, donde el piso es parejo. */
    private void ponerTurbos(Random r) {
        int cuantos = Math.max(2, n / 700);
        List<Integer> candidatas = new ArrayList<>();
        for (int i = 80; i < n - 80; i += 3) {
            boolean ok = true;
            for (int k = -12; k <= 16 && ok; k++) {
                int j = mod(i + k);
                if (Math.abs(angulo(x, z, j, 3)) > 3 * 0.012) ok = false;
            }
            for (int k = 0; k <= 4 && ok; k++) if (h[mod(i + k)] != Math.floor(h[mod(i + k)]) || h[mod(i + k)] != h[i]) ok = false;
            for (int caja : cajas) if (Math.abs(caja - i) < 25) ok = false;
            for (Salto sa : saltos) if (i >= sa.desde() - 24 && i <= sa.fin() + 30) ok = false;
            if (ok) candidatas.add(i);
        }
        java.util.Collections.shuffle(candidatas, r);
        double[] lados = {-ancho / 4.0, 0, ancho / 4.0};
        for (int i : candidatas) {
            if (turbos.size() >= cuantos) break;
            boolean lejos = true;
            for (Turbo t : turbos) {
                int d = Math.abs(t.desde() - i);
                if (Math.min(d, n - d) < 180) lejos = false;
            }
            if (lejos) turbos.add(new Turbo(i, i + 4, Math.round(lados[r.nextInt(3)])));
        }
        turbos.sort(java.util.Comparator.comparingInt(Turbo::desde));
    }

    /**
     * Zona de las rocas de lava: unos 20 segundos de pista (largo = 20 * bps), mas ancha, del lado del volcan.
     * Busca el tramo mas cercano al cono que sea poco curvo y que no quede pegado a otro tramo de la pista.
     */
    private void ponerZona(double bps) {
        int L = (int) Math.round(Math.max(150, Math.min(n / 3.0, 20 * bps)));
        double[] sep = new double[n];
        java.util.Arrays.fill(sep, Double.MAX_VALUE);
        int vec = 80;
        for (int i = 0; i < n; i += 2)
            for (int j = 0; j < n; j += 2) {
                int d = Math.abs(i - j);
                d = Math.min(d, n - d);
                if (d <= vec) continue;
                double dx = x[i] - x[j], dz = z[i] - z[j];
                double dd = Math.sqrt(dx * dx + dz * dz);
                if (dd < sep[i]) sep[i] = dd;
            }
        int mejor = -1;
        for (double radioMin : new double[]{36, 26, 20}) {
            double mejorPuntaje = Double.MAX_VALUE;
            for (int a = 200; a + L < n - 200; a += 5) {
                boolean ok = true;
                double suma = 0;
                int cuenta = 0;
                for (Salto sa : saltos) if (a <= sa.fin() + 40 && a + L >= sa.desde() - 40) ok = false;
                for (int j = a; j < a + L && ok; j += 2) {
                    if (Math.abs(angulo(x, z, j, 4)) > 4.0 / radioMin) { ok = false; break; }
                    double q = Math.min(j - a, a + L - 1 - j) / 30.0;
                    q = Math.max(0, Math.min(1, q));
                    q = q * q * (3 - 2 * q);
                    double necesito = 2 * (ancho / 2.0 + EXTRA_ZONA * q + 2.5 + MARGEN) + 2;
                    if (sep[j] < necesito) ok = false;
                    suma += Math.hypot(x[j] - vcx, z[j] - vcz);
                    cuenta++;
                }
                if (ok && cuenta > 0 && suma / cuenta < mejorPuntaje) {
                    mejorPuntaje = suma / cuenta;
                    mejor = a;
                }
            }
            if (mejor >= 0) break;
        }
        if (mejor < 0) return;
        zonaDesde = mejor;
        zonaHasta = mejor + L - 1;
        for (int j = zonaDesde; j <= zonaHasta; j++) {
            double q = Math.min(j - zonaDesde, zonaHasta - j) / 30.0;
            q = Math.max(0, Math.min(1, q));
            extra[j] = EXTRA_ZONA * q * q * (3 - 2 * q);
        }
    }

    // ================================================================ consultas

    /** Muestra mas cercana buscando solo cerca de la anterior (rapido, para cada tick). */
    public int cercano(double px, double pz, int guia, int ventana) {
        int mejor = mod(guia);
        double d = Double.MAX_VALUE;
        for (int k = -ventana; k <= ventana; k++) {
            int i = mod(guia + k);
            double dx = px - x[i], dz = pz - z[i];
            double dd = dx * dx + dz * dz;
            if (dd < d) { d = dd; mejor = i; }
        }
        return mejor;
    }

    /** Muestra mas cercana de toda la pista. */
    public int cercano(double px, double pz) { return cercano(px, pz, n / 2, n / 2); }

    /** Distancia de lado desde el centro (positivo = izquierda). */
    public double lateral(int i, double px, double pz) {
        i = mod(i);
        return (px - x[i]) * nx(i) + (pz - z[i]) * nz(i);
    }

    /** Yaw de Minecraft mirando hacia adelante en la muestra i. */
    public float yawEn(int i) {
        i = mod(i);
        return (float) Math.toDegrees(Math.atan2(-tx[i], tz[i]));
    }

    /** Puesto de largada k (0 = la pole): filas de 2, escalonadas, detras de la meta. */
    public double[] largada(int k) {
        int fila = k / 2, col = k % 2;
        int i = mod(-6 - fila * 6 - col * 3);
        double lat = (col == 0 ? 1 : -1) * ancho * 0.22;
        return new double[]{x[i] + nx(i) * lat, h[i], z[i] + nz(i) * lat, i};
    }

    /** Lugares de las cajas de una fila (laterales). */
    public double[] lateralesCajas() {
        int cuantas = ancho >= 13 ? 4 : 3;
        double[] out = new double[cuantas];
        double hr = ancho / 2.0 - 1.5;
        for (int k = 0; k < cuantas; k++) out[k] = -hr + 2 * hr * k / (cuantas - 1);
        return out;
    }

    // ================================================================ construir

    private static final String AIRE = Planos.AIRE;

    /** Los bloques de la pista (coordenadas relativas al bloque del admin). */
    public void construir(Planos.Salida s) {
        double hr = ancho / 2.0;
        double extraMax = 0;
        for (double e : extra) extraMax = Math.max(extraMax, e);
        double rCurva = hr + 1.5, rMuro = hr + 2.5, rTotal = hr + extraMax + 2.5 + MARGEN;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, (int) Math.floor(x[i] - rTotal - 1));
            maxX = Math.max(maxX, (int) Math.ceil(x[i] + rTotal + 1));
            minZ = Math.min(minZ, (int) Math.floor(z[i] - rTotal - 1));
            maxZ = Math.max(maxZ, (int) Math.ceil(z[i] + rTotal + 1));
        }
        int w = maxX - minX + 1, l = maxZ - minZ + 1;
        float[] dist = new float[w * l];
        int[] cual = new int[w * l];
        java.util.Arrays.fill(dist, Float.MAX_VALUE);
        int rc = (int) Math.ceil(rTotal);
        for (int i = 0; i < n; i++) {
            int cx = (int) Math.round(x[i]), cz = (int) Math.round(z[i]);
            for (int bx = cx - rc; bx <= cx + rc; bx++)
                for (int bz = cz - rc; bz <= cz + rc; bz++) {
                    double dx = bx - x[i], dz = bz - z[i];
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > rTotal) continue;
                    int k = (bx - minX) * l + (bz - minZ);
                    if (d < dist[k]) { dist[k] = (float) d; cual[k] = i; }
                }
        }
        Tema t = tema;
        boolean[] hueco = new boolean[n], placa = new boolean[n];
        for (Salto sa : saltos) {
            for (int j = sa.desde(); j < sa.hueco0(); j++) placa[mod(j)] = true;
            for (int j = sa.hueco0(); j <= sa.fin(); j++) hueco[mod(j)] = true;
        }
        for (int a = 0; a < w; a++)
            for (int b = 0; b < l; b++) {
                int k = a * l + b;
                if (dist[k] == Float.MAX_VALUE) continue;
                int bx = a + minX, bz = b + minZ;
                int i = cual[k];
                double d = dist[k];
                double hrI = hr + extra[i], rCurvaI = hrI + 1.5, rMuroI = hrI + 2.5;
                double T = h[i];
                int base = (int) Math.floor(T);
                boolean losa = T - base >= 0.25;
                double lat = lateral(i, bx, bz);
                if (hueco[i] && d <= rCurvaI) {
                    // --- foso de lava del salto: no hay pista, solo el hueco ---
                    int fondo = base - PROFUNDO_FOSO - 2;
                    for (int y = -1; y <= fondo; y++) s.bloque(bx, y, bz, t.relleno());
                    s.bloque(bx, fondo + 1, bz, t.relleno());
                    s.bloque(bx, fondo + 2, bz, "LAVA");
                    for (int y = fondo + 3; y <= base + 7; y++) s.bloque(bx, y, bz, AIRE);
                } else if (d <= hrI) {
                    // --- asfalto ---
                    for (int y = -1; y <= base - 2; y++) s.bloque(bx, y, bz, t.relleno());
                    String top = t.asfalto(), sl = t.asfaltoLosa();
                    if (i <= 1 || i >= n - 1) {
                        // meta a cuadros
                        boolean negro = Math.floorMod((int) Math.floor(lat) + i, 2) == 0;
                        top = negro ? "BLACK_CONCRETE" : "WHITE_CONCRETE";
                    }
                    for (Turbo tu : turbos)
                        if (i >= tu.desde() && i <= tu.hasta() && Math.abs(lat - tu.lateral()) <= 1.6) top = flecha(i, "MAGENTA");
                    if (placa[i]) top = flecha(i, "LIME");
                    s.bloque(bx, base - 1, bz, top);
                    int libre = base;
                    if (losa) { s.bloque(bx, base, bz, sl); libre = base + 1; }
                    for (int y = libre; y <= base + 7; y++) s.bloque(bx, y, bz, AIRE);
                } else if (d <= rCurvaI) {
                    // --- piano (bordillo a rayas) ---
                    boolean rojo = (i / 3) % 2 == 0;
                    for (int y = -1; y <= base - 2; y++) s.bloque(bx, y, bz, t.relleno());
                    s.bloque(bx, base - 1, bz, rojo ? t.bordeA() : t.bordeB());
                    int libre = base;
                    if (losa) { s.bloque(bx, base, bz, rojo ? t.bordeALosa() : t.bordeBLosa()); libre = base + 1; }
                    for (int y = libre; y <= base + 7; y++) s.bloque(bx, y, bz, AIRE);
                } else if (d <= rMuroI) {
                    // --- muro ---
                    String m = (i / 4) % 2 == 0 ? t.muroA() : t.muroB();
                    boolean ladoVolcan = enZona(i) && lat * ladoCentro(i) > 0;
                    int alto = ladoVolcan ? ALTO_MURO + 3 : ALTO_MURO;
                    for (int y = -1; y <= base - 1; y++) s.bloque(bx, y, bz, t.relleno());
                    for (int y = base; y < base + alto; y++) s.bloque(bx, y, bz, m);
                    for (int y = base + alto; y <= base + 12; y++) s.bloque(bx, y, bz, AIRE);
                } else {
                    // --- pasto de afuera ---
                    boolean ladoVolcan = enZona(i) && lat * ladoCentro(i) > 0;
                    int sube = ladoVolcan ? (int) Math.min(11, (d - rMuroI) * 1.5 + 1) : 0;   // ladera por donde bajan las rocas
                    for (int y = -1; y <= base - 2; y++) s.bloque(bx, y, bz, t.relleno());
                    for (int y = base - 1; y < base - 1 + sube; y++) s.bloque(bx, y, bz, "BLACKSTONE");
                    s.bloque(bx, base - 1 + sube, bz, sube > 0 && ((bx * 31 + bz * 17) & 7) == 0 ? "MAGMA_BLOCK" : t.suelo());
                    for (int y = base + sube; y <= base + 12; y++) s.bloque(bx, y, bz, AIRE);
                }
            }
        portico(s, hr);
        decorar(s, hr);
        if (volcan) {
            cono(s, hr);
            terreno(s, minX, minZ, w, l, dist, hr, rTotal);
        }
    }

    // ------------------------------------------------------------ terreno entre pistas (volcan)

    private double[] fas;

    private double ruidoColinas(double bx, double bz) {
        double v = 0.5 * Math.sin(bx * 0.018 + fas[0]) * Math.sin(bz * 0.015 + fas[1])
                + 0.3 * Math.sin((bx + bz) * 0.037 + fas[2]) + 0.2 * Math.sin((bx - 1.7 * bz) * 0.061 + fas[3]);
        return 0.5 + 0.5 * v;
    }

    private double ruidoLagos(double bx, double bz) {
        double v = 0.6 * Math.sin(bx * 0.011 + fas[4]) * Math.sin(bz * 0.013 + fas[5]) + 0.4 * Math.sin((1.3 * bx - bz) * 0.021 + fas[6]);
        return 0.5 + 0.5 * v;
    }

    private static double suave(double q) {
        q = Math.max(0, Math.min(1, q));
        return q * q * (3 - 2 * q);
    }

    /**
     * Rellena lo que queda adentro de la vuelta (fuera de la pista y del cono): colinas suaves, lagos,
     * pasto cerca del agua y ceniza cerca del volcan, y formaciones de roca de basalto.
     * Cerca de la pista el terreno se une a la altura del asfalto para que no quede ningun escalon.
     */
    private void terreno(Planos.Salida s, int minX, int minZ, int w, int l, float[] dist, double hr, double rTotal) {
        Random rf = new Random(semilla * 7919 + 11);
        fas = new double[8];
        for (int k = 0; k < 8; k++) fas[k] = rf.nextDouble() * Math.PI * 2;
        double rb = rIn - (hr + 2.5 + MARGEN) - 2;
        // radio de la vuelta en cada angulo (la pista rodea el volcan sin cruzarse)
        int bins = 720;
        double[] rh = new double[bins];
        for (int i = 0; i < n; i++) {
            double ang = Math.atan2(z[i] - vcz, x[i] - vcx);
            int b = Math.min(bins - 1, (int) Math.floor((ang + Math.PI) / (2 * Math.PI) * bins));
            rh[b] = Math.max(rh[b], Math.hypot(x[i] - vcx, z[i] - vcz));
        }
        for (int pasada = 0; pasada < 3; pasada++)
            for (int b = 0; b < bins; b++)
                if (rh[b] == 0) rh[b] = Math.max(rh[(b + 1) % bins], rh[(b + bins - 1) % bins]);
        // rejilla de muestras para saber que tan lejos esta la pista
        final int cel = 24;
        int gw = w / cel + 2, gl = l / cel + 2;
        int[] ini = new int[gw * gl + 1];
        for (int i = 0; i < n; i++) ini[((int) Math.floor(x[i]) - minX) / cel * gl + ((int) Math.floor(z[i]) - minZ) / cel + 1]++;
        for (int k = 0; k < gw * gl; k++) ini[k + 1] += ini[k];
        int[] pos = ini.clone(), orden = new int[n];
        for (int i = 0; i < n; i++) orden[pos[((int) Math.floor(x[i]) - minX) / cel * gl + ((int) Math.floor(z[i]) - minZ) / cel]++] = i;
        int minXc = minX, minZc = minZ;
        int ci = (int) Math.round(vcx), cj = (int) Math.round(vcz);
        double rMax = 0;
        for (double v : rh) rMax = Math.max(rMax, v);
        int RR = (int) Math.ceil(rMax);
        for (int bx = ci - RR; bx <= ci + RR; bx++)
            for (int bz = cj - RR; bz <= cj + RR; bz++) {
                int a = bx - minX, b2 = bz - minZ;
                if (a < 0 || b2 < 0 || a >= w || b2 >= l) continue;
                if (dist[a * l + b2] != Float.MAX_VALUE) continue;           // ya es pista
                double dx = bx - vcx, dz = bz - vcz, d = Math.hypot(dx, dz);
                if (d <= rb + 1) continue;                                      // adentro del cono
                int bin = Math.min(bins - 1, (int) Math.floor((Math.atan2(dz, dx) + Math.PI) / (2 * Math.PI) * bins));
                if (d >= rh[bin]) continue;                                     // afuera de la vuelta
                // pista mas cercana
                double dt = 1e9;
                int vi = -1;
                int gx = a / cel, gz = b2 / cel;
                for (int cx = Math.max(0, gx - 2); cx <= Math.min(gw - 1, gx + 2); cx++)
                    for (int cz = Math.max(0, gz - 2); cz <= Math.min(gl - 1, gz + 2); cz++) {
                        int c = cx * gl + cz;
                        for (int q = ini[c]; q < ini[c + 1]; q++) {
                            int i = orden[q];
                            double ex = bx - x[i], ez = bz - z[i];
                            double dd = ex * ex + ez * ez;
                            if (dd < dt) { dt = dd; vi = i; }
                        }
                    }
                dt = vi < 0 ? 1e9 : Math.sqrt(dt);
                double lejos = dt - (hr + extra[Math.max(0, vi)] + 2.5 + MARGEN);   // distancia al borde de lo construido
                double rel = ruidoColinas(bx, bz), lag = ruidoLagos(bx, bz);
                double sColina = 1 + 8 * Math.pow(rel, 1.6);
                double wl = suave((lag - 0.60) / 0.12) * suave((d - rb - 22) / 20.0);
                double hondo = 1 + 3 * suave((lag - 0.66) / 0.1);
                double sup = sColina * (1 - wl) + (-1 - hondo) * wl;
                double q = suave((lejos - 2) / 34.0);
                double pista = vi < 0 ? sup : Math.floor(h[vi]) - 1;
                double S = pista * (1 - q) + sup * q;
                int top = (int) Math.round(S);
                double ruido = (((bx * 73856093L) ^ (bz * 19349663L)) & 1023) / 1024.0;
                if (top <= -2) {
                    s.bloque(bx, top, bz, ruido < 0.5 ? "SAND" : ruido < 0.8 ? "GRAVEL" : "CLAY");
                    for (int y = top + 1; y <= -1; y++) s.bloque(bx, y, bz, "WATER");
                    continue;
                }
                double dr = Math.max(0, Math.min(1, (d - rb) / Math.max(30, rh[bin] - rb)));
                String arriba, abajo = "DIRT";
                if (wl > 0.12 && top <= 1) arriba = ruido < 0.55 ? "SAND" : "GRAVEL";
                else if (dr < 0.25) { arriba = ruido < 0.5 ? "BLACKSTONE" : ruido < 0.8 ? "BASALT" : "COARSE_DIRT"; abajo = "BLACKSTONE"; }
                else if (dr < 0.55) arriba = ruido < 0.30 ? "COARSE_DIRT" : ruido < 0.5 ? "GRAVEL" : "GRASS_BLOCK";
                else arriba = ruido < 0.08 ? "COARSE_DIRT" : "GRASS_BLOCK";
                s.bloque(bx, top, bz, arriba);
                for (int y = Math.max(-1, top - 3); y < top; y++) s.bloque(bx, y, bz, abajo);
                if (arriba.equals("GRASS_BLOCK") && lejos > 4 && ((bx * 7 + bz * 13) & 7) == 0) s.bloque(bx, top + 1, bz, "SHORT_GRASS");
            }
        formaciones(s, minX, minZ, w, l, dist, rb, rh, bins, ini, orden, gw, gl, cel);
    }

    /** Pilares de basalto (grupos de 2 a 5), como organos de roca, sobre el terreno plano entre pistas. */
    private void formaciones(Planos.Salida s, int minX, int minZ, int w, int l, float[] dist, double rb, double[] rh, int bins,
                             int[] ini, int[] orden, int gw, int gl, int cel) {
        int C = 30;
        int ci = (int) Math.round(vcx), cj = (int) Math.round(vcz);
        double rMax = 0;
        for (double v : rh) rMax = Math.max(rMax, v);
        int RR = (int) Math.ceil(rMax);
        for (int cx = Math.floorDiv(ci - RR, C); cx <= Math.floorDiv(ci + RR, C); cx++)
            for (int cz = Math.floorDiv(cj - RR, C); cz <= Math.floorDiv(cj + RR, C); cz++) {
                Random r = new Random(semilla * 1_000_003L + cx * 73856093L + cz * 19349663L);
                if (r.nextDouble() > 0.30) continue;
                int px = cx * C + 4 + r.nextInt(C - 8), pz = cz * C + 4 + r.nextInt(C - 8);
                int a = px - minX, b = pz - minZ;
                if (a < 0 || b < 0 || a >= w || b >= l) continue;
                double dx = px - vcx, dz = pz - vcz, d = Math.hypot(dx, dz);
                if (d < rb + 14) continue;
                int bin = Math.min(bins - 1, (int) Math.floor((Math.atan2(dz, dx) + Math.PI) / (2 * Math.PI) * bins));
                if (d >= rh[bin] - 30) continue;
                if (ruidoLagos(px, pz) > 0.58) continue;                   // no dentro de un lago
                // lejos de la pista
                double dt = 1e9;
                int gx = a / cel, gz = b / cel;
                for (int qx = Math.max(0, gx - 2); qx <= Math.min(gw - 1, gx + 2); qx++)
                    for (int qz = Math.max(0, gz - 2); qz <= Math.min(gl - 1, gz + 2); qz++)
                        for (int q = ini[qx * gl + qz]; q < ini[qx * gl + qz + 1]; q++) {
                            int i = orden[q];
                            dt = Math.min(dt, Math.hypot(px - x[i], pz - z[i]));
                        }
                if (dt < hr0() + EXTRA_ZONA + 2.5 + MARGEN + 26) continue;
                double rel = ruidoColinas(px, pz);
                int sup = (int) Math.round(1 + 8 * Math.pow(rel, 1.6));
                int pilares = 2 + r.nextInt(4);
                for (int k = 0; k < pilares; k++) {
                    int ox = px + (int) Math.round(r.nextGaussian() * 3.2), oz = pz + (int) Math.round(r.nextGaussian() * 3.2);
                    double radio = 1.0 + r.nextDouble() * 1.7;
                    int alto = 5 + r.nextInt(12);
                    int rr = (int) Math.ceil(radio);
                    for (int y = -2; y < alto; y++) {
                        double f = Math.max(0, y) / (double) alto;
                        double rad = radio * (1 - 0.6 * f) + 0.3;
                        for (int ex = -rr; ex <= rr; ex++)
                            for (int ez = -rr; ez <= rr; ez++) {
                                if (ex * ex + ez * ez > rad * rad) continue;
                                double ru = r.nextDouble();
                                String m = y < 2 && ru < 0.10 ? "MAGMA_BLOCK" : ru < 0.55 ? "BASALT" : ru < 0.85 ? "SMOOTH_BASALT" : "BLACKSTONE";
                                s.bloque(ox + ex, sup + y, oz + ez, m);
                            }
                    }
                }
            }
    }

    private double hr0() { return ancho / 2.0; }

    /** El volcan del centro: un cono hueco de basalto con rios de magma y un crater con lago de lava. */
    private void cono(Planos.Salida s, double hr) {
        double rTotal = hr + 2.5 + MARGEN;
        double rb = rIn - rTotal - 2;                 // la base llega justo antes de la pista mas cercana
        if (rb < 20) return;
        double rc = rb * 0.30, pend = 0.9;
        double hBorde = (rb - rc) * pend;
        double piso = Math.max(4, hBorde - 14);       // el crater esta hundido
        Random r = new Random(semilla * 17 + 3);
        int rios = 5 + r.nextInt(3);
        double[] angRio = new double[rios], fRio = new double[rios];
        for (int k = 0; k < rios; k++) {
            angRio[k] = (k + r.nextDouble() * 0.6) * 2 * Math.PI / rios;
            fRio[k] = r.nextDouble() * Math.PI * 2;
        }
        int R = (int) Math.ceil(rb) + 1, ci = (int) Math.round(vcx), cj = (int) Math.round(vcz);
        for (int bx = ci - R; bx <= ci + R; bx++)
            for (int bz = cj - R; bz <= cj + R; bz++) {
                double dx = bx - vcx, dz = bz - vcz, d = Math.hypot(dx, dz);
                if (d > rb) continue;
                double ruido = ((bx * 73856093L) ^ (bz * 19349663L)) & 1023;
                ruido /= 1024.0;
                if (d < rc * 0.78) {
                    // lago de lava en el crater
                    int top = (int) Math.floor(piso);
                    s.bloque(bx, top - 2, bz, "BLACKSTONE");
                    s.bloque(bx, top - 1, bz, "BLACKSTONE");
                    s.bloque(bx, top, bz, "LAVA");
                    continue;
                }
                double H = d >= rc ? (rb - d) * pend : piso + (hBorde - piso) * ((d / rc - 0.78) / 0.22);
                int top = (int) Math.floor(H);
                double ang = Math.atan2(dz, dx);
                boolean rio = false;
                for (int k = 0; k < rios && !rio; k++) {
                    double da = Math.abs(Math.IEEEremainder(ang - angRio[k] - 0.07 * Math.sin(d / 9 + fRio[k]), 2 * Math.PI));
                    if (d * da <= 1.5 && d > rc * 0.9) rio = true;
                }
                String arriba;
                if (rio) arriba = "MAGMA_BLOCK";
                else if (d < rc * 1.12) arriba = ruido < 0.30 ? "MAGMA_BLOCK" : ruido < 0.6 ? "OBSIDIAN" : "BLACKSTONE";
                else arriba = ruido < 0.05 ? "MAGMA_BLOCK" : ruido < 0.45 ? "BLACKSTONE" : ruido < 0.78 ? "BASALT" : "SMOOTH_BASALT";
                s.bloque(bx, top, bz, arriba);
                for (int y = Math.max(-1, top - 3); y < top; y++) s.bloque(bx, y, bz, "BLACKSTONE");
                if (top < 3) for (int y = -1; y < top; y++) s.bloque(bx, y, bz, "BLACKSTONE");
            }
    }

    /** Glazed terracotta magenta: la flecha apunta hacia donde se corre. */
    private String flecha(int i, String color) {
        double ax = tx[mod(i)], az = tz[mod(i)];
        String haciaDonde;
        if (Math.abs(ax) > Math.abs(az)) haciaDonde = ax > 0 ? "east" : "west";
        else haciaDonde = az > 0 ? "south" : "north";
        // la flecha de este bloque apunta al lado contrario de su "facing"
        String facing = switch (haciaDonde) {
            case "east" -> "west";
            case "west" -> "east";
            case "south" -> "north";
            default -> "south";
        };
        return color + "_GLAZED_TERRACOTTA[facing=" + facing + "]";
    }

    /** Arco de meta a cuadros sobre la pista. */
    private void portico(Planos.Salida s, double hr) {
        int i = PORTICO;
        double ext = hr + 3;
        int alto = 8;
        for (double lat = -ext; lat <= ext; lat += 0.5) {
            int bx = (int) Math.round(x[i] + nx(i) * lat), bz = (int) Math.round(z[i] + nz(i) * lat);
            boolean pilar = Math.abs(lat) >= ext - 1.01;
            if (pilar) {
                for (int y = 0; y < alto + 2; y++) s.bloque(bx, y, bz, "CHISELED_QUARTZ_BLOCK");
            } else {
                int c = (int) Math.floor(lat + 100);
                s.bloque(bx, alto, bz, c % 2 == 0 ? "BLACK_CONCRETE" : "WHITE_CONCRETE");
                s.bloque(bx, alto + 1, bz, c % 2 == 0 ? "WHITE_CONCRETE" : "BLACK_CONCRETE");
            }
        }
    }

    /** Arboles, cactus o faroles a los lados (no tocan la pista). */
    private void decorar(Planos.Salida s, double hr) {
        Random r = new Random(semilla * 31 + 7);
        for (int i = 30; i < n - 30; i += 38) {
            int lado = (i / 38) % 2 == 0 ? 1 : -1;
            double lat = lado * (hr + 2.5 + MARGEN / 2.0 + 0.5);
            int bx = (int) Math.round(x[i] + nx(i) * lat), bz = (int) Math.round(z[i] + nz(i) * lat);
            int base = (int) Math.floor(h[i]);
            switch (tema.deco()) {
                case "cactus" -> {
                    int alto = 2 + r.nextInt(3);
                    for (int y = 0; y < alto; y++) s.bloque(bx, base + y, bz, "CACTUS");
                }
                case "brasa" -> {
                    int alto = 2 + r.nextInt(3);
                    for (int y = 0; y < alto; y++) s.bloque(bx, base + y, bz, "BASALT");
                    s.bloque(bx, base + alto, bz, "MAGMA_BLOCK");
                }
                case "farol" -> {
                    for (int y = 0; y < 4; y++) s.bloque(bx, base + y, bz, "POLISHED_BLACKSTONE_WALL");
                    s.bloque(bx, base + 4, bz, "SHROOMLIGHT");
                }
                case "abeto" -> {
                    int alto = 5 + r.nextInt(3);
                    for (int y = 0; y < alto; y++) s.bloque(bx, base + y, bz, "SPRUCE_LOG");
                    for (int y = 2; y <= alto; y++) {
                        int rad = y >= alto - 1 ? 0 : (alto - y + 1) / 2;
                        for (int ax = -rad; ax <= rad; ax++)
                            for (int az = -rad; az <= rad; az++) {
                                if ((ax != 0 || az != 0) && Math.abs(ax) + Math.abs(az) <= rad + 0)
                                    s.bloque(bx + ax, base + y, bz + az, "SPRUCE_LEAVES[persistent=true]");
                            }
                    }
                    s.bloque(bx, base + alto, bz, "SPRUCE_LEAVES[persistent=true]");
                }
                default -> {
                    int alto = 4 + r.nextInt(2);
                    for (int y = 0; y < alto; y++) s.bloque(bx, base + y, bz, "OAK_LOG");
                    for (int y = alto - 2; y <= alto + 1; y++) {
                        int rad = y >= alto ? 1 : 2;
                        for (int ax = -rad; ax <= rad; ax++)
                            for (int az = -rad; az <= rad; az++) {
                                if (ax == 0 && az == 0 && y < alto) continue;
                                if (Math.abs(ax) == rad && Math.abs(az) == rad && (y == alto + 1 || r.nextBoolean())) continue;
                                s.bloque(bx + ax, base + y, bz + az, "OAK_LEAVES[persistent=true]");
                            }
                    }
                }
            }
        }
    }

    /** Resumen para el chat. */
    public String resumen(double bps) {
        double hmax = 0;
        for (double v : h) hmax = Math.max(hmax, v);
        double seg = n / bps;
        return String.format(Locale.ROOT, "largo %d bloques, ~%d:%02d por vuelta, ancho %d, curva mas cerrada r=%.0f, desnivel %.1f, %d filas de cajas, %d turbos, %d saltos sobre lava%s",
                n, (int) seg / 60, (int) seg % 60, ancho, radioMin, hmax, cajas.length, turbos.size(), saltos.size(),
                volcan ? String.format(Locale.ROOT, ", volcan de radio %.0f%s", rIn - (ancho / 2.0 + 2.5 + MARGEN) - 2,
                        zonaDesde >= 0 ? ", zona de rocas de " + (zonaHasta - zonaDesde + 1) + " bloques" : "") : "");
    }
}
