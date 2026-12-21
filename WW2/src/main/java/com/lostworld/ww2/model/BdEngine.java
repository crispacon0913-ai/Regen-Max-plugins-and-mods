package com.lostworld.ww2.model;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Lee los comandos /summon que exporta BDEngine (block_display e item_display con pasajeros). */
public final class BdEngine {
    private BdEngine() {}

    public static List<Model.Part> parse(String text) {
        List<Model.Part> out = new ArrayList<>();
        // las funciones de datapack o los comandos copiados pueden traer \" escapados
        if (text.contains("\\\"") && !text.contains("{\"")) text = text.replace("\\\"", "\"");
        int idx = 0;
        while ((idx = text.indexOf("summon ", idx)) >= 0) {
            idx += 7;
            String[] head = text.substring(idx, Math.min(text.length(), idx + 200)).trim().split("\\s+", 5);
            int brace = text.indexOf('{', idx);
            if (brace < 0 || head.length < 4) break;
            String type = stripNs(head[0]);
            Vector3f pos = new Vector3f(coord(head[1]), coord(head[2]), coord(head[3]));
            Snbt.Compound root;
            try {
                root = Snbt.parseCompound(text, brace);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("el texto de BDEngine no se pudo leer: " + e.getMessage());
            }
            walk(root, type, pos, out);
            idx = brace + 1;
        }
        return out;
    }

