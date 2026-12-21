package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Una forma guardada: bloques en su espacio propio (frente = sur, ancla = bloque del centro de abajo).
 * Los bloques van en NOMBRE.forma (binario comprimido) y los datos (zonas, puntos, tipo) en NOMBRE.yml.
 */
public final class Shape {
    public static final String FORMA = "forma", PERFIL = "perfil", ESTADIO = "estadio", CASA = "casa";
    private static final int MAGIC = 0x4C574346; // LWCF

    public final String name;
    public String type = FORMA;
    public BlockData[] palette = new BlockData[0];
    public int[] xs = new int[0], ys = new int[0], zs = new int[0], pal = new int[0];
    public int minX, minY, minZ, maxX, maxY, maxZ;

    /** Perfil de camino: filas por debajo de la superficie. */
    public int base;
    /** Estadio: tipo de cancha para el modo futbol (libre|partido). */
    public String courtType = "partido";
    /** Casa: grupo (barato, rico, playa...) para elegir que casas van en un barrio. */
    public String group = "";
    /** (v0.5.0) Estadio: cuantas copias van en el mundo futbol, en que colas, y su lugar en el taller. */
    public int copies = 4;
    public String queue = "todos";
    public int slot = -1;
    /** Donde se capturo (para marcar zonas sobre el original): mundo y marco. */
    public String originWorld;
    public Frame origin;

    public final List<Zone> zones = new ArrayList<>();
    public final List<Point> points = new ArrayList<>();

    public static final class Zone {
        public String type;
        public int x1, y1, z1, x2, y2, z2;

        public Zone(String type, int x1, int y1, int z1, int x2, int y2, int z2) {
            this.type = type;
            this.x1 = Math.min(x1, x2);
            this.y1 = Math.min(y1, y2);
            this.z1 = Math.min(z1, z2);
            this.x2 = Math.max(x1, x2);
            this.y2 = Math.max(y1, y2);
            this.z2 = Math.max(z1, z2);
        }
    }

    public static final class Point {
        public String type;
        public double x, y, z;
        public float yaw;

