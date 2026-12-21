package com.lostworld.ww2.pack;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.lostworld.ww2.WW2Plugin;
import com.lostworld.ww2.model.Model;
import com.lostworld.ww2.util.Msg;
import com.lostworld.ww2.vehicle.VehicleDef;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Modelos de resource pack para los vehiculos: /ww2 pack generar arma plugins/WW2/pack/WW2-pack.zip con un modelo por
 * pieza, y /ww2 pack NOMBRE si hace que ese vehiculo use su modelo (un ItemDisplay por pieza) en vez de un display por bloque.
 * Una pieza solo usa el modelo si el pack generado tiene exactamente ese modelo; si la pieza cambio despues, vuelve
 * sola a displays hasta que se genere de nuevo.
 */
public final class PackManager {
    /** Formato de resource pack de 1.21.9 y 1.21.10. */
    private static final int PACK_FORMAT = 69;

    private final WW2Plugin plugin;
    private final File dir;
    private final VanillaAssets vanilla;
    /** id del modelo -> hash del modelo que esta en el pack generado. */
    private final Map<String, String> generated = new LinkedHashMap<>();
    private boolean busy;

    public PackManager(WW2Plugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "pack");
        this.vanilla = new VanillaAssets(new File(plugin.getDataFolder(), "vanilla"), Bukkit.getMinecraftVersion());
        loadGenerated();
    }

    private File generatedFile() {
        return new File(dir, "generado.yml");
    }

    private void loadGenerated() {
        generated.clear();
        File f = generatedFile();
        if (!f.isFile()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        for (String k : y.getKeys(false)) generated.put(k, y.getString(k));
    }

    private boolean flip() {
        return plugin.getConfig().getBoolean("pack.girar-180", true);
    }

    public static String id(VehicleDef d, String role) {
        String n = (d.name + "_" + role).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return n;
    }

    /** Lo que muestra /ww2 info: "modelo", "desactualizado" (hay que generar), o null si usa displays. */
    public record Built(List<Model.Part> parts, Model.Part packPart, org.joml.Vector3f min, org.joml.Vector3f max, String status) {}

    /**
     * Las piezas de una parte de un vehiculo con modelo de pack: el ItemDisplay del modelo y lo que no se pudo pasar.
     * null = usar displays (pack apagado, sin archivos vanilla, o el modelo del pack no es el de ahora).
     */
    public Built build(VehicleDef d, String role, List<Model.Part> raw) {
        if (d == null || !d.pack) return null;
        if (!vanilla.ready()) return new Built(null, null, null, null, "falta /ww2 pack generar");
        PackModel.Result r = convert(d, role, raw, occluding(raw));
        if (r.empty()) return new Built(null, null, null, null, "ningun bloque se puede pasar a modelo");
        String id = id(d, role);
        if (!r.hash().equals(generated.get(id))) return new Built(null, null, null, null, "cambio desde el ultimo /ww2 pack generar");
        Model.ItemPart item = new Model.ItemPart(item(id), ItemDisplay.ItemDisplayTransform.NONE, r.matrix());
        List<Model.Part> parts = new ArrayList<>();
        parts.add(item);
        parts.addAll(r.left());
        return new Built(parts, item, r.min(), r.max(), "modelo (" + r.converted() + " bloques, " + r.left().size() + " quedan como display)");
    }

    private PackModel.Result convert(VehicleDef d, String role, List<Model.Part> raw, Map<Model.Part, Boolean> occ) {
        return PackModel.convert(id(d, role), raw, vanilla, bp -> bp.data().getAsString(), bp -> occ.getOrDefault(bp, false), flip());
    }

    private static Map<Model.Part, Boolean> occluding(List<Model.Part> raw) {
        Map<Model.Part, Boolean> m = new IdentityHashMap<>();
        for (Model.Part p : raw) if (p instanceof Model.BlockPart bp) m.put(p, bp.data().getMaterial().isOccluding());
        return m;
    }

    public static ItemStack item(String id) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("ww2", id));
        it.setItemMeta(meta);
        return it;
    }

    // ------------------------------------------------------------------ generar

    private record Job(VehicleDef def, String role, String id, List<Model.Part> raw, Map<Model.Part, Boolean> occ) {}

    /** Arma el pack de todos los vehiculos (descarga los modelos vanilla la primera vez). */
    public void generate(CommandSender s) {
        if (busy) throw new IllegalArgumentException("Ya estoy generando el pack, espera un momento.");
        List<Job> jobs = new ArrayList<>();
        for (VehicleDef d : plugin.defs().all().values()) {
            for (VehicleDef.PartData p : d.parts.values()) {
                if (d.kind == com.lostworld.ww2.vehicle.Kind.BARCO && p.role.equals("colision")) continue;
                if (p.itemModel != null) continue;   // plantillas: su modelo ya viene en el pack
                try {
                    List<Model.Part> raw = plugin.defs().rawParts(p);
                    if (!raw.isEmpty()) jobs.add(new Job(d, p.role, id(d, p.role), raw, occluding(raw)));
                } catch (IOException e) {
                    Msg.send(s, "<yellow>" + d.name + " " + p.role + ": " + Msg.esc(e.getMessage()) + "</yellow>");
                }
            }
        }
        if (jobs.isEmpty()) throw new IllegalArgumentException("No hay vehiculos con piezas.");
        // los bloques falsos de los barcos (losa y escalera) se vuelven invisibles en el pack
        List<String> invisible = new ArrayList<>();
        if (!plugin.defs().names(com.lostworld.ww2.vehicle.Kind.BARCO).isEmpty()) {
            for (Material m : plugin.vehicles().ships().invisibleBlocks()) invisible.add(m.getKey().getKey());
        }
        busy = true;
        boolean flip = flip();
        String version = Bukkit.getMinecraftVersion();
        if (!vanilla.ready()) Msg.send(s, "<gray>Descargando los modelos de bloques de Minecraft " + version + " (una sola vez, ~30 MB)...</gray>");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String error = null;
            Map<String, String> hashes = new LinkedHashMap<>();
            List<String> report = new ArrayList<>();
            String sha = null;
            try {
                vanilla.ensure(version);
                File out = new File(dir, "WW2-pack");
                deleteTree(out);
                Gson gson = new Gson();
                for (Job j : jobs) {
                    PackModel.Result r = PackModel.convert(j.id, j.raw, vanilla, bp -> bp.data().getAsString(), bp -> j.occ.getOrDefault(bp, false), flip);
                    if (r.empty()) {
                        report.add("<gray>" + j.def.name + " " + j.role + ": <yellow>ningun bloque se puede pasar</yellow></gray>");
                        continue;
                    }
                    write(new File(out, "assets/ww2/models/vehiculo/" + j.id + ".json"), gson.toJson(r.model()));
                    write(new File(out, "assets/ww2/items/" + j.id + ".json"), gson.toJson(r.item()));
                    hashes.put(j.id, r.hash());
                    report.add("<gray>" + j.def.name + " " + j.role + ": <white>" + r.converted() + "</white> bloques al modelo"
                            + (r.left().isEmpty() ? "" : ", <yellow>" + r.left().size() + "</yellow> quedan como display") + "</gray>");
                }
                if (!invisible.isEmpty()) {
                    write(new File(out, "assets/ww2/models/block/invisible.json"), "{\"textures\":{\"particle\":\"minecraft:block/oak_planks\"},\"elements\":[]}");
                    for (String b : invisible) {
                        write(new File(out, "assets/minecraft/blockstates/" + b + ".json"), "{\"variants\":{\"\":{\"model\":\"ww2:block/invisible\"}}}");
                    }
                    report.add("<gray>Barcos: <white>" + String.join(", ", invisible) + "</white> quedan invisibles (colision por donde se camina)</gray>");
                }
                JsonObject pack = new JsonObject();
                JsonObject inner = new JsonObject();
                inner.addProperty("description", "Vehiculos WW2");
                inner.addProperty("pack_format", PACK_FORMAT);
                inner.addProperty("min_format", PACK_FORMAT);
                inner.addProperty("max_format", 99);
                pack.add("pack", inner);
                write(new File(out, "pack.mcmeta"), gson.toJson(pack));
                File zip = new File(dir, "WW2-pack.zip");
                zip(out, zip);
                sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(zip.toPath())));
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String err = error, hash = sha;
            Bukkit.getScheduler().runTask(plugin, () -> {
                busy = false;
                if (err != null) {
                    Msg.send(s, "<red>No se pudo generar el pack: " + Msg.esc(err) + "</red>");
                    return;
                }
                generated.clear();
                generated.putAll(hashes);
                YamlConfiguration y = new YamlConfiguration();
                for (Map.Entry<String, String> e : hashes.entrySet()) y.set(e.getKey(), e.getValue());
                try {
                    y.save(generatedFile());
                } catch (IOException e) {
                    Msg.send(s, "<red>No se pudo guardar pack/generado.yml: " + Msg.esc(e.getMessage()) + "</red>");
                }
                for (String l : report) s.sendMessage(Msg.mm(l));
                Msg.send(s, "<green>Pack listo:</green> <white>plugins/WW2/pack/WW2-pack.zip</white> <gray>(sha1 " + hash + ")</gray>");
                Msg.send(s, "<gray>Juntalo con tu resource pack (la carpeta assets/ww2) o mandalo aparte. Despues /ww2 pack NOMBRE si en cada vehiculo.</gray>");
                refreshPacked();
            });
        });
    }

    /** Vuelve a armar los vehiculos que usan modelo (por ejemplo despues de generar). */
    private void refreshPacked() {
        for (VehicleDef d : plugin.defs().all().values()) {
            if (!d.pack) continue;
            try {
                plugin.defs().rebuildAll(d);
                plugin.vehicles().refreshModels(d);
            } catch (IOException e) {
                plugin.getLogger().warning("No se pudo rearmar " + d.name + ": " + e.getMessage());
            }
        }
    }

    public void info(CommandSender s) {
        File zip = new File(dir, "WW2-pack.zip");
        Msg.send(s, "<gold>Pack de modelos</gold> <gray>" + (zip.isFile() ? "plugins/WW2/pack/WW2-pack.zip, " + generated.size() + " modelos" : "sin generar (/ww2 pack generar)")
                + (vanilla.ready() ? "" : ", faltan los modelos vanilla") + "</gray>");
        for (VehicleDef d : plugin.defs().all().values()) {
            StringBuilder sb = new StringBuilder();
            for (VehicleDef.PartData p : d.parts.values()) {
                if (p.model.packStatus == null) continue;
                sb.append(" <gray>").append(p.role).append(":</gray> <white>").append(Msg.esc(p.model.packStatus)).append("</white>");
            }
            s.sendMessage(Msg.mm(" <yellow>" + d.name + "</yellow> " + (d.pack ? "<green>modelo</green>" + sb : "<gray>displays</gray>")));
        }
    }

    public static void write(File f, String text) throws IOException {
        File p = f.getParentFile();
        if (!p.exists() && !p.mkdirs()) throw new IOException("no se pudo crear " + p);
        Files.writeString(f.toPath(), text, StandardCharsets.UTF_8);
    }

    private static void deleteTree(File f) throws IOException {
        if (!f.exists()) return;
        try (Stream<java.nio.file.Path> w = Files.walk(f.toPath())) {
            for (java.nio.file.Path p : w.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }

    private static void zip(File folder, File zip) throws IOException {
        java.nio.file.Path base = folder.toPath();
        try (OutputStream o = Files.newOutputStream(zip.toPath()); ZipOutputStream z = new ZipOutputStream(o);
             Stream<java.nio.file.Path> w = Files.walk(base)) {
            for (java.nio.file.Path p : w.filter(Files::isRegularFile).sorted().toList()) {
                z.putNextEntry(new ZipEntry(base.relativize(p).toString().replace('\\', '/')));
                Files.copy(p, z);
                z.closeEntry();
            }
        }
    }
}
