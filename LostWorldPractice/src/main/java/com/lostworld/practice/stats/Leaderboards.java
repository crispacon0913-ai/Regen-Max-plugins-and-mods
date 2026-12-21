package com.lostworld.practice.stats;

import com.lostworld.practice.PracticePlugin;
import com.lostworld.practice.kit.Kit;
import com.lostworld.practice.skywars.SkyWarsStats;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Tops ya calculados para hologramas (DecentHolograms), LeaderHeads, etc. Se recalculan cada
 * leaderboards.refresh-seconds: asi un holograma que pide el placeholder 20 veces por segundo no ordena nada.
 *
 * Tablas: global (ELO global), elo_KIT (ELO de un kit), wins / losses (duelos 1v1),
 * sw_wins, sw_kills, sw_deaths, sw_games (SkyWars).
 */
public class Leaderboards {

    public record Entry(UUID id, String name, int value) {}

    private final PracticePlugin plugin;
    private volatile Map<String, List<Entry>> boards = Map.of();
    private volatile Map<String, Map<UUID, Integer>> positions = Map.of();
    private long lastRefresh = 0L;

    public Leaderboards(PracticePlugin plugin) {
        this.plugin = plugin;
    }

    public int size() { return Math.max(1, plugin.getConfig().getInt("leaderboards.size", 10)); }

