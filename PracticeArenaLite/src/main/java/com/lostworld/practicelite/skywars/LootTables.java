package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.Text;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Botin de los cofres de SkyWars (loot.yml): tabla "island" para las islas y "middle" para el centro. */
public class LootTables {

    private record Entry(Material material, int min, int max, int weight, double chance,
                         List<String> enchants, String potion, String name) {

        ItemStack roll(ThreadLocalRandom rnd) {
            int amount = min >= max ? min : rnd.nextInt(min, max + 1);
            ItemStack it = new ItemStack(material, Math.max(1, Math.min(amount, material.getMaxStackSize())));
            ItemMeta meta = it.getItemMeta();
            if (meta == null) return it;
            for (String e : enchants) {
                String[] parts = e.split(":");
                Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(parts[0].trim().toLowerCase(Locale.ROOT)));
                if (ench == null) continue;
                int level = 1;
                try {
                    if (parts.length > 1) level = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ignored) {
                }
                meta.addEnchant(ench, Math.max(1, level), true);
            }
            if (potion != null && meta instanceof PotionMeta pm) {
                try {
                    pm.setBasePotionType(PotionType.valueOf(potion.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (name != null) meta.displayName(Text.noItalic(name));
            it.setItemMeta(meta);
            return it;
        }
    }

    private static class Table {
        int minRolls = 4;
        int maxRolls = 7;
        final List<Entry> guaranteed = new ArrayList<>();
        final List<Entry> items = new ArrayList<>();
        int totalWeight = 0;
    }

    private final PracticePlugin plugin;
    private final File file;
    private Table island = new Table();
    private Table middle = new Table();

    public LootTables(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "loot.yml");
    }

    public void load() {
        if (!file.exists()) plugin.saveResource("loot.yml", false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        island = readTable("island", y.getConfigurationSection("island"));
        middle = readTable("middle", y.getConfigurationSection("middle"));
        if (middle.items.isEmpty() && middle.guaranteed.isEmpty()) middle = island;
        if (island.items.isEmpty() && island.guaranteed.isEmpty()) {
            plugin.getLogger().warning("loot.yml: la tabla 'island' esta vacia; los cofres de SkyWars saldran vacios.");
        }
    }

    private Table readTable(String id, ConfigurationSection s) {
        Table t = new Table();
        if (s == null) return t;
        t.minRolls = Math.max(0, s.getInt("rolls.min", 4));
        t.maxRolls = Math.max(t.minRolls, s.getInt("rolls.max", 7));
        for (Map<?, ?> m : s.getMapList("guaranteed")) {
            Entry e = readEntry(id, m);
            if (e != null) t.guaranteed.add(e);
        }
        for (Map<?, ?> m : s.getMapList("items")) {
            Entry e = readEntry(id, m);
            if (e != null && e.weight() > 0) {
                t.items.add(e);
                t.totalWeight += e.weight();
            }
        }
        return t;
    }

    private Entry readEntry(String table, Map<?, ?> m) {
        Object matRaw = m.get("material");
        Material mat = matRaw == null ? null : Material.matchMaterial(String.valueOf(matRaw));
        if (mat == null || mat.isAir() || !mat.isItem()) {
            plugin.getLogger().warning("loot.yml (" + table + "): material invalido '" + matRaw + "', se ignora.");
            return null;
        }
        int amount = intOf(m.get("amount"), 1);
        int min = intOf(m.get("min"), amount);
        int max = Math.max(min, intOf(m.get("max"), amount));
        int weight = intOf(m.get("weight"), 10);
        double chance = doubleOf(m.get("chance"), 1.0);
        List<String> enchants = new ArrayList<>();
        Object ench = m.get("enchantments");
        if (ench instanceof List<?> list) for (Object o : list) enchants.add(String.valueOf(o));
        else if (ench != null) enchants.add(String.valueOf(ench));
        Object potion = m.get("potion");
        Object name = m.get("name");
        return new Entry(mat, Math.max(1, min), Math.max(1, max), weight, chance, enchants,
                potion == null ? null : String.valueOf(potion), name == null ? null : String.valueOf(name));
    }

    private static int intOf(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o == null ? def : Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static double doubleOf(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        try {
            return o == null ? def : Double.parseDouble(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    /** Vacia el inventario y lo llena con botin al azar, repartido en casillas al azar. */
    public void fill(Inventory inv, boolean middleChest) {
        Table t = middleChest ? middle : island;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        inv.clear();
        List<ItemStack> loot = new ArrayList<>();
        for (Entry e : t.guaranteed) {
            if (e.chance() >= 1.0 || rnd.nextDouble() < e.chance()) loot.add(e.roll(rnd));
        }
        if (t.totalWeight > 0) {
            int rolls = t.minRolls >= t.maxRolls ? t.minRolls : rnd.nextInt(t.minRolls, t.maxRolls + 1);
            for (int i = 0; i < rolls; i++) loot.add(pick(t, rnd).roll(rnd));
        }
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) slots.add(i);
        Collections.shuffle(slots);
        int idx = 0;
        for (ItemStack it : loot) {
            if (idx >= slots.size()) break;
            inv.setItem(slots.get(idx++), it);
        }
    }

    private static Entry pick(Table t, ThreadLocalRandom rnd) {
        int r = rnd.nextInt(t.totalWeight);
        for (Entry e : t.items) {
            r -= e.weight();
            if (r < 0) return e;
        }
        return t.items.get(t.items.size() - 1);
    }
}
