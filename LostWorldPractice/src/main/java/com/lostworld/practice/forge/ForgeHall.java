package com.lostworld.practice.forge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.Furnace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.Color;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.GZIPInputStream;

/**
 * v2.12: la sala de forja. Pega una plantilla (resources/forja-sala.json.gz, hecha por tools/generador-forja-sala.py)
 * con lava bajo cristal, hornos, yunques de adorno y 10 estaciones, y mantiene el ambiente:
 * cristales que giran sobre el circulo, brasas sobre la lava y hornos siempre encendidos.
 */
final class ForgeHall {

    static final String TAG_CRISTAL = "lwp_forja_cristal";
    private static final int PER_TICK = 3500;

    /** Plantilla ya leida. */
    static final class Template {
        int[] min = new int[3], max = new int[3];
        List<String> palette = new ArrayList<>();
        int[] flat;                       // indice de paleta por celda (-1 = no toca), orden y, z, x
        JsonObject meta;
        int sx() { return max[0] - min[0] + 1; }
        int sy() { return max[1] - min[1] + 1; }
        int sz() { return max[2] - min[2] + 1; }
    }

    private final PracticePlugin plugin;
    private final ForgeManager fm;
    private Template template;
    private Location origin;              // x, z del centro; y = piso caminable (bloque del piso)
    private BukkitTask task;
    private int tick;
    private final List<BlockDisplay> crystals = new ArrayList<>();
    private List<int[]> lavaCells = List.of();
    private List<double[]> crystalPos = List.of();
    private List<int[]> furnaces = new ArrayList<>();
    // para deshacer el ultimo pegado
    private List<Block> undoBlocks;
    private List<BlockData> undoData;
    private boolean pasting;

    ForgeHall(PracticePlugin plugin, ForgeManager fm) {
        this.plugin = plugin;
        this.fm = fm;
    }

    Location origin() { return origin == null ? null : origin.clone(); }

    boolean pasting() { return pasting; }

    // =====================================================================
    //  Plantilla
    // =====================================================================

