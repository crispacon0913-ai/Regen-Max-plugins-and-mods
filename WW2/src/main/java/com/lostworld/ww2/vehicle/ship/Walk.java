package com.lostworld.ww2.vehicle.ship;

import org.bukkit.block.data.Bisected;

import java.util.ArrayList;
import java.util.List;

/**
 * Caminar sobre la forma guardada del barco, sin bloques: la misma idea que el movimiento de un jugador (cajas que
 * chocan eje por eje, subir escalones de medio bloque, gravedad), pero contra las celdas del barco en sus propias
 * coordenadas. Asi funciona con el barco girado en cualquier angulo.
 * <p>
 * Todo va en "espacio de celdas": la celda (x, y, z) ocupa de x a x+1, etc. Los pies del jugador son el centro abajo.
 */
public final class Walk {
    public static final double HALF = 0.3, HEIGHT = 1.8, STEP = 0.6;

    private Walk() {}

    public static final class Result {
        public double x, y, z;
        public boolean ground, hitX, hitY, hitZ;
    }

    /** Las cajas solidas de una celda (en espacio de celdas). */
    static void boxes(Hull.Cell c, int x, int y, int z, List<double[]> out) {
        if (c == null || c.shape() == null) return;
        switch (c.shape()) {
            case FULL -> out.add(box(x, y, z, 0, 0, 0, 1, 1, 1));
            case BOTTOM -> out.add(box(x, y, z, 0, 0, 0, 1, 0.5, 1));
            case TOP -> out.add(box(x, y, z, 0, 0.5, 0, 1, 1, 1));
            case STAIRS -> {
                boolean top = c.half() == Bisected.Half.TOP;
                out.add(top ? box(x, y, z, 0, 0.5, 0, 1, 1, 1) : box(x, y, z, 0, 0, 0, 1, 0.5, 1));
                double y0 = top ? 0 : 0.5, y1 = top ? 0.5 : 1;
                // la parte alta (o baja, si esta al reves) va del lado hacia donde mira la escalera
                switch (c.facing() == null ? org.bukkit.block.BlockFace.NORTH : c.facing()) {
                    case NORTH -> out.add(box(x, y, z, 0, y0, 0, 1, y1, 0.5));
                    case SOUTH -> out.add(box(x, y, z, 0, y0, 0.5, 1, y1, 1));
                    case WEST -> out.add(box(x, y, z, 0, y0, 0, 0.5, y1, 1));
                    default -> out.add(box(x, y, z, 0.5, y0, 0, 1, y1, 1));
                }
            }
        }
    }

    private static double[] box(int x, int y, int z, double a, double b, double c, double d, double e, double f) {
        return new double[]{x + a, y + b, z + c, x + d, y + e, z + f};
    }

    /** Todas las cajas del barco que tocan esa zona. */
    static List<double[]> gather(Hull.Facing f, double x1, double y1, double z1, double x2, double y2, double z2) {
        List<double[]> out = new ArrayList<>();
        int ax = (int) Math.floor(x1) - 1, bx = (int) Math.floor(x2) + 1;
        int ay = (int) Math.floor(y1) - 1, by = (int) Math.floor(y2) + 1;
        int az = (int) Math.floor(z1) - 1, bz = (int) Math.floor(z2) + 1;
        if ((long) (bx - ax + 1) * (by - ay + 1) * (bz - az + 1) > 4096) return out;
        for (int x = ax; x <= bx; x++)
            for (int y = ay; y <= by; y++)
                for (int z = az; z <= bz; z++) boxes(f.at(x, y, z), x, y, z, out);
        return out;
    }

    private static final double EPS = 1e-7;

    private static double clipY(List<double[]> bs, double[] me, double d) {
        for (double[] b : bs) {
            if (me[3] <= b[0] + EPS || me[0] >= b[3] - EPS || me[5] <= b[2] + EPS || me[2] >= b[5] - EPS) continue;
            if (d > 0 && me[4] <= b[1] + EPS) d = Math.min(d, b[1] - me[4]);
            else if (d < 0 && me[1] >= b[4] - EPS) d = Math.max(d, b[4] - me[1]);
        }
        return d;
    }

    private static double clipX(List<double[]> bs, double[] me, double d) {
        for (double[] b : bs) {
            if (me[4] <= b[1] + EPS || me[1] >= b[4] - EPS || me[5] <= b[2] + EPS || me[2] >= b[5] - EPS) continue;
            if (d > 0 && me[3] <= b[0] + EPS) d = Math.min(d, b[0] - me[3]);
            else if (d < 0 && me[0] >= b[3] - EPS) d = Math.max(d, b[3] - me[0]);
        }
        return d;
    }