    private static float coord(String s) {
        s = s.replace("~", "").replace("^", "");
        if (s.isEmpty()) return 0f;
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    private static String stripNs(String s) {
        return s.startsWith("minecraft:") ? s.substring(10) : s;
    }

    private static void walk(Snbt.Compound c, String type, Vector3f pos, List<Model.Part> out) {
        Matrix4f m = new Matrix4f().translate(pos).mul(transformation(c.get("transformation")));
        if ("block_display".equals(type) && c.get("block_state") instanceof Snbt.Compound bs) {
            BlockData data = blockData(bs);
            if (data != null && !data.getMaterial().isAir()) out.add(new Model.BlockPart(data, m));
        } else if ("item_display".equals(type) && c.get("item") instanceof Snbt.Compound it) {
            ItemStack item = item(it, c);
            if (item != null) {
                ItemDisplay.ItemDisplayTransform mode = ItemDisplay.ItemDisplayTransform.NONE;
                if (c.get("item_display") instanceof String s) {
                    try {
                        mode = ItemDisplay.ItemDisplayTransform.valueOf(s.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                out.add(new Model.ItemPart(item, mode, m));
            }
        }
        if (c.get("Passengers") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Snbt.Compound p && p.get("id") instanceof String id) walk(p, stripNs(id), pos, out);
            }
        }
    }

    private static BlockData blockData(Snbt.Compound bs) {
        if (!(bs.get("Name") instanceof String name)) return null;
        StringBuilder b = new StringBuilder(name.contains(":") ? name : "minecraft:" + name);
        if (bs.get("Properties") instanceof Snbt.Compound props && !props.isEmpty()) {
            b.append('[');
            boolean first = true;
            for (Map.Entry<String, Object> e : props.entrySet()) {
                if (!first) b.append(',');
                first = false;
                Object v = e.getValue();
                String val = v instanceof Double d && d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(v);
                b.append(e.getKey()).append('=').append(val);
            }
            b.append(']');
        }
        try {
            return Bukkit.createBlockData(b.toString());
        } catch (IllegalArgumentException e) {
            try {
                return Bukkit.createBlockData(name.contains(":") ? name : "minecraft:" + name);
            } catch (IllegalArgumentException e2) {
                return null;
            }
        }
    }

    private static ItemStack item(Snbt.Compound it, Snbt.Compound entity) {
        if (!(it.get("id") instanceof String id)) return null;
        String full = id.contains(":") ? id : "minecraft:" + id;
        ItemStack stack = null;
        if (it.get("components") instanceof Snbt.Compound comps && !comps.isEmpty()) {
            StringBuilder b = new StringBuilder(full).append('[');
            boolean first = true;
            for (Map.Entry<String, String> e : comps.raw.entrySet()) {
                if (!first) b.append(',');
                first = false;
                b.append(e.getKey()).append('=').append(e.getValue());
            }
            b.append(']');
            try {
                stack = Bukkit.getItemFactory().createItemStack(b.toString());
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (stack == null) {
            Material mat = Material.matchMaterial(full);
            if (mat == null || !mat.isItem()) return null;
            stack = new ItemStack(mat);
        }
        if (stack.getType() == Material.PLAYER_HEAD && stack.getItemMeta() instanceof SkullMeta meta && !meta.hasOwner()) {
            String tex = texture(it);
            if (tex != null) {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), null);
                profile.setProperty(new ProfileProperty("textures", tex));
                meta.setPlayerProfile(profile);
                stack.setItemMeta(meta);
            }
        }
        return stack;
    }

    /** Busca la textura de cabeza en formato nuevo (components) o viejo (tag.SkullOwner). */
    private static String texture(Snbt.Compound it) {
        if (it.get("components") instanceof Snbt.Compound comps) {
            Object prof = comps.get("minecraft:profile");
            if (prof == null) prof = comps.get("profile");
            if (prof instanceof Snbt.Compound pc && pc.get("properties") instanceof List<?> props) {
                for (Object o : props) {
                    if (o instanceof Snbt.Compound p && "textures".equals(p.get("name")) && p.get("value") instanceof String v) return v;
                }
            }
        }
        if (it.get("tag") instanceof Snbt.Compound tag && tag.get("SkullOwner") instanceof Snbt.Compound so
                && so.get("Properties") instanceof Snbt.Compound pr && pr.get("textures") instanceof List<?> tx) {
            for (Object o : tx) {
                if (o instanceof Snbt.Compound t && t.get("Value") instanceof String v) return v;
            }
        }
        return null;
    }

    private static Matrix4f transformation(Object t) {
        if (t instanceof List<?> l && l.size() == 16) {
            float[] a = new float[16];
            for (int k = 0; k < 16; k++) a[k] = l.get(k) instanceof Double d ? d.floatValue() : 0f;
            // el comando lo escribe por filas; JOML recibe columnas
            return new Matrix4f(a[0], a[4], a[8], a[12], a[1], a[5], a[9], a[13],
                    a[2], a[6], a[10], a[14], a[3], a[7], a[11], a[15]);
        }
        if (t instanceof Snbt.Compound c) {
            Vector3f tr = v3(c.get("translation"), 0f);
            Vector3f sc = v3(c.get("scale"), 1f);
            return new Matrix4f().translate(tr).rotate(rot(c.get("left_rotation"))).scale(sc).rotate(rot(c.get("right_rotation")));
        }
        return new Matrix4f();
    }

    private static Vector3f v3(Object o, float def) {
        if (o instanceof List<?> l && l.size() >= 3) {
            return new Vector3f(f(l.get(0), def), f(l.get(1), def), f(l.get(2), def));
        }
        return new Vector3f(def);
    }

    private static Quaternionf rot(Object o) {
        if (o instanceof List<?> l && l.size() >= 4) {
            return new Quaternionf(f(l.get(0), 0), f(l.get(1), 0), f(l.get(2), 0), f(l.get(3), 1)).normalize();
        }
        if (o instanceof Snbt.Compound c) {
            Vector3f axis = v3(c.get("axis"), 0f);
            float angle = f(c.get("angle"), 0f);
            if (axis.lengthSquared() < 1e-6) return new Quaternionf();
            return new Quaternionf().rotateAxis(angle, axis.normalize());
        }
        return new Quaternionf();
    }

    private static float f(Object o, float def) {
        return o instanceof Double d ? d.floatValue() : def;
    }
}