        public Point(String type, double x, double y, double z, float yaw) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
        }
    }

    public Shape(String name) {
        this.name = name;
    }

    public int size() {
        return xs.length;
    }

    public boolean isAir(int i) {
        return air(palette[pal[i]].getMaterial());
    }

    public static boolean air(Material m) {
        return m == Material.AIR || m == Material.CAVE_AIR || m == Material.VOID_AIR;
    }

    public int solidCount() {
        int n = 0;
        for (int i = 0; i < xs.length; i++) if (!isAir(i)) n++;
        return n;
    }

    public String dims() {
        return (maxX - minX + 1) + "x" + (maxY - minY + 1) + "x" + (maxZ - minZ + 1);
    }

    // ------------------------------------------------------------ captura

    public static final class TooBig extends Exception {
        public TooBig(String m) {
            super(m);
        }
    }

    /**
     * Copia los bloques entre dos esquinas. El ancla es el centro de abajo de la seleccion y el frente
     * es hacia donde mira el jugador (turns = giros que llevan el sur a ese frente).
     */
    public static Shape capture(String name, World w, int x1, int y1, int z1, int x2, int y2, int z2,
                                int turns, boolean includeAir, int max) throws TooBig {
        int ax = Math.floorDiv(Math.min(x1, x2) + Math.max(x1, x2), 2);
        int az = Math.floorDiv(Math.min(z1, z2) + Math.max(z1, z2), 2);
        int ay = Math.min(y1, y2);
        Frame f = new Frame(ax, ay, az, turns, false);
        Shape s = new Shape(name);
        s.origin = f;
        s.originWorld = w.getName();
        Map<String, Integer> idx = new HashMap<>();
        List<BlockData> pal = new ArrayList<>();
        int lx = Math.min(x1, x2), hx = Math.max(x1, x2), ly = Math.min(y1, y2), hy = Math.max(y1, y2), lz = Math.min(z1, z2), hz = Math.max(z1, z2);
        long vol = (long) (hx - lx + 1) * (hy - ly + 1) * (hz - lz + 1);
        if (includeAir && vol > max) throw new TooBig("La seleccion tiene " + vol + " bloques (maximo " + max + ").");
        int cap = (int) Math.min(vol, max);
        int[] xs = new int[Math.min(cap, 1 << 16)], ys = new int[xs.length], zs = new int[xs.length], ps = new int[xs.length];
        int n = 0;
        int[] o = new int[3];
        // giro inverso para los estados: lo que en el mundo mira al frente F, en la forma mira al sur
        int inv = Math.floorMod(-turns, 4);
        Map<String, BlockData> rotated = new HashMap<>();
        for (int y = ly; y <= hy; y++) {
            for (int x = lx; x <= hx; x++) {
                for (int z = lz; z <= hz; z++) {
                    BlockData d = w.getBlockAt(x, y, z).getBlockData();
                    if (!includeAir && d.getMaterial().isAir()) continue;
                    if (d.getMaterial() == Material.STRUCTURE_VOID) continue;
                    if (n >= max) throw new TooBig("La forma tiene mas de " + max + " bloques (forma.max-bloques en config.yml).");
                    String key = d.getAsString();
                    BlockData local = rotated.computeIfAbsent(key, k -> Frame.data(d, inv, false));
                    String lk = local.getAsString();
                    Integer id = idx.get(lk);
                    if (id == null) {
                        id = pal.size();
                        pal.add(local);
                        idx.put(lk, id);
                    }
                    if (n == xs.length) {
                        int nl = Math.min(cap, xs.length * 2);
                        xs = java.util.Arrays.copyOf(xs, nl);
                        ys = java.util.Arrays.copyOf(ys, nl);
                        zs = java.util.Arrays.copyOf(zs, nl);
                        ps = java.util.Arrays.copyOf(ps, nl);
                    }
                    f.toLocal(x, y, z, o);
                    xs[n] = o[0];
                    ys[n] = o[1];
                    zs[n] = o[2];
                    ps[n] = id;
                    n++;
                }
            }
        }
        s.palette = pal.toArray(new BlockData[0]);
        s.xs = java.util.Arrays.copyOf(xs, n);
        s.ys = java.util.Arrays.copyOf(ys, n);
        s.zs = java.util.Arrays.copyOf(zs, n);
        s.pal = java.util.Arrays.copyOf(ps, n);
        // limites en espacio propio (de la seleccion completa, no solo de lo solido)
        int[] a = new int[3], b = new int[3];
        f.toLocal(lx, ly, lz, a);
        f.toLocal(hx, hy, hz, b);
        s.minX = Math.min(a[0], b[0]);
        s.maxX = Math.max(a[0], b[0]);
        s.minY = Math.min(a[1], b[1]);
        s.maxY = Math.max(a[1], b[1]);
        s.minZ = Math.min(a[2], b[2]);
        s.maxZ = Math.max(a[2], b[2]);
        return s;
    }

    // ------------------------------------------------------------ vista previa

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (z & 0x3FFFFF);
    }

    /** Indices de bloques que se ven (no aire y con alguna cara libre). */
    public int[] visible() {
        Set<Long> solid = new HashSet<>(xs.length * 2);
        for (int i = 0; i < xs.length; i++) if (!isAir(i) && palette[pal[i]].getMaterial().isOccluding()) solid.add(key(xs[i], ys[i], zs[i]));
        int[] out = new int[xs.length];
        int n = 0;
        for (int i = 0; i < xs.length; i++) {
            if (isAir(i)) continue;
            int x = xs[i], y = ys[i], z = zs[i];
            if (solid.contains(key(x + 1, y, z)) && solid.contains(key(x - 1, y, z)) && solid.contains(key(x, y + 1, z))
                    && solid.contains(key(x, y - 1, z)) && solid.contains(key(x, y, z + 1)) && solid.contains(key(x, y, z - 1))) continue;
            out[n++] = i;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    /** El bloque mas alto de cada columna (vista desde arriba). */
    public int[] topView() {
        Map<Long, Integer> top = new HashMap<>();
        for (int i = 0; i < xs.length; i++) {
            if (isAir(i)) continue;
            long k = ((long) xs[i] << 32) | (zs[i] & 0xFFFFFFFFL);
            Integer o = top.get(k);
            if (o == null || ys[o] < ys[i]) top.put(k, i);
        }
        return top.values().stream().mapToInt(Integer::intValue).toArray();
    }

    // ------------------------------------------------------------ guardar / cargar bloques

    public void writeBlocks(File f) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(f.toPath())))) {
            out.writeInt(MAGIC);
            out.writeInt(1);
            out.writeInt(palette.length);
            for (BlockData d : palette) out.writeUTF(d.getAsString());
            out.writeInt(minX);
            out.writeInt(minY);
            out.writeInt(minZ);
            out.writeInt(maxX);
            out.writeInt(maxY);
            out.writeInt(maxZ);
            out.writeInt(xs.length);
            for (int i = 0; i < xs.length; i++) {
                out.writeShort(xs[i]);
                out.writeShort(ys[i]);
                out.writeShort(zs[i]);
                out.writeShort(pal[i]);
            }
        }
    }

    public void readBlocks(File f) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f.toPath())))) {
            if (in.readInt() != MAGIC) throw new IOException("archivo de forma invalido");
            in.readInt();
            int np = in.readInt();
            palette = new BlockData[np];
            for (int i = 0; i < np; i++) {
                String s = in.readUTF();
                BlockData d;
                try {
                    d = Bukkit.createBlockData(s);
                } catch (IllegalArgumentException e) {
                    d = Material.AIR.createBlockData();
                }
                palette[i] = d;
            }
            minX = in.readInt();
            minY = in.readInt();
            minZ = in.readInt();
            maxX = in.readInt();
            maxY = in.readInt();
            maxZ = in.readInt();
            int n = in.readInt();
            xs = new int[n];
            ys = new int[n];
            zs = new int[n];
            pal = new int[n];
            for (int i = 0; i < n; i++) {
                xs[i] = in.readShort();
                ys[i] = in.readShort();
                zs[i] = in.readShort();
                pal[i] = in.readShort() & 0xFFFF;
            }
        }
    }

    // ------------------------------------------------------------ utilidades de zonas / puntos

    public Zone zone(String type) {
        for (Zone z : zones) if (z.type.equalsIgnoreCase(type)) return z;
        return null;
    }

    public Point point(String type) {
        for (Point p : points) if (p.type.equalsIgnoreCase(type)) return p;
        return null;
    }

    /** Caja (x1,y1,z1,x2,y2,z2) en el mundo de los limites de la forma con este marco. */
    public int[] worldBounds(Frame f) {
        int[] a = new int[3], b = new int[3];
        f.toWorld(minX, minY, minZ, a);
        f.toWorld(maxX, maxY, maxZ, b);
        return new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
    }
}
