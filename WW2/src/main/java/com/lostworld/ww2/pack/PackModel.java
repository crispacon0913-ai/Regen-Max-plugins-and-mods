package com.lostworld.ww2.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lostworld.ww2.model.Model;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Pasa los bloques de una pieza a UN modelo de resource pack (un solo ItemDisplay en vez de un display por bloque).
 * <p>
 * Cada bloque se arma con su modelo vanilla (blockstate + modelo, con sus giros) y se lleva al espacio de la pieza.
 * Un modelo solo acepta cajas alineadas a los ejes, giradas a lo sumo en un eje y de a 22.5 grados: los bloques que
 * no entran asi (giros libres de BDEngine, bloques espejados, bloques sin modelo como cofres o carteles) y los items
 * quedan como displays normales. Las caras tapadas por un bloque vecino lleno no se escriben, y el aire no existe
 * en el modelo, asi que los huecos no cuestan nada.
 * <p>
 * El ItemDisplay dibuja el modelo con su centro (8,8,8) en el origen y girado 180 grados en Y; por eso los puntos
 * se escriben con X y Z invertidos (flip) y el modelo entero se mapea a 0..16 y se agranda con la escala del display.
 */
public final class PackModel {
    private PackModel() {}

    public record Result(JsonObject model, JsonObject item, List<Model.Part> left, Matrix4f matrix,
                         Vector3f min, Vector3f max, int converted, String hash) {
        public boolean empty() {
            return converted == 0;
        }
    }

    private static final String[] DIRS = {"down", "up", "north", "south", "west", "east"};
    private static final int[][] DIR_VEC = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /** Una caja de un modelo de bloque, ya con los giros del blockstate (espacio del bloque, en pixeles 0..16). */
    private static final class Elem {
        /** Lineal del elemento: de pixeles del elemento original a pixeles del bloque (incluye su propio giro y el del blockstate). */
        final Matrix3f lin = new Matrix3f();
        /** Centro de la caja en el espacio del bloque. */
        final Vector3f center = new Vector3f();
        /** Medio tamano de la caja original (pixeles). */
        final Vector3f half = new Vector3f();
        final Map<Integer, Face> faces = new LinkedHashMap<>();
    }

    private record Face(String texture, float[] uv, int rotation, int cullDir, int tint) {}

    /** Una caja final, en el espacio de la pieza (bloques). */
    private record Box(Vector3f center, Vector3f half, char axis, float angle, Map<Integer, Face> faces, Matrix3f perm, String block) {}

    /**
     * @param state      el estado de un bloque ("minecraft:oak_stairs[facing=east,...]")
     * @param occluding  si un bloque es un cubo lleno opaco (tapa las caras vecinas)
     */
    public static Result convert(String id, List<Model.Part> raw, VanillaAssets va,
                                 Function<Model.BlockPart, String> state, Predicate<Model.BlockPart> occluding, boolean flip) {
        // grilla para tapar caras: solo bloques enteros sin escala ni giros raros (lo construido con el hacha)
        Map<Long, Boolean> grid = new HashMap<>();
        for (Model.Part p : raw) {
            if (p instanceof Model.BlockPart bp) {
                Long cell = cell(bp.matrix());
                if (cell != null && occluding.test(bp)) grid.put(cell, true);
            }
        }
        List<Model.Part> left = new ArrayList<>();
        List<Box> boxes = new ArrayList<>();
        int converted = 0;
        for (Model.Part p : raw) {
            if (!(p instanceof Model.BlockPart bp)) {
                left.add(p);
                continue;
            }
            List<Box> mine = block(bp, state.apply(bp), va, grid);
            if (mine == null) left.add(p);
            else {
                boxes.addAll(mine);
                converted++;
            }
        }
        if (boxes.isEmpty()) {
            return new Result(null, null, left, null, null, null, 0, null);
        }

        // limites de todo lo que quedo en el modelo
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE), v = new Vector3f();
        for (Box b : boxes) {
            Matrix3f rot = rotation(b.axis, b.angle);
            for (int c = 0; c < 8; c++) {
                v.set((c & 1) == 0 ? -b.half.x : b.half.x, (c & 2) == 0 ? -b.half.y : b.half.y, (c & 4) == 0 ? -b.half.z : b.half.z);
                rot.transform(v).add(b.center);
                min.min(v);
                max.max(v);
            }
        }
        Vector3f center = new Vector3f(min).add(max).mul(0.5f);
        float ext = Math.max(1e-3f, Math.max(max.x - min.x, Math.max(max.y - min.y, max.z - min.z)));
        float s = 16f / ext;
        float fx = flip ? -1 : 1;

