package com.lostworld.skywars;

import com.lostworld.salas.api.GeneradorMapa;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Dibuja los 8 mapas de SkyWars por codigo. Cada mapa tiene 12 islas de salida (una jaula por jugador)
 * alrededor de un centro, mas islas medianas y un centro con su estructura (cofres buenos).
 *
 * Parametros: tema (clasico, nevado, desierto, nether, end, cielo, jungla, volcan). El resto sale del tema.
 * Marcadores: spawn (piso de la jaula, con yaw hacia el centro), cofre_isla, cofre_medio, cofre_centro,
 * centro (piso del centro) y espectadores.
 * Sin plantas, arena ni agua/lava suelta: nada que se caiga o fluya, para que la sala se restaure bien.
 */
public final class GeneradorSky implements GeneradorMapa {

    public static final String[] TEMAS = {"clasico", "nevado", "desierto", "nether", "end", "cielo", "jungla", "volcan"};

    /** Altura de la superficie de todas las islas de salida y del centro. */
    private static final int Y = 40;

    private record Tema(String sup, String sub, String nucleo, String veta, String arbol, String layout,
                        int radioIsla, int anillo, int piedras, int radioCentro) {}

    private static Tema tema(String id) {
        return switch (id) {
            case "nevado" -> new Tema("SNOW_BLOCK", "PACKED_ICE", "STONE", "BLUE_ICE", "abeto", "doble", 10, 62, 0, 13);
            case "desierto" -> new Tema("SMOOTH_SANDSTONE", "SANDSTONE", "ORANGE_TERRACOTTA", "RED_SANDSTONE", "ruina", "cruz", 8, 32, 4, 19);
            case "nether" -> new Tema("NETHERRACK", "NETHERRACK", "BLACKSTONE", "GLOWSTONE", "carmesi", "anillo", 7, 60, 4, 15);
            case "end" -> new Tema("END_STONE", "END_STONE", "END_STONE_BRICKS", "PURPUR_BLOCK", "pilar_end", "doble", 10, 64, 0, 17);
            case "cielo" -> new Tema("SMOOTH_QUARTZ", "QUARTZ_BLOCK", "CALCITE", "LIGHT_BLUE_CONCRETE", "pilar_cielo", "anillo", 8, 60, 6, 15);
            case "jungla" -> new Tema("MOSS_BLOCK", "MUD", "STONE", "MOSSY_COBBLESTONE", "jungla", "anillo", 8, 58, 8, 16);
            case "volcan" -> new Tema("BLACKSTONE", "BASALT", "DEEPSLATE", "MAGMA_BLOCK", "espina", "cruz", 9, 34, 4, 21);
            default -> new Tema("GRASS_BLOCK", "DIRT", "STONE", "COBBLESTONE", "roble", "anillo", 8, 58, 6, 16);
        };
    }

    // ------------------------------------------------------------------ estado del dibujo

    private Lienzo l;
    private Random r;
    private Tema t;
    private final List<double[]> spawns = new ArrayList<>();

    @Override
    public void generar(Lienzo lienzo, ConfigurationSection par) {
        l = lienzo;
        String id = par == null ? "clasico" : par.getString("tema", "clasico");
        t = tema(id);
        long semilla = 7919L * (id.hashCode() & 0xFFFF) + 13;
        r = new Random(semilla);
        spawns.clear();

        switch (t.layout) {
            case "doble" -> {
                for (int k = 0; k < 8; k++) salida(Math.PI * 2 * k / 8 + Math.PI / 8, t.anillo, t.radioIsla);
                for (int k = 0; k < 4; k++) salida(Math.PI / 2 * k, 30, 7);
                piedras(0);
            }
            case "cruz" -> {
                int[] d = {t.anillo, t.anillo + 24, t.anillo + 48};
                int[] ri = {7, 8, 9};
                for (int k = 0; k < 4; k++) for (int j = 0; j < 3; j++) salida(Math.PI / 2 * k, d[j], ri[j]);
                piedras(t.piedras);
            }
            default -> {
                for (int k = 0; k < 12; k++) salida(Math.PI * 2 * k / 12, t.anillo, t.radioIsla);
                piedras(t.piedras);
            }
        }
        centro();

        l.marcador("centro", 0, Y, 0, 0);
        l.marcador("espectadores", 0, Y + 26, 0, 0);
    }

