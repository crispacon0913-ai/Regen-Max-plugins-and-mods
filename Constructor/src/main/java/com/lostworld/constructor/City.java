package com.lostworld.constructor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * /ciudad generar: construye la ciudad completa (terreno con colinas, avenida circunvalar y calles, manzanas de casas y
 * edificios, parques, lago, playa, plaza y 4 estadios) a partir del plano que viene dentro del plugin
 * (ciudad/plano.json + ciudad/mapa.bin.gz, hechos por casas/generador-ciudad.py).
 * El centro de la ciudad queda donde se para el admin; el suelo es el bloque de abajo (mundo plano y vacio).
 */
public final class City {
    // codigos de superficie (iguales a los del generador)
    private static final int PASTO = 0, ASFALTO = 1, ACERA = 2, PAVIM = 3, ARENA = 4, AGUA = 5, CAMINO = 6, LINEA_AMA = 7, LINEA_BLA = 8,
            CANCHA = 9, CONCRETO = 10, ADOQUIN = 11, PLAZA2 = 12, MEDIANA = 13, TIERRA = 14;

    private final ConstructorPlugin plugin;
    private boolean busy;

    public City(ConstructorPlugin plugin) {
        this.plugin = plugin;
    }

    private record Lago(int x0, int z0, int x1, int z1, int nivel) {}

    private static final class Plan {
        int w, d;
        byte[] hs, sup;
        JsonObject json;
        final List<Lago> lagos = new ArrayList<>();
    }

