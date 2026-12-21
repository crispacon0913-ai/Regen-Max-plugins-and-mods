package com.lostworld.carros;

/**
 * Fisica arcade del carro, sin nada de Bukkit (se prueba fuera del servidor).
 * Posicion = centro de abajo del carro. yaw como Minecraft: 0 = sur (+Z), 90 = oeste (-X).
 * La carroceria se aproxima con varias cajas cuadradas (lado = ancho) puestas a lo largo del carro.
 */
public final class Fisica {

    /** El mundo: dice si una caja choca con algo solido. */
    public interface Mundo {
        boolean choca(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
    }

    /** Teclas del conductor en este tick. */
    public static final class Teclas {
        public boolean adelante, atras, izquierda, derecha, salto, turbo;
    }

    public final Ajustes a;
    public final double ancho, alto, largo;

    public double x, y, z;
    public float yaw;
    public double vx, vy, vz;
    public boolean enSuelo;
    public double turbo = 1.0;          // 0..1
    public boolean usandoTurbo;
    public boolean derrapando;
    public double giro;                 // -1..1 (izquierda positivo), para las ruedas
    public boolean choqueFuerte;        // pared golpeada este tick con velocidad
    private boolean saltoAntes;
    /** true en el modo carreras: salto mas alto, con margen al despegar y al aterrizar. */
    public boolean carrera;
    private int coyote, buffer, mantener;
    // voltereta (doble salto estilo Rocket League)
    public static final int VOLTERETA_TICKS = 13;
    public boolean dobleSalto;          // hay segundo salto disponible
    public int volteretaTicks;          // >0 = girando
    public double volteretaX, volteretaZ; // direccion local (izquierda, adelante)
    // manejo por paredes (estilo Rocket League). Solo paredes rectas (caras norte/sur/este/oeste).
    public int nX, nZ;                  // normal de la pared (apunta lejos de la pared); 0,0 = piso
    public double anguloPared;          // grados dentro del plano: 0 = hacia arriba
    public double vU, vT;               // velocidad en el plano: arriba, de lado
    private int sinPared;               // ticks seguidos sin pared detras (borde)
    public double factorVel = 1.0;      // carreras: multiplica la velocidad maxima (poderes, rayo)

    public Fisica(Ajustes a, double ancho, double alto, double largo) {
        this.a = a;
        this.ancho = ancho;
        this.alto = alto;
        this.largo = Math.max(largo, ancho);
    }

    public double adelanteX() { return -Math.sin(Math.toRadians(yaw)); }
    public double adelanteZ() { return Math.cos(Math.toRadians(yaw)); }

    /** Velocidad en la direccion del carro (negativa = reversa). */
    public double velocidad() { return vx * adelanteX() + vz * adelanteZ(); }

    public boolean enPared() { return nX != 0 || nZ != 0; }

    /** Rapidez total "de piso o pared" (para el tablero y el sonido). */
    public double rapidez() { return enPared() ? Math.hypot(vU, vT) : Math.hypot(vx, vz); }

    // --- base del carro en el mundo (izquierda, arriba, adelante) ---
    public double[] arriba3() { return enPared() ? new double[]{nX, 0, nZ} : new double[]{0, 1, 0}; }

    public double[] adelante3() {
        if (!enPared()) return new double[]{adelanteX(), 0, adelanteZ()};
        double th = Math.toRadians(anguloPared);
        double tx = -nZ, tz = nX;
        return new double[]{tx * Math.sin(th), Math.cos(th), tz * Math.sin(th)};
    }

    public double[] izquierda3() {
        double[] u = arriba3(), f = adelante3();
        return new double[]{u[1] * f[2] - u[2] * f[1], u[2] * f[0] - u[0] * f[2], u[0] * f[1] - u[1] * f[0]};
    }

    /** Velocidad del carro en el mundo. */
    public double[] velocidad3() {
        if (!enPared()) return new double[]{vx, vy, vz};
        return new double[]{-nZ * vT, vU, nX * vT};
    }

