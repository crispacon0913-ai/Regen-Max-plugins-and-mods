package com.lostworld.ww2.vehicle.ship;

import com.lostworld.ww2.model.Model;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Por donde se camina en un barco: sus bloques pasados a una grilla de bloques enteros, para cada una de las 4
 * direcciones en que puede mirar (los barcos giran de 90 en 90, como en Movecraft). Se calcula una sola vez.
 * <p>
 * Celda "rel" = bloque contado desde el punto de grilla del barco (un bloque entero del mundo). El barco esta en
 * ese punto menos {@link Facing#shift}: asi sus bloques caen justo sobre los bloques del mundo.
 * <p>
 * Los bloques que vienen de construir (cubos de 1x1x1 alineados) guardan su forma: losa abajo/arriba, escalera con
 * su direccion, bloque entero. Las piezas de BDEngine con cualquier tamano se aproximan por cuanto llenan cada celda.
 */
public final class Hull {
    public enum Shape { FULL, BOTTOM, TOP, STAIRS }

    /** Una celda pisable. En las escaleras: hacia donde suben, mitad y forma (ya giradas). */
    public record Cell(Shape shape, BlockFace facing, Bisected.Half half, Stairs.Shape stair) {
        static final Cell FULL = new Cell(Shape.FULL, null, null, null);
        static final Cell BOTTOM = new Cell(Shape.BOTTOM, null, null, null);
        static final Cell TOP = new Cell(Shape.TOP, null, null, null);
    }

    /** Un bloque del modelo: su matriz dentro del barco (sin girar) y que bloque es. */
    public record Box(Matrix4f matrix, BlockData data) {}

    /** Hacia adelante para cada direccion: 0 = +Z (yaw 0), 1 = -X (yaw 90), 2 = -Z, 3 = +X. */
    public static final int[][] DIRS = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}};

    public static final class Facing {
        public final Map<Long, Cell> cells = new HashMap<>();
        /** Lugares vacios encerrados por el casco (abajo del agua se secan). */
        public long[] interior = new long[0];
        /** El barco esta en (punto de grilla - shift). */
        public final Vector3f shift = new Vector3f();
        public int minX, minY, minZ, maxX, maxY, maxZ;
        /** Para cada direccion de avance: las celdas (contadas desde el punto de grilla de antes) que pasa a ocupar. */
        public final long[][] leading = new long[4][];

        public boolean has(int x, int y, int z) {
            return cells.containsKey(key(x, y, z));
        }

        public Cell at(int x, int y, int z) {
            return cells.get(key(x, y, z));
        }
    }

    public final Facing[] facings = new Facing[4];
    /** Bloques del modelo que se usaron. */
    public final int source;

    private Hull(int source) {
        this.source = source;
    }

    public boolean empty() {
        return facings[0].cells.isEmpty();
    }

    public int size() {
        return facings[0].cells.size();
    }

    // ------------------------------------------------------------------ claves

    public static long key(int x, int y, int z) {
        return ((long) (x + (1 << 20)) << 42) | ((long) (y + (1 << 20)) << 21) | (z + (1 << 20));
    }

    public static int kx(long k) {
        return (int) (k >>> 42) - (1 << 20);
    }

    public static int ky(long k) {
        return (int) ((k >>> 21) & 0x1FFFFF) - (1 << 20);
    }

    public static int kz(long k) {
        return (int) (k & 0x1FFFFF) - (1 << 20);
    }

    // ------------------------------------------------------------------ armar

    /** Junta los bloques de las piezas: base = matriz de la pieza dentro del barco (escala, girar, mover). */
    public static List<Box> boxes(List<Model.Part> parts, Matrix4f base) {
        List<Box> out = new ArrayList<>();
        for (Model.Part p : parts) {
            if (p instanceof Model.BlockPart bp) out.add(new Box(new Matrix4f(base).mul(bp.matrix()), bp.data()));
        }
        return out;
    }

    public static Hull build(List<Box> boxes) {
        Hull h = new Hull(boxes.size());
        for (int q = 0; q < 4; q++) h.facings[q] = facing(boxes, q);
        return h;
    }

    private record Placed(Vector3f lo, Vector3f hi, Box box, Matrix4f m) {}

    private static Facing facing(List<Box> boxes, int q) {
        Facing f = new Facing();
        // igual que Vehicle.rotation() con yaw = q * 90
        Matrix4f rot = new Matrix4f().rotationY((float) Math.toRadians(-q * 90.0));
        List<Placed> placed = new ArrayList<>(boxes.size());
        Vector3f v = new Vector3f();
        for (Box b : boxes) {
            Matrix4f m = new Matrix4f(rot).mul(b.matrix());
            Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
            for (int c = 0; c < 8; c++) {
                v.set(c & 1, (c >> 1) & 1, (c >> 2) & 1);
                m.transformPosition(v);
                lo.min(v);
                hi.max(v);
            }
            placed.add(new Placed(round(lo), round(hi), b, m));
        }
        alignment(placed, f.shift);
        Map<Long, Fill> fills = new HashMap<>();
        for (Placed p : placed) add(f, p, fills);
        for (Map.Entry<Long, Fill> e : fills.entrySet()) {
            Cell c = approx(e.getValue());
            if (c != null) merge(f.cells, e.getKey(), c);
        }
        bounds(f);
        interior(f);
        leading(f);
        return f;
    }

    private static Vector3f round(Vector3f v) {
        return v.set(Math.round(v.x * 1e4f) / 1e4f, Math.round(v.y * 1e4f) / 1e4f, Math.round(v.z * 1e4f) / 1e4f);
    }

    private static boolean unit(Placed p) {
        return Math.abs(p.hi.x - p.lo.x - 1) < 0.03 && Math.abs(p.hi.y - p.lo.y - 1) < 0.03 && Math.abs(p.hi.z - p.lo.z - 1) < 0.03;
    }

    /** El corrimiento de la grilla que mas bloques deja justo sobre bloques enteros (en 1/16 de bloque). */
    private static void alignment(List<Placed> placed, Vector3f shift) {
        boolean anyUnit = false;
        for (Placed p : placed) if (unit(p)) anyUnit = true;
        int[][] hist = new int[3][16];
        for (Placed p : placed) {
            if (anyUnit && !unit(p)) continue;
            hist[0][frac16(p.lo.x)]++;
            hist[1][frac16(p.lo.y)]++;
            hist[2][frac16(p.lo.z)]++;
        }
        float[] out = new float[3];
        for (int a = 0; a < 3; a++) {
            int best = 0;
            for (int k = 1; k < 16; k++) if (hist[a][k] > hist[a][best]) best = k;
            out[a] = best / 16f;
        }
        shift.set(out[0], out[1], out[2]);
    }

    private static int frac16(float f) {
        return Math.floorMod(Math.round(f * 16), 16);
    }

    /** Cuanto llenan una celda las piezas que no son bloques enteros (BDEngine escalado, barcos con escala). */
    private static final class Fill {
        float vol, xz, xy, zy;
        float ylo = 1, yhi = 0;
    }

    private static void add(Facing f, Placed p, Map<Long, Fill> fills) {
        float sx = f.shift.x, sy = f.shift.y, sz = f.shift.z;
        float lx = p.lo.x - sx, ly = p.lo.y - sy, lz = p.lo.z - sz;
        float hx = p.hi.x - sx, hy = p.hi.y - sy, hz = p.hi.z - sz;
        int x1 = (int) Math.floor(lx + 1e-3), x2 = (int) Math.ceil(hx - 1e-3) - 1;
        int y1 = (int) Math.floor(ly + 1e-3), y2 = (int) Math.ceil(hy - 1e-3) - 1;
        int z1 = (int) Math.floor(lz + 1e-3), z2 = (int) Math.ceil(hz - 1e-3) - 1;
        if ((long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1) > 100_000) return; // pieza absurda de grande
        if (unit(p) && x1 == x2 && y1 == y2 && z1 == z2) {
            Cell c = fromBlock(p);
            if (c.shape != null) merge(f.cells, key(x1, y1, z1), c);
            return;
        }
        if (!solid(p.box.data())) return;
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    float ox = overlap(lx, hx, x), oy = overlap(ly, hy, y), oz = overlap(lz, hz, z);
                    if (ox <= 0 || oy <= 0 || oz <= 0) continue;
                    Fill fl = fills.computeIfAbsent(key(x, y, z), k -> new Fill());
                    fl.vol += ox * oy * oz;
                    fl.xz += ox * oz;
                    fl.xy += ox * oy;
                    fl.zy += oz * oy;
                    fl.ylo = Math.min(fl.ylo, Math.max(0, ly - y));
                    fl.yhi = Math.max(fl.yhi, Math.min(1, hy - y));
                }
    }

    private static float overlap(float lo, float hi, int cell) {
        return Math.max(0, Math.min(hi, cell + 1) - Math.max(lo, cell));
    }

    /** Celda llenada en parte: piso fino = losa, pared fina = bloque entero, casi vacia = nada. */
    private static Cell approx(Fill f) {
        float tall = f.yhi - f.ylo;
        boolean floor = Math.min(1, f.xz) >= 0.45f;
        if (floor && (f.vol >= 0.45f || tall >= 0.7f) && tall > 0.6f) return Cell.FULL;
        if (floor) {
            if (f.yhi <= 0.6f) return Cell.BOTTOM;
            if (f.ylo >= 0.4f) return Cell.TOP;
            return Cell.FULL;
        }
        // pared fina: alta y larga hacia un lado
        if (tall >= 0.5f && Math.max(Math.min(1, f.xy), Math.min(1, f.zy)) >= 0.5f) return Cell.FULL;
        return null;
    }

    private static void merge(Map<Long, Cell> cells, long k, Cell c) {
        Cell old = cells.get(k);
        if (old == null || c.shape == Shape.FULL) {
            cells.put(k, c);
            return;
        }
        if (old.shape == Shape.FULL) return;
        if ((old.shape == Shape.BOTTOM && c.shape == Shape.TOP) || (old.shape == Shape.TOP && c.shape == Shape.BOTTOM)) {
            cells.put(k, Cell.FULL);
            return;
        }
        if (c.shape == Shape.STAIRS) cells.put(k, c);
    }

    /** Lo que no se pisa: puertas, trampillas, carteles, alfombras, flores, botones, antorchas... */
    private static boolean walkThrough(BlockData d) {
        Material m = d.getMaterial();
        if (!m.isSolid()) return true;
        return Tag.DOORS.isTagged(m) || Tag.TRAPDOORS.isTagged(m) || Tag.FENCE_GATES.isTagged(m) || Tag.ALL_SIGNS.isTagged(m)
                || Tag.WOOL_CARPETS.isTagged(m) || Tag.PRESSURE_PLATES.isTagged(m) || Tag.BANNERS.isTagged(m)
                || m == Material.MOSS_CARPET || m == Material.PALE_MOSS_CARPET || m == Material.LADDER || m == Material.SCAFFOLDING
                || m == Material.SNOW || m == Material.LIGHT;
    }

    private static boolean solid(BlockData d) {
        return !walkThrough(d);
    }

    /** Un bloque entero alineado: su forma real, girada como quedo en el barco. Cell con shape null = no se pisa. */
    private static Cell fromBlock(Placed p) {
        BlockData d = p.box.data();
        if (walkThrough(d)) return new Cell(null, null, null, null);
        boolean flipY = p.m.transformDirection(new Vector3f(0, 1, 0)).y < 0;
        if (d instanceof Slab s) {
            return switch (s.getType()) {
                case DOUBLE -> Cell.FULL;
                case BOTTOM -> flipY ? Cell.TOP : Cell.BOTTOM;
                case TOP -> flipY ? Cell.BOTTOM : Cell.TOP;
            };
        }
        if (d instanceof Stairs st) {
            BlockFace face = st.getFacing();
            Vector3f dir = p.m.transformDirection(new Vector3f(face.getModX(), 0, face.getModZ()));
            BlockFace turned = Math.abs(dir.x) > Math.abs(dir.z) ? (dir.x > 0 ? BlockFace.EAST : BlockFace.WEST)
                    : (dir.z > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
            Bisected.Half half = st.getHalf();
            if (flipY) half = half == Bisected.Half.TOP ? Bisected.Half.BOTTOM : Bisected.Half.TOP;
            return new Cell(Shape.STAIRS, turned, half, st.getShape());
        }
        return Cell.FULL;
    }

    private static void bounds(Facing f) {
        f.minX = f.minY = f.minZ = Integer.MAX_VALUE;
        f.maxX = f.maxY = f.maxZ = Integer.MIN_VALUE;
        for (long k : f.cells.keySet()) {
            int x = kx(k), y = ky(k), z = kz(k);
            f.minX = Math.min(f.minX, x);
            f.maxX = Math.max(f.maxX, x);
            f.minY = Math.min(f.minY, y);
            f.maxY = Math.max(f.maxY, y);
            f.minZ = Math.min(f.minZ, z);
            f.maxZ = Math.max(f.maxZ, z);
        }
        if (f.cells.isEmpty()) f.minX = f.minY = f.minZ = f.maxX = f.maxY = f.maxZ = 0;
    }

    /** Lugar vacio con casco a los cuatro lados (en su fila y su columna) y algo debajo: adentro del barco. */
    private static void interior(Facing f) {
        if (f.cells.isEmpty()) return;
        int sx = f.maxX - f.minX + 1, sy = f.maxY - f.minY + 1, sz = f.maxZ - f.minZ + 1;
        if ((long) sx * sy * sz > 3_000_000L) return;
        int[] rowLo = new int[sy * sz], rowHi = new int[sy * sz];     // por (y, z): primera y ultima x con casco
        int[] colLo = new int[sy * sx], colHi = new int[sy * sx];     // por (y, x): primera y ultima z
        int[] floor = new int[sx * sz];                                // por (x, z): y mas baja con casco
        java.util.Arrays.fill(rowLo, Integer.MAX_VALUE);
        java.util.Arrays.fill(rowHi, Integer.MIN_VALUE);
        java.util.Arrays.fill(colLo, Integer.MAX_VALUE);
        java.util.Arrays.fill(colHi, Integer.MIN_VALUE);
        java.util.Arrays.fill(floor, Integer.MAX_VALUE);
        for (long k : f.cells.keySet()) {
            int x = kx(k) - f.minX, y = ky(k) - f.minY, z = kz(k) - f.minZ;
            int r = y * sz + z, c = y * sx + x, fl = x * sz + z;
            rowLo[r] = Math.min(rowLo[r], x);
            rowHi[r] = Math.max(rowHi[r], x);
            colLo[c] = Math.min(colLo[c], z);
            colHi[c] = Math.max(colHi[c], z);
            floor[fl] = Math.min(floor[fl], y);
        }
        List<Long> out = new ArrayList<>();
        for (int y = 0; y < sy; y++)
            for (int x = 0; x < sx; x++)
                for (int z = 0; z < sz; z++) {
                    if (floor[x * sz + z] >= y) continue;
                    int r = y * sz + z, c = y * sx + x;
                    if (!(rowLo[r] < x && x < rowHi[r] && colLo[c] < z && z < colHi[c])) continue;
                    long k = key(x + f.minX, y + f.minY, z + f.minZ);
                    if (!f.cells.containsKey(k)) out.add(k);
                }
        f.interior = new long[out.size()];
        for (int i = 0; i < out.size(); i++) f.interior[i] = out.get(i);
    }

    private static void leading(Facing f) {
        for (int d = 0; d < 4; d++) {
            int dx = DIRS[d][0], dz = DIRS[d][1];
            Set<Long> out = new HashSet<>();
            for (long k : f.cells.keySet()) {
                int x = kx(k) + dx, y = ky(k), z = kz(k) + dz;
                long n = key(x, y, z);
                if (!f.cells.containsKey(n)) out.add(n);
            }
            long[] arr = new long[out.size()];
            int i = 0;
            for (long k : out) arr[i++] = k;
            f.leading[d] = arr;
        }
    }
}
