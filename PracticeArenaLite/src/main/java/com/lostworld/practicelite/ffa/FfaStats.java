package com.lostworld.practicelite.ffa;

import com.lostworld.practicelite.PracticePlugin;
import com.lostworld.practicelite.util.SafeFiles;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kills, muertes y mejor racha de FFA de cada jugador (ffa-stats.yml). Las rachas actuales viven en memoria. */
public class FfaStats {

    public static final class Row {
        public int kills, deaths, bestStreak;
        public int streak; // racha actual (no se guarda)
    }

    private final PracticePlugin plugin;
    private final File file;
    private final Map<UUID, Row> rows = new ConcurrentHashMap<>();
    private volatile boolean dirty = false;

    public FfaStats(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "ffa-stats.yml");
    }

    public void load() {
        rows.clear();
        YamlConfiguration y = SafeFiles.load(plugin, file);
        ConfigurationSection root = y.getConfigurationSection("players");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                Row r = new Row();
                r.kills = s.getInt("kills");
                r.deaths = s.getInt("deaths");
                r.bestStreak = s.getInt("best-streak");
                rows.put(UUID.fromString(key), r);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public Row get(UUID id) { return rows.computeIfAbsent(id, k -> new Row()); }

    public Row peek(UUID id) { return rows.get(id); }

    public Map<UUID, Row> all() { return rows; }

    public void kill(UUID id) {
        Row r = get(id);
        r.kills++;
        r.streak++;
        if (r.streak > r.bestStreak) r.bestStreak = r.streak;
        dirty = true;
    }

    public void death(UUID id) {
        Row r = get(id);
        r.deaths++;
        r.streak = 0;
        dirty = true;
    }

    private String dump() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Row> e : rows.entrySet()) {
            Row r = e.getValue();
            if (r.kills == 0 && r.deaths == 0) continue;
            String base = "players." + e.getKey();
            y.set(base + ".kills", r.kills);
            y.set(base + ".deaths", r.deaths);
            y.set(base + ".best-streak", r.bestStreak);
        }
        return y.saveToString();
    }

    public void saveAsync() {
        if (!dirty) return;
        dirty = false;
        SafeFiles.writeAsync(plugin, file, dump());
    }

    public void saveNow() {
        SafeFiles.write(plugin, file, dump());
    }
}
