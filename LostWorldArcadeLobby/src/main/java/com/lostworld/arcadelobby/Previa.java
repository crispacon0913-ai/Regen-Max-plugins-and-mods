package com.lostworld.arcadelobby;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Previsualizacion en imagenes (isometrica y planta) generada con el mismo codigo del plugin.
 * Uso: java -cp ... com.lostworld.arcadelobby.Previa [modulo|todo] carpetaSalida
 */
public final class Previa {
    private static final Map<String, int[]> COL = new HashMap<>();
    private static final java.util.Set<String> LUZ = new java.util.HashSet<>(java.util.List.of(
            "sea_lantern", "pearlescent_froglight", "ochre_froglight", "verdant_froglight", "glowstone",
            "shroomlight", "end_rod", "jack_o_lantern", "redstone_lamp"));

    static {
        String[][] dye = {
                {"white", "233,236,236"}, {"orange", "240,118,19"}, {"magenta", "189,68,179"},
                {"light_blue", "58,175,217"}, {"yellow", "248,198,39"}, {"lime", "112,185,25"},
                {"pink", "237,141,172"}, {"gray", "62,68,71"}, {"light_gray", "142,142,134"},
                {"cyan", "21,137,145"}, {"purple", "121,42,172"}, {"blue", "53,57,157"},
                {"brown", "114,71,40"}, {"green", "84,109,27"}, {"red", "160,39,34"}, {"black", "8,10,15"}};
        for (String[] d : dye) {
            int[] c = rgb(d[1]);
            for (String t : new String[]{"concrete", "wool", "terracotta", "concrete_powder", "stained_glass", "glazed_terracotta", "carpet"})
                COL.put(d[0] + "_" + t, c);
        }
        put("polished_deepslate", "72,72,73"); put("deepslate_tiles", "54,54,55");
        put("polished_blackstone", "53,48,56"); put("sea_lantern", "120,225,225");
        put("pearlescent_froglight", "240,150,215"); put("ochre_froglight", "250,205,90");
        put("verdant_froglight", "229,244,228"); put("end_rod", "255,255,255");
        put("stone", "125,125,125"); put("smooth_stone", "158,158,158"); put("iron_block", "220,220,220");
        put("iron_bars", "140,142,143"); put("gold_block", "246,208,61"); put("quartz_block", "236,230,223");
        put("smooth_quartz", "236,230,223"); put("glowstone", "171,131,84"); put("shroomlight", "240,146,70");
        put("light_gray_stained_glass", "150,150,150"); put("tinted_glass", "44,38,46"); put("glass", "190,220,230");
        put("oak_planks", "162,130,78"); put("spruce_planks", "114,84,48"); put("dark_oak_planks", "66,43,20");
        put("lightning_rod", "200,120,70"); put("copper_block", "192,107,79"); put("redstone_block", "170,24,10");
        put("cherry_planks", "226,178,172"); put("snow_block", "249,254,254"); put("sandstone", "216,203,155"); put("bone_block", "229,225,207");
    }

    private static void put(String k, String v) { COL.put(k, rgb(v)); }

    private static int[] rgb(String s) {
        String[] p = s.split(",");
        return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
    }

    private static String base(String b) {
        int i = b.indexOf('[');
        String n = i >= 0 ? b.substring(0, i) : b;
        return n.startsWith("minecraft:") ? n.substring(10) : n;
    }

    private static int[] color(String b) {
        String n = base(b);
        int[] c = COL.get(n);
        if (c == null) c = COL.get(n.replace("_slab", "").replace("_stairs", "").replace("_wall", "").replace("_fence", ""));
        return c != null ? c : new int[]{255, 0, 255};
    }

    private static boolean opaco(Lienzo l, int x, int y, int z) {
        String b = l.obtener(x, y, z);
        if (b == null || b.equals(Lienzo.AIRE)) return false;
        String n = base(b);
        return !(n.contains("glass") || n.equals("end_rod") || n.equals("iron_bars"));
    }

    /** Imagen isometrica. rot = giros de 90 grados, corte = quitar techo y paredes cercanas. */
    public static BufferedImage iso(Lienzo l, int rot, boolean corte, int maxY) { return iso(l, rot, corte, maxY, 1); }

