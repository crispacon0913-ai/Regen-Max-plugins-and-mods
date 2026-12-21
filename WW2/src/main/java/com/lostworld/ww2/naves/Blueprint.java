package com.lostworld.ww2.naves;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * Planos de las naves grandes estaticas (estilo Battlefront 2): casco, hangar abierto por la popa, sala de motores con
 * 3 nucleos (se pueden destruir entrando o disparando desde afuera por las ventilas), pasillo, bahias de torretas y
 * torretas en cubierta.
 */
public final class Blueprint {
    public enum Kind {
        IMPERIAL("imperial", "Destructor imperial", "rojo"), REBEL("rebelde", "Fragata rebelde", "azul");
        public final String key, label, team;

        Kind(String key, String label, String team) {
            this.key = key;
            this.label = label;
            this.team = team;
        }

        public static Kind of(String s) {
            return switch (s.toLowerCase(java.util.Locale.ROOT)) {
                case "imperial", "imperio", "destructor", "estelar" -> IMPERIAL;
                case "rebelde", "rebeldes", "alianza", "fragata" -> REBEL;
                default -> null;
            };
        }
    }

    /** Un lugar en la nave: x,y,z locales y hacia donde mira (dx,dz locales). */
    public record Mount(double x, double y, double z, double dx, double dz) {}

    public record Core(double x, double y, double z, double radius) {}

    public record Craft(String template, Mount at) {}

    public static final class Plan {
        public final Canvas canvas = new Canvas();
        public final List<Mount> bayTurrets = new ArrayList<>();
        public final List<Mount> topTurrets = new ArrayList<>();
        public final List<Core> cores = new ArrayList<>();
        public final List<Craft> craft = new ArrayList<>();
        public final List<Mount> spawns = new ArrayList<>();
        /** Donde queda el jugador al terminar (dentro del hangar). */
        public Mount entry;
        public int length, halfWidth, height;
    }

    // medidas por nave
    private final Kind kind;
    private final int len, h1, hangarHalf, hangarTop, hangarLen, erFrom, erTo, erTop, d2z0, d2z1, d2y0, d2y1, d2cap, d3z0, d3z1, d3y1, d3cap,
            towerZ0, towerZ1, towerHalf, towerTop;
    private final Material m1, m2, m3, trim, floor, light, glass, accent;

    private Blueprint(Kind k) {
        kind = k;
        if (k == Kind.IMPERIAL) {
            len = 112; h1 = 15;
            hangarHalf = 15; hangarTop = 13; hangarLen = 46;
            erFrom = 49; erTo = 68; erTop = 13;
            d2z0 = 6; d2z1 = 84; d2y0 = 16; d2y1 = 25; d2cap = 18;
            d3z0 = 10; d3z1 = 56; d3y1 = 31; d3cap = 12;
            towerZ0 = 14; towerZ1 = 30; towerHalf = 8; towerTop = 38;
            m1 = Material.LIGHT_GRAY_CONCRETE; m2 = Material.GRAY_CONCRETE; m3 = Material.POLISHED_ANDESITE;
            trim = Material.BLACK_CONCRETE; floor = Material.BLACK_CONCRETE; light = Material.SEA_LANTERN;
            glass = Material.LIGHT_BLUE_STAINED_GLASS; accent = Material.RED_CONCRETE;
        } else {
            len = 100; h1 = 11;
            hangarHalf = 11; hangarTop = 8; hangarLen = 38;
            erFrom = 40; erTo = 55; erTop = 8;
            d2z0 = 8; d2z1 = 74; d2y0 = 12; d2y1 = 19; d2cap = 9;
            d3z0 = 48; d3z1 = 66; d3y1 = 25; d3cap = 6;
            towerZ0 = 50; towerZ1 = 60; towerHalf = 4; towerTop = 30;
            m1 = Material.WHITE_CONCRETE; m2 = Material.LIGHT_GRAY_CONCRETE; m3 = Material.QUARTZ_BLOCK;
            trim = Material.GRAY_CONCRETE; floor = Material.GRAY_CONCRETE; light = Material.SEA_LANTERN;
            glass = Material.CYAN_STAINED_GLASS; accent = Material.ORANGE_CONCRETE;
        }
    }

    public static Plan build(Kind k) {
        return new Blueprint(k).make();
    }

