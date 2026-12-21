package com.lostworld.constructor;

import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;

/**
 * Como se pasa una forma de su espacio propio (frente = sur, +Z, ancla = bloque del centro de abajo)
 * al mundo: primero espejo (X), luego giros de 90 grados en sentido horario, luego se suma el origen.
 */
public final class Frame {
    public int ox, oy, oz;
    /** Giros de 90 grados en sentido horario (norte -> este). 0..3 */
    public int turns;
    public boolean mirror;

    public Frame(int ox, int oy, int oz, int turns, boolean mirror) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.turns = Math.floorMod(turns, 4);
        this.mirror = mirror;
    }

    public Frame copy() {
        return new Frame(ox, oy, oz, turns, mirror);
    }

    /** Giros horarios que llevan el frente (sur) a esa direccion. */
    public static int turnsFor(BlockFace face) {
        return switch (face) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    public static BlockFace faceOf(int turns) {
        return switch (Math.floorMod(turns, 4)) {
            case 1 -> BlockFace.WEST;
            case 2 -> BlockFace.NORTH;
            case 3 -> BlockFace.EAST;
            default -> BlockFace.SOUTH;
        };
    }

    /** Direccion horizontal (N/E/S/O) hacia donde mira un yaw. */
    public static BlockFace cardinal(float yaw) {
        int i = Math.floorMod(Math.round(yaw / 90f), 4);
        return switch (i) {
            case 1 -> BlockFace.WEST;
            case 2 -> BlockFace.NORTH;
            case 3 -> BlockFace.EAST;
            default -> BlockFace.SOUTH;
        };
    }

    /** Direccion de 6 caras (incluye arriba/abajo si miras muy vertical). */
    public static BlockFace look(float yaw, float pitch) {
        if (pitch <= -55) return BlockFace.UP;
        if (pitch >= 55) return BlockFace.DOWN;
        return cardinal(yaw);
    }

    // ---------------------------------------------------------------- celdas (enteros)

    /** Desplazamiento girado (sin origen) de una celda. out = {x, y, z} */
    public void rotate(int x, int y, int z, int[] out) {
        if (mirror) x = -x;
        for (int i = 0; i < turns; i++) {
            int t = x;
            x = -z;
            z = t;
        }
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    public void toWorld(int x, int y, int z, int[] out) {
        rotate(x, y, z, out);
        out[0] += ox;
        out[1] += oy;
        out[2] += oz;
    }

    public void toLocal(int wx, int wy, int wz, int[] out) {
        int x = wx - ox, y = wy - oy, z = wz - oz;
        for (int i = 0; i < turns; i++) { // giro antihorario
            int t = x;
            x = z;
            z = -t;
        }
        if (mirror) x = -x;
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    // ---------------------------------------------------------------- puntos (decimales, pivote = centro del bloque ancla)

    public double[] pointToWorld(double x, double y, double z) {
        if (mirror) x = -x;
        for (int i = 0; i < turns; i++) {
            double t = x;
            x = -z;
            z = t;
        }
        return new double[]{x + ox + 0.5, y + oy, z + oz + 0.5};
    }

    public double[] pointToLocal(double wx, double wy, double wz) {
        double x = wx - ox - 0.5, y = wy - oy, z = wz - oz - 0.5;
        for (int i = 0; i < turns; i++) {
            double t = x;
            x = z;
            z = -t;
        }
        if (mirror) x = -x;
        return new double[]{x, y, z};
    }

    /** Yaw de Minecraft: 0 = sur, 90 = oeste. Un giro horario suma 90. */
    public float yawToWorld(float yaw) {
        if (mirror) yaw = -yaw;
        return wrap(yaw + 90f * turns);
    }

    public float yawToLocal(float yaw) {
        float y = yaw - 90f * turns;
        if (mirror) y = -y;
        return wrap(y);
    }

    static float wrap(float y) {
        y %= 360f;
        if (y >= 180f) y -= 360f;
        if (y < -180f) y += 360f;
        return y;
    }

    // ---------------------------------------------------------------- estados de bloque

    public BlockData data(BlockData d) {
        return data(d, turns, mirror);
    }

    public static BlockData data(BlockData d, int turns, boolean mirror) {
        if (d == null) return null;
        turns = Math.floorMod(turns, 4);
        if (turns == 0 && !mirror) return d;
        BlockData c = d.clone();
        try {
            if (mirror) c.mirror(Mirror.FRONT_BACK);
            switch (turns) {
                case 1 -> c.rotate(StructureRotation.CLOCKWISE_90);
                case 2 -> c.rotate(StructureRotation.CLOCKWISE_180);
                case 3 -> c.rotate(StructureRotation.COUNTERCLOCKWISE_90);
                default -> { }
            }
        } catch (RuntimeException ignored) {
            // bloque sin estados de giro
        }
        return c;
    }

    /** Vector unitario de una cara. */
    public static int[] dir(BlockFace f) {
        return new int[]{f.getModX(), f.getModY(), f.getModZ()};
    }
}