    public static BufferedImage iso(Lienzo l, int rot, boolean corte, int maxY, int esc) {
        final int W = 12 * esc, H = 6 * esc, V = 7 * esc;
        // tamano
        int ancho = (Lienzo.AX + Lienzo.AZ) * W / 2 + 60;
        int oy = 30 + Lienzo.AY * V + (Lienzo.AX - 1) * H / 2;
        int alto = oy + (Lienzo.AX - 1) * H / 2 + 50;
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(10, 8, 22), 0, alto, new Color(26, 14, 44)));
        g.fillRect(0, 0, ancho, alto);
        List<int[]> luces = new ArrayList<>();
        int ox = ancho / 2;
        // orden: x'+z' ascendente, y ascendente
        int N = Lienzo.AX;
        for (int s = 0; s < 2 * N - 1; s++) {
            for (int y = Lienzo.Y0; y <= Math.min(maxY, Lienzo.Y1); y++) {
                for (int a = 0; a < N; a++) {
                    int b = s - a;
                    if (b < 0 || b >= N) continue;
                    // (a,b) = coordenadas rotadas 0..60 -> mundo
                    int x, z;
                    int ra = a - Lienzo.X1, rb = b - Lienzo.X1;
                    switch (rot & 3) {
                        case 0 -> { x = ra; z = rb; }
                        case 1 -> { x = rb; z = -ra; }
                        case 2 -> { x = -ra; z = -rb; }
                        default -> { x = -rb; z = ra; }
                    }
                    String blk = l.obtener(x, y, z);
                    if (blk == null || blk.equals(Lienzo.AIRE)) continue;
                    if (corte && (y >= 21 || (y >= 4 && (ra >= 28 || rb >= 28)))) continue;
                    int[] c = color(blk);
                    boolean luz = LUZ.contains(base(blk));
                    int[] d1 = dir(rot, 0, 0), dz = dir(rot, 0, 1), dx = dir(rot, 1, 0);
                    boolean top = !opaco(l, x, y + 1, z) || (corte && y + 1 >= 22);
                    boolean izq = !opaco(l, x + dz[0], y, z + dz[1]);
                    boolean der = !opaco(l, x + dx[0], y, z + dx[1]);
                    if (!top && !izq && !der) continue;
                    int cx = ox + (ra - rb) * W / 2;
                    int cy = oy + (ra + rb) * H / 2 - (y - Lienzo.Y0) * V;
                    if (top) cara(g, new int[]{cx, cx + W / 2, cx, cx - W / 2}, new int[]{cy - H / 2, cy, cy + H / 2, cy}, c, luz ? 1.0 : 1.0, luz);
                    if (izq) cara(g, new int[]{cx - W / 2, cx, cx, cx - W / 2}, new int[]{cy, cy + H / 2, cy + H / 2 + V, cy + V}, c, luz ? 0.95 : 0.72, luz);
                    if (der) cara(g, new int[]{cx, cx + W / 2, cx + W / 2, cx}, new int[]{cy + H / 2, cy, cy + V, cy + H / 2 + V}, c, luz ? 0.85 : 0.5, luz);
                    if (luz) luces.add(new int[]{cx, cy + V / 2, c[0], c[1], c[2]});
                }
            }
        }
        // resplandor de las luces (solo en vistas con corte: por fuera quedan tapadas por el techo)
        if (corte) for (int[] p : luces) {
            float r = 20f * esc;
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.16f));
            g.setPaint(new RadialGradientPaint(p[0], p[1], r, new float[]{0f, 1f},
                    new Color[]{new Color(Math.min(255, p[2] + 40), Math.min(255, p[3] + 40), Math.min(255, p[4] + 40)), new Color(0, 0, 0, 0)}));
            g.fillOval(p[0] - (int) r, p[1] - (int) r, (int) r * 2, (int) r * 2);
        }
        g.dispose();
        return img;
    }

    private static int[] dir(int rot, int ex, int ez) {
        // direccion del mundo que corresponde a +a (ex=1) o +b (ez=1) en la vista rotada
        int ra = ex, rb = ez;
        return switch (rot & 3) {
            case 0 -> new int[]{ra, rb};
            case 1 -> new int[]{rb, -ra};
            case 2 -> new int[]{-ra, -rb};
            default -> new int[]{-rb, ra};
        };
    }

    private static void cara(Graphics2D g, int[] xs, int[] ys, int[] c, double f, boolean luz) {
        int r = (int) Math.min(255, c[0] * f), gg = (int) Math.min(255, c[1] * f), b = (int) Math.min(255, c[2] * f);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color(r, gg, b));
        g.fillPolygon(xs, ys, 4);
        if (!luz) {
            g.setColor(new Color(0, 0, 0, 38));
            g.drawPolygon(xs, ys, 4);
        }
    }

    /** Planta vista desde arriba, sin techo. */
    public static BufferedImage planta(Lienzo l, int maxY) {
        int S = 14;
        BufferedImage img = new BufferedImage(Lienzo.AX * S, Lienzo.AZ * S, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(10, 8, 22));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int z = Lienzo.Z0; z <= Lienzo.Z1; z++)
            for (int x = Lienzo.X0; x <= Lienzo.X1; x++) {
                for (int y = Math.min(maxY, Lienzo.Y1); y >= Lienzo.Y0; y--) {
                    String b = l.obtener(x, y, z);
                    if (b == null || b.equals(Lienzo.AIRE)) continue;
                    int[] c = color(b);
                    double f = LUZ.contains(base(b)) ? 1.0 : 0.55 + 0.45 * (y - Lienzo.Y0) / (double) (Lienzo.AY);
                    g.setColor(new Color((int) Math.min(255, c[0] * f), (int) Math.min(255, c[1] * f), (int) Math.min(255, c[2] * f)));
                    g.fillRect((x - Lienzo.X0) * S, (z - Lienzo.Z0) * S, S, S);
                    g.setColor(new Color(0, 0, 0, 35));
                    g.drawRect((x - Lienzo.X0) * S, (z - Lienzo.Z0) * S, S, S);
                    break;
                }
            }
        g.dispose();
        return img;
    }


    /** Alzado frontal mirando al norte desde el sur (z hacia -z). zDesde = donde empieza a mirar. */
    public static BufferedImage frente(Lienzo l, int zDesde, int zHasta) {
        int S = 16;
        int h = Lienzo.Y1 + 1;
        BufferedImage img = new BufferedImage(Lienzo.AX * S, h * S, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(10, 8, 22));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int y = 0; y <= Lienzo.Y1; y++)
            for (int x = Lienzo.X0; x <= Lienzo.X1; x++)
                for (int z = zDesde; z >= zHasta; z--) {
                    String b = l.obtener(x, y, z);
                    if (b == null || b.equals(Lienzo.AIRE)) continue;
                    int[] c = color(b);
                    double f = LUZ.contains(base(b)) ? 1.0 : Math.max(0.45, 1.0 - (zDesde - z) * 0.012);
                    g.setColor(new Color((int) Math.min(255, c[0] * f), (int) Math.min(255, c[1] * f), (int) Math.min(255, c[2] * f)));
                    g.fillRect((x - Lienzo.X0) * S, (Lienzo.Y1 - y) * S, S, S);
                    g.setColor(new Color(0, 0, 0, 30));
                    g.drawRect((x - Lienzo.X0) * S, (Lienzo.Y1 - y) * S, S, S);
                    break;
                }
        g.dispose();
        return img;
    }


    /** Recorta los bordes de fondo de una imagen. */
    public static BufferedImage recortar(BufferedImage im) {
        int minx = im.getWidth(), miny = im.getHeight(), maxx = 0, maxy = 0;
        for (int y = 0; y < im.getHeight(); y++)
            for (int x = 0; x < im.getWidth(); x++) {
                int c = im.getRGB(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r + g + b > 120) { minx = Math.min(minx, x); maxx = Math.max(maxx, x); miny = Math.min(miny, y); maxy = Math.max(maxy, y); }
            }
        if (maxx <= minx) return im;
        int m = 16;
        minx = Math.max(0, minx - m); miny = Math.max(0, miny - m);
        maxx = Math.min(im.getWidth() - 1, maxx + m); maxy = Math.min(im.getHeight() - 1, maxy + m);
        return im.getSubimage(minx, miny, maxx - minx + 1, maxy - miny + 1);
    }

    public static void main(String[] a) throws Exception {
        String quien = a.length > 0 ? a[0] : "todo";
        File dir = new File(a.length > 1 ? a[1] : ".");
        dir.mkdirs();
        Lienzo l;
        if (quien.equals("todo")) l = Modulos.construirTodo();
        else if (quien.equals("completo")) { l = new Lienzo(); for (Modulo mm : Modulos.todos()) mm.construir(l); }
        else {
            l = new Lienzo();
            Modulo m = Modulos.buscar(quien);
            if (m == null) throw new IllegalArgumentException("modulo desconocido: " + quien);
            m.construir(l);
        }
        System.out.println("bloques: " + l.contar());
        if (a.length > 2 && a[2].equals("foco")) {
            Estatuas.sinGiro = true;
            l = new Lienzo();
            Modulos.buscar(quien).construir(l);
            ImageIO.write(recortar(iso(l, 0, false, 25, 3)), "png", new File(dir, quien + "-foco-a.png"));
            ImageIO.write(recortar(iso(l, 2, false, 25, 3)), "png", new File(dir, quien + "-foco-b.png"));
            ImageIO.write(recortar(frente(l, 30, -30)), "png", new File(dir, quien + "-foco-frente.png"));
            return;
        }
        ImageIO.write(iso(l, 0, false, 34), "png", new File(dir, quien + "-corte-a.png"));
        ImageIO.write(iso(l, 2, false, 34), "png", new File(dir, quien + "-corte-b.png"));
        ImageIO.write(iso(l, 1, false, 25), "png", new File(dir, quien + "-exterior.png"));
        ImageIO.write(frente(l, -33, -44), "png", new File(dir, quien + "-frente.png"));
        ImageIO.write(planta(l, 8), new File(dir, quien + "-planta.png").getName().endsWith(".png") ? "png" : "png", new File(dir, quien + "-planta.png"));
    }
}