    public void start() {
        long secs = Math.max(5, plugin.getConfig().getLong("leaderboards.refresh-seconds", 60));
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshSafe, 40L, secs * 20L);
    }

    private void refreshSafe() {
        try {
            refresh();
        } catch (Throwable t) {
            plugin.getLogger().warning("No se pudieron recalcular los tops: " + t);
        }
    }

    /** Recalcula todas las tablas (hilo principal). */
    public void refresh() {
        Map<String, List<Entry>> out = new LinkedHashMap<>();
        Map<String, Map<UUID, Integer>> pos = new HashMap<>();
        Map<UUID, StatsManager.PlayerStats> stats = plugin.stats().all();

        // ELO global: solo cuenta quien jugo al menos una ranked (si no, todos empatan con el ELO inicial)
        Map<UUID, Integer> global = new HashMap<>();
        for (Map.Entry<UUID, StatsManager.PlayerStats> e : stats.entrySet()) {
            if (!e.getValue().elo.isEmpty()) global.put(e.getKey(), plugin.stats().globalElo(e.getKey()));
        }
        put(out, pos, "global", rank(stats, id -> global.getOrDefault(id, Integer.MIN_VALUE), id -> global.containsKey(id)));

        for (Kit k : plugin.kits().all()) {
            if (!k.hasItems() || plugin.events().isEventKit(k.name())) continue;
            String key = k.name().toLowerCase(Locale.ROOT);
            put(out, pos, "elo_" + key, rank(stats, id -> stats.get(id).elo.getOrDefault(key, 0), id -> stats.get(id).elo.containsKey(key)));
        }
        put(out, pos, "wins", rank(stats, id -> stats.get(id).wins, id -> stats.get(id).wins > 0));
        put(out, pos, "losses", rank(stats, id -> stats.get(id).losses, id -> stats.get(id).losses > 0));

        if (plugin.skywars() != null) {
            Map<UUID, SkyWarsStats.Row> sw = plugin.skywars().stats().all();
            put(out, pos, "sw_wins", rankSw(sw, r -> r.wins));
            put(out, pos, "sw_kills", rankSw(sw, r -> r.kills));
            put(out, pos, "sw_deaths", rankSw(sw, r -> r.deaths));
            put(out, pos, "sw_games", rankSw(sw, r -> r.games));
        }
        boards = Collections.unmodifiableMap(out);
        positions = pos;
        lastRefresh = System.currentTimeMillis();
    }

    private interface Has { boolean test(UUID id); }

    private static List<Entry> rank(Map<UUID, StatsManager.PlayerStats> stats, ToIntFunction<UUID> value, Has has) {
        List<Entry> list = new ArrayList<>();
        for (Map.Entry<UUID, StatsManager.PlayerStats> e : stats.entrySet()) {
            if (has.test(e.getKey())) list.add(new Entry(e.getKey(), e.getValue().name, value.applyAsInt(e.getKey())));
        }
        list.sort((a, b) -> a.value() != b.value() ? Integer.compare(b.value(), a.value()) : a.name().compareToIgnoreCase(b.name()));
        return list;
    }

    private static List<Entry> rankSw(Map<UUID, SkyWarsStats.Row> rows, ToIntFunction<SkyWarsStats.Row> value) {
        List<Entry> list = new ArrayList<>();
        for (Map.Entry<UUID, SkyWarsStats.Row> e : rows.entrySet()) {
            int v = value.applyAsInt(e.getValue());
            if (v > 0) list.add(new Entry(e.getKey(), e.getValue().name, v));
        }
        list.sort((a, b) -> a.value() != b.value() ? Integer.compare(b.value(), a.value()) : a.name().compareToIgnoreCase(b.name()));
        return list;
    }

    private void put(Map<String, List<Entry>> out, Map<String, Map<UUID, Integer>> pos, String board, List<Entry> full) {
        Map<UUID, Integer> p = new HashMap<>();
        for (int i = 0; i < full.size(); i++) p.put(full.get(i).id(), i + 1);
        pos.put(board, p);
        int max = Math.max(size(), plugin.getConfig().getInt("leaderboards.max-positions", 100));
        out.put(board, List.copyOf(full.size() > max ? full.subList(0, max) : full));
    }

    /** Puesto n (desde 1) de una tabla, o null si no hay nadie en ese puesto. */
    public Entry at(String board, int position) {
        List<Entry> list = boards.get(board.toLowerCase(Locale.ROOT));
        if (list == null || position < 1 || position > list.size()) return null;
        return list.get(position - 1);
    }

    /** Puesto del jugador en esa tabla (0 si no aparece). */
    public int positionOf(String board, UUID id) {
        Map<UUID, Integer> p = positions.get(board.toLowerCase(Locale.ROOT));
        return p == null ? 0 : p.getOrDefault(id, 0);
    }

    public boolean exists(String board) { return boards.containsKey(board.toLowerCase(Locale.ROOT)); }

    public List<String> boardNames() { return new ArrayList<>(boards.keySet()); }

    public List<Entry> board(String board) { return boards.getOrDefault(board.toLowerCase(Locale.ROOT), List.of()); }

    public long lastRefresh() { return lastRefresh; }

    /** Nombre bonito de una tabla (MiniMessage) para hologramas, menus y el scoreboard. */
    public String displayName(String board) {
        String b = board.toLowerCase(Locale.ROOT);
        String custom = plugin.getConfig().getString("leaderboards.titles." + b);
        if (custom != null && !custom.isBlank()) return custom;
        if (b.startsWith("elo_")) {
            Kit k = plugin.kits().get(b.substring(4));
            return "ELO " + (k == null ? b.substring(4).toUpperCase(Locale.ROOT) : k.display());
        }
        return switch (b) {
            case "global" -> "ELO Global";
            case "wins" -> "Victorias";
            case "losses" -> "Derrotas";
            case "sw_wins" -> "SkyWars Victorias";
            case "sw_kills" -> "SkyWars Kills";
            case "sw_deaths" -> "SkyWars Muertes";
            case "sw_games" -> "SkyWars Partidas";
            default -> b;
        };
    }

    /**
     * Expande una lista de tablas escrita por el admin: acepta nombres de tabla y los grupos
     * all-elo (global + cada kit), elo (solo los kits), sw (victorias y kills de SkyWars) y all.
     * Los grupos se resuelven cada vez, asi un kit nuevo aparece solo.
     */
    public List<String> expand(List<String> spec) {
        List<String> out = new ArrayList<>();
        for (String raw : spec) {
            String s = raw.trim().toLowerCase(Locale.ROOT);
            switch (s) {
                case "all" -> boards.keySet().forEach(b -> addOnce(out, b));
                case "all-elo" -> {
                    addOnce(out, "global");
                    boards.keySet().stream().filter(b -> b.startsWith("elo_")).forEach(b -> addOnce(out, b));
                }
                case "elo" -> boards.keySet().stream().filter(b -> b.startsWith("elo_")).forEach(b -> addOnce(out, b));
                case "sw" -> {
                    addOnce(out, "sw_wins");
                    addOnce(out, "sw_kills");
                }
                default -> {
                    if (!s.isEmpty()) addOnce(out, s);
                }
            }
        }
        out.removeIf(b -> !boards.containsKey(b));
        return out;
    }

    /** true si es un nombre de tabla existente o un grupo valido para expand(). */
    public boolean validSpec(String s) {
        String b = s.trim().toLowerCase(Locale.ROOT);
        return b.equals("all") || b.equals("all-elo") || b.equals("elo") || b.equals("sw") || boards.containsKey(b)
                || b.startsWith("elo_") || b.startsWith("sw_");
    }

    private static void addOnce(List<String> list, String s) {
        if (!list.contains(s)) list.add(s);
    }

    public String emptyName() { return plugin.getConfig().getString("leaderboards.empty-name", "---"); }

    public String emptyValue() { return plugin.getConfig().getString("leaderboards.empty-value", "0"); }
}
