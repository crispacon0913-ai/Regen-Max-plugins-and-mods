package com.lostworld.practice.kit;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class KitManager {

    private static final String[] ARMOR_KEYS = {"boots", "leggings", "chestplate", "helmet"};

    private final PracticePlugin plugin;
    private final File file;
    private final Map<String, Kit> kits = new LinkedHashMap<>();

    public KitManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
    }

    // ---------------- carga / guardado ----------------

    public void load() {
        kits.clear();
        if (!file.exists()) plugin.saveResource("kits.yml", false);
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("kits");
        if (root == null) return;
        for (String name : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(name);
            if (s == null) continue;
            try {
                kits.put(name.toLowerCase(Locale.ROOT), read(name, s));
            } catch (Exception ex) {
                plugin.getLogger().warning("Kit '" + name + "' invalido: " + ex.getMessage());
            }
        }
    }

    private Kit read(String name, ConfigurationSection s) {
        Kit k = new Kit(name);
        k.setDisplay(s.getString("display", name));
        Material icon = Material.matchMaterial(s.getString("icon", "IRON_SWORD"));
        k.setIcon(icon != null ? icon : Material.IRON_SWORD);
        try {
            k.setGamemode(GameMode.valueOf(s.getString("gamemode", "SURVIVAL").toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            k.setGamemode(GameMode.SURVIVAL);
        }
        k.setNaturalRegen(s.getBoolean("natural-regen", true));
        k.setHunger(s.getBoolean("hunger", true));
        k.setPlaceable(s.contains("placeable") ? s.getBoolean("placeable") : null);
        k.setBreakable(BlockRule.fromObject(s.get("breakable-blocks")));
        k.setExplodable(BlockRule.fromObject(s.get("explodable-blocks")));
        k.setArenaGroup(s.getString("arena-group"));
        k.setProtectBorder(s.getBoolean("protect-border", true));
        if (s.contains("unbreakable-blocks")) k.setUnbreakable(materials(s.getStringList("unbreakable-blocks")));
        k.setEnderPearls(s.getBoolean("ender-pearls", true));
        k.setFallDamage(s.getBoolean("fall-damage", true));
        k.setItemDrop(s.getBoolean("item-drop", true));
        k.setStun(s.contains("stun") ? s.getBoolean("stun") : null);
        k.setDeathDrops(DeathDrops.parse(s.getString("death-drops", "NEVER")));

        ConfigurationSection items = s.getConfigurationSection("items");
        if (items != null) {
            ItemStack[] contents = new ItemStack[36];
            ConfigurationSection c = items.getConfigurationSection("contents");
            if (c != null) {
                for (String key : c.getKeys(false)) {
                    try {
                        int slot = Integer.parseInt(key);
                        if (slot >= 0 && slot < 36) contents[slot] = decode(c.getString(key));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            ItemStack[] armor = new ItemStack[4];
            ConfigurationSection a = items.getConfigurationSection("armor");
            if (a != null) {
                for (int i = 0; i < 4; i++) armor[i] = decode(a.getString(ARMOR_KEYS[i]));
            }
            k.setItems(contents, armor, decode(items.getString("offhand")));
        }
        return k;
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection root = y.createSection("kits");
        for (Kit k : kits.values()) {
            ConfigurationSection s = root.createSection(k.name());
            s.set("display", k.display());
            s.set("icon", k.icon().name());
            s.set("gamemode", k.gamemode().name());
            s.set("natural-regen", k.naturalRegen());
            s.set("hunger", k.hunger());
            if (k.placeableSetting() != null) s.set("placeable", k.placeableSetting());
            s.set("breakable-blocks", k.breakable().toYaml());
            s.set("explodable-blocks", k.explodable().toYaml());
            if (k.arenaGroup() != null) s.set("arena-group", k.arenaGroup());
            s.set("protect-border", k.protectBorder());
            List<String> unb = new ArrayList<>();
            for (Material m : k.unbreakable()) unb.add(m.name());
            s.set("unbreakable-blocks", unb);
            s.set("ender-pearls", k.enderPearls());
            s.set("fall-damage", k.fallDamage());
            s.set("item-drop", k.itemDrop());
            if (k.stunSetting() != null) s.set("stun", k.stunSetting());
            s.set("death-drops", k.deathDrops().name());

            ConfigurationSection items = s.createSection("items");
            ConfigurationSection c = items.createSection("contents");
            for (int i = 0; i < 36; i++) {
                String enc = encode(k.contents()[i]);
                if (enc != null) c.set(String.valueOf(i), enc);
            }
            ConfigurationSection a = items.createSection("armor");
            for (int i = 0; i < 4; i++) {
                String enc = encode(k.armor()[i]);
                if (enc != null) a.set(ARMOR_KEYS[i], enc);
            }
            String off = encode(k.offhand());
            if (off != null) items.set("offhand", off);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar kits.yml: " + e.getMessage());
        }
    }

    /** Lista de nombres de material -> materiales validos (los invalidos se ignoran). */
    public static List<Material> materials(Collection<String> names) {
        List<Material> out = new ArrayList<>();
        for (String n : names) {
            Material m = Material.matchMaterial(n.trim());
            if (m != null) out.add(m);
        }
        return out;
    }

    // ---------------- items <-> texto (se conservan nombre, lore, encantos, cabezas, etc.) ----------------

    private static String encode(ItemStack it) {
        if (it == null || it.getType().isAir()) return null;
        return Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private static ItemStack decode(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(s));
        } catch (Exception ex) {
            return null;
        }
    }

    // ---------------- API ----------------

    public Kit get(String name) {
        return name == null ? null : kits.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<Kit> all() { return kits.values(); }

    /** Crea el kit si no existe y guarda los items del jugador (no toca los atributos de un kit existente). */
    public Kit saveItems(String name, Player p) {
        Kit k = get(name);
        if (k == null) {
            k = new Kit(name);
            kits.put(name.toLowerCase(Locale.ROOT), k);
        }
        k.setItems(p.getInventory().getStorageContents(), p.getInventory().getArmorContents(),
                p.getInventory().getItemInOffHand());
        save();
        return k;
    }

    public boolean delete(String name) {
        boolean removed = kits.remove(name.toLowerCase(Locale.ROOT)) != null;
        if (removed) save();
        return removed;
    }

    public void applyKit(Player p, Kit kit) {
        kit.apply(p, plugin.layouts().get(p.getUniqueId(), kit.name()));
        plugin.trims().applyWorn(p);
    }
}