    private static double clipZ(List<double[]> bs, double[] me, double d) {
        for (double[] b : bs) {
            if (me[3] <= b[0] + EPS || me[0] >= b[3] - EPS || me[4] <= b[1] + EPS || me[1] >= b[4] - EPS) continue;
            if (d > 0 && me[5] <= b[2] + EPS) d = Math.min(d, b[2] - me[5]);
            else if (d < 0 && me[2] >= b[5] - EPS) d = Math.max(d, b[5] - me[2]);
        }
        return d;
    }

    private static void shift(double[] me, double dx, double dy, double dz) {
        me[0] += dx;
        me[3] += dx;
        me[1] += dy;
        me[4] += dy;
        me[2] += dz;
        me[5] += dz;
    }

    private static double[] body(double x, double y, double z) {
        return new double[]{x - HALF, y, z - HALF, x + HALF, y + HEIGHT, z + HALF};
    }

    /** Mueve los pies (x, y, z) lo que pide (dx, dy, dz), chocando con el barco y subiendo escalones bajos. */
    public static Result move(Hull.Facing f, double x, double y, double z, double dx, double dy, double dz, boolean wasGround) {
        List<double[]> bs = gather(f, x - HALF - Math.abs(dx), y - Math.abs(dy) - 0.1, z - HALF - Math.abs(dz),
                x + HALF + Math.abs(dx), y + HEIGHT + Math.abs(dy) + STEP, z + HALF + Math.abs(dz));
        double[] me = body(x, y, z);
        double my = clipY(bs, me, dy);
        shift(me, 0, my, 0);
        double mx, mz;
        if (Math.abs(dx) >= Math.abs(dz)) {
            mx = clipX(bs, me, dx);
            shift(me, mx, 0, 0);
            mz = clipZ(bs, me, dz);
            shift(me, 0, 0, mz);
        } else {
            mz = clipZ(bs, me, dz);
            shift(me, 0, 0, mz);
            mx = clipX(bs, me, dx);
            shift(me, mx, 0, 0);
        }
        boolean ground = dy != my && dy < 0;
        // escalon: si choco de costado estando en el piso, prueba subir hasta medio bloque y seguir
        if ((mx != dx || mz != dz) && (wasGround || ground)) {
            double[] st = body(x, y, z);
            double up = clipY(bs, st, STEP);
            shift(st, 0, up, 0);
            double sx = clipX(bs, st, dx);
            shift(st, sx, 0, 0);
            double sz = clipZ(bs, st, dz);
            shift(st, 0, 0, sz);
            double down = clipY(bs, st, -up + Math.min(0, dy));
            shift(st, 0, down, 0);
            if (sx * sx + sz * sz > mx * mx + mz * mz + 1e-9) {
                me = st;
                mx = sx;
                mz = sz;
                my = up + down;
                ground = true;
            }
        }
        Result r = new Result();
        r.x = (me[0] + me[3]) / 2;
        r.y = me[1];
        r.z = (me[2] + me[5]) / 2;
        r.ground = ground;
        r.hitX = mx != dx;
        r.hitZ = mz != dz;
        r.hitY = my != dy;
        return r;
    }

    /**
     * El piso bajo esos pies: la caja mas alta debajo (hasta {@code below} bloques mas abajo, o un escalon mas
     * arriba), con lugar para el cuerpo encima. NaN = no hay barco bajo los pies.
     */
    public static double support(Hull.Facing f, double x, double y, double z, double below) {
        List<double[]> bs = gather(f, x - HALF, y - below - 1, z - HALF, x + HALF, y + HEIGHT + STEP, z + HALF);
        double best = Double.NaN;
        for (double[] b : bs) {
            if (x + HALF <= b[0] + EPS || x - HALF >= b[3] - EPS || z + HALF <= b[2] + EPS || z - HALF >= b[5] - EPS) continue;
            double top = b[4];
            if (top > y + STEP + EPS || top < y - below) continue;
            if (Double.isNaN(best) || top > best) best = top;
        }
        if (Double.isNaN(best)) return best;
        double[] me = body(x, best + 1e-4, z);
        for (double[] b : bs) {
            if (me[3] <= b[0] + EPS || me[0] >= b[3] - EPS || me[4] <= b[1] + EPS || me[1] >= b[4] - EPS
                    || me[5] <= b[2] + EPS || me[2] >= b[5] - EPS) continue;
            return Double.NaN; // no entra parado ahi
        }
        return best;
    }
}