    private Plan load() throws IOException {
        Plan pl = new Plan();
        try (InputStream in = plugin.getResource("ciudad/plano.json")) {
            if (in == null) throw new IOException("falta ciudad/plano.json dentro del plugin");
            pl.json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        try (InputStream in = plugin.getResource("ciudad/mapa.bin.gz")) {
            if (in == null) throw new IOException("falta ciudad/mapa.bin.gz dentro del plugin");
            DataInputStream d = new DataInputStream(new GZIPInputStream(in));
            pl.w = d.readInt();
            pl.d = d.readInt();
            pl.hs = new byte[pl.w * pl.d];
            pl.sup = new byte[pl.w * pl.d];
            d.readFully(pl.hs);
            d.readFully(pl.sup);
        }
        for (JsonElement e : pl.json.getAsJsonArray("lagos")) {
            JsonObject o = e.getAsJsonObject();
            pl.lagos.add(new Lago(o.get("x0").getAsInt(), o.get("z0").getAsInt(), o.get("x1").getAsInt(), o.get("z1").getAsInt(), o.get("nivel").getAsInt()));
        }
        return pl;
    }

    /** Copia al servidor las plantillas que usa la ciudad (casas, edificios y decoraciones) si faltan. */
    private void instalarFormas() throws IOException {
        File dir = new File(plugin.getDataFolder(), "formas");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no se pudo crear " + dir);
        List<String> names = new ArrayList<>(Neighborhoods.catalogo(plugin));
        names.addAll(Neighborhoods.decoraciones(plugin));
        boolean any = false;
        for (String n : names) {
            if (new File(dir, n + ".forma").exists()) continue;
            for (String ext : new String[]{".forma", ".yml"}) {
                try (InputStream in = plugin.getResource("casas/" + n + ext)) {
                    if (in == null) throw new IOException("falta casas/" + n + ext);
                    Files.copy(in, new File(dir, n + ext).toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            any = true;
        }
        if (any) plugin.shapes().loadAll();
    }

    public void command(Player p, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "info";
        switch (sub) {
            case "generar", "construir" -> generar(p, args.length > 1 && args[1].equalsIgnoreCase("confirmar"));
            default -> info(p);
        }
    }

    private void info(Player p) {
        try {
            Plan pl = load();
            int casas = 0, edif = 0, deco = 0;
            for (JsonElement e : pl.json.getAsJsonArray("objetos")) {
                String t = e.getAsJsonArray().get(0).getAsString();
                if (t.equals("c")) casas++;
                else if (t.equals("e")) edif++;
                else deco++;
            }
            Text.raw(p, "<gold><bold>Ciudad</bold> <gray>" + pl.w + " x " + pl.d + " bloques, colinas de hasta +8");
            Text.raw(p, " <dark_gray>• <white>" + casas + "</white> casas (reclamables) · <white>" + edif + "</white> edificios · <white>" + deco + "</white> arboles, farolas y bancas");
            Text.raw(p, " <dark_gray>• <white>" + pl.json.getAsJsonArray("estadios").size() + "</white> estadios, avenida circunvalar, calles, bosques, lago, playa, canchas y plaza central");
            Text.raw(p, "<white>/ciudad generar</white> <gray>te muestra donde quedaria; <white>/ciudad generar confirmar</white> <gray>la construye");
            Text.raw(p, "<gray>Parate en el CENTRO de un mundo plano y vacio (el suelo es el bloque donde pisas). Para estadios jugables, hazlo en el mundo de LostWorldFutbol.");
        } catch (IOException e) {
            Text.error(p, "No se pudo leer el plano: " + e.getMessage());
        }
    }

    private static BlockData bd(Material m) {
        return m.createBlockData();
    }

    private void generar(Player p, boolean confirm) {
        if (busy) {
            Text.error(p, "Ya hay una ciudad construyendose.");
            return;
        }
        final Plan pl;
        try {
            pl = load();
            instalarFormas();
        } catch (IOException e) {
            Text.error(p, "No se pudo preparar la ciudad: " + e.getMessage());
            return;
        }
        World w = p.getWorld();
        int ox0 = p.getLocation().getBlockX() - pl.w / 2, oz0 = p.getLocation().getBlockZ() - pl.d / 2;
        int base = p.getLocation().getBlockY() - 1;
        if (base - 12 < w.getMinHeight() || base + 140 >= w.getMaxHeight()) {
            Text.error(p, "A esta altura no cabe la ciudad (necesita 12 bloques abajo y unos 140 arriba).");
            return;
        }
        Text.info(p, "Ciudad de <white>" + pl.w + " x " + pl.d + "</white> desde <white>" + ox0 + ", " + oz0 + "</white> hasta <white>" + (ox0 + pl.w - 1) + ", " + (oz0 + pl.d - 1)
                + "</white> · suelo en Y <white>" + base + "</white>.");
        if (!confirm) {
            Text.raw(p, "<yellow>Es enorme y puede tardar varios minutos. Debe estar plano y vacio. Si es aqui: <white><click:suggest_command:'/ciudad generar confirmar'>/ciudad generar confirmar</click></white>");
            return;
        }
        for (String need : List.of("arbol-roble-1", "fuente", "farola", "arco-micro")) {
            if (plugin.shapes().get(need) == null) {
                Text.error(p, "Falta la plantilla " + need + " (no se pudo instalar).");
                return;
            }
        }
        busy = true;
        // ---------------- terreno por franjas de filas
        BlockData dirt = bd(Material.DIRT), air = bd(Material.AIR), water = bd(Material.WATER);
        BlockData[] surf = new BlockData[16], slab = new BlockData[16];
        surf[PASTO] = bd(Material.GRASS_BLOCK);
        surf[ASFALTO] = bd(Material.BLACKSTONE);
        slab[ASFALTO] = slabData(Material.BLACKSTONE_SLAB);
        surf[ACERA] = bd(Material.SMOOTH_STONE);
        slab[ACERA] = slabData(Material.SMOOTH_STONE_SLAB);
        surf[PAVIM] = bd(Material.POLISHED_ANDESITE);
        slab[PAVIM] = slabData(Material.POLISHED_ANDESITE_SLAB);
        surf[ARENA] = bd(Material.SAND);
        surf[AGUA] = bd(Material.SAND);
        surf[CAMINO] = bd(Material.DIRT_PATH);
        surf[LINEA_AMA] = bd(Material.YELLOW_CONCRETE);
        slab[LINEA_AMA] = slab[ASFALTO];
        surf[LINEA_BLA] = bd(Material.WHITE_CONCRETE);
        slab[LINEA_BLA] = slab[ASFALTO];
        surf[CANCHA] = bd(Material.GREEN_CONCRETE);
        surf[CONCRETO] = bd(Material.GRAY_CONCRETE);
        slab[CONCRETO] = slab[ACERA];
        surf[ADOQUIN] = bd(Material.STONE_BRICKS);
        slab[ADOQUIN] = slabData(Material.STONE_BRICK_SLAB);
        surf[PLAZA2] = bd(Material.QUARTZ_BLOCK);
        surf[MEDIANA] = surf[PASTO];
        surf[TIERRA] = bd(Material.COARSE_DIRT);
        final int franja = 40;
        final int total = (pl.d + franja - 1) / franja;
        final long[] cambios = {0};
        for (int k = 0; k < total; k++) {
            int za = k * franja, zb = Math.min(pl.d, za + franja);
            Paster.Ops ops = new Paster.Ops();
            for (int z = za; z < zb; z++) {
                for (int x = 0; x < pl.w; x++) {
                    int idx = z * pl.w + x;
                    int h = pl.hs[idx];
                    int top = Math.floorDiv(h, 2);
                    int s = pl.sup[idx] & 0xFF;
                    int wx = ox0 + x, wz = oz0 + z;
                    if (top > 0) {
                        for (int y = 0; y < top; y++) ops.add(wx, base + y, wz, dirt);
                    } else if (top < 0) {
                        for (int y = base; y > base + top; y--) ops.add(wx, y, wz, air);
                    }
                    ops.add(wx, base + top, wz, surf[s] != null ? surf[s] : surf[PASTO]);
                    if ((h & 1) != 0 && slab[s] != null) ops.add(wx, base + top + 1, wz, slab[s]);
                    if (s == AGUA) {
                        int nivel = 0;
                        for (Lago l : pl.lagos) if (x >= l.x0 && x <= l.x1 && z >= l.z0 && z <= l.z1) nivel = l.nivel;
                        for (int y = top + 1; y <= nivel; y++) ops.add(wx, base + y, wz, water);
                    }
                }
            }
            cambios[0] += ops.n;
            final int kk = k;
            plugin.paster().submitQuiet(w, ops, p, "Ciudad: terreno " + (k + 1) + "/" + total, kk == total - 1 ? () -> {
                if (p.isOnline()) Text.info(p, "Terreno y calles listos. Ahora casas, edificios, arboles y estadios.");
            } : null);
        }
        // ---------------- objetos (casas, edificios, decoracion)
        JsonArray objs = pl.json.getAsJsonArray("objetos");
        List<Neighborhoods.LotRec> lotes = new ArrayList<>();
        int perJob = 500, n = 0, lote = 0;
        Paster.Ops ops = new Paster.Ops();
        int jobs = 0, totalJobs = (objs.size() + perJob - 1) / perJob;
        int faltan = 0;
        for (JsonElement e : objs) {
            JsonArray o = e.getAsJsonArray();
            String t = o.get(0).getAsString(), nom = o.get(1).getAsString();
            Shape s = plugin.shapes().get(nom);
            if (s == null) {
                faltan++;
            } else {
                Frame f = new Frame(ox0 + o.get(2).getAsInt(), base + o.get(4).getAsInt(), oz0 + o.get(3).getAsInt(), o.get(5).getAsInt(), o.get(6).getAsInt() == 1);
                ConstructorPlugin.addOps(s, f, w, ops);
                if (t.equals("c")) {
                    Neighborhoods.LotRec r = new Neighborhoods.LotRec();
                    r.id = "ciudad-" + (++lote);
                    r.house = s.name;
                    r.frame = f;
                    lotes.add(r);
                }
            }
            if (++n % perJob == 0) {
                jobs++;
                plugin.paster().submitQuiet(w, ops, p, "Ciudad: edificios " + jobs + "/" + totalJobs, null);
                ops = new Paster.Ops();
            }
        }
        if (ops.n > 0) {
            jobs++;
            plugin.paster().submitQuiet(w, ops, p, "Ciudad: edificios " + jobs + "/" + totalJobs, null);
        }
        if (faltan > 0) Text.error(p, faltan + " objetos no se pusieron (falta su plantilla).");
        // (v0.11.0) Los estadios ya no se construyen aqui: viven en LostWorldFutbol (/estadio).
        final List<Neighborhoods.LotRec> fl = lotes;
        plugin.paster().submitQuiet(w, new Paster.Ops(), p, "Ciudad: fin", () -> {
            busy = false;
            plugin.neighborhoods().addBarrio("ciudad", w.getName(), fl, new int[]{ox0, oz0, ox0 + pl.w - 1, oz0 + pl.d - 1, base});
            if (p.isOnline()) Text.ok(p, "<white>Ciudad lista.</white> " + fl.size() + " casas reclamables (<white>/casa reclamar</white>). Los estadios se arman con <white>/estadio</white> de LostWorldFutbol.");
        });
        Text.info(p, "Construyendo: unos <white>" + (cambios[0] / 1000) + " mil</white> bloques de terreno mas casas . Puedes seguir el avance en la barra de acciones. Esta construccion no se puede deshacer: haz el respaldo del mundo antes.");
    }

    private static BlockData slabData(Material m) {
        return m.createBlockData();
    }
}