    private int hw(int z) {
        if (kind == Kind.IMPERIAL) return 1 + (int) (27 * (1 - z / 112.0));
        if (z <= 40) return 13;
        return Math.max(3, 13 - (int) Math.round(10 * (z - 40) / 60.0));
    }

    private int hw2(int z) {
        return Math.min(hw(z) - (kind == Kind.IMPERIAL ? 4 : 3), d2cap);
    }

    private int hw3(int z) {
        return Math.min(hw2(z) - 3, d3cap);
    }

    private Material skin(int x, int y, int z) {
        int h = Math.abs((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) % 100;
        return h < 62 ? m1 : h < 88 ? m2 : m3;
    }

    private Plan make() {
        Plan p = new Plan();
        Canvas c = p.canvas;
        p.length = len;
        p.halfWidth = hw(0);
        p.height = towerTop + 1;
        // ---- casco macizo
        for (int z = 0; z <= len; z++) {
            int w = hw(z);
            for (int x = -w; x <= w; x++) for (int y = 0; y <= h1; y++) c.set(x, y, z, skin(x, y, z));
        }
        for (int z = d2z0; z <= d2z1; z++) {
            int w = hw2(z);
            for (int x = -w; x <= w; x++) for (int y = d2y0; y <= d2y1; y++) c.set(x, y, z, skin(x, y, z));
        }
        for (int z = d3z0; z <= d3z1; z++) {
            int w = hw3(z);
            if (w < 2) continue;
            for (int x = -w; x <= w; x++) for (int y = d2y1 + 1; y <= d3y1; y++) c.set(x, y, z, skin(x, y, z));
        }
        // torre del puente (con alas)
        c.box(-towerHalf, d3y1 + 1, towerZ0, towerHalf, towerTop, towerZ1, m1);
        c.box(-towerHalf - 6, towerTop - 5, towerZ0 + 4, towerHalf + 6, towerTop - 2, towerZ0 + 9, m2);
        // franjas de color del casco
        for (int z = 6; z < len - 8; z += 1) {
            int w = hw(z);
            if (z % 12 < 2) for (int s = -1; s <= 1; s += 2) c.paint(s * w, 1, z, s * w, 3, z, accent);
        }
        // motores en la popa
        int ex = kind == Kind.IMPERIAL ? 22 : 14;
        int ey = kind == Kind.IMPERIAL ? 7 : 5;
        for (int s = -1; s <= 1; s += 2) {
            int r = kind == Kind.IMPERIAL ? 5 : 3;
            c.box(s * ex - r, ey - r, -6, s * ex + r, ey + r, -1, trim);
            c.box(s * ex - r + 1, ey - r + 1, -6, s * ex + r - 1, ey + r - 1, -2, Material.AIR);
            c.box(s * ex - r + 1, ey - r + 1, -4, s * ex + r - 1, ey + r - 1, -3, light);
        }
        // ---- hangar (abierto por la popa)
        int hh = hangarHalf;
        c.air(-hh, 1, -1, hh, hangarTop, hangarLen);
        c.box(-hh, 0, -1, hh, 0, hangarLen, floor);
        for (int z = 0; z <= hangarLen; z++) {
            for (int x : new int[]{-hh * 2 / 3, 0, hh * 2 / 3}) c.set(x, 0, z, z % 4 < 2 ? Material.YELLOW_CONCRETE : floor);
            if (z % 8 == 0) {
                c.box(-hh, 1, z, -hh, hangarTop, z, trim);
                c.box(hh, 1, z, hh, hangarTop, z, trim);
            }
            if (z % 6 == 3) for (int x : new int[]{-hh * 2 / 3, 0, hh * 2 / 3}) c.set(x, hangarTop, z, light);
        }
        // pared del fondo del hangar y puertas
        c.box(-hh, 1, hangarLen + 1, hh, hangarTop, hangarLen + 2, trim);
        int dw = kind == Kind.IMPERIAL ? 3 : 2;
        for (int s = -1; s <= 1; s += 2) c.air(s * (hh - 4) - dw / 2, 1, hangarLen + 1, s * (hh - 4) + dw / 2, 4, hangarLen + 2);
        c.air(-1, 1, hangarLen + 1, 1, 4, hangarLen + 2);
        // ---- sala de motores
        for (int z = erFrom; z <= erTo; z++) {
            int w = Math.min(hw(z) - 3, kind == Kind.IMPERIAL ? 12 : 8);
            if (w < 3) continue;
            c.air(-w, 1, z, w, erTop, z);
            c.box(-w, 0, z, w, 0, z, floor);
            if (z % 4 == 0) for (int s = -1; s <= 1; s += 2) c.set(s * w, erTop, z, light);
        }
        // pasillo entre el hangar y la sala (por las puertas), a lo largo del eje
        c.air(-1, 1, hangarLen + 2, 1, 4, erFrom);
        for (int z = hangarLen + 2; z < erFrom; z += 4) c.set(0, 4, z, light);
        // nucleos
        int cyi = (2 + erTop - 1) / 2;
        double cy = (2 + erTop - 1) / 2.0 + 0.5;
        int[][] cs = kind == Kind.IMPERIAL ? new int[][]{{-8, 56}, {8, 56}, {0, 64}} : new int[][]{{-4, 46}, {4, 46}, {0, 42}};
        double rad = kind == Kind.IMPERIAL ? 3.0 : 2.5;
        for (int[] q : cs) {
            c.box(q[0] - 3, 1, q[1] - 3, q[0] + 3, 1, q[1] + 3, trim);
            c.box(q[0] - 2, 2, q[1] - 2, q[0] + 2, erTop - 1, q[1] + 2, Material.LIGHT_BLUE_STAINED_GLASS);
            c.box(q[0] - 1, 2, q[1] - 1, q[0] + 1, erTop - 1, q[1] + 1, Material.SEA_LANTERN);
            c.box(q[0] - 2, erTop - 1, q[1] - 2, q[0] + 2, erTop - 1, q[1] + 2, trim);
            p.cores.add(new Core(q[0], cy, q[1], rad));
        }
        // ventilas laterales: los nucleos de los lados se ven y se pueden disparar desde afuera
        for (int i = 0; i < 2; i++) {
            int sx = cs[i][0] < 0 ? -1 : 1;
            int z0 = cs[i][1] - 3, z1 = cs[i][1] + 3;
            int xs = Math.abs(cs[i][0]) + 3;
            int xe = hw(cs[i][1]) + 2;
            c.air(Math.min(sx * xs, sx * xe), Math.max(1, cyi - 3), z0, Math.max(sx * xs, sx * xe), Math.min(erTop, cyi + 3), z1);
            for (int z = z0; z <= z1; z++) {
                c.set(sx * (hw(z) + 1), Math.max(0, cyi - 4), z, accent);
                c.set(sx * (hw(z) + 1), Math.min(erTop + 1, cyi + 4), z, accent);
            }
        }
        // chimenea del nucleo central hasta el cielo
        {
            int[] q = cs[2];
            c.air(q[0] - 3, erTop, q[1] - 3, q[0] + 3, d2y1 + 1, q[1] + 3);
        }
        // ---- cubierta 2: pasillo central y bahias de torretas
        int cz1 = d2z1 - 2;
        for (int z = d2z0 + 2; z <= cz1; z++) {
            int w = Math.min(3, hw2(z) - 1);
            if (w < 1) continue;
            c.air(-w, d2y0 + 1, z, w, d2y0 + 5, z);
            c.box(-w, d2y0, z, w, d2y0, z, floor);
            if (z % 5 == 0) c.set(0, d2y0 + 5, z, light);
        }
        int[] bayZ = kind == Kind.IMPERIAL ? new int[]{22, 40} : new int[]{20, 34};
        for (int bz : bayZ) {
            for (int s = -1; s <= 1; s += 2) {
                int w = hw2(bz) - 1;
                c.air(Math.min(s * 4, s * w), d2y0 + 1, bz - 3, Math.max(s * 4, s * w), d2y0 + 6, bz + 3);
                c.box(Math.min(s * 4, s * w), d2y0, bz - 3, Math.max(s * 4, s * w), d2y0, bz + 3, floor);
                // ventana grande al espacio
                int wx = hw2(bz);
                c.air(Math.min(s * (w - 1), s * (wx + 1)), d2y0 + 2, bz - 2, Math.max(s * (w - 1), s * (wx + 1)), d2y0 + 5, bz + 2);
                c.set(s * (w - 2), d2y0 + 6, bz, light);
                c.set(s * (w - 3), d2y0 + 6, bz, light);
                p.bayTurrets.add(new Mount(s * (w - 2) + 0.0, d2y0 + 1, bz, s, 0));
            }
        }
        // torretas en la cubierta
        int[] topZ = kind == Kind.IMPERIAL ? new int[]{16, 30, 60} : new int[]{12, 24, 40};
        for (int tz : topZ) {
            for (int s = -1; s <= 1; s += 2) {
                int x = hw2(tz) - 2;
                c.box(s * x - 2, d2y1 + 1, tz - 2, s * x + 2, d2y1 + 1, tz + 2, trim);
                p.topTurrets.add(new Mount(s * x + 0.0, d2y1 + 2, tz, s, 0));
            }
        }
        // ---- escaleras (andamios) entre cubiertas
        int sxs = kind == Kind.IMPERIAL ? 50 : 44;
        int shx = kind == Kind.IMPERIAL ? -2 : -1;
        c.air(shx, erTop + 1, sxs, shx + 1, d2y0 + 5, sxs + 1);
        int bx = 1, bz = kind == Kind.IMPERIAL ? 20 : 52;
        if (kind == Kind.IMPERIAL) {
            // cubierta 2 -> sala de control y torre del puente
            c.air(bx, d2y0 + 5, bz, bx + 1, towerTop - 1, bz + 1);
            c.air(-towerHalf + 1, d3y1 + 2, towerZ0 + 1, towerHalf - 1, towerTop - 1, towerZ1 - 1);
            c.air(-5, d2y1 + 2, d3z0 + 3, 5, d3y1 - 1, d3z0 + 13);
            for (int s = -1; s <= 1; s += 2) c.box(s * (towerHalf), towerTop - 3, towerZ1, s * (towerHalf), towerTop - 2, towerZ1, glass);
            c.box(-towerHalf + 1, towerTop - 3, towerZ1, towerHalf - 1, towerTop - 2, towerZ1, glass);
            c.box(-towerHalf - 5, towerTop - 4, towerZ0 + 5, towerHalf + 5, towerTop - 3, towerZ0 + 8, glass);
            c.set(0, towerTop - 1, towerZ0 + 6, light);
            c.set(0, d3y1 - 1, d3z0 + 8, light);
        } else {
            c.air(bx, d2y0 + 5, bz, bx + 1, towerTop - 1, bz + 1);
            c.air(-towerHalf + 1, d3y1 + 1, towerZ0 + 1, towerHalf - 1, towerTop - 1, towerZ1 - 1);
            c.box(-towerHalf + 1, towerTop - 3, towerZ1, towerHalf - 1, towerTop - 2, towerZ1, glass);
            c.set(0, towerTop - 1, towerZ0 + 4, light);
        }
        // andamios (se ponen al final para que no los borre ninguna sala)
        for (int y = 1; y <= d2y0 + 4; y++) c.set(shx, y, sxs, Material.SCAFFOLDING);
        for (int y = d2y0 + 1; y < towerTop - 1; y++) c.set(bx, y, bz, Material.SCAFFOLDING);
        // ---- naves en el hangar (miran a la popa para salir volando)
        if (kind == Kind.IMPERIAL) {
            String[] t = {"tie_fighter", "tie_fighter", "tie_interceptor", "tie_interceptor", "tie_bomber", "tie_bomber"};
            int[][] pos = {{-9, 10}, {9, 10}, {-9, 22}, {9, 22}, {-9, 34}, {9, 34}};
            for (int i = 0; i < t.length; i++) p.craft.add(new Craft(t[i], new Mount(pos[i][0], 1, pos[i][1], 0, -1)));
        } else {
            String[] t = {"xwing", "xwing", "awing", "ywing"};
            int[][] pos = {{-6, 8}, {6, 8}, {-6, 20}, {6, 20}};
            for (int i = 0; i < t.length; i++) p.craft.add(new Craft(t[i], new Mount(pos[i][0], 1, pos[i][1], 0, -1)));
            p.craft.add(new Craft("gr75", new Mount(0, 1, 31, 0, -1)));
        }
        for (int s = -1; s <= 1; s += 2) p.spawns.add(new Mount(s * 3, 1, hangarLen - 3, 0, -1));
        p.spawns.add(new Mount(0, d2y0 + 1, 12, 0, 1));
        p.entry = new Mount(0, 1, hangarLen - 4, 0, -1);
        return p;
    }
}
