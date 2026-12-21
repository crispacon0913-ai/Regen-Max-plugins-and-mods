package com.lostworld.ww2.naves;

import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lienzo de bloques en coordenadas de la nave: x a la derecha, y arriba, z hacia la proa (0 = popa).
 * Lo que se pone despues tapa a lo anterior (se talla poniendo AIR).
 */
public final class Canvas {
    private final Map<Long, Material> blocks = new LinkedHashMap<>();

    public static long key(int x, int y, int z) {
        return ((long) (x + 1024) << 42) | ((long) (y + 1024) << 21) | (long) (z + 1024);
    }

    public static int kx(long k) {
        return (int) (k >> 42) - 1024;
    }

    public static int ky(long k) {
        return (int) ((k >> 21) & 0x1FFFFF) - 1024;
    }

    public static int kz(long k) {
        return (int) (k & 0x1FFFFF) - 1024;
    }

    public void set(int x, int y, int z, Material m) {
        blocks.put(key(x, y, z), m);
    }

    public Material get(int x, int y, int z) {
        return blocks.get(key(x, y, z));
    }

    public void box(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, m);
    }

    public void air(int x1, int y1, int z1, int x2, int y2, int z2) {
        box(x1, y1, z1, x2, y2, z2, Material.AIR);
    }

    /** Caja que solo reemplaza bloques ya puestos que no son aire (para vetas y adornos sobre el casco). */
    public void paint(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    Material o = get(x, y, z);
                    if (o != null && o != Material.AIR) set(x, y, z, m);
                }
    }

    public Map<Long, Material> blocks() {
        return blocks;
    }

    public int size() {
        return blocks.size();
    }
}
