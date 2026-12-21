package com.lostworld.practicelite.trim;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.lite.Limits;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Trims de la version Lite: el servidor elige 3 patrones y 3 tintes (config.yml > trims). Si pone mas, solo
 * cuentan los 3 primeros validos. Cada pieza de armadura lleva el trim que el jugador forjo para ella (ver forge/).
 */
public class TrimManager {

    /** Los 18 patrones de vanilla (para validar la config). */
    public static final List<String> ALL_PATTERNS = List.of("sentry", "dune", "coast", "wild", "ward", "eye", "vex", "tide", "snout",
            "rib", "spire", "wayfinder", "shaper", "silence", "raiser", "host", "flow", "bolt");
    public static final List<String> ALL_MATERIALS = List.of("quartz", "iron", "netherite", "redstone", "copper", "gold", "emerald",
            "diamond", "lapis", "amethyst", "resin");
    private static final List<String> DEF_PATTERNS = List.of("sentry", "vex", "silence");
    private static final List<String> DEF_MATERIALS = List.of("iron", "gold", "diamond");

    /** Piezas de armadura para las vistas previas: casco, pechera, pantalones, botas. */
    public static final Material[] PREVIEW = {Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS};

    private final PracticePlugin plugin;
    private List<String> patterns = DEF_PATTERNS;
    private List<String> materials = DEF_MATERIALS;

    public TrimManager(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        patterns = pick(plugin.getConfig().getStringList("trims.patrones"), DEF_PATTERNS, Limits.MAX_TRIM_PATTERNS, true);
        materials = pick(plugin.getConfig().getStringList("trims.tintes"), DEF_MATERIALS, Limits.MAX_TRIM_MATERIALS, false);
    }

    /** Los primeros N validos de la lista (los que sobran se ignoran: limite fijo de la Lite). */
    private List<String> pick(List<String> in, List<String> def, int max, boolean pattern) {
        List<String> out = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (String raw : in) {
            String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            if (v.isEmpty() || out.contains(v)) continue;
            boolean exists = pattern ? Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(v)) != null
                    : Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(v)) != null;
            if (!exists) {
                plugin.getLogger().warning((pattern ? "Patron" : "Tinte") + " de trim desconocido en config.yml > trims: " + v);
                continue;
            }
            if (out.size() >= max) {
                skipped.add(v);
                continue;
            }
            out.add(v);
        }
        if (!skipped.isEmpty()) {
            plugin.getLogger().warning("La version Lite usa " + max + " " + (pattern ? "patrones" : "tintes") + " de trim. Ignorados: "
                    + String.join(", ", skipped) + " (todos los trims: version Pro).");
        }
        if (out.isEmpty()) {
            for (String d : def) {
                boolean exists = pattern ? Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(d)) != null
                        : Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(d)) != null;
                if (exists) out.add(d);
            }
        }
        return List.copyOf(out);
    }

    public boolean enabled() { return plugin.forge() != null && plugin.forge().enabled(); }

    public List<String> availablePatterns() { return patterns; }

    public List<String> availableMaterials() { return materials; }

    public boolean isPattern(String p) { return p != null && patterns.contains(p); }

    public boolean isMaterial(String m) { return m != null && materials.contains(m); }

    public Material patternIcon(String pattern) {
        Material m = Material.matchMaterial(pattern.toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
        return m != null ? m : Material.PAPER;
    }

    public Material materialIcon(String material) {
        String name = switch (material) {
            case "quartz" -> "QUARTZ";
            case "iron" -> "IRON_INGOT";
            case "netherite" -> "NETHERITE_INGOT";
            case "redstone" -> "REDSTONE";
            case "copper" -> "COPPER_INGOT";
            case "gold" -> "GOLD_INGOT";
            case "emerald" -> "EMERALD";
            case "diamond" -> "DIAMOND";
            case "lapis" -> "LAPIS_LAZULI";
            case "amethyst" -> "AMETHYST_SHARD";
            case "resin" -> "RESIN_BRICK";
            default -> "PAPER";
        };
        Material m = Material.matchMaterial(name);
        return m != null ? m : Material.PAPER;
    }

    /** Ranura 0 casco, 1 pechera, 2 pantalones, 3 botas (o -1). */
    public static int slotOf(Material m) {
        String n = m.name();
        if (n.endsWith("_HELMET") || n.equals("TURTLE_HELMET")) return 0;
        if (n.endsWith("_CHESTPLATE")) return 1;
        if (n.endsWith("_LEGGINGS")) return 2;
        if (n.endsWith("_BOOTS")) return 3;
        return -1;
    }

    /** Pone en la armadura que lleva el jugador el trim forjado de cada pieza (solo si ese patron y tinte siguen activos). */
    public void applyWorn(Player p) {
        if (!enabled()) return;
        ItemStack[] armor = p.getInventory().getArmorContents();
        boolean changed = false;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType().isAir()) continue;
            int slot = slotOf(piece.getType());
            if (slot < 0) continue;
            ArmorTrim t = plugin.forge().wornTrim(p.getUniqueId(), slot);
            if (t == null) continue;
            if (piece.getItemMeta() instanceof ArmorMeta meta) {
                meta.setTrim(t);
                piece.setItemMeta(meta);
                changed = true;
            }
        }
        if (changed) p.getInventory().setArmorContents(armor);
    }
}
