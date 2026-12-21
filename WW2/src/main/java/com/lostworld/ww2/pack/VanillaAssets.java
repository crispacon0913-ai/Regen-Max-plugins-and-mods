package com.lostworld.ww2.pack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Los blockstates y modelos de bloque de Minecraft, para saber como se ve cada bloque al pasarlo a un modelo.
 * Se sacan del jar del cliente: se descarga una vez de los servidores de Mojang (o se copia a mano a
 * plugins/WW2/vanilla/) y se guardan en plugins/WW2/vanilla/VERSION/.
 */
public final class VanillaAssets {
    private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    private final File dir;
    private final Map<String, JsonObject> cache = new HashMap<>();

    public VanillaAssets(File root, String version) {
        this.dir = new File(root, version);
    }

    public File dir() {
        return dir;
    }

    public boolean ready() {
        return new File(dir, "blockstates/stone.json").isFile() && new File(dir, "models/block/cube_all.json").isFile();
    }

    /**
     * Deja los archivos listos: usa un jar del cliente que este en plugins/WW2/vanilla/ o lo descarga.
     * Bloquea (descarga ~30 MB): llamar fuera del hilo principal.
     */
    public void ensure(String version) throws IOException {
        if (ready()) return;
        File parent = dir.getParentFile();
        if (!parent.exists() && !parent.mkdirs()) throw new IOException("no se pudo crear " + parent);
        File jar = null;
        File[] local = parent.listFiles((d, n) -> n.endsWith(".jar"));
        if (local != null && local.length > 0) jar = local[0];
        boolean downloaded = false;
        if (jar == null) {
            jar = new File(parent, "cliente-" + version + ".jar");
            download(version, jar);
            downloaded = true;
        }
        extract(jar);
        if (downloaded) Files.deleteIfExists(jar.toPath());
        if (!ready()) throw new IOException("el jar " + jar.getName() + " no tiene los modelos de bloques");
    }

    private static void download(String version, File to) throws IOException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build();
        try {
            JsonObject manifest = JsonParser.parseString(get(http, MANIFEST)).getAsJsonObject();
            String url = null;
            for (JsonElement e : manifest.getAsJsonArray("versions")) {
                JsonObject v = e.getAsJsonObject();
                if (v.get("id").getAsString().equals(version)) url = v.get("url").getAsString();
            }
            if (url == null) throw new IOException("Mojang no tiene la version " + version);
            JsonObject meta = JsonParser.parseString(get(http, url)).getAsJsonObject();
            String client = meta.getAsJsonObject("downloads").getAsJsonObject("client").get("url").getAsString();
            HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(URI.create(client)).timeout(Duration.ofMinutes(5)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) throw new IOException("descarga del cliente: HTTP " + r.statusCode());
            try (InputStream in = r.body()) {
                Files.copy(in, to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("descarga interrumpida");
        } catch (IOException e) {
            throw new IOException("no se pudo descargar el cliente de Minecraft (" + e.getMessage()
                    + "). Copia a mano tu .minecraft/versions/" + version + "/" + version + ".jar a plugins/WW2/vanilla/");
        }
    }

    private static String get(HttpClient http, String url) throws IOException, InterruptedException {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException(url + ": HTTP " + r.statusCode());
        return r.body();
    }

    private void extract(File jar) throws IOException {
        String bs = "assets/minecraft/blockstates/", md = "assets/minecraft/models/block/";
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(jar.toPath()))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String n = e.getName();
                String rel = n.startsWith(bs) ? "blockstates/" + n.substring(bs.length())
                        : n.startsWith(md) ? "models/block/" + n.substring(md.length()) : null;
                if (rel == null || e.isDirectory() || !n.endsWith(".json")) continue;
                File out = new File(dir, rel);
                out.getParentFile().mkdirs();
                try (OutputStream o = Files.newOutputStream(out.toPath())) {
                    zin.transferTo(o);
                }
            }
        }
    }

    /** blockstates/NOMBRE.json (sin minecraft:), null si no existe. */
    public JsonObject blockstate(String block) {
        return read("blockstates/" + block + ".json");
    }

    /** Un modelo por su nombre ("minecraft:block/oak_stairs" o "block/oak_stairs"), null si no existe. */
    public JsonObject model(String name) {
        if (name.startsWith("minecraft:")) name = name.substring(10);
        if (!name.startsWith("block/")) return null;
        return read("models/" + name + ".json");
    }

    private synchronized JsonObject read(String rel) {
        if (cache.containsKey(rel)) return cache.get(rel);
        JsonObject o = null;
        File f = new File(dir, rel);
        if (f.isFile()) {
            try {
                o = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException | RuntimeException ignored) {
            }
        }
        cache.put(rel, o);
        return o;
    }
}
