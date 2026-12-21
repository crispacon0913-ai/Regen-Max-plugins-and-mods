package com.lostworld.practice.rank;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Lee el archivo de "/lp export NOMBRE" de LuckPerms (plugins/LuckPerms/NOMBRE.json.gz) y pasa grupos y usuarios
 * al sistema propio. Se lee en un hilo aparte; el resultado se aplica en el hilo principal.
 */
final class LuckPermsImport {

    static final class Result {
        final List<Rank> ranks = new ArrayList<>();
        final List<Object[]> users = new ArrayList<>(); // {UUID, name, Map<String,Long> grants, List<String> perms}
        int skippedContext = 0;
        int nodes = 0;
    }

    private static final Pattern LAST_COLOR = Pattern.compile("(?i)(&#[0-9a-f]{6}|&[0-9a-f])(?!.*(&#[0-9a-f]{6}|&[0-9a-f]))");
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexColors().build();

    private LuckPermsImport() {}

    static Result read(File file) throws Exception {
        try (InputStream raw = new FileInputStream(file);
             InputStream in = file.getName().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
             Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            Result res = new Result();

            JsonObject groups = root.has("groups") ? root.getAsJsonObject("groups") : new JsonObject();
            for (Map.Entry<String, JsonElement> g : groups.entrySet()) {
                Rank rank = new Rank(g.getKey());
                rank.display = capitalize(g.getKey());
                int bestPrefix = Integer.MIN_VALUE;
                int bestSuffix = Integer.MIN_VALUE;
                for (JsonObject node : nodes(g.getValue())) {
                    res.nodes++;
                    if (hasContext(node)) {
                        res.skippedContext++;
                        continue;
                    }
                    String key = node.get("key").getAsString();
                    boolean value = !node.has("value") || node.get("value").getAsBoolean();
                    String lower = key.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("group.")) {
                        if (value) rank.inherits.add(lower.substring(6));
                    } else if (lower.startsWith("weight.")) {
                        try {
                            rank.weight = Integer.parseInt(key.substring(7));
                        } catch (NumberFormatException ignored) {
                        }
                    } else if (lower.startsWith("prefix.") || lower.startsWith("suffix.")) {
                        String[] parts = key.split("\\.", 3);
                        if (parts.length < 3) continue;
                        int prio;
                        try {
                            prio = Integer.parseInt(parts[1]);
                        } catch (NumberFormatException ex) {
                            continue;
                        }
                        if (lower.startsWith("prefix.") && prio > bestPrefix) {
                            bestPrefix = prio;
                            rank.prefix = toMini(parts[2]);
                            String c = lastColor(parts[2]);
                            if (c != null) rank.nameColor = c;
                        } else if (lower.startsWith("suffix.") && prio > bestSuffix) {
                            bestSuffix = prio;
                            rank.suffix = toMini(parts[2]);
                        }
                    } else if (lower.startsWith("displayname.")) {
                        rank.display = key.substring("displayname.".length());
                    } else if (lower.startsWith("meta.")) {
                        // meta.* de LuckPerms no tiene equivalente: se ignora
                    } else {
                        rank.permissions.add(value ? key : "-" + key);
                    }
                }
                if (rank.id.equals("default")) rank.isDefault = true;
                res.ranks.add(rank);
            }

            JsonObject users = root.has("users") ? root.getAsJsonObject("users") : new JsonObject();
            for (Map.Entry<String, JsonElement> u : users.entrySet()) {
                UUID id;
                try {
                    id = UUID.fromString(u.getKey());
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                JsonObject obj = u.getValue().getAsJsonObject();
                String name = obj.has("username") && !obj.get("username").isJsonNull() ? obj.get("username").getAsString() : null;
                Map<String, Long> grants = new java.util.LinkedHashMap<>();
                List<String> perms = new ArrayList<>();
                if (obj.has("primaryGroup") && !obj.get("primaryGroup").isJsonNull()) {
                    String pg = obj.get("primaryGroup").getAsString().toLowerCase(Locale.ROOT);
                    if (!pg.equals("default")) grants.put(pg, 0L);
                }
                for (JsonObject node : nodes(obj)) {
                    res.nodes++;
                    if (hasContext(node)) {
                        res.skippedContext++;
                        continue;
                    }
                    String key = node.get("key").getAsString();
                    boolean value = !node.has("value") || node.get("value").getAsBoolean();
                    long expiry = node.has("expiry") ? node.get("expiry").getAsLong() * 1000L : 0L; // LP usa segundos
                    if (expiry != 0L && expiry <= System.currentTimeMillis()) continue;
                    String lower = key.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("group.")) {
                        String g = lower.substring(6);
                        if (value && !g.equals("default")) grants.put(g, expiry);
                    } else if (lower.startsWith("prefix.") || lower.startsWith("suffix.") || lower.startsWith("meta.")
                            || lower.startsWith("weight.") || lower.startsWith("displayname.")) {
                        // prefijos personales: no se importan
                    } else if (expiry == 0L) {
                        perms.add(value ? key : "-" + key);
                    }
                }
                if (!grants.isEmpty() || !perms.isEmpty()) res.users.add(new Object[]{id, name, grants, perms});
            }
            return res;
        }
    }

    private static List<JsonObject> nodes(JsonElement holder) {
        List<JsonObject> out = new ArrayList<>();
        if (holder == null || !holder.isJsonObject()) return out;
        JsonElement n = holder.getAsJsonObject().get("nodes");
        if (n == null || !n.isJsonArray()) return out;
        JsonArray arr = n.getAsJsonArray();
        for (JsonElement e : arr) {
            if (e.isJsonObject() && e.getAsJsonObject().has("key")) out.add(e.getAsJsonObject());
        }
        return out;
    }

    /** Nodos solo para un mundo/servidor concreto: no se importan (el sistema propio no tiene contextos). */
    private static boolean hasContext(JsonObject node) {
        if (!node.has("context")) return false;
        JsonElement c = node.get("context");
        if (c.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : c.getAsJsonObject().entrySet()) {
                String k = e.getKey();
                String v = e.getValue().isJsonArray() && !e.getValue().getAsJsonArray().isEmpty()
                        ? e.getValue().getAsJsonArray().get(0).getAsString()
                        : e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : "";
                if ((k.equals("server") || k.equals("world")) && !v.equalsIgnoreCase("global")) return true;
            }
        }
        return false;
    }

    static String toMini(String legacy) {
        if (legacy == null || legacy.isEmpty()) return "";
        if (legacy.indexOf('&') < 0 && legacy.indexOf('§') < 0) return legacy; // ya es MiniMessage o texto plano
        Component c = LEGACY.deserialize(legacy.replace('§', '&'));
        return MiniMessage.miniMessage().serialize(c);
    }

    private static String lastColor(String legacy) {
        Matcher m = LAST_COLOR.matcher(legacy.replace('§', '&'));
        if (!m.find()) return null;
        String code = m.group(1);
        if (code.length() == 8) return code.substring(1); // &#rrggbb -> #rrggbb
        return Rank.legacyName(code.charAt(1));
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