        Map<String, String> texIds = new LinkedHashMap<>();
        Map<Integer, Integer> tints = new LinkedHashMap<>();
        JsonArray elements = new JsonArray();
        for (Box b : boxes) {
            float cx = 8 + fx * (b.center.x - center.x) * s, cy = 8 + (b.center.y - center.y) * s, cz = 8 + fx * (b.center.z - center.z) * s;
            float hx = b.half.x * s, hy = b.half.y * s, hz = b.half.z * s;
            JsonObject e = new JsonObject();
            e.add("from", arr(cx - hx, cy - hy, cz - hz));
            e.add("to", arr(cx + hx, cy + hy, cz + hz));
            if (b.axis != 0) {
                JsonObject r = new JsonObject();
                r.add("origin", arr(cx, cy, cz));
                r.addProperty("axis", String.valueOf(b.axis));
                r.addProperty("angle", flip && b.axis != 'y' ? -b.angle : b.angle);
                e.add("rotation", r);
            }
            JsonObject faces = new JsonObject();
            for (Map.Entry<Integer, Face> fe : b.faces.entrySet()) {
                int[] d = DIR_VEC[fe.getKey()];
                // la cara del elemento original va a la cara que le toca despues de permutar ejes (y del flip)
                Vector3f nd = b.perm.transform(new Vector3f(d[0], d[1], d[2]));
                int dir = dir(Math.round(nd.x * fx), Math.round(nd.y), Math.round(nd.z * fx));
                if (dir < 0) continue;
                Face f = fe.getValue();
                String tid = texIds.computeIfAbsent(f.texture, k -> "t" + texIds.size());
                JsonObject fo = new JsonObject();
                fo.add("uv", arr(f.uv));
                fo.addProperty("texture", "#" + tid);
                if (f.rotation != 0) fo.addProperty("rotation", f.rotation);
                if (f.tint >= 0) fo.addProperty("tintindex", tints.computeIfAbsent(f.tint, k -> tints.size()));
                faces.add(DIRS[dir], fo);
            }
            if (faces.size() == 0) continue;
            e.add("faces", faces);
            elements.add(e);
        }
        JsonObject textures = new JsonObject();
        for (Map.Entry<String, String> t : texIds.entrySet()) textures.addProperty(t.getValue(), t.getKey());
        if (!texIds.isEmpty()) textures.addProperty("particle", texIds.keySet().iterator().next());
        JsonObject model = new JsonObject();
        model.addProperty("ambientocclusion", false);
        model.add("textures", textures);
        model.add("elements", elements);

        JsonObject inner = new JsonObject();
        inner.addProperty("type", "minecraft:model");
        inner.addProperty("model", "ww2:vehiculo/" + id);
        if (!tints.isEmpty()) {
            JsonArray ta = new JsonArray();
            for (Integer color : tints.keySet()) {
                JsonObject t = new JsonObject();
                t.addProperty("type", "minecraft:constant");
                t.addProperty("value", color);
                ta.add(t);
            }
            inner.add("tints", ta);
        }
        JsonObject item = new JsonObject();
        item.add("model", inner);