    Template template() {
        if (template != null) return template;
        try (InputStream in = plugin.getResource("forja-sala.json.gz")) {
            if (in == null) return null;
            JsonObject o = new Gson().fromJson(new InputStreamReader(new GZIPInputStream(in), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
            Template t = new Template();
            for (int i = 0; i < 3; i++) {
                t.min[i] = o.getAsJsonArray("min").get(i).getAsInt();
                t.max[i] = o.getAsJsonArray("max").get(i).getAsInt();
            }
            for (JsonElement e : o.getAsJsonArray("palette")) t.palette.add(e.getAsString());
            JsonArray rle = o.getAsJsonArray("rle");
            t.flat = new int[t.sx() * t.sy() * t.sz()];
            int pos = 0;
            for (int i = 0; i + 1 < rle.size(); i += 2) {
                int v = rle.get(i).getAsInt(), n = rle.get(i + 1).getAsInt();
                for (int k = 0; k < n && pos < t.flat.length; k++) t.flat[pos++] = v;
            }
            t.meta = o.getAsJsonObject("meta");
            template = t;
            return t;
        } catch (Exception ex) {
            plugin.getLogger().warning("Forja: no pude leer forja-sala.json.gz: " + ex);
            return null;
        }
    }

    // =====================================================================
    //  Pegar
    // =====================================================================

    /** Pega la sala con el centro en el bloque donde esta parado el admin (el piso queda un bloque abajo). */
    void paste(Player p) {
        Template t = template();
        if (t == null) { Text.error(p, "No encuentro la plantilla de la sala dentro del plugin."); return; }
        if (pasting) { Text.error(p, "Ya hay un pegado en curso."); return; }
        World w = p.getWorld();
        int ox = p.getLocation().getBlockX(), oy = p.getLocation().getBlockY() - 1, oz = p.getLocation().getBlockZ();
        if (oy + t.min[1] < w.getMinHeight() || oy + t.max[1] >= w.getMaxHeight()) {
            Text.error(p, "Aqui no cabe la altura de la sala (necesita de " + (oy + t.min[1]) + " a " + (oy + t.max[1]) + ").");
            return;
        }
        pasting = true;
        long t0 = System.currentTimeMillis();
        // ordenes: primero todo menos lava; la lava al final para que no se escurra
        List<int[]> order = new ArrayList<>();       // x,y,z,paleta
        List<int[]> lava = new ArrayList<>();
        int sx = t.sx(), sz = t.sz();
        for (int i = 0; i < t.flat.length; i++) {
            int pi = t.flat[i];
            if (pi < 0) continue;
            int x = i % sx, z = (i / sx) % sz, y = i / (sx * sz);
            int[] c = {t.min[0] + x, t.min[1] + y, t.min[2] + z, pi};
            (t.palette.get(pi).startsWith("minecraft:lava") && !t.palette.get(pi).contains("cauldron") ? lava : order).add(c);
        }
        order.addAll(lava);
        BlockData[] data = new BlockData[t.palette.size()];
        for (int i = 0; i < data.length; i++) {
            try {
                data[i] = Bukkit.createBlockData(t.palette.get(i));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Forja: bloque no valido en la plantilla: " + t.palette.get(i));
                data[i] = Material.AIR.createBlockData();
            }
        }
        undoBlocks = new ArrayList<>(order.size());
        undoData = new ArrayList<>(order.size());
        Text.info(p, "<gray>Construyendo la sala (" + order.size() + " bloques)...");
        int[] cursor = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int end = Math.min(order.size(), cursor[0] + PER_TICK);
            for (; cursor[0] < end; cursor[0]++) {
                int[] c = order.get(cursor[0]);
                Block b = w.getBlockAt(ox + c[0], oy + c[1], oz + c[2]);
                undoBlocks.add(b);
                undoData.add(b.getBlockData());
                b.setBlockData(data[c[3]], false);
            }
            if (cursor[0] >= order.size()) {
                task.cancel();
                pasting = false;
                finish(p, w, ox, oy, oz, t, System.currentTimeMillis() - t0);
            }
        }, 1L, 1L);
    }

    private void finish(Player p, World w, int ox, int oy, int oz, Template t, long ms) {
        origin = new Location(w, ox, oy, oz);
        JsonObject meta = t.meta;
        // zona
        JsonObject z = meta.getAsJsonObject("zona");
        int[] zmin = {ox + z.getAsJsonArray("min").get(0).getAsInt(), oy + z.getAsJsonArray("min").get(1).getAsInt(), oz + z.getAsJsonArray("min").get(2).getAsInt()};
        int[] zmax = {ox + z.getAsJsonArray("max").get(0).getAsInt(), oy + z.getAsJsonArray("max").get(1).getAsInt(), oz + z.getAsJsonArray("max").get(2).getAsInt()};
        fm.setZoneRaw(w, zmin, zmax);
        // llegada
        JsonObject sp = meta.getAsJsonObject("spawn");
        fm.setSpawnRaw(new Location(w, ox + sp.get("x").getAsInt() + 0.5, oy + sp.get("y").getAsInt(), oz + sp.get("z").getAsInt() + 0.5, sp.get("yaw").getAsFloat(), 0f));
        // estaciones
        int n = 0;
        for (JsonElement e : meta.getAsJsonArray("estaciones")) {
            JsonObject s = e.getAsJsonObject();
            Location a = new Location(w, ox + s.get("x").getAsInt(), oy + s.get("y").getAsInt(), oz + s.get("z").getAsInt(), s.get("yaw").getAsFloat(), 0f);
            fm.putStation(s.get("id").getAsString(), a);
            n++;
        }
        JsonObject al = meta.getAsJsonObject("altar");
        fm.putAltar(al.get("id").getAsString(), new Location(w, ox + al.get("x").getAsInt(), oy + al.get("y").getAsInt(), oz + al.get("z").getAsInt()));
        fm.setHallOrigin(origin);   // guarda todo y arranca el ambiente
        Text.ok(p, "Sala de forja lista en " + (ms / 1000.0) + " s: " + n + " estaciones, altar de fusion, zona y llegada configurados. Te llevo adentro.");
        Text.info(p, "<gray>Si no te gusta: <white>/forja construir deshacer</white> <gray>(solo el ultimo pegado, mientras el servidor siga prendido).");
        fm.sendToForge(p);
    }

