package com.lostworld.practice.trim;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Trims de armadura personalizables, restringidos por permiso (rango). */
public class TrimManager {

    public static final List<String> PATTERNS = List.of("sentry", "dune", "coast", "wild", "ward", "eye", "vex",
            "tide", "snout", "rib", "spire", "wayfinder", "shaper", "silence", "raiser", "host", "flow", "bolt");

    public static final List<String> MATERIALS = List.of("quartz", "iron", "netherite", "redstone", "copper",
            "gold", "emerald", "diamond", "lapis", "amethyst", "resin");

    private final PracticePlugin plugin;
    private final File file;
    private final Map<UUID, String[]> selection = new HashMap<>(); // [patron, material]
    private boolean dirty = false;

    public TrimManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "trims.yml");
    }

    public void load() {
        selection.clear();
        if (!file.exists()) return;
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("players");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                String pattern = root.getString(key + ".pattern");
                String material = root.getString(key + ".material");
                if (pattern != null && material != null) selection.put(id, new String[]{pattern, material});
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private YamlConfiguration toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, String[]> e : selection.entrySet()) {
            y.set("players." + e.getKey() + ".pattern", e.getValue()[0]);
            y.set("players." + e.getKey() + ".material", e.getValue()[1]);
        }
        return y;
    }

    public void saveAsync() {
        if (!dirty) return;
        dirty = false;
        String content = toYaml().saveToString();
        SafeFiles.writeAsync(plugin, file, content);
    }

    public void saveNow() {
        SafeFiles.write(plugin, file, toYaml().saveToString());
        dirty = false;
    }

    // ---------------- permisos ----------------

    public boolean enabled() { return plugin.getConfig().getBoolean("trims.enabled", true); }

    private String basePermission() { return plugin.getConfig().getString("trims.permission", "practice.trims"); }

    /** v1.11: con las misiones activas (retos.yml) todos tienen los comunes; el resto se gana o viene con el rango. */
    private boolean missions() { return plugin.progress() != null && plugin.progress().enabled(); }

    public boolean canUseAny(Player p) { return missions() || p.hasPermission(basePermission()); }

    public boolean canUsePattern(Player p, String pattern) {
        String perm = plugin.getConfig().getString("trims.pattern-permissions." + pattern);
        boolean hasPerm = perm != null && !perm.isBlank() && p.hasPermission(perm);
        if (missions()) return hasPerm || plugin.progress().patternAllowed(p, pattern);
        return p.hasPermission(perm != null && !perm.isBlank() ? perm : basePermission());
    }

    public boolean canUseMaterial(Player p, String material) {
        String perm = plugin.getConfig().getString("trims.material-permissions." + material);
        if (missions() && (perm == null || perm.isBlank())) return plugin.progress().ownsDye(p, material);
        return p.hasPermission(perm != null && !perm.isBlank() ? perm : basePermission());
    }

    // ---------------- seleccion ----------------

    public String pattern(UUID id) {
        String[] s = selection.get(id);
        return s == null ? null : s[0];
    }

    public String material(UUID id) {
        String[] s = selection.get(id);
        return s == null ? null : s[1];
    }

    public void set(UUID id, String pattern, String material) {
        selection.put(id, new String[]{pattern, material});
        dirty = true;
        saveAsync();
    }

    public void clear(UUID id) {
        if (selection.remove(id) != null) {
            dirty = true;
            saveAsync();
        }
    }

    public List<String> availablePatterns() {
        List<String> out = new ArrayList<>();
        for (String n : PATTERNS) {
            if (Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(n)) != null) out.add(n);
        }
        return out;
    }

    public List<String> availableMaterials() {
        List<String> out = new ArrayList<>();
        for (String n : MATERIALS) {
            if (Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(n)) != null) out.add(n);
        }
        return out;
    }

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

    // ---------------- aplicar ----------------

    /** Netherite de casco a botas, para los munecos y vistas previas. */
    public static final Material[] PREVIEW = {Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS};

    /** 0 casco, 1 pechera, 2 pantalones, 3 botas; -1 si no es armadura. */
    public static int slotOf(Material m) {
        return switch (m.getEquipmentSlot()) {
            case HEAD -> m.name().endsWith("_HELMET") || m == Material.TURTLE_HELMET ? 0 : -1;
            case CHEST -> m == Material.ELYTRA ? -1 : 1;
            case LEGS -> 2;
            case FEET -> 3;
            default -> -1;
        };
    }

    private boolean forgeMode() { return plugin.forge() != null && plugin.forge().enabled(); }

    /** Trim de una ranura (0 casco..3 botas) del jugador, o null. Con la forja activa sale de sus piezas forjadas. */
    public ArmorTrim trimFor(Player p, int slot) {
        if (forgeMode()) return plugin.forge().wornTrim(p.getUniqueId(), slot);
        String pat = pattern(p.getUniqueId());
        String mat = material(p.getUniqueId());
        if (pat == null || mat == null || !canUsePattern(p, pat) || !canUseMaterial(p, mat)) return null;
        TrimPattern tp = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(pat));
        TrimMaterial tm = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(mat));
        return tp == null || tm == null ? null : new ArmorTrim(tm, tp);
    }

    /** Armadura de netherite con los trims del jugador (casco..botas) para mostrar. */
    public ItemStack[] previewArmor(Player p) {
        ItemStack[] out = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            ItemStack it = new ItemStack(PREVIEW[i]);
            ArmorTrim t = trimFor(p, i);
            if (t != null && it.getItemMeta() instanceof ArmorMeta am) {
                am.setTrim(t);
                it.setItemMeta(am);
            }
            out[i] = it;
        }
        return out;
    }

    /** Pone el trim elegido a la armadura que lleva puesta el jugador (solo si su rango aun lo permite). */
    public void applyWorn(Player p) {
        if (!enabled()) return;
        if (forgeMode()) {
            ItemStack[] armor = p.getInventory().getArmorContents();
            for (ItemStack piece : armor) {
                if (piece == null || piece.getType().isAir()) continue;
                int slot = slotOf(piece.getType());
                if (slot < 0) continue;
                ArmorTrim t = plugin.forge().wornTrim(p.getUniqueId(), slot);
                if (t != null && piece.getItemMeta() instanceof ArmorMeta meta) {
                    meta.setTrim(t);
                    piece.setItemMeta(meta);
                }
            }
            p.getInventory().setArmorContents(armor);
            return;
        }
        String pat = pattern(p.getUniqueId());
        String mat = material(p.getUniqueId());
        if (pat == null || mat == null) return;
        if (!canUsePattern(p, pat) || !canUseMaterial(p, mat)) return;

        TrimPattern tp = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(pat));
        TrimMaterial tm = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(mat));
        if (tp == null || tm == null) return;

        ItemStack[] armor = p.getInventory().getArmorContents();
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType().isAir()) continue;
            if (piece.getItemMeta() instanceof ArmorMeta meta) {
                meta.setTrim(new ArmorTrim(tm, tp));
                piece.setItemMeta(meta);
            }
        }
        p.getInventory().setArmorContents(armor);
    }
}
