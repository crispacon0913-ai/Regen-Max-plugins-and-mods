package com.lostworld.constructor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Caminos y carreteras: un perfil (el corte de la calle) se estira por los puntos que marcas,
 * con curvas suaves y subidas (rampas con losas).
 */
public final class Roads implements Listener {
    public static final String WAND = "camino";

    static final class State {
        World world;
        final List<int[]> nodes = new ArrayList<>();
        String profile;
        Boolean curve, slabs;
        long last;
    }

    private final ConstructorPlugin plugin;
    private final Map<UUID, State> states = new HashMap<>();

    public Roads(ConstructorPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::show, 10L, 10L);
    }

    private State state(Player p) {
        return states.computeIfAbsent(p.getUniqueId(), k -> new State());
    }

    private boolean curve(State s) {
        return s.curve != null ? s.curve : plugin.getConfig().getBoolean("camino.curva", true);
    }

    private boolean slabs(State s) {
        return s.slabs != null ? s.slabs : plugin.getConfig().getBoolean("camino.losas", true);
    }

    public static ItemStack wand(String profile) {
        return Tools.make(WAND, Material.STICK, "<aqua><bold>Varita de camino <gray>(" + profile + ")",
                "Clic derecho en el suelo: agrega un punto", "Clic izquierdo: quita el ultimo punto",
                "Shift + clic derecho: construye el camino", "Los puntos pueden subir y bajar: se hace rampa");
    }

    // =====================================================================
    //  Comandos
    // =====================================================================

    public void command(Player p, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "ayuda";
        State s = state(p);
        switch (sub) {
            case "perfil" -> {
                if (args.length < 2 || !ShapeStore.validName(args[1])) {
                    Text.error(p, "/camino perfil <nombre> [filas-debajo]  <gray>(selecciona el corte de la calle mirando hacia donde va)");
                    return;
                }
                Selections.Sel sel = plugin.selections().need(p);
                if (sel == null) return;
                int below = 0;
                if (args.length > 2) {
                    try {
                        below = Math.max(0, Integer.parseInt(args[2]));
                    } catch (NumberFormatException ignored) {
                    }
                }
                int[] b = sel.box();
                int turns = Frame.turnsFor(Frame.cardinal(p.getLocation().getYaw()));
                Shape sh;
                try {
                    sh = Shape.capture(args[1], sel.world(), b[0], b[1], b[2], b[3], b[4], b[5], turns, true, 20000);
                } catch (Shape.TooBig e) {
                    Text.error(p, "Un perfil es solo el corte de la calle (hasta 20000 bloques). " + e.getMessage());
                    return;
                }
                sh.type = Shape.PERFIL;
                sh.base = Math.min(below, sh.maxY - sh.minY);
                try {
                    plugin.shapes().save(sh);
                } catch (Exception e) {
                    Text.error(p, "No se pudo guardar: " + e.getMessage());
                    return;
                }
                s.profile = sh.name;
                Text.ok(p, "Perfil <white>" + sh.name + "</white> guardado: ancho " + (sh.maxX - sh.minX + 1) + ", alto " + (sh.maxY - sh.minY + 1)
                        + ", largo del patron " + (sh.maxZ - sh.minZ + 1) + ", " + sh.base + " fila(s) debajo de la superficie.");
                Text.info(p, "Ahora: <white>/camino varita " + sh.name + "</white> y marca puntos en el suelo.");
            }
            case "varita" -> {
                String name = args.length > 1 ? args[1] : s.profile;
                Shape sh = plugin.shapes().get(name);
                if (sh == null || !sh.type.equals(Shape.PERFIL)) {
                    Text.error(p, "No existe ese perfil. <white>/camino lista</white> · <white>/camino perfil <nombre></white>");
                    return;
                }
                s.profile = sh.name;
                p.getInventory().addItem(wand(sh.name));
                Text.ok(p, "Varita de camino con el perfil <white>" + sh.name + "</white>. Clic derecho en el suelo para cada punto.");
            }
            case "construir" -> build(p, s);
            case "borrar", "limpiar" -> {
                s.nodes.clear();
                Text.ok(p, "Puntos borrados.");
            }
            case "quitar-punto" -> {
                if (!s.nodes.isEmpty()) s.nodes.remove(s.nodes.size() - 1);
                Text.ok(p, "Quedan " + s.nodes.size() + " puntos.");
            }
            case "curva" -> {
                s.curve = args.length < 2 || args[1].toLowerCase(Locale.ROOT).startsWith("s");
                Text.ok(p, "Curvas suaves: " + (s.curve ? "si" : "no (tramos rectos)"));
            }
            case "losas" -> {
                s.slabs = args.length < 2 || args[1].toLowerCase(Locale.ROOT).startsWith("s");
                Text.ok(p, "Losas en las subidas: " + (s.slabs ? "si" : "no"));
            }
            case "lista" -> {
                List<String> l = plugin.shapes().names(Shape.PERFIL);
                Text.info(p, l.isEmpty() ? "No hay perfiles. /camino perfil <nombre>" : "Perfiles: <white>" + String.join(", ", l));
            }
            default -> {
                Text.raw(p, "<gold><bold>Caminos</bold>");
                Text.raw(p, "<white>/camino perfil <nombre> [filas-debajo]</white> <gray>guarda el corte de la calle (seleccion)");
                Text.raw(p, "<white>/camino varita <perfil></white> <gray>der = punto, izq = quitar ultimo, shift+der = construir");
                Text.raw(p, "<white>/camino construir · borrar · quitar-punto · curva si|no · losas si|no · lista");
                Text.raw(p, "<gray>Deshacer: /forma deshacer");
            }
        }
    }

    // =====================================================================
    //  Varita
    // =====================================================================

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!WAND.equals(Tools.id(e.getItem()))) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!p.hasPermission("constructor.admin")) return;
        State s = state(p);
        long now = p.getWorld().getFullTime();
        if (now - s.last < 3 && now >= s.last) return;
        s.last = now;
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (right && p.isSneaking()) {
            build(p, s);
            return;
        }
        if (!right) {
            if (!s.nodes.isEmpty()) s.nodes.remove(s.nodes.size() - 1);
            p.sendActionBar(Text.mm("<yellow>Punto quitado <gray>· quedan " + s.nodes.size()));
            return;
        }
        Block b = e.getClickedBlock() != null ? e.getClickedBlock() : p.getTargetBlockExact(150);
        if (b == null) return;
        if (s.world != null && !s.world.equals(b.getWorld())) s.nodes.clear();
        s.world = b.getWorld();
        s.nodes.add(new int[]{b.getX(), b.getY(), b.getZ()});
        if (s.profile == null) Text.error(p, "Elige el perfil: /camino varita <perfil>");
        int n = s.nodes.size();
        String extra = "";
        if (n > 1) {
            int[] a = s.nodes.get(n - 2), c = s.nodes.get(n - 1);
            double len = Math.hypot(c[0] - a[0], c[2] - a[2]);
            int dy = c[1] - a[1];
            extra = " · tramo " + Math.round(len) + " bloques" + (dy != 0 ? (dy > 0 ? " subiendo " : " bajando ") + Math.abs(dy) : "");
        }
        p.sendActionBar(Text.mm("<aqua>Punto " + n + "</aqua> <white>" + b.getX() + " " + b.getY() + " " + b.getZ() + "</white><gray>" + extra));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        states.remove(e.getPlayer().getUniqueId());
    }

    // =====================================================================
    //  Curva (puntos por donde pasa el centro del camino)
    // =====================================================================

    /** Muestras {x, y, z, s(distancia), dx, dz} cada ~0.25 bloques. */
    static List<double[]> samples(List<int[]> nodes, boolean smooth, double step) {
        List<double[]> pts = new ArrayList<>();
        int n = nodes.size();
        if (n < 2) return pts;
        double[][] P = new double[n][];
        for (int i = 0; i < n; i++) P[i] = new double[]{nodes.get(i)[0] + 0.5, nodes.get(i)[1], nodes.get(i)[2] + 0.5};
        double dist = 0;
        double[] prev = null;
        for (int i = 0; i < n - 1; i++) {
            double[] p0 = P[Math.max(0, i - 1)], p1 = P[i], p2 = P[i + 1], p3 = P[Math.min(n - 1, i + 2)];
            double len = Math.hypot(p2[0] - p1[0], p2[2] - p1[2]);
            if (len < 1e-6) continue;
            int m = Math.max(1, (int) Math.ceil(len * (smooth ? 1.3 : 1.0) / step));
            boolean last = i == n - 2;
            for (int j = 0; j <= m; j++) {
                if (j == m && !last) break;
                double t = (double) j / m;
                double x, z;
                if (smooth && n > 2) {
                    x = cr(p0[0], p1[0], p2[0], p3[0], t);
                    z = cr(p0[2], p1[2], p2[2], p3[2], t);
                } else {
                    x = p1[0] + (p2[0] - p1[0]) * t;
                    z = p1[2] + (p2[2] - p1[2]) * t;
                }
                double y = p1[1] + (p2[1] - p1[1]) * t;
                if (prev != null) dist += Math.hypot(x - prev[0], z - prev[2]);
                double[] cur = {x, y, z, dist, 0, 0};
                pts.add(cur);
                prev = cur;
            }
        }
        // direcciones
        for (int i = 0; i < pts.size(); i++) {
            double[] a = pts.get(Math.max(0, i - 1)), b = pts.get(Math.min(pts.size() - 1, i + 1));
            double dx = b[0] - a[0], dz = b[2] - a[2], l = Math.hypot(dx, dz);
            if (l < 1e-9) {
                if (i > 0) {
                    pts.get(i)[4] = pts.get(i - 1)[4];
                    pts.get(i)[5] = pts.get(i - 1)[5];
                } else {
                    pts.get(i)[5] = 1;
                }
                continue;
            }
            pts.get(i)[4] = dx / l;
            pts.get(i)[5] = dz / l;
        }
        return pts;
    }

    private static double cr(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    // =====================================================================
    //  Construir
    // =====================================================================

    private record Cell(float score, int pal, int turns) {}

    /** Calcula los bloques del camino. key = posicion empaquetada. */
    static Map<Long, BlockData> compute(Shape prof, List<int[]> nodes, boolean smooth, boolean slabs, int max,
                                       java.util.function.Function<BlockData, BlockData> slabMaker) {
        int w = prof.maxX - prof.minX + 1, len = prof.maxZ - prof.minZ + 1;
        // columnas del perfil: [x][z] -> lista de (fila, paleta)
        @SuppressWarnings("unchecked")
        List<int[]>[][] cols = new List[w][len];
        for (int i = 0; i < prof.size(); i++) {
            int cx = prof.xs[i] - prof.minX, cz = prof.zs[i] - prof.minZ;
            if (cx < 0 || cx >= w || cz < 0 || cz >= len) continue;
            if (cols[cx][cz] == null) cols[cx][cz] = new ArrayList<>();
            cols[cx][cz].add(new int[]{prof.ys[i] - prof.minY, prof.pal[i]});
        }
        Map<Long, Cell> best = new HashMap<>();
        Map<Long, Cell> slab = new HashMap<>();
        List<double[]> pts = samples(nodes, smooth, 0.25);
        for (double[] p : pts) {
            double dx = p[4], dz = p[5];
            double rx = dz, rz = -dx;
            int turns = Frame.turnsFor(Frame.cardinal((float) Math.toDegrees(Math.atan2(-dx, dz))));
            int slice = Math.floorMod((int) Math.floor(p[3]), len);
            int yBase = (int) Math.floor(p[1] + 1e-6);
            double frac = p[1] - yBase;
            for (int cx = 0; cx < w; cx++) {
                List<int[]> col = cols[cx][slice];
                if (col == null) continue;
                double ux = cx + prof.minX;
                for (double sub = -0.25; sub <= 0.25; sub += 0.5) {
                    double u = ux + sub;
                    double qx = p[0] + rx * u, qz = p[2] + rz * u;
                    int bx = (int) Math.floor(qx), bz = (int) Math.floor(qz);
                    float score = (float) ((bx + 0.5 - qx) * (bx + 0.5 - qx) + (bz + 0.5 - qz) * (bz + 0.5 - qz));
                    boolean upperAir = true;
                    int surfacePal = -1;
                    for (int[] c : col) {
                        int wy = yBase + c[0] - prof.base;
                        long k = key(bx, wy, bz);
                        Cell old = best.get(k);
                        if (old == null || score < old.score) best.put(k, new Cell(score, c[1], turns));
                        if (c[0] == prof.base) surfacePal = c[1];
                        if (c[0] == prof.base + 1 && !Shape.air(prof.palette[c[1]].getMaterial())) upperAir = false;
                    }
                    if (slabs && frac >= 0.5 && surfacePal >= 0 && upperAir && !Shape.air(prof.palette[surfacePal].getMaterial())) {
                        long k = key(bx, yBase + 1, bz);
                        Cell old = slab.get(k);
                        if (old == null || score < old.score) slab.put(k, new Cell(score, surfacePal, turns));
                    }
                }
            }
            if (best.size() > max) break;
        }
        @SuppressWarnings("unchecked")
        Map<Integer, BlockData>[] rot = new Map[4];
        for (int i = 0; i < 4; i++) rot[i] = new HashMap<>();
        Map<Long, BlockData> out = new HashMap<>(best.size() * 2);
        for (Map.Entry<Long, Cell> e : best.entrySet()) {
            Cell c = e.getValue();
            out.put(e.getKey(), rot[c.turns].computeIfAbsent(c.pal, q -> Frame.data(prof.palette[q], c.turns, false)));
        }
        for (Map.Entry<Long, Cell> e : slab.entrySet()) {
            BlockData there = out.get(e.getKey());
            if (there != null && !Shape.air(there.getMaterial())) continue;
            BlockData s = slabMaker.apply(prof.palette[e.getValue().pal]);
            if (s != null) out.put(e.getKey(), s);
        }
        return out;
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
    }

    static int kx(long k) {
        return (int) (k >> 38) << 6 >> 6;
    }

    static int ky(long k) {
        return (int) ((k >> 26) & 0xFFF) << 20 >> 20;
    }

    static int kz(long k) {
        return (int) (k & 0x3FFFFFF) << 6 >> 6;
    }

    /** La losa del mismo material (piedra -> losa de piedra), abajo. null si no hay. */
    static BlockData slabOf(BlockData d) {
        String n = d.getMaterial().name();
        String[] tries = {n + "_SLAB", n.endsWith("S") ? n.substring(0, n.length() - 1) + "_SLAB" : null,
                n.replace("_PLANKS", "_SLAB"), n.replace("_BLOCK", "_SLAB"), n.endsWith("_BRICKS") ? n.replace("_BRICKS", "_BRICK_SLAB") : null,
                n.endsWith("_TILES") ? n.replace("_TILES", "_TILE_SLAB") : null};
        for (String t : tries) {
            if (t == null) continue;
            Material m = Material.getMaterial(t);
            if (m != null && m.name().endsWith("_SLAB")) {
                BlockData s = m.createBlockData();
                if (s instanceof Slab sl) sl.setType(Slab.Type.BOTTOM);
                return s;
            }
        }
        return null;
    }

    private void build(Player p, State s) {
        Shape prof = plugin.shapes().get(s.profile);
        if (prof == null || !prof.type.equals(Shape.PERFIL)) {
            Text.error(p, "Elige un perfil: /camino varita <perfil>");
            return;
        }
        if (s.nodes.size() < 2 || s.world == null) {
            Text.error(p, "Marca al menos 2 puntos con la varita de camino.");
            return;
        }
        int max = plugin.getConfig().getInt("camino.max-bloques", 300000);
        Map<Long, BlockData> blocks = compute(prof, s.nodes, curve(s), slabs(s), max, Roads::slabOf);
        if (blocks.size() > max) {
            Text.error(p, "El camino tiene mas de " + max + " bloques (camino.max-bloques). Hazlo en tramos.");
            return;
        }
        Paster.Ops ops = new Paster.Ops();
        int minH = s.world.getMinHeight(), maxH = s.world.getMaxHeight();
        for (Map.Entry<Long, BlockData> e : blocks.entrySet()) {
            int y = ky(e.getKey());
            if (y < minH || y >= maxH) continue;
            ops.add(kx(e.getKey()), y, kz(e.getKey()), e.getValue());
        }
        plugin.paster().submit(s.world, ops, p, "Camino " + prof.name, null);
        Text.ok(p, "Construyendo el camino (" + ops.n + " bloques). Los puntos siguen marcados: <white>/camino borrar</white> para empezar otro.");
        // el ultimo punto queda como inicio del siguiente tramo
        int[] lastNode = s.nodes.get(s.nodes.size() - 1);
        s.nodes.clear();
        s.nodes.add(lastNode);
    }

    // =====================================================================
    //  Vista: puntos, centro y bordes con particulas
    // =====================================================================

    private void show() {
        for (Map.Entry<UUID, State> en : states.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            State s = en.getValue();
            if (p == null || s.world == null || !s.world.equals(p.getWorld())) continue;
            if (!WAND.equals(Tools.id(p.getInventory().getItemInMainHand()))) continue;
            for (int[] nd : s.nodes) {
                p.spawnParticle(org.bukkit.Particle.DUST, nd[0] + 0.5, nd[1] + 1.2, nd[2] + 0.5, 3, 0.1, 0.1, 0.1, 0, Tools.dust(0xFF3333, 2f), true);
            }
            Shape prof = plugin.shapes().get(s.profile);
            if (s.nodes.size() < 2) continue;
            double lo = prof != null ? prof.minX - 0.5 : -1, hi = prof != null ? prof.maxX + 0.5 : 1;
            List<double[]> pts = samples(s.nodes, curve(s), 1.0);
            int every = Math.max(1, pts.size() / 200);
            for (int i = 0; i < pts.size(); i += every) {
                double[] q = pts.get(i);
                double rx = q[5], rz = -q[4];
                p.spawnParticle(org.bukkit.Particle.DUST, q[0], q[1] + 1.1, q[2], 1, 0, 0, 0, 0, Tools.dust(0x33CCFF, 1.2f), true);
                p.spawnParticle(org.bukkit.Particle.DUST, q[0] + rx * lo, q[1] + 1.1, q[2] + rz * lo, 1, 0, 0, 0, 0, Tools.dust(0xFFFFFF, 1f), true);
                p.spawnParticle(org.bukkit.Particle.DUST, q[0] + rx * hi, q[1] + 1.1, q[2] + rz * hi, 1, 0, 0, 0, 0, Tools.dust(0xFFFFFF, 1f), true);
            }
        }
    }
}
