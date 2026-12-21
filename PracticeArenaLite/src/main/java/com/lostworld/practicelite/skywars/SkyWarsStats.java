package com.lostworld.practicelite.skywars;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.SafeFiles;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Estadisticas propias de SkyWars (skywars-stats.yml). No tocan el ELO ni las victorias de PvP. */
public class SkyWarsStats {

    public static class Row {
        public String name = "?";
        public int wins;
        public int kills;
        public int deaths;
        public int games;
    }

    private final PracticePlugin plugin;
    private final File file;
    private final Map<UUID, Row> data = new HashMap<>();
    private boolean dirty = false;

    public SkyWarsStats(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "skywars-stats.yml");
    }

    public void load() {
        data.clear();
        if (!file.exists()) return;
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("players");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            Row r = new Row();
            r.name = s.getString("name", "?");
            r.wins = s.getInt("wins");
            r.kills = s.getInt("kills");
            r.deaths = s.getInt("deaths");
            r.games = s.getInt("games");
            data.put(id, r);
        }
    }

    private YamlConfiguration toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Row> e : data.entrySet()) {
            String base = "players." + e.getKey();
            Row r = e.getValue();
            y.set(base + ".name", r.name);
            y.set(base + ".wins", r.wins);
            y.set(base + ".kills", r.kills);
            y.set(base + ".deaths", r.deaths);
            y.set(base + ".games", r.games);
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

    private Row row(UUID id, String name) {
        Row r = data.computeIfAbsent(id, k -> new Row());
        if (name != null && !name.equals("?")) r.name = name;
        dirty = true;
        return r;
    }

    public Row peek(UUID id) { return data.get(id); }

    /** Todos los jugadores con estadisticas de SkyWars (solo lectura, para los tops). */
    public Map<UUID, Row> all() { return java.util.Collections.unmodifiableMap(data); }

    public Row findByName(String name) {
        for (Row r : data.values()) if (r.name.equalsIgnoreCase(name)) return r;
        return null;
    }

    public void addWin(UUID id, String name) { row(id, name).wins++; }

    public void addKill(UUID id, String name) { row(id, name).kills++; }

    public void addDeath(UUID id, String name) { row(id, name).deaths++; }

    public void addGame(UUID id, String name) { row(id, name).games++; }

    /** Top por victorias (desempate por kills). */
    public List<Row> topWins(int limit) {
        List<Row> list = new ArrayList<>(data.values());
        list.sort((a, b) -> a.wins != b.wins ? Integer.compare(b.wins, a.wins) : Integer.compare(b.kills, a.kills));
        return list.size() > limit ? list.subList(0, limit) : list;
    }
}
