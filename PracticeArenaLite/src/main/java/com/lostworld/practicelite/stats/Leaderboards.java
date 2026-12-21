package com.lostworld.practicelite.stats;

import com.lostworld.practicelite.PracticePlugin;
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
 * Version Lite: una sola tabla, global (ELO global). Los tops por modo, de victorias, etc. son de la Pro.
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
        return b.equals("global") ? "ELO Global" : b;
    }

    /** Version Lite: cualquier lista de tablas se resuelve al top global. */
    public List<String> expand(List<String> spec) { return List.of("global"); }

    public boolean validSpec(String s) { return s.trim().equalsIgnoreCase("global"); }

    public String emptyName() { return plugin.getConfig().getString("leaderboards.empty-name", "---"); }

    public String emptyValue() { return plugin.getConfig().getString("leaderboards.empty-value", "0"); }
}