    // ------------------------------------------------------------------ islas

    private static int px(double cx, double ang, double d) { return (int) Math.round(cx + Math.cos(ang) * d); }

    private static int pz(double cz, double ang, double d) { return (int) Math.round(cz + Math.sin(ang) * d); }

    /** Isla de salida: jaula con el spawn hacia afuera, dos cofres hacia el centro y un adorno. */
    private void salida(double ang, double dist, int radio) {
        int cx = px(0, ang, dist), cz = pz(0, ang, dist);
        isla(cx, cz, Y, radio);
        int sx = px(cx, ang, radio * 0.30), sz = pz(cz, ang, radio * 0.30);
        spawns.add(new double[]{sx, sz});
        float yaw = (float) Math.toDegrees(Math.atan2(sx, -sz));   // hacia el origen (0,0)
        l.marcador("spawn", sx, Y, sz, yaw);
        jaula(sx, sz);
        double ia = ang + Math.PI;     // hacia el centro del mapa
        cofre(px(cx, ia, radio * 0.42), pz(cz, ia, radio * 0.42), cx, cz, "cofre_isla", sx, sz);
        cofre(px(cx, ang + Math.PI / 2, radio * 0.5), pz(cz, ang + Math.PI / 2, radio * 0.5), cx, cz, "cofre_isla", sx, sz);
        adorno(cx, cz, radio, ang, sx, sz);
    }

    /** Islas chicas entre las de salida (pasos para llegar al centro), cada una con un cofre. */
    private void piedras(int n) {
        if (n <= 0) return;
        double d = t.layout.equals("cruz") ? 40 : (t.layout.equals("anillo") ? 32 : 30);
        double base = t.layout.equals("cruz") ? Math.PI / 4 : Math.PI / n;
        for (int k = 0; k < n; k++) {
            double ang = base + Math.PI * 2 * k / n;
            int cx = px(0, ang, d), cz = pz(0, ang, d);
            int radio = 5;
            isla(cx, cz, Y + (k % 2 == 0 ? 0 : 2), radio);
            int y = Y + (k % 2 == 0 ? 0 : 2);
            cofreEn(cx, y, cz, 0, 0, "cofre_medio");
        }
    }

    /** Isla flotante: capa de arriba, dos de debajo y un cono invertido con el nucleo. */
    private void isla(int cx, int cz, int ytop, int radio) {
        double p1 = r.nextDouble() * 6.28, p2 = r.nextDouble() * 6.28;
        int fondo = (int) Math.round(radio * 1.15) + 2;
        for (int dy = 0; dy <= fondo; dy++) {
            double f = Math.sqrt(Math.max(0, 1.0 - Math.pow(dy / (double) (fondo + 1), 2)));
            double rr = radio * f;
            int ext = (int) Math.ceil(radio * 1.25) + 1;
            for (int x = -ext; x <= ext; x++) for (int z = -ext; z <= ext; z++) {
                double d = Math.hypot(x, z);
                double th = Math.atan2(z, x);
                double ruido = 1 + 0.10 * Math.sin(3 * th + p1) + 0.07 * Math.sin(5 * th + p2);
                if (d > rr * ruido) continue;
                String m;
                if (dy == 0) m = t.sup;
                else if (dy <= 2) m = t.sub;
                else m = r.nextInt(100) < 9 ? t.veta : t.nucleo;
                l.bloque(cx + x, ytop - dy, cz + z, m);
            }
        }
    }