        Matrix4f matrix = new Matrix4f().translate(center).scale(ext);
        return new Result(model, item, left, matrix, min, max, converted, sha1(model + "|" + item));
    }

    // ------------------------------------------------------------------ un bloque

    private static List<Box> block(Model.BlockPart bp, String state, VanillaAssets va, Map<Long, Boolean> grid) {
        String name = state;
        Map<String, String> props = new HashMap<>();
        int br = state.indexOf('[');
        if (br >= 0) {
            name = state.substring(0, br);
            for (String kv : state.substring(br + 1, state.length() - 1).split(",")) {
                int eq = kv.indexOf('=');
                if (eq > 0) props.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
            }
        }
        if (name.startsWith("minecraft:")) name = name.substring(10);
        else if (name.contains(":")) return null;
        JsonObject bs = va.blockstate(name);
        if (bs == null) return null;
        List<JsonObject> picks = new ArrayList<>();
        if (bs.has("variants")) {
            JsonObject vars = bs.getAsJsonObject("variants");
            JsonObject chosen = null;
            for (Map.Entry<String, JsonElement> e : vars.entrySet()) {
                if (variantMatches(e.getKey(), props)) {
                    chosen = first(e.getValue());
                    break;
                }
            }
            if (chosen == null) return null;
            picks.add(chosen);
        } else if (bs.has("multipart")) {
            for (JsonElement el : bs.getAsJsonArray("multipart")) {
                JsonObject part = el.getAsJsonObject();
                if (!part.has("when") || when(part.get("when").getAsJsonObject(), props)) picks.add(first(part.get("apply")));
            }
        }
        if (picks.isEmpty()) return null;

        int tintColor = Tints.color(name);
        List<Elem> elems = new ArrayList<>();
        for (JsonObject pick : picks) {
            if (!pick.has("model")) return null;
            List<Elem> got = model(va, pick.get("model").getAsString(), tintColor);
            if (got == null) return null;
            int rx = pick.has("x") ? pick.get("x").getAsInt() : 0, ry = pick.has("y") ? pick.get("y").getAsInt() : 0;
            if (rx != 0 || ry != 0) {
                // como BlockModelRotation: rotateYXZ(-y, -x, 0) alrededor del centro del bloque
                Matrix3f r = new Matrix3f().rotateYXZ((float) Math.toRadians(-ry), (float) Math.toRadians(-rx), 0);
                snap(r);
                for (Elem e : got) {
                    e.center.sub(8, 8, 8);
                    r.transform(e.center);
                    e.center.add(8, 8, 8);
                    new Matrix3f(r).mul(e.lin, e.lin);
                    Map<Integer, Face> moved = new LinkedHashMap<>();
                    for (Map.Entry<Integer, Face> fe : e.faces.entrySet()) {
                        Face f = fe.getValue();
                        int cd = f.cullDir;
                        if (cd >= 0) {
                            Vector3f c = r.transform(new Vector3f(DIR_VEC[cd][0], DIR_VEC[cd][1], DIR_VEC[cd][2]));
                            cd = dir(Math.round(c.x), Math.round(c.y), Math.round(c.z));
                        }
                        moved.put(fe.getKey(), new Face(f.texture, f.uv, f.rotation, cd, f.tint));
                    }
                    e.faces.clear();
                    e.faces.putAll(moved);
                }
            }
            elems.addAll(got);
        }
        if (elems.isEmpty()) return null;

        Matrix4f m = bp.matrix();
        Matrix3f mLin = new Matrix3f();
        m.get3x3(mLin);
        Long cell = cell(m);
        List<Box> out = new ArrayList<>();
        for (Elem e : elems) {
            // de pixeles del elemento a bloques de la pieza
            Matrix3f total = new Matrix3f(mLin).mul(new Matrix3f(e.lin).scale(1 / 16f));
            Fit fit = fit(total);
            if (fit == null) return null;
            Vector3f c = m.transformPosition(new Vector3f(e.center).div(16f));
            Vector3f half = new Vector3f(e.half);
            // medio tamano en el espacio de la pieza: |perm| * half
            Vector3f h = new Vector3f(
                    Math.abs(fit.perm.m00) * half.x + Math.abs(fit.perm.m10) * half.y + Math.abs(fit.perm.m20) * half.z,
                    Math.abs(fit.perm.m01) * half.x + Math.abs(fit.perm.m11) * half.y + Math.abs(fit.perm.m21) * half.z,
                    Math.abs(fit.perm.m02) * half.x + Math.abs(fit.perm.m12) * half.y + Math.abs(fit.perm.m22) * half.z);
            Map<Integer, Face> faces = new LinkedHashMap<>();
            for (Map.Entry<Integer, Face> fe : e.faces.entrySet()) {
                Face f = fe.getValue();
                if (cell != null && f.cullDir >= 0) {
                    Vector3f d = mLin.transform(new Vector3f(DIR_VEC[f.cullDir][0], DIR_VEC[f.cullDir][1], DIR_VEC[f.cullDir][2]));
                    long n = cellKey(cellOf(m, 0) + Math.round(d.x), cellOf(m, 1) + Math.round(d.y), cellOf(m, 2) + Math.round(d.z));
                    if (grid.containsKey(n)) continue;
                }
                faces.put(fe.getKey(), f);
            }
            if (faces.isEmpty()) continue;
            Matrix3f permDir = new Matrix3f(fit.perm);
            // direcciones: solo el signo y el eje (sin escala)
            normalizeColumns(permDir);
            out.add(new Box(c, h, fit.axis, fit.angle, faces, permDir, bp.data().getAsString()));
        }
        return out;
    }

    private record Fit(Matrix3f perm, char axis, float angle) {}

    private static final float[] ANGLES = {22.5f, -22.5f, 45f, -45f};

    /** total = R * P, con R un giro de 22.5/45 grados en un eje (o nada) y P ejes permutados con escala positiva. */
    private static Fit fit(Matrix3f total) {
        // espejado (determinante negativo) no se puede; la escala chica de BDEngine si
        if (total.determinant() <= 0) return null;
        if (isPerm(total)) return new Fit(total, (char) 0, 0);
        for (char axis : new char[]{'x', 'y', 'z'}) {
            for (float a : ANGLES) {
                Matrix3f p = new Matrix3f(rotation(axis, -a)).mul(total);
                if (isPerm(p)) return new Fit(p, axis, a);
            }
        }
        return null;
    }

    static Matrix3f rotation(char axis, float deg) {
        float r = (float) Math.toRadians(deg);
        return switch (axis) {
            case 'x' -> new Matrix3f().rotateX(r);
            case 'y' -> new Matrix3f().rotateY(r);
            case 'z' -> new Matrix3f().rotateZ(r);
            default -> new Matrix3f();
        };
    }

    /** Cada columna tiene un solo valor distinto de cero (con tolerancia) y en filas distintas. */
    private static boolean isPerm(Matrix3f m) {
        float[][] c = {{m.m00, m.m01, m.m02}, {m.m10, m.m11, m.m12}, {m.m20, m.m21, m.m22}};
        boolean[] rows = new boolean[3];
        for (float[] col : c) {
            float big = Math.max(Math.abs(col[0]), Math.max(Math.abs(col[1]), Math.abs(col[2])));
            if (big < 1e-7f) return false;
            int at = -1;
            for (int i = 0; i < 3; i++) {
                if (Math.abs(col[i]) > big * 2e-3f) {
                    if (at >= 0) return false;
                    at = i;
                }
            }
            if (rows[at]) return false;
            rows[at] = true;
        }
        return true;
    }

    private static void normalizeColumns(Matrix3f m) {
        Vector3f c = new Vector3f();
        for (int i = 0; i < 3; i++) {
            m.getColumn(i, c);
            c.set(Math.round(Math.signum(c.x) * (Math.abs(c.x) > 1e-6 ? 1 : 0)), Math.round(Math.signum(c.y) * (Math.abs(c.y) > 1e-6 ? 1 : 0)),
                    Math.round(Math.signum(c.z) * (Math.abs(c.z) > 1e-6 ? 1 : 0)));
            m.setColumn(i, c);
        }
    }

    private static void snap(Matrix3f m) {
        m.m00 = Math.round(m.m00);
        m.m01 = Math.round(m.m01);
        m.m02 = Math.round(m.m02);
        m.m10 = Math.round(m.m10);
        m.m11 = Math.round(m.m11);
        m.m12 = Math.round(m.m12);
        m.m20 = Math.round(m.m20);
        m.m21 = Math.round(m.m21);
        m.m22 = Math.round(m.m22);
    }

    // ------------------------------------------------------------------ modelos vanilla

    /** Las cajas de un modelo con sus texturas resueltas; null si no tiene cajas (cofres, carteles...) o no existe. */
    private static List<Elem> model(VanillaAssets va, String name, int tintColor) {
        Map<String, String> textures = new HashMap<>();
        JsonArray elements = null;
        String cur = name;
        for (int depth = 0; depth < 20 && cur != null; depth++) {
            JsonObject m = va.model(cur);
            if (m == null) return null;
            if (m.has("textures")) {
                for (Map.Entry<String, JsonElement> t : m.getAsJsonObject("textures").entrySet()) {
                    if (t.getValue().isJsonPrimitive()) textures.putIfAbsent(t.getKey(), t.getValue().getAsString());
                }
            }
            if (elements == null && m.has("elements")) elements = m.getAsJsonArray("elements");
            cur = m.has("parent") ? m.get("parent").getAsString() : null;
        }
        if (elements == null) return null;
        List<Elem> out = new ArrayList<>();
        for (JsonElement el : elements) {
            JsonObject o = el.getAsJsonObject();
            float[] from = floats(o.getAsJsonArray("from")), to = floats(o.getAsJsonArray("to"));
            Elem e = new Elem();
            e.center.set((from[0] + to[0]) / 2, (from[1] + to[1]) / 2, (from[2] + to[2]) / 2);
            e.half.set(Math.abs(to[0] - from[0]) / 2, Math.abs(to[1] - from[1]) / 2, Math.abs(to[2] - from[2]) / 2);
            if (o.has("rotation")) {
                JsonObject r = o.getAsJsonObject("rotation");
                float ang = r.has("angle") ? r.get("angle").getAsFloat() : 0;
                if (Math.abs(ang) > 1e-4) {
                    if (r.has("rescale") && r.get("rescale").getAsBoolean()) return null;
                    char axis = r.get("axis").getAsString().charAt(0);
                    Matrix3f rot = rotation(axis, ang);
                    float[] org = r.has("origin") ? floats(r.getAsJsonArray("origin")) : new float[]{8, 8, 8};
                    Vector3f o3 = new Vector3f(org[0], org[1], org[2]);
                    e.center.sub(o3);
                    rot.transform(e.center);
                    e.center.add(o3);
                    e.lin.set(rot);
                }
            }
            if (!o.has("faces")) continue;
            for (Map.Entry<String, JsonElement> fe : o.getAsJsonObject("faces").entrySet()) {
                int d = index(fe.getKey());
                if (d < 0) continue;
                JsonObject f = fe.getValue().getAsJsonObject();
                String tex = resolve(f.get("texture").getAsString(), textures);
                if (tex == null) return null;
                float[] uv = f.has("uv") ? floats(f.getAsJsonArray("uv")) : defaultUv(d, from, to);
                int rot = f.has("rotation") ? f.get("rotation").getAsInt() : 0;
                int cull = f.has("cullface") ? index(f.get("cullface").getAsString()) : -1;
                int tint = f.has("tintindex") ? tintColor : -1;
                e.faces.put(d, new Face(tex, uv, rot, cull, tint));
            }
            if (!e.faces.isEmpty()) out.add(e);
        }
        return out.isEmpty() ? null : out;
    }

    private static String resolve(String t, Map<String, String> textures) {
        for (int i = 0; i < 10 && t != null && t.startsWith("#"); i++) t = textures.get(t.substring(1));
        if (t == null || t.startsWith("#")) return null;
        return t.contains(":") ? t : "minecraft:" + t;
    }

    /** Las uv que Minecraft calcula si la cara no trae. */
    private static float[] defaultUv(int d, float[] f, float[] t) {
        return switch (d) {
            case 0 -> new float[]{f[0], 16 - t[2], t[0], 16 - f[2]};
            case 1 -> new float[]{f[0], f[2], t[0], t[2]};
            case 2 -> new float[]{16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case 3 -> new float[]{f[0], 16 - t[1], t[0], 16 - f[1]};
            case 4 -> new float[]{f[2], 16 - t[1], t[2], 16 - f[1]};
            default -> new float[]{16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
        };
    }

    private static boolean variantMatches(String key, Map<String, String> props) {
        if (key.isEmpty() || key.equals("normal")) return true;
        for (String kv : key.split(",")) {
            int eq = kv.indexOf('=');
            if (eq < 0) continue;
            String v = props.get(kv.substring(0, eq));
            if (v == null || !v.equals(kv.substring(eq + 1))) return false;
        }
        return true;
    }

    private static boolean when(JsonObject w, Map<String, String> props) {
        if (w.has("OR")) {
            for (JsonElement e : w.getAsJsonArray("OR")) if (when(e.getAsJsonObject(), props)) return true;
            return false;
        }
        if (w.has("AND")) {
            for (JsonElement e : w.getAsJsonArray("AND")) if (!when(e.getAsJsonObject(), props)) return false;
            return true;
        }
        for (Map.Entry<String, JsonElement> e : w.entrySet()) {
            String v = props.get(e.getKey());
            if (v == null) return false;
            boolean ok = false;
            for (String opt : e.getValue().getAsString().split("\\|")) if (opt.equals(v)) ok = true;
            if (!ok) return false;
        }
        return true;
    }

    private static JsonObject first(JsonElement e) {
        if (e.isJsonArray()) return e.getAsJsonArray().get(0).getAsJsonObject();
        return e.getAsJsonObject();
    }

    // ------------------------------------------------------------------ utilidades

    /** La celda de un bloque entero sin escala (giros de 90 grados); null si no es asi. */
    private static Long cell(Matrix4f m) {
        Matrix3f l = new Matrix3f();
        m.get3x3(l);
        if (!isPerm(l)) return null;
        Vector3f col = new Vector3f();
        for (int i = 0; i < 3; i++) {
            l.getColumn(i, col);
            if (Math.abs(col.length() - 1) > 1e-3) return null;
        }
        return cellKey(cellOf(m, 0), cellOf(m, 1), cellOf(m, 2));
    }

    private static int cellOf(Matrix4f m, int axis) {
        Vector3f c = m.transformPosition(new Vector3f(0.5f, 0.5f, 0.5f));
        return (int) Math.floor(axis == 0 ? c.x : axis == 1 ? c.y : c.z);
    }

    private static long cellKey(long x, long y, long z) {
        return ((x + (1 << 20)) << 42) | ((y + (1 << 20)) << 21) | (z + (1 << 20));
    }

    private static int dir(int x, int y, int z) {
        for (int i = 0; i < 6; i++) if (DIR_VEC[i][0] == x && DIR_VEC[i][1] == y && DIR_VEC[i][2] == z) return i;
        return -1;
    }

    private static int index(String name) {
        name = name.toLowerCase(Locale.ROOT);
        if (name.equals("bottom")) name = "down";
        if (name.equals("top")) name = "up";
        for (int i = 0; i < 6; i++) if (DIRS[i].equals(name)) return i;
        return -1;
    }

    private static float[] floats(JsonArray a) {
        float[] f = new float[a.size()];
        for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
        return f;
    }

    private static JsonArray arr(float... v) {
        JsonArray a = new JsonArray();
        for (float f : v) a.add(Math.round(f * 10000.0) / 10000.0);
        return a;
    }

    static String sha1(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /** Colores fijos para las caras que vanilla pinta segun el bioma (pasto, hojas, agua). */
    static final class Tints {
        private static final Set<String> GRASS = Set.of("grass_block", "short_grass", "tall_grass", "fern", "large_fern", "sugar_cane", "bush",
                "potted_fern");

        static int color(String block) {
            if (GRASS.contains(block)) return 0x91BD59;
            if (block.equals("spruce_leaves")) return 0x619961;
            if (block.equals("birch_leaves")) return 0x80A755;
            if (block.endsWith("_leaves") || block.equals("vine")) return 0x77AB2F;
            if (block.contains("water") || block.equals("cauldron")) return 0x3F76E4;
            if (block.equals("lily_pad")) return 0x208030;
            if (block.endsWith("_stem")) return 0xE0C71C;
            if (block.equals("redstone_wire")) return 0xAA0000;
            return 0xFFFFFF;
        }
    }
}
