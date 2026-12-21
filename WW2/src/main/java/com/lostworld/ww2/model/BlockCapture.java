package com.lostworld.ww2.model;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Copia los bloques de una zona del mundo. Cada bloque se guarda como "x y z estado", con x y z
 * medidos desde el ancla del vehiculo (sin girar), asi todas las piezas quedan donde se construyeron.
 */
public final class BlockCapture {
    public static final int MAX_BLOCKS = 4000;
    public static final long MAX_VOLUME = 200_000;
    /** Barcos (los bloques del casco se juntan en un solo modelo del pack, asi que pueden ser muchos mas). */
    public static final int MAX_SHIP_BLOCKS = 30_000;
    public static final long MAX_SHIP_VOLUME = 2_000_000;

    public record Result(List<String> lines, int hidden) {}

    private BlockCapture() {}

    public static Result capture(World w, Block a, Block b, double ax, double ay, double az) {
        return capture(w, a, b, ax, ay, az, MAX_BLOCKS, MAX_VOLUME, false);
    }

    /** keepBarriers = las barreras tambien se guardan (pieza de colision de un barco). */
    public static Result capture(World w, Block a, Block b, double ax, double ay, double az, int maxBlocks, long maxVolume, boolean keepBarriers) {
        int x1 = Math.min(a.getX(), b.getX()), x2 = Math.max(a.getX(), b.getX());
        int y1 = Math.min(a.getY(), b.getY()), y2 = Math.max(a.getY(), b.getY());
        int z1 = Math.min(a.getZ(), b.getZ()), z2 = Math.max(a.getZ(), b.getZ());
        long vol = (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
        if (vol > maxVolume) throw new IllegalArgumentException("la zona es demasiado grande (" + vol + " bloques)");
        Map<Long, BlockData> blocks = new HashMap<>();
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    Block bl = w.getBlockAt(x, y, z);
                    Material t = bl.getType();
                    if (t.isAir() || t == Material.STRUCTURE_VOID || (t == Material.BARRIER && !keepBarriers) || t == Material.LIGHT) continue;
                    blocks.put(key(x, y, z), bl.getBlockData());
                }
        if (blocks.isEmpty()) throw new IllegalArgumentException("no hay bloques entre las esquinas");
        List<String> lines = new ArrayList<>();
        int hidden = 0;
        for (Map.Entry<Long, BlockData> e : blocks.entrySet()) {
            int x = (int) (e.getKey() >> 42) - (1 << 20), y = (int) ((e.getKey() >> 21) & 0x1FFFFF) - (1 << 20),
                    z = (int) (e.getKey() & 0x1FFFFF) - (1 << 20);
            if (enclosed(blocks, x, y, z)) {
                hidden++;
                continue;
            }
            lines.add(n(x - ax) + " " + n(y - ay) + " " + n(z - az) + " " + e.getValue().getAsString());
        }
        if (lines.size() > maxBlocks) throw new IllegalArgumentException("tiene " + lines.size() + " bloques visibles (maximo " + maxBlocks + ")");
        return new Result(lines, hidden);
    }

    /** Arma las piezas. face = hacia donde miraba quien guardo la primera pieza (ese lado queda como frente). */
    public static List<Model.Part> parse(List<String> lines, float faceDeg) {
        float face = (float) Math.toRadians(faceDeg);
        List<Model.Part> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            String[] p = line.split(" ", 4);
            if (p.length < 4) continue;
            BlockData data;
            try {
                data = Bukkit.createBlockData(p[3]);
            } catch (IllegalArgumentException e) {
                continue;
            }
            try {
                Matrix4f mat = new Matrix4f().rotateY(face).translate(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]));
                out.add(new Model.BlockPart(data, mat));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private static String n(double d) {
        String s = String.format(Locale.ROOT, "%.3f", d);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.equals("-0") ? "0" : s;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + (1 << 20)) << 42) | ((long) (y + (1 << 20)) << 21) | (z + (1 << 20));
    }

    private static boolean enclosed(Map<Long, BlockData> blocks, int x, int y, int z) {
        int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] o : n) {
            BlockData d = blocks.get(key(x + o[0], y + o[1], z + o[2]));
            if (d == null || !d.getMaterial().isOccluding()) return false;
        }
        return true;
    }
}
