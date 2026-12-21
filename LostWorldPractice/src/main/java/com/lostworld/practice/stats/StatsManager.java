package com.lostworld.practice.stats;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.util.SafeFiles;
import com.lostworld.practice.kit.Kit;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class StatsManager {

    public static class PlayerStats {
        public String name = "?";
        public int wins;
        public int losses;
        public final Map<String, Integer> elo = new HashMap<>();
    }

    private final PracticePlugin plugin;
    private final File file;
    private final Map<UUID, PlayerStats> data = new HashMap<>();
    private boolean dirty = false;

    public StatsManager(PracticePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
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
            PlayerStats ps = new PlayerStats();
            ps.name = s.getString("name", "?");
            ps.wins = s.getInt("wins");
            ps.losses = s.getInt("losses");
            ConfigurationSection e = s.getConfigurationSection("elo");
            if (e != null) {
                for (String kit : e.getKeys(false)) ps.elo.put(kit, e.getInt(kit));
            }
            data.put(id, ps);
        }
    }

    private YamlConfiguration toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerStats> e : data.entrySet()) {
            String base = "players." + e.getKey();
            PlayerStats ps = e.getValue();
            y.set(base + ".name", ps.name);
            y.set(base + ".wins", ps.wins);
            y.set(base + ".losses", ps.losses);
            for (Map.Entry<String, Integer> k : ps.elo.entrySet()) {
                y.set(base + ".elo." + k.getKey(), k.getValue());
            }
        }
        return y;
    }

    /** Serializa en el hilo principal y escribe el archivo en otro hilo. */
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

    public PlayerStats get(UUID id, String name) {
        PlayerStats ps = data.computeIfAbsent(id, k -> new PlayerStats());
        if (name != null && !name.equals(ps.name)) {
            ps.name = name;
            dirty = true;
        }
        return ps;
    }

    /** Todos los jugadores con estadisticas (solo lectura, para los tops). */
    public Map<UUID, PlayerStats> all() { return java.util.Collections.unmodifiableMap(data); }

    /** Estadisticas de un jugador SIN crearlas si no existen. */
    public PlayerStats peek(UUID id) { return data.get(id); }

    public UUID findIdByName(String name) {
        for (Map.Entry<UUID, PlayerStats> e : data.entrySet()) {
            if (e.getValue().name.equalsIgnoreCase(name)) return e.getKey();
        }
        return null;
    }

    /**
     * ELO global = promedio del ELO en TODOS los modos (kits con items). Un modo sin jugar cuenta como el ELO
     * inicial, asi que el top 1 es quien domina todas las modalidades. Se pueden excluir kits en elo.global-exclude-kits.
     */
    public int globalElo(UUID id) {
        List<String> exclude = new ArrayList<>();
        for (String k : plugin.getConfig().getStringList("elo.global-exclude-kits")) exclude.add(k.toLowerCase(Locale.ROOT));
        int sum = 0;
        int n = 0;
        for (Kit k : plugin.kits().all()) {
            if (!k.hasItems() || exclude.contains(k.name().toLowerCase(Locale.ROOT))
                    || (plugin.events() != null && plugin.events().isEventKit(k.name()))) continue;
            sum += elo(id, k.name());
            n++;
        }
        return n == 0 ? startingElo() : Math.round((float) sum / n);
    }

    public List<Map.Entry<UUID, PlayerStats>> topGlobal(int limit) {
        List<Map.Entry<UUID, PlayerStats>> list = new ArrayList<>();
        for (Map.Entry<UUID, PlayerStats> e : data.entrySet()) {
            if (!e.getValue().elo.isEmpty()) list.add(e);
        }
        list.sort((a, b) -> Integer.compare(globalElo(b.getKey()), globalElo(a.getKey())));
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    // ---- ajuste manual de ELO (admins) ----

    public void setElo(UUID id, String name, String kit, int value) {
        get(id, name).elo.put(kit.toLowerCase(Locale.ROOT), Math.max(0, value));
        dirty = true;
    }

    public void resetElo(UUID id, String name, String kit) {
        get(id, name).elo.remove(kit.toLowerCase(Locale.ROOT));
        dirty = true;
    }

    public PlayerStats findByName(String name) {
        for (PlayerStats ps : data.values()) {
            if (ps.name.equalsIgnoreCase(name)) return ps;
        }
        return null;
    }

    public int startingElo() {
        return plugin.getConfig().getInt("queue.starting-elo", 1000);
    }

    /** Mejor ELO entre todos los kits (o el inicial si nunca jugo ranked). */
    public int bestElo(UUID id) {
        PlayerStats ps = data.get(id);
        if (ps == null || ps.elo.isEmpty()) return startingElo();
        int best = Integer.MIN_VALUE;
        for (int v : ps.elo.values()) best = Math.max(best, v);
        return best;
    }

    public int elo(UUID id, String kit) {
        PlayerStats ps = data.get(id);
        if (ps == null) return startingElo();
        return ps.elo.getOrDefault(kit.toLowerCase(Locale.ROOT), startingElo());
    }

    /** Registra un resultado 1v1. Si es ranked actualiza el ELO. Devuelve los puntos de ELO ganados/perdidos. */
    public int recordResult(UUID winner, String winnerName, UUID loser, String loserName, String kit, boolean ranked) {
        PlayerStats w = get(winner, winnerName);
        PlayerStats l = get(loser, loserName);
        w.wins++;
        l.losses++;
        int delta = 0;
        if (ranked) {
            String key = kit.toLowerCase(Locale.ROOT);
            int we = elo(winner, kit);
            int le = elo(loser, kit);
            double expected = 1.0 / (1.0 + Math.pow(10.0, (le - we) / 400.0));
            int k = plugin.getConfig().getInt("elo.k-factor", 32);
            delta = Math.max(1, (int) Math.round(k * (1.0 - expected)));
            w.elo.put(key, we + delta);
            l.elo.put(key, Math.max(0, le - delta));
        }
        dirty = true;
        return delta;
    }

    public void addWin(UUID id, String name) {
        get(id, name).wins++;
        dirty = true;
    }

    public List<Map.Entry<UUID, PlayerStats>> top(String kit, int limit) {
        String key = kit.toLowerCase(Locale.ROOT);
        List<Map.Entry<UUID, PlayerStats>> list = new ArrayList<>();
        for (Map.Entry<UUID, PlayerStats> e : data.entrySet()) {
            if (e.getValue().elo.containsKey(key)) list.add(e);
        }
        list.sort((a, b) -> Integer.compare(b.getValue().elo.get(key), a.getValue().elo.get(key)));
        return list.size() > limit ? list.subList(0, limit) : list;
    }
}
