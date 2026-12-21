package com.lostworld.ww2.model;

import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Junta bloques vecinos iguales en una caja estirada: un BlockDisplay escalado en vez de muchos.
 * Funciona en la "grilla" de cada bloque (sus propios ejes), asi sirve igual para lo construido con el hacha
 * (girado por el frente) y para BDEngine (cualquier giro o escala), siempre que los bloques esten uno al lado del otro.
 * <p>
 * Modos: "todos" = cualquier bloque entero (la textura se estira), "lisos" = solo bloques de un color
 * (concreto, lana, terracota, lisos), "no" = no junta nada.
 */
public final class BlockMerge {
    private BlockMerge() {}

    public static String mode(String s) {
        if (s == null) return "todos";
        s = s.toLowerCase(Locale.ROOT).trim();
        return switch (s) {
            case "no", "false", "off", "nada" -> "no";
            case "lisos", "liso", "colores", "color" -> "lisos";
            default -> "todos";
        };
    }

    /** Devuelve las piezas con los bloques juntados. maxLen = largo maximo de una caja en bloques (0 = sin limite). */
    public static List<Model.Part> merge(List<Model.Part> parts, String mode, int maxLen) {
        mode = mode(mode);
        if (mode.equals("no") || parts.size() < 2) return parts;
        int max = maxLen <= 0 ? 64 : maxLen;
        boolean onlyFlat = mode.equals("lisos");

        List<Model.Part> out = new ArrayList<>();
        Map<String, Group> groups = new LinkedHashMap<>();
        for (Model.Part p : parts) {
            if (!(p instanceof Model.BlockPart bp) || axes(bp.data(), onlyFlat) == 0) {
                out.add(p);
                continue;
            }
            Matrix4f m = bp.matrix();
            Matrix3f lin = new Matrix3f();
            m.get3x3(lin);
            if (Math.abs(lin.determinant()) < 1e-6f) {
                out.add(p);
                continue;
            }
            Vector3f c = new Matrix3f(lin).invert().transform(m.getTranslation(new Vector3f()));
            long mx = Math.round(c.x * 1000.0), my = Math.round(c.y * 1000.0), mz = Math.round(c.z * 1000.0);
            String key = bp.data().getAsString() + "|" + r(lin.m00) + "," + r(lin.m01) + "," + r(lin.m02) + "," + r(lin.m10) + "," + r(lin.m11)
                    + "," + r(lin.m12) + "," + r(lin.m20) + "," + r(lin.m21) + "," + r(lin.m22)
                    + "|" + Math.floorMod(mx, 1000) + "," + Math.floorMod(my, 1000) + "," + Math.floorMod(mz, 1000);
            Group g = groups.computeIfAbsent(key, k -> new Group(bp.data(), axes(bp.data(), onlyFlat)));
            g.cells.putIfAbsent(new Cell((int) Math.floorDiv(mx, 1000), (int) Math.floorDiv(my, 1000), (int) Math.floorDiv(mz, 1000)), m);
        }
        for (Group g : groups.values()) g.mesh(max, out);
        return out;
    }

    private record Cell(int x, int y, int z) {
        Cell add(int dx, int dy, int dz) {
            return new Cell(x + dx, y + dy, z + dz);
        }
    }

    private static final class Group {
        final BlockData data;
        /** 1 = X, 2 = Y, 4 = Z: en que ejes se puede estirar. */
        final int axes;
        final Map<Cell, Matrix4f> cells = new HashMap<>();

        Group(BlockData data, int axes) {
            this.data = data;
            this.axes = axes;
        }

        void mesh(int max, List<Model.Part> out) {
            List<Cell> order = new ArrayList<>(cells.keySet());
            order.sort((a, b) -> a.y != b.y ? Integer.compare(a.y, b.y) : a.z != b.z ? Integer.compare(a.z, b.z) : Integer.compare(a.x, b.x));
            Set<Cell> used = new HashSet<>();
            for (Cell c : order) {
                if (used.contains(c)) continue;
                int dx = 1, dy = 1, dz = 1;
                if ((axes & 1) != 0) while (dx < max && free(c.add(dx, 0, 0), used)) dx++;
                if ((axes & 4) != 0) while (dz < max && box(c, dx, 1, dz + 1, used, 0, 0, dz)) dz++;
                if ((axes & 2) != 0) while (dy < max && box(c, dx, dy + 1, dz, used, 0, dy, 0)) dy++;
                for (int i = 0; i < dx; i++)
                    for (int j = 0; j < dy; j++)
                        for (int k = 0; k < dz; k++) used.add(c.add(i, j, k));
                Matrix4f m = new Matrix4f(cells.get(c));
                if (dx > 1 || dy > 1 || dz > 1) m.scale(dx, dy, dz);
                out.add(new Model.BlockPart(data, m));
            }
        }

        private boolean free(Cell c, Set<Cell> used) {
            return cells.containsKey(c) && !used.contains(c);
        }

        /** La capa nueva (desde ox,oy,oz) de la caja c..c+(dx,dy,dz) esta entera y libre. */
        private boolean box(Cell c, int dx, int dy, int dz, Set<Cell> used, int ox, int oy, int oz) {
            for (int i = ox; i < dx; i++)
                for (int j = oy; j < dy; j++)
                    for (int k = oz; k < dz; k++) if (!free(c.add(i, j, k), used)) return false;
            return true;
        }
    }

    private static String r(float f) {
        return Long.toString(Math.round(f * 10000.0));
    }

    /** En que ejes se puede estirar este bloque sin que cambie su forma (0 = no se junta). */
    static int axes(BlockData d, boolean onlyFlat) {
        Material m = d.getMaterial();
        if (onlyFlat && !flat(m)) return 0;
        if (d instanceof Slab s) return s.getType() == Slab.Type.DOUBLE ? 7 : 1 | 4;
        return onlyFlat || m.isOccluding() ? 7 : 0;
    }

    /** Bloques de un solo color, donde estirar la textura no se nota. */
    static boolean flat(Material m) {
        String n = m.name();
        if (n.endsWith("_GLAZED_TERRACOTTA")) return false;
        if (n.endsWith("_SLAB")) n = n.substring(0, n.length() - 5);
        return n.endsWith("_CONCRETE") || n.endsWith("_CONCRETE_POWDER") || n.endsWith("_WOOL") || n.endsWith("TERRACOTTA")
                || (n.startsWith("SMOOTH_") && !n.equals("SMOOTH_STONE")) || n.equals("QUARTZ_BLOCK") || n.equals("QUARTZ")
                || n.equals("SNOW_BLOCK") || n.equals("CLAY");
    }
}