    private void jaula(int sx, int sz) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            boolean borde = Math.abs(x) == 1 || Math.abs(z) == 1;
            if (borde) {
                l.bloque(sx + x, Y + 1, sz + z, "GLASS");
                l.bloque(sx + x, Y + 2, sz + z, "GLASS");
            }
            l.bloque(sx + x, Y + 3, sz + z, "GLASS");
        }
    }

    // ------------------------------------------------------------------ cofres

    /** Cofre en (x,z) de la isla con centro (cx,cz), mirando hacia el centro de la isla. */
    private void cofre(int x, int z, int cx, int cz, String marca, int sx, int sz) {
        // que no quede pegado a la jaula
        if (Math.abs(x - sx) <= 2 && Math.abs(z - sz) <= 2) { x = cx; z = cz; }
        cofreEn(x, Y, z, cx, cz, marca);
    }

    private void cofreEn(int x, int ysuelo, int z, int haciaX, int haciaZ, String marca) {
        int dx = haciaX - x, dz = haciaZ - z;
        String cara = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? "east" : "west") : (dz >= 0 ? "south" : "north");
        if (dx == 0 && dz == 0) cara = "south";
        l.bloque(x, ysuelo + 1, z, "minecraft:chest[facing=" + cara + "]");
        l.marcador(marca, x, ysuelo + 1, z, 0);
    }

    // ------------------------------------------------------------------ adornos (arboles, pilares)

    private void adorno(int cx, int cz, int radio, double ang, int sx, int sz) {
        int n = radio >= 9 ? 2 : 1;
        for (int i = 0; i < n; i++) {
            for (int intento = 0; intento < 12; intento++) {
                double a = ang + Math.PI * (0.55 + r.nextDouble() * 0.9) * (i == 0 ? 1 : -1);
                double d = radio * (0.45 + r.nextDouble() * 0.25);
                int x = px(cx, a, d), z = pz(cz, a, d);
                if (Math.hypot(x - sx, z - sz) < 5) continue;
                if (Math.hypot(x - px(cx, ang + Math.PI, radio * 0.42), z - pz(cz, ang + Math.PI, radio * 0.42)) < 3) continue;
                if (Math.hypot(x - px(cx, ang + Math.PI / 2, radio * 0.5), z - pz(cz, ang + Math.PI / 2, radio * 0.5)) < 3) continue;
                decoracion(x, Y, z, 0);
                break;
            }
        }
    }

    private void decoracion(int x, int y, int z, int grande) {
        int h;
        switch (t.arbol) {
            case "abeto" -> {
                h = 6 + grande;
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "SPRUCE_LOG");
                int[] rad = {3, 2, 2, 1, 1, 0};
                for (int k = 0; k < rad.length; k++) hojas(x, y + h - k + (grande > 0 ? 0 : 0), z, rad[k], "SPRUCE_LEAVES");
                l.bloque(x, y + h + 1, z, "minecraft:spruce_leaves[persistent=true]");
            }
            case "jungla" -> {
                h = 7 + grande;
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "JUNGLE_LOG");
                hojas(x, y + h - 1, z, 3, "JUNGLE_LEAVES");
                hojas(x, y + h, z, 3, "JUNGLE_LEAVES");
                hojas(x, y + h + 1, z, 2, "JUNGLE_LEAVES");
                hojas(x, y + h + 2, z, 1, "JUNGLE_LEAVES");
            }
            case "carmesi" -> {
                h = 4 + grande;
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "CRIMSON_STEM");
                hojas(x, y + h - 1, z, 2, "NETHER_WART_BLOCK");
                hojas(x, y + h, z, 2, "NETHER_WART_BLOCK");
                hojas(x, y + h + 1, z, 1, "NETHER_WART_BLOCK");
                l.bloque(x, y + h + 2, z, "SHROOMLIGHT");
            }
            case "pilar_end" -> {
                h = 5 + r.nextInt(4);
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "PURPUR_PILLAR");
                l.bloque(x, y + h + 1, z, "OBSIDIAN");
            }
            case "pilar_cielo" -> {
                h = 3 + r.nextInt(3);
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "QUARTZ_PILLAR");
                l.bloque(x, y + h + 1, z, "SEA_LANTERN");
            }
            case "ruina" -> {
                h = 2 + r.nextInt(3);
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, i == h ? "CHISELED_SANDSTONE" : "CUT_SANDSTONE");
                l.bloque(x + 1, y + 1, z, "CUT_SANDSTONE");
            }
            case "espina" -> {
                h = 3 + r.nextInt(3);
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "BASALT");
                l.bloque(x, y + 1, z + 1, "MAGMA_BLOCK");
            }
            default -> {   // roble
                h = 4 + grande;
                for (int i = 1; i <= h; i++) l.bloque(x, y + i, z, "OAK_LOG");
                hojas(x, y + h - 1, z, 2, "OAK_LEAVES");
                hojas(x, y + h, z, 2, "OAK_LEAVES");
                hojas(x, y + h + 1, z, 1, "OAK_LEAVES");
                l.bloque(x, y + h + 2, z, "minecraft:oak_leaves[persistent=true]");
            }
        }
    }

    /** Disco de hojas (persistentes, no se caen) de radio rad, sin pisar el tronco. */
    private void hojas(int cx, int y, int cz, int rad, String mat) {
        String data = "minecraft:" + mat.toLowerCase(java.util.Locale.ROOT) + (mat.endsWith("LEAVES") ? "[persistent=true]" : "");
        for (int x = -rad; x <= rad; x++) for (int z = -rad; z <= rad; z++) {
            if (x == 0 && z == 0) continue;
            if (Math.abs(x) == rad && Math.abs(z) == rad && rad > 1) continue;
            l.bloque(cx + x, y, cz + z, data);
        }
    }

    // ------------------------------------------------------------------ centro

    private void centro() {
        int rc = t.radioCentro;
        isla(0, 0, Y, rc);
        switch (t.arbol) {
            case "abeto" -> {   // pico de hielo con plataforma arriba
                for (int y = 1; y <= 14; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                    l.bloque(x, Y + y, z, "PACKED_ICE");
                disco(0, Y + 14, 0, 5, "BLUE_ICE");
                cofreEn(3, Y + 14, 0, 0, 0, "cofre_centro");
                cofreEn(-3, Y + 14, 0, 0, 0, "cofre_centro");
                cofreEn(0, Y + 14, 3, 0, 0, "cofre_centro");
                cofreEn(0, Y + 14, -3, 0, 0, "cofre_centro");
                cofreEn(7, Y, 0, 0, 0, "cofre_medio");
                cofreEn(-7, Y, 0, 0, 0, "cofre_medio");
            }
            case "ruina" -> {   // piramide con los cofres arriba
                for (int i = 0; i < 9; i++) {
                    int h = 11 - i;
                    for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++)
                        l.bloque(x, Y + 1 + i, z, i % 3 == 2 ? "CUT_SANDSTONE" : "SANDSTONE");
                }
                int top = Y + 9;
                for (int[] c : new int[][]{{1, 1}, {-1, 1}, {1, -1}, {-1, -1}}) cofreEn(c[0], top, c[1], 0, 0, "cofre_centro");
                for (int[] c : new int[][]{{15, 0}, {-15, 0}, {0, 15}, {0, -15}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_medio");
            }
            case "carmesi" -> {   // fortaleza abierta
                for (int a = -8; a <= 8; a++) for (int y = 1; y <= 5; y++) {
                    boolean puerta = Math.abs(a) <= 1 && y <= 3;
                    if (puerta) continue;
                    String m = y == 5 && Math.abs(a) % 2 == 0 ? "NETHER_BRICK_FENCE" : (y == 5 ? "NETHER_BRICKS" : (r.nextInt(8) == 0 ? "CRACKED_NETHER_BRICKS" : "NETHER_BRICKS"));
                    l.bloque(a, Y + y, 8, m);
                    l.bloque(a, Y + y, -8, m);
                    l.bloque(8, Y + y, a, m);
                    l.bloque(-8, Y + y, a, m);
                }
                for (int[] c : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
                for (int y = 1; y <= 3; y++) l.bloque(0, Y + y, 0, y == 3 ? "GLOWSTONE" : "NETHER_BRICKS");
            }
            case "pilar_end" -> {   // 6 pilares de obsidiana
                for (int k = 0; k < 6; k++) {
                    double a = Math.PI * 2 * k / 6;
                    int x = px(0, a, 12), z = pz(0, a, 12), h = 10 + (k % 3) * 3;
                    for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 0; dz++)
                        for (int y = 1; y <= h; y++) l.bloque(x + dx, Y + y, z + dz, "OBSIDIAN");
                }
                for (int[] c : new int[][]{{4, 0}, {-4, 0}, {0, 4}, {0, -4}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
            }
            case "pilar_cielo" -> {   // plataforma con columnas y altar
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    int x = px(0, a, 10), z = pz(0, a, 10);
                    for (int y = 1; y <= 7; y++) l.bloque(x, Y + y, z, "QUARTZ_PILLAR");
                    l.bloque(x, Y + 8, z, "SEA_LANTERN");
                }
                disco(0, Y + 1, 0, 2, "CHISELED_QUARTZ_BLOCK");
                for (int[] c : new int[][]{{4, 0}, {-4, 0}, {0, 4}, {0, -4}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
            }
            case "jungla" -> {   // arbol gigante
                for (int y = 1; y <= 22; y++) for (int x = 0; x <= 1; x++) for (int z = 0; z <= 1; z++)
                    l.bloque(x, Y + y, z, "JUNGLE_LOG");
                int[] rad = {4, 6, 8, 8, 7, 5, 3};
                for (int k = 0; k < rad.length; k++) discoHojas(0, Y + 16 + k, 0, rad[k]);
                for (int[] c : new int[][]{{4, 1}, {-4, 0}, {1, 5}, {0, -4}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
            }
            case "espina" -> {   // volcan con crater de magma
                for (int i = 0; i <= 11; i++) {
                    double rad = 14 - i * 0.95;
                    int ext = (int) Math.ceil(rad);
                    for (int x = -ext; x <= ext; x++) for (int z = -ext; z <= ext; z++) {
                        double d = Math.hypot(x, z);
                        if (d > rad) continue;
                        boolean crater = i >= 10 && d <= 2.6;
                        String m = crater ? "MAGMA_BLOCK" : (r.nextInt(7) == 0 ? "BASALT" : (r.nextInt(9) == 0 ? "SMOOTH_BASALT" : "BLACKSTONE"));
                        if (i == 11 && d <= 2.6) m = "MAGMA_BLOCK";
                        l.bloque(x, Y + 1 + i, z, m);
                    }
                }
                cofreEn(4, Y + 12, 0, 0, 0, "cofre_centro");
                cofreEn(-4, Y + 12, 0, 0, 0, "cofre_centro");
                for (int[] c : new int[][]{{17, 0}, {-17, 0}, {0, 17}, {0, -17}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
            }
            default -> {   // clasico: roble grande y cofres alrededor
                decoracion(0, Y, 0, 5);
                for (int[] c : new int[][]{{6, 0}, {-6, 0}, {0, 6}, {0, -6}}) cofreEn(c[0], Y, c[1], 0, 0, "cofre_centro");
            }
        }
    }

    private void disco(int cx, int y, int cz, int rad, String mat) {
        for (int x = -rad; x <= rad; x++) for (int z = -rad; z <= rad; z++)
            if (Math.hypot(x, z) <= rad + 0.3) l.bloque(cx + x, y, cz + z, mat);
    }

    private void discoHojas(int cx, int y, int cz, int rad) {
        for (int x = -rad; x <= rad + 1; x++) for (int z = -rad; z <= rad + 1; z++) {
            if (x >= 0 && x <= 1 && z >= 0 && z <= 1) continue;
            double d = Math.hypot(x - 0.5, z - 0.5);
            if (d <= rad + 0.4) l.bloque(cx + x, y, cz + z, "minecraft:jungle_leaves[persistent=true]");
        }
    }
}