    private static float yawDe(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    public void tick(Teclas t, Mundo m) {
        if (enPared()) {
            tickPared(t, m);
            return;
        }
        choqueFuerte = false;
        enSuelo = choca(m, x, y - 0.04, z, yaw);

        double fx = adelanteX(), fz = adelanteZ();
        double v = vx * fx + vz * fz;              // hacia adelante
        double lx = vx - fx * v, lz = vz - fz * v; // de lado

        // --- motor ---
        int gas = (t.adelante ? 1 : 0) - (t.atras ? 1 : 0);
        double control = enSuelo ? 1.0 : a.controlAire;
        usandoTurbo = t.turbo && turbo > 0.0001 && gas >= 0;
        if (usandoTurbo) {
            turbo = Math.max(0, turbo - a.turboGasto);
            if (v < a.turboVelocidadMax) v = Math.min(a.turboVelocidadMax, v + a.turboAceleracion);
        } else {
            turbo = Math.min(1, turbo + a.turboRecarga);
        }
        if (enSuelo) {
            if (gas > 0 && !usandoTurbo) {
                if (v < 0) v = Math.min(0, v + a.freno);
                else if (v < a.velocidadMax * factorVel) v = Math.min(a.velocidadMax * factorVel, v + a.aceleracion * (1.0 - 0.6 * v / (a.velocidadMax * factorVel)));
                else v *= 0.98; // venia con turbo: baja suave
            } else if (gas < 0) {
                if (v > 0.02) v = Math.max(0, v - a.freno);
                else v = Math.max(-a.reversaMax, v - a.aceleracion * 0.7);
            } else if (!usandoTurbo) {
                v *= a.friccion;
                if (Math.abs(v) < 0.003) v = 0;
            }
        } else {
            v *= 0.995;
        }

        // --- direccion ---
        int volante = (t.izquierda ? 1 : 0) - (t.derecha ? 1 : 0);
        giro += (volante - giro) * 0.35;
        double rapidez = Math.abs(v);
        double factor = Math.min(1.0, rapidez / a.giroVelocidadPlena);
        if (rapidez > a.velocidadMax * 0.6) factor *= 1.0 - (1.0 - a.giroAltaVelocidad) * Math.min(1.0, (rapidez - a.velocidadMax * 0.6) / (a.velocidadMax * 0.6));
        derrapando = a.espacioDerrape && t.salto && enSuelo && rapidez > 0.25;
        double giroMax = a.giroMax * (derrapando ? 1.6 : 1.0);
        if (!enSuelo) factor = Math.max(factor, 0.5); // en el aire se puede orientar un poco aunque vaya lento
        float dYaw = (float) (-volante * giroMax * factor * Math.signum(v == 0 ? 1 : v) * control);
        if (dYaw != 0) {
            float nuevo = yaw + dYaw;
            if (!choca(m, x, y + 0.01, z, nuevo)) yaw = nuevo;
        }

        // --- agarre (lo de lado se pierde rapido salvo al derrapar) ---
        double agarre = enSuelo ? (derrapando ? a.agarreDerrape : a.agarre) : 0.02;
        lx *= (1.0 - agarre);
        lz *= (1.0 - agarre);
        fx = adelanteX();
        fz = adelanteZ();
        vx = fx * v + lx;
        vz = fz * v + lz;

        // --- salto, doble salto y voltereta ---
        boolean saltoNuevo = t.salto && !saltoAntes;
        saltoAntes = t.salto;
        if (volteretaTicks > 0) volteretaTicks--;
        if (enSuelo) dobleSalto = true;
        if (carrera) {
            saltoCarrera(t, saltoNuevo);
        } else if (!a.espacioDerrape && saltoNuevo) {
            if (enSuelo) {
                vy = a.salto;
                enSuelo = false;
            } else if (dobleSalto) {
                dobleSalto = false;
                int dz2 = (t.adelante ? 1 : 0) - (t.atras ? 1 : 0);
                int dx2 = (t.izquierda ? 1 : 0) - (t.derecha ? 1 : 0);
                if (dz2 != 0 || dx2 != 0) {
                    double n = Math.hypot(dx2, dz2);
                    volteretaX = dx2 / n;
                    volteretaZ = dz2 / n;
                    volteretaTicks = VOLTERETA_TICKS;
                    double izx = Math.cos(Math.toRadians(yaw)), izz = Math.sin(Math.toRadians(yaw));
                    vx += (adelanteX() * volteretaZ + izx * volteretaX) * a.volteretaImpulso;
                    vz += (adelanteZ() * volteretaZ + izz * volteretaX) * a.volteretaImpulso;
                    if (vy < 0) vy = 0;
                    vy += 0.06;
                } else {
                    vy = Math.max(vy, a.salto * 0.85);
                }
            }
        }
        vy -= a.gravedad;
        vy *= 0.98;
        if (enSuelo && vy < 0) vy = Math.max(vy, -0.1);

        mover(m);
    }

    /**
     * Salto de carreras: sube mas (0.85 de empuje, mas si vas rapido), se puede apretar un poco antes de aterrizar
     * o un poco despues de salir del borde (cuesta/losa), y mantener el boton lo sube un poco mas.
     * Sin doble salto ni voltereta (en pista solo estorbaban).
     */
    private void saltoCarrera(Teclas t, boolean saltoNuevo) {
        if (enSuelo) coyote = a.carreraCoyote;
        else if (coyote > 0) coyote--;
        if (saltoNuevo) buffer = a.carreraBuffer;
        else if (buffer > 0) buffer--;
        dobleSalto = false;
        if (buffer > 0 && coyote > 0 && vy <= 0.15) {
            vy = a.carreraSalto + Math.min(1.0, Math.hypot(vx, vz) / Math.max(0.1, a.velocidadMax)) * a.carreraSaltoVelocidad;
            enSuelo = false;
            coyote = 0;
            buffer = 0;
            mantener = a.carreraMantenerTicks;
        }
        if (mantener > 0) {
            if (t.salto && vy > 0.05) {
                vy += a.gravedad * (1.0 - a.carreraMantener); // pesa menos mientras sigues apretando
                mantener--;
            } else {
                mantener = 0;
            }
        }
    }

    /** Placa de salto de la pista: despega ya, con empuje fijo y una velocidad minima hacia adelante. */
    public void impulsoPlaca() {
        if (enPared()) return;
        vy = a.carreraSaltoPlaca;
        enSuelo = false;
        coyote = 0;
        buffer = 0;
        mantener = a.carreraMantenerTicks;
        double v = velocidad();
        if (v < a.carreraVelocidadPlaca) {
            vx += adelanteX() * (a.carreraVelocidadPlaca - v);
            vz += adelanteZ() * (a.carreraVelocidadPlaca - v);
        }
    }

    private void mover(Mundo m) {
        double dist = Math.max(Math.max(Math.abs(vx), Math.abs(vz)), Math.abs(vy));
        int pasos = Math.max(1, (int) Math.ceil(dist / 0.4));
        double sx = vx / pasos, sy = vy / pasos, sz = vz / pasos;
        boolean pegoX = false, pegoZ = false;
        for (int i = 0; i < pasos; i++) {
            // vertical
            if (sy != 0) {
                if (!choca(m, x, y + sy, z, yaw)) {
                    y += sy;
                } else {
                    // acercarse al contacto
                    double lo = 0, hi = 1;
                    for (int k = 0; k < 6; k++) {
                        double mid = (lo + hi) / 2;
                        if (choca(m, x, y + sy * mid, z, yaw)) hi = mid; else lo = mid;
                    }
                    y += sy * lo;
                    if (sy < 0) enSuelo = true;
                    vy = 0;
                    sy = 0;
                }
            }
            // horizontal X
            if (!pegoX && sx != 0) {
                if (!choca(m, x + sx, y, z, yaw)) x += sx;
                else if (!subir(m, sx, 0)) pegoX = true;
            }
            if (!pegoZ && sz != 0) {
                if (!choca(m, x, y, z + sz, yaw)) z += sz;
                else if (!subir(m, 0, sz)) pegoZ = true;
            }
        }
        double antes = Math.hypot(vx, vz);
        if (pegoX || pegoZ) {
            int wnx = pegoX ? (vx > 0 ? -1 : 1) : 0;
            int wnz = pegoZ ? (vz > 0 ? -1 : 1) : 0;
            if (wnx != 0 && wnz != 0) {
                if (Math.abs(vx) >= Math.abs(vz)) wnz = 0;
                else wnx = 0;
            }
            if (a.paredActivado && entrarPared(m, wnx, wnz, antes)) return;
        }
        if (pegoX) vx = -vx * a.rebotePared;
        if (pegoZ) vz = -vz * a.rebotePared;
        if ((pegoX || pegoZ) && antes > 0.5) choqueFuerte = true;
    }

    // ================================================================== pared

    /** Al chocar de frente y con velocidad contra una pared alta, el carro se sube y sigue por ella. */
    private boolean entrarPared(Mundo m, int wnx, int wnz, double sp) {
        if (wnx == 0 && wnz == 0) return false;
        if (sp < a.paredSubirMin) return false;
        double into = -(vx * wnx + vz * wnz);
        if (into < sp * 0.6) return false;                 // la rozo, no le pego de frente
        // la pared esta a largo/2 del centro; debe seguir 2 bloques mas arriba
        double cx = x - wnx * (largo / 2 + 0.5), cz = z - wnz * (largo / 2 + 0.5);
        if (!m.choca(cx - 0.3, y + 1.5, cz - 0.3, cx + 0.3, y + 2.3, cz + 0.3)) return false;
        int viejoNX = nX, viejoNZ = nZ;
        double viejoX = x, viejoZ = z;
        double vvx = vx, vvy = vy, vvz = vz;
        nX = wnx;
        nZ = wnz;
        // el centro pasa a estar sobre la cara de la pared
        x -= wnx * (largo / 2);
        z -= wnz * (largo / 2);
        double tx = -nZ, tz = nX;
        vT = vx * tx + vz * tz;
        vU = into * 0.85 + Math.max(0, vy) * 0.5;
        anguloPared = Math.toDegrees(Math.atan2(vT, Math.max(0.05, vU)));
        vx = vy = vz = 0;
        // que el carro quepa ahi parado contra la pared
        boolean cabe = false;
        for (double sube = 0.1; sube <= largo / 2 + 0.6; sube += 0.15) {
            if (!chocaPared(m, x, y + sube, z)) {
                y += sube;
                cabe = true;
                break;
            }
        }
        if (!cabe) {
            nX = viejoNX;
            nZ = viejoNZ;
            x = viejoX;
            z = viejoZ;
            vx = vvx;
            vy = vvy;
            vz = vvz;
            return false;
        }
        sinPared = 0;
        enSuelo = false;
        return true;
    }

    private void tickPared(Teclas t, Mundo m) {
        choqueFuerte = false;
        derrapando = false;
        enSuelo = false;
        double tx = -nZ, tz = nX;
        double th = Math.toRadians(anguloPared);
        double fU = Math.cos(th), fT = Math.sin(th);
        double v = vU * fU + vT * fT;
        double lU = vU - fU * v, lT = vT - fT * v;

        int gas = (t.adelante ? 1 : 0) - (t.atras ? 1 : 0);
        usandoTurbo = t.turbo && turbo > 0.0001 && gas >= 0;
        if (usandoTurbo) {
            turbo = Math.max(0, turbo - a.turboGasto);
            if (v < a.turboVelocidadMax) v = Math.min(a.turboVelocidadMax, v + a.turboAceleracion);
        } else {
            turbo = Math.min(1, turbo + a.turboRecarga);
        }
        if (gas > 0 && !usandoTurbo) {
            if (v < a.velocidadMax * factorVel) v = Math.min(a.velocidadMax * factorVel, v + a.aceleracion);
        } else if (gas < 0) {
            v = Math.max(-a.reversaMax, v - a.freno);
        } else if (!usandoTurbo) {
            v *= a.friccion;
        }

        int volante = (t.izquierda ? 1 : 0) - (t.derecha ? 1 : 0);
        giro += (volante - giro) * 0.35;
        double factor = Math.min(1.0, Math.abs(v) / a.giroVelocidadPlena);
        anguloPared += volante * a.giroMax * factor * Math.signum(v == 0 ? 1 : v);
        th = Math.toRadians(anguloPared);
        fU = Math.cos(th);
        fT = Math.sin(th);

        lU *= (1 - a.agarre);
        lT *= (1 - a.agarre);
        vU = fU * v + lU;
        vT = fT * v + lT;
        vU -= a.gravedad * a.paredGravedad;   // la gravedad tira hacia abajo tambien en la pared

        boolean saltoNuevo = t.salto && !saltoAntes;
        saltoAntes = t.salto;
        if (volteretaTicks > 0) volteretaTicks--;
        if (saltoNuevo) {
            salirPared(true);
            return;
        }
        if (Math.hypot(vU, vT) < a.paredDespegarMin && gas <= 0) {
            salirPared(false);
            return;
        }

        double dist = Math.max(Math.abs(vU), Math.abs(vT));
        int pasos = Math.max(1, (int) Math.ceil(dist / 0.4));
        double sU = vU / pasos, sT = vT / pasos;
        boolean pegoT = false;
        for (int i = 0; i < pasos; i++) {
            if (sU != 0) {
                if (!chocaPared(m, x, y + sU, z)) y += sU;
                else {
                    if (sU < 0) {        // toco el piso: vuelve a manejar normal
                        aterrizar();
                        return;
                    }
                    vU = 0;
                    sU = 0;
                }
            }
            if (!pegoT && sT != 0) {
                double nx2 = x + tx * sT, nz2 = z + tz * sT;
                if (!chocaPared(m, nx2, y, nz2)) {
                    x = nx2;
                    z = nz2;
                } else pegoT = true;
            }
        }
        if (pegoT) vT = -vT * a.rebotePared;

        // seguir pegado: si ya no hay pared detras (borde de arriba), se despega
        if (hayPared(m, 0.35)) sinPared = 0;
        else if (++sinPared > 1) {
            salirPared(false);
            return;
        }
        if (!hayPared(m, 0.1)) {   // hueco chico: acercarse
            x -= nX * 0.04;
            z -= nZ * 0.04;
        }
        dobleSalto = true;
    }

    private void aterrizar() {
        double tx = -nZ, tz = nX;
        double hvx = tx * vT, hvz = tz * vT;
        float nuevoYaw = Math.hypot(hvx, hvz) > 0.12 ? yawDe(hvx, hvz) : yawDe(nX, nZ);
        // el centro vuelve a estar lejos de la pared, para que la caja horizontal no quede adentro
        x += nX * (largo / 2 + 0.05);
        z += nZ * (largo / 2 + 0.05);
        vx = hvx;
        vz = hvz;
        vy = 0;
        yaw = nuevoYaw;
        nX = 0;
        nZ = 0;
        enSuelo = true;
    }

    /** Despegarse de la pared: con salto empuja hacia afuera, sin salto solo se cae. */
    private void salirPared(boolean salto) {
        double tx = -nZ, tz = nX;
        x += nX * (largo / 2 + 0.05);
        z += nZ * (largo / 2 + 0.05);
        vx = tx * vT + nX * (salto ? a.paredSalto : 0.08);
        vz = tz * vT + nZ * (salto ? a.paredSalto : 0.08);
        vy = vU * (salto ? 1.0 : 0.85);
        if (salto) vy = Math.max(vy, 0.12);
        double hs = Math.hypot(vx, vz);
        yaw = hs > 0.12 ? yawDe(vx, vz) : yawDe(nX, nZ);
        nX = 0;
        nZ = 0;
        enSuelo = false;
        dobleSalto = true;  // desde la pared todavia queda la voltereta
    }

    /** True si el carro, pegado a la pared en (px,py,pz) con anguloPared, choca con bloques. */
    private boolean chocaPared(Mundo m, double px, double py, double pz) {
        double th = Math.toRadians(anguloPared);
        double fU = Math.cos(th), fT = Math.sin(th);
        double tx = -nZ, tz = nX;
        double h = ancho / 2 - 0.001;
        double resto = (largo - ancho) / 2;
        int n = Math.max(1, (int) Math.ceil((largo - ancho) / (ancho * 0.75)) + 1);
        for (int i = 0; i < n; i++) {
            double off = n == 1 ? 0 : -resto + (2 * resto) * i / (n - 1);
            double cy = py + fU * off;
            double cx = px + tx * (fT * off);
            double cz = pz + tz * (fT * off);
            double x0, x1, z0, z1;
            if (nX != 0) {
                x0 = nX > 0 ? cx + 0.001 : cx - alto;
                x1 = nX > 0 ? cx + alto : cx - 0.001;
                z0 = cz - h;
                z1 = cz + h;
            } else {
                z0 = nZ > 0 ? cz + 0.001 : cz - alto;
                z1 = nZ > 0 ? cz + alto : cz - 0.001;
                x0 = cx - h;
                x1 = cx + h;
            }
            if (m.choca(x0, cy - h, z0, x1, cy + h, z1)) return true;
        }
        return false;
    }

    /** Hay pared (bloques) justo detras del carro, hasta la hondura dada. */
    private boolean hayPared(Mundo m, double hondura) {
        double h = ancho * 0.35;
        double x0, x1, z0, z1;
        if (nX != 0) {
            x0 = nX > 0 ? x - hondura : x - 0.02;
            x1 = nX > 0 ? x + 0.02 : x + hondura;
            z0 = z - h;
            z1 = z + h;
        } else {
            z0 = nZ > 0 ? z - hondura : z - 0.02;
            z1 = nZ > 0 ? z + 0.02 : z + hondura;
            x0 = x - h;
            x1 = x + h;
        }
        return m.choca(x0, y - h, z0, x1, y + h, z1);
    }

    /** Intenta subir un escalon (bloque, losa, escalera) y quedar apoyado arriba. */
    private boolean subir(Mundo m, double dx, double dz) {
        if (!enSuelo && vy > 0) return false;
        if (a.escalon <= 0) return false;
        if (choca(m, x, y + a.escalon, z, yaw)) return false;             // techo encima
        if (choca(m, x + dx, y + a.escalon, z + dz, yaw)) return false;   // muy alto
        double ny = y + a.escalon;
        // bajar hasta tocar
        for (int k = 0; k < 20; k++) {
            double prueba = ny - 0.05;
            if (prueba < y || choca(m, x + dx, prueba, z + dz, yaw)) break;
            ny = prueba;
        }
        if (choca(m, x + dx, ny, z + dz, yaw)) return false;
        x += dx;
        z += dz;
        y = ny;
        return true;
    }

    /** True si el carro, puesto en (px,py,pz) mirando a yaw, choca con el mundo. */
    public boolean choca(Mundo m, double px, double py, double pz, float yaw) {
        double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
        double h = ancho / 2 - 0.001;
        double resto = (largo - ancho) / 2;
        int n = Math.max(1, (int) Math.ceil((largo - ancho) / (ancho * 0.75)) + 1);
        for (int i = 0; i < n; i++) {
            double off = n == 1 ? 0 : -resto + (2 * resto) * i / (n - 1);
            double cx = px + fx * off, cz = pz + fz * off;
            if (m.choca(cx - h, py + 0.001, cz - h, cx + h, py + alto, cz + h)) return true;
        }
        return false;
    }
}
