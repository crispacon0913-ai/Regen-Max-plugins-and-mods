package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.SafeFiles;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cofres "a mano": el contenido exacto que el admin dejo en cada cofre de un mapa
 * (/practice skywars savechests MAPA). Se guarda en skywars-chests/MAPA.yml y en cada partida
 * (y en cada refill) esos cofres vuelven a tener exactamente esos items. Los cofres sin guardar usan loot.yml.
 */
public class SavedChests {

    private final PracticePlugin plugin;
    private final File dir;
    /** mapa -> "x,y,z" -> contenido */
    private final Map<String, Map<String, ItemStack[]>> cache = new HashMap<>();

    public SavedChests(PracticePlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "skywars-chests");
    }

    public void reload() { cache.clear(); }

    private static String key(Location l) { return l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ(); }

    private File file(String map) { return new File(dir, map.toLowerCase(Locale.ROOT) + ".yml"); }

    private Map<String, ItemStack[]> of(String map) {
        return cache.computeIfAbsent(map.toLowerCase(Locale.ROOT), m -> {
            Map<String, ItemStack[]> out = new HashMap<>();
            File f = file(m);
            if (!f.exists()) return out;
            YamlConfiguration y = SafeFiles.load(plugin, f);
            ConfigurationSection root = y.getConfigurationSection("chests");
            if (root == null) return out;
            for (String k : root.getKeys(false)) {
                ConfigurationSection c = root.getConfigurationSection(k);
                if (c == null) continue;
                int size = Math.max(1, Math.min(54, c.getInt("size", 27)));
                ItemStack[] items = new ItemStack[size];
                ConfigurationSection slots = c.getConfigurationSection("slots");
                if (slots != null) {
                    for (String s : slots.getKeys(false)) {
                        try {
                            int i = Integer.parseInt(s);
                            if (i >= 0 && i < size) items[i] = slots.getItemStack(s);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                out.put(k.replace('_', ','), items);
            }
            return out;
        });
    }

    public int count(String map) { return of(map).size(); }

    /** Contenido guardado de ese cofre (null = no tiene, usa loot.yml). */
    public ItemStack[] get(String map, Location chest) {
        return of(map).get(key(chest));
    }

    /** Pone en el inventario el contenido guardado. false si ese cofre no tiene contenido guardado. */
    public boolean apply(String map, Location chest, Inventory inv) {
        ItemStack[] items = get(map, chest);
        if (items == null) return false;
        inv.clear();
        for (int i = 0; i < items.length && i < inv.getSize(); i++) {
            if (items[i] != null) inv.setItem(i, items[i].clone());
        }
        return true;
    }

    /** Guarda el contenido actual de esos cofres (los vacios no se guardan: seguiran usando loot.yml). */
    public int save(String map, Map<Location, Inventory> chests) {
        Map<String, ItemStack[]> data = new HashMap<>();
        for (Map.Entry<Location, Inventory> e : chests.entrySet()) {
            Inventory inv = e.getValue();
            if (inv.isEmpty()) continue;
            ItemStack[] items = new ItemStack[inv.getSize()];
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                items[i] = it == null || it.getType().isAir() ? null : it.clone();
            }
            data.put(key(e.getKey()), items);
        }
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of("Contenido guardado de los cofres del mapa " + map
                + " (/practice skywars savechests). No lo edites a mano."));
        for (Map.Entry<String, ItemStack[]> e : data.entrySet()) {
            String base = "chests." + e.getKey().replace(',', '_');
            y.set(base + ".size", e.getValue().length);
            for (int i = 0; i < e.getValue().length; i++) {
                if (e.getValue()[i] != null) y.set(base + ".slots." + i, e.getValue()[i]);
            }
        }
        if (data.isEmpty()) {
            File f = file(map);
            if (f.exists() && !f.delete()) plugin.getLogger().warning("No se pudo borrar " + f.getName());
        } else {
            SafeFiles.write(plugin, file(map), y.saveToString());
        }
        cache.put(map.toLowerCase(Locale.ROOT), data);
        return data.size();
    }

    /** Borra lo guardado de ese mapa: todos sus cofres vuelven a usar loot.yml. */
    public boolean clear(String map) {
        cache.put(map.toLowerCase(Locale.ROOT), new HashMap<>());
        File f = file(map);
        return f.exists() && f.delete();
    }
}
