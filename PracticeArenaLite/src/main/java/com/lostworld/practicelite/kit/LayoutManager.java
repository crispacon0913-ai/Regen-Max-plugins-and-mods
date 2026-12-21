package com.lostworld.practicelite.kit;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.SafeFiles;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Distribucion personal de cada kit (slot original -> slot elegido). Se edita desde el menu
 * KitEditorMenu; aqui solo se guarda y se consulta.
 */
public class LayoutManager {

    private final PracticePlugin plugin;
    private final File file;
    private final Map<UUID, Map<String, Map<Integer, Integer>>> layouts = new HashMap<>();
    private boolean dirty = false;

    public LayoutManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "layouts.yml");
    }

    public void load() {
        layouts.clear();
        if (!file.exists()) return;
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection players = y.getConfigurationSection("players");
        if (players == null) return;
        for (String uuidKey : players.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection kitsSec = players.getConfigurationSection(uuidKey);
            if (kitsSec == null) continue;
            Map<String, Map<Integer, Integer>> perKit = new HashMap<>();
            for (String kitName : kitsSec.getKeys(false)) {
                ConfigurationSection m = kitsSec.getConfigurationSection(kitName);
                if (m == null) continue;
                Map<Integer, Integer> map = new HashMap<>();
                for (String from : m.getKeys(false)) {
                    try {
                        map.put(Integer.parseInt(from), m.getInt(from));
                    } catch (NumberFormatException ignored) {
                    }
                }
                perKit.put(kitName, map);
            }
            layouts.put(id, perKit);
        }
    }

    private YamlConfiguration toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Map<Integer, Integer>>> e : layouts.entrySet()) {
            for (Map.Entry<String, Map<Integer, Integer>> k : e.getValue().entrySet()) {
                for (Map.Entry<Integer, Integer> slot : k.getValue().entrySet()) {
                    y.set("players." + e.getKey() + "." + k.getKey() + "." + slot.getKey(), slot.getValue());
                }
            }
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

    public Map<Integer, Integer> get(UUID id, String kitName) {
        Map<String, Map<Integer, Integer>> perKit = layouts.get(id);
        return perKit == null ? null : perKit.get(kitName.toLowerCase(Locale.ROOT));
    }

    public void put(UUID id, String kitName, Map<Integer, Integer> map) {
        layouts.computeIfAbsent(id, k -> new HashMap<>()).put(kitName.toLowerCase(Locale.ROOT), map);
        dirty = true;
        saveAsync();
    }
}
