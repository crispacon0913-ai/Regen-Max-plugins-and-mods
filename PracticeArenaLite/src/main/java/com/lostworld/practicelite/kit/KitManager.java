package com.lostworld.practicelite.kit;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.SafeFiles;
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
    /** Modos con items guardados por el admin (los demas usan los items de fabrica). */
    private final java.util.Set<String> customItems = new java.util.HashSet<>();

    public KitManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
    }

    // ---------------- carga / guardado ----------------

    /**
     * Version Lite: hasta 7 modalidades, las que elija el servidor. Las que se llaman como una plantilla de DefaultKits
     * (sword, axe, uhc, netheriteop, potpvp, mace, crystal) traen reglas e items de fabrica; las demas necesitan
     * /practice kit save. Si kits.yml no tiene modos, se crean las 7 plantillas.
     */
    public void load() {
        kits.clear();
        customItems.clear();
        if (!file.exists()) plugin.saveResource("kits.yml", false);
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("kits");
        List<String> names = new ArrayList<>();
        if (root != null) names.addAll(root.getKeys(false));
        if (names.isEmpty()) names.addAll(DefaultKits.IDS);
        for (String name : names) {
            String id = name.toLowerCase(Locale.ROOT);
            if (kits.containsKey(id)) continue;
            if (kits.size() >= com.lostworld.practicelite.lite.Limits.MAX_MODES) {
                plugin.getLogger().warning("Modo '" + name + "' ignorado: la version Lite tiene " + com.lostworld.practicelite.lite.Limits.MAX_MODES
                        + " modalidades como maximo (la Pro no tiene limite). Borra otro con /practice kit delete.");
                continue;
            }
            ConfigurationSection s = root == null ? null : root.getConfigurationSection(name);
            Kit def = base(id);
            Kit k = def;
            if (s != null) {
                try {
                    Kit read = read(id, s, def);
                    if (read.hasItems()) customItems.add(id);
                    else if (DefaultKits.IDS.contains(id)) DefaultKits.applyItems(read);
                    k = read;
                } catch (Exception ex) {
                    plugin.getLogger().warning("Kit '" + id + "' invalido, se usan sus valores de fabrica: " + ex.getMessage());
                    k = base(id);
                }
            }
            kits.put(id, k);
        }
    }

    /** Plantilla de fabrica si el nombre es uno de DefaultKits; si no, un modo vacio. */
    private static Kit base(String id) {
        if (DefaultKits.IDS.contains(id)) return DefaultKits.create(id);
        Kit k = new Kit(id);
        k.setDisplay("<white>" + id);
        return k;
    }

    /** Crea un modo (copia de una plantilla si se da). null si ya hay 7. */
    public Kit create(String name, String template) {
        String id = name.toLowerCase(Locale.ROOT);
        if (kits.containsKey(id) || kits.size() >= com.lostworld.practicelite.lite.Limits.MAX_MODES) return null;
        Kit k;
        if (template != null && DefaultKits.IDS.contains(template)) {
            Kit t = DefaultKits.create(template);
            k = new Kit(id);
            k.setDisplay(id.equals(template) ? t.display() : "<white>" + id);
            k.setIcon(t.icon());
            k.setNaturalRegen(t.naturalRegen());
            k.setHunger(t.hunger());
            k.setPlaceable(t.placeableSetting());
            k.setBreakable(t.breakable());
            k.setExplodable(t.explodable());
            k.setProtectBorder(t.protectBorder());
            k.setArenaGroup(t.arenaGroup());
            k.setItems(t.contents(), t.armor(), t.offhand());
            customItems.add(id);
        } else {
            k = base(id);
            if (k.hasItems()) customItems.remove(id);
        }
        kits.put(id, k);
        save();
        return k;
    }

    public boolean delete(String name) {
        String id = name.toLowerCase(Locale.ROOT);
        if (kits.remove(id) == null) return false;
        customItems.remove(id);
        save();
        return true;
    }

    public boolean customItems(String name) { return name != null && customItems.contains(name.toLowerCase(Locale.ROOT)); }

    /** Vuelve a los items de fabrica (solo los modos que se llaman como una plantilla). */
    public boolean resetItems(String name) {
        Kit k = get(name);
        if (k == null || !DefaultKits.IDS.contains(k.name().toLowerCase(Locale.ROOT))) return false;
        DefaultKits.applyItems(k);
        customItems.remove(k.name().toLowerCase(Locale.ROOT));
        save();
        return true;
    }

    /** Lee las reglas de kits.yml; lo que falte queda como en def (los valores de fabrica). */
    private Kit read(String name, ConfigurationSection s, Kit def) {
        Kit k = new Kit(name);
        k.setDisplay(s.getString("display", def.display()));
        Material icon = Material.matchMaterial(s.getString("icon", def.icon().name()));
        k.setIcon(icon != null ? icon : def.icon());
        try {
            k.setGamemode(GameMode.valueOf(s.getString("gamemode", def.gamemode().name()).toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            k.setGamemode(GameMode.SURVIVAL);
        }
        k.setNaturalRegen(s.getBoolean("natural-regen", def.naturalRegen()));
        k.setHunger(s.getBoolean("hunger", def.hunger()));
        k.setPlaceable(s.contains("placeable") ? s.getBoolean("placeable") : def.placeableSetting());
        k.setBreakable(s.contains("breakable-blocks") ? BlockRule.fromObject(s.get("breakable-blocks")) : def.breakable());
        k.setExplodable(s.contains("explodable-blocks") ? BlockRule.fromObject(s.get("explodable-blocks")) : def.explodable());
        k.setArenaGroup(s.getString("arena-group", def.arenaGroup()));
        k.setProtectBorder(s.getBoolean("protect-border", def.protectBorder()));
        if (s.contains("unbreakable-blocks")) k.setUnbreakable(materials(s.getStringList("unbreakable-blocks")));
        k.setEnderPearls(s.getBoolean("ender-pearls", true));
        k.setFallDamage(s.getBoolean("fall-damage", true));
        k.setItemDrop(s.getBoolean("item-drop", true));
        DeathDrops dd = DeathDrops.parse(s.getString("death-drops", "NEVER"));
        k.setDeathDrops(dd == null ? DeathDrops.NEVER : dd);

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
            s.set("death-drops", k.deathDrops().name());

            if (!customItems.contains(k.name().toLowerCase(Locale.ROOT))) continue; // items de fabrica: no se guardan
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

    /** Guarda los items del jugador en un modo existente (null si no existe). */
    public Kit saveItems(String name, Player p) {
        Kit k = get(name);
        if (k == null) return null;
        k.setItems(p.getInventory().getStorageContents(), p.getInventory().getArmorContents(),
                p.getInventory().getItemInOffHand());
        customItems.add(k.name().toLowerCase(Locale.ROOT));
        save();
        return k;
    }

    public void applyKit(Player p, Kit kit) {
        kit.apply(p, plugin.layouts().get(p.getUniqueId(), kit.name()));
        plugin.trims().applyWorn(p);
    }
}