    void undo(Player p) {
        if (undoBlocks == null || pasting) { Text.error(p, "No hay nada que deshacer."); return; }
        List<Block> bs = undoBlocks;
        List<BlockData> ds = undoData;
        undoBlocks = null; undoData = null;
        stop();
        pasting = true;
        int[] cursor = {bs.size() - 1};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int stop = Math.max(-1, cursor[0] - PER_TICK);
            for (; cursor[0] > stop; cursor[0]--) bs.get(cursor[0]).setBlockData(ds.get(cursor[0]), false);
            if (cursor[0] < 0) {
                task.cancel();
                pasting = false;
                for (int i = 1; i <= 10; i++) fm.removeStation("sala" + i);
                fm.removeAltarQuiet("altar_sala");
                fm.setHallOrigin(null);
                Text.ok(p, "Pegado deshecho. Las 10 estaciones y el altar de la sala se quitaron.");
            }
        }, 1L, 1L);
    }

    // =====================================================================
    //  Ambiente
    // =====================================================================

    /** Arranca (o reinicia) el ambiente para la sala pegada en `o`; null la apaga. */
    void configure(Location o) {
        stop();
        origin = o == null ? null : o.clone();
        if (origin == null) return;
        Template t = template();
        if (t == null) return;
        lavaCells = new ArrayList<>();
        for (JsonElement e : t.meta.getAsJsonArray("lava")) lavaCells.add(new int[]{e.getAsJsonArray().get(0).getAsInt(), e.getAsJsonArray().get(1).getAsInt()});
        crystalPos = new ArrayList<>();
        for (JsonElement e : t.meta.getAsJsonArray("cristales")) {
            JsonArray a = e.getAsJsonArray();
            crystalPos.add(new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()});
        }
        furnaces = new ArrayList<>();
        int sx = t.sx(), sz = t.sz();
        for (int pi = 0; pi < t.palette.size(); pi++) {
            String s = t.palette.get(pi);
            if (!(s.contains("furnace[") && s.contains("lit=true"))) continue;
            for (int i = 0; i < t.flat.length; i++) if (t.flat[i] == pi)
                furnaces.add(new int[]{t.min[0] + i % sx, t.min[1] + i / (sx * sz), t.min[2] + (i / sx) % sz});
        }
        tick = 0;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 10L);
    }

    void stop() {
        if (task != null) { task.cancel(); task = null; }
        for (BlockDisplay d : crystals) if (d.isValid()) d.remove();
        crystals.clear();
    }

    private boolean nearPlayers(double r) {
        if (origin == null || origin.getWorld() == null) return false;
        for (Player p : origin.getWorld().getPlayers()) if (p.getLocation().distanceSquared(origin) < r * r) return true;
        return false;
    }

    private void tick() {
        if (origin == null || pasting) return;
        World w = origin.getWorld();
        if (w == null) return;
        tick++;
        boolean near = nearPlayers(70);
        if (!near) {
            // sin nadie cerca: fuera los cristales (no se guardan) y no gasta nada
            if (!crystals.isEmpty()) { for (BlockDisplay d : crystals) if (d.isValid()) d.remove(); crystals.clear(); }
            return;
        }
        if (!w.isChunkLoaded(origin.getBlockX() >> 4, origin.getBlockZ() >> 4)) return;
        if (crystals.isEmpty() || crystals.stream().anyMatch(d -> !d.isValid())) spawnCrystals(w);
        if (tick % 2 == 0) spinCrystals();            // cada 20 ticks
        if (tick % 600 == 0 || tick == 1) keepFurnaces(w);
        embers(w);
    }

    private void spawnCrystals(World w) {
        for (BlockDisplay d : crystals) if (d.isValid()) d.remove();
        crystals.clear();
        for (int i = 0; i < crystalPos.size(); i++) {
            double[] c = crystalPos.get(i);
            Location l = origin.clone().add(c[0] + 0.5, c[1], c[2] + 0.5);
            final int idx = i;
            BlockDisplay d = w.spawn(l, BlockDisplay.class, e -> {
                e.setBlock(Material.ORANGE_STAINED_GLASS.createBlockData());
                e.setPersistent(false);
                e.addScoreboardTag(TAG_CRISTAL);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setGlowing(true);
                e.setGlowColorOverride(Color.fromRGB(255, 120, 20));
                e.setViewRange(1.5f);
                e.setInterpolationDelay(0);
                e.setInterpolationDuration(20);
                e.setTransformation(transform(idx * 0.9f, 0f));
            });
            crystals.add(d);
        }
    }

    private int phase;

    private static Transformation transform(float ang, float bob) {
        float s = 0.8f;
        Quaternionf q = new Quaternionf().rotateY(ang).rotateX(0.62f).rotateZ(0.35f);
        Vector3f off = new Vector3f(-s / 2, -s / 2, -s / 2).rotate(q).add(0, bob, 0);
        return new Transformation(off, q, new Vector3f(s, s, s), new Quaternionf());
    }

    private void spinCrystals() {
        phase++;
        for (int i = 0; i < crystals.size(); i++) {
            BlockDisplay d = crystals.get(i);
            if (!d.isValid()) continue;
            float ang = (float) Math.toRadians(90 * phase) + i * 0.9f;
            float bob = (float) Math.sin((phase + i) * 1.1) * 0.25f;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(20);
            d.setTransformation(transform(ang, bob));
        }
    }

    /** Hornos y altos hornos de adorno: un furnace sin combustible se apaga solo, asi que se les rellena. */
    private void keepFurnaces(World w) {
        for (int[] f : furnaces) {
            int x = origin.getBlockX() + f[0], y = origin.getBlockY() + f[1], z = origin.getBlockZ() + f[2];
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block b = w.getBlockAt(x, y, z);
            BlockState st = b.getState();
            if (st instanceof Furnace fu) {
                fu.setBurnTime((short) 32000);
                fu.update(true, false);
            }
        }
    }

    /** Brasas, gotas y chispas sobre la lava; solo las ven los de la zona. */
    private void embers(World w) {
        if (lavaCells.isEmpty()) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (Player p : w.getPlayers()) {
            if (!fm.isInZone(p.getUniqueId())) continue;
            Location pl = p.getLocation();
            for (int k = 0; k < 10; k++) {
                int[] c = lavaCells.get(r.nextInt(lavaCells.size()));
                double x = origin.getBlockX() + c[0] + r.nextDouble(), z = origin.getBlockZ() + c[1] + r.nextDouble(), y = origin.getBlockY() + 1.05;
                double dx = x - pl.getX(), dz = z - pl.getZ();
                if (dx * dx + dz * dz > 28 * 28) continue;
                Location l = new Location(w, x, y, z);
                switch (r.nextInt(5)) {
                    case 0 -> p.spawnParticle(Particle.LAVA, l, 1, 0, 0, 0, 0);
                    case 1 -> p.spawnParticle(Particle.SMALL_FLAME, l, 1, 0.1, 0.05, 0.1, 0.01);
                    case 2 -> p.spawnParticle(Particle.DRIPPING_LAVA, l.add(0, 0.6, 0), 1, 0.2, 0, 0.2, 0);
                    case 3 -> p.spawnParticle(Particle.ASH, l.add(0, 1.2, 0), 2, 0.4, 0.4, 0.4, 0);
                    default -> p.spawnParticle(Particle.FLAME, l, 1, 0.05, 0.02, 0.05, 0.004);
                }
            }
            if (r.nextInt(25) == 0) p.playSound(pl, Sound.BLOCK_LAVA_POP, 0.35f, 0.8f + r.nextFloat() * 0.4f);
            if (r.nextInt(80) == 0) p.playSound(pl, Sound.BLOCK_LAVA_AMBIENT, 0.3f, 1f);
        }
    }
}
