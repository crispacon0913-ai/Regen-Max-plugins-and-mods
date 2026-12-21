package com.lostworld.practicelite.match;

import com.lostworld.practicelite.PracticePlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Guarda el estado ORIGINAL de cada bloque que cambia durante una partida (sin schematics)
 * y lo restaura al terminar la ronda.
 */
public class BlockTracker {

    public record Key(UUID world, int x, int y, int z) {}

    private final Map<Key, BlockData> original = new LinkedHashMap<>();
    private final Set<Key> placed = new HashSet<>();
    // restauracion por tandas en curso (para poder terminarla de golpe si se apaga el servidor)
    private List<Map.Entry<Key, BlockData>> pending;
    private int pendingIndex;
    private BukkitTask restoreTask;

    private static Key key(Block b) {
        return new Key(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ());
    }

    /** Llamar ANTES de que el bloque cambie. Solo se guarda la primera vez (el estado original). */
    public void recordBefore(Block b) {
        original.putIfAbsent(key(b), b.getBlockData());
    }

    public void recordState(BlockState state) {
        original.putIfAbsent(key(state.getBlock()), state.getBlockData());
    }

    public void markPlaced(Block b) { placed.add(key(b)); }

    public boolean isPlaced(Block b) { return placed.contains(key(b)); }

    public int size() { return original.size(); }

    /** Copia del estado original de cada bloque cambiado (diario de recuperacion de SkyWars). */
    public Map<Key, BlockData> originals() {
        Map<Key, BlockData> copy = new LinkedHashMap<>();
        if (pending != null) {
            for (int i = pendingIndex; i < pending.size(); i++) copy.put(pending.get(i).getKey(), pending.get(i).getValue());
        }
        for (Map.Entry<Key, BlockData> e : original.entrySet()) copy.putIfAbsent(e.getKey(), e.getValue());
        return copy;
    }

    /** Restaura por tandas (para no congelar el servidor) y avisa al terminar. */
    public void restore(PracticePlugin plugin, Runnable done) {
        if (original.isEmpty()) {
            placed.clear();
            done.run();
            return;
        }
        final List<Map.Entry<Key, BlockData>> entries = new ArrayList<>(original.entrySet());
        original.clear();
        placed.clear();
        final int perTick = Math.max(100, plugin.getConfig().getInt("match.restore-blocks-per-tick", 1500));
        pending = entries;
        pendingIndex = 0;

        restoreTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (pending != entries) { // restoreNow() ya lo termino
                    cancel();
                    return;
                }
                int count = 0;
                while (pendingIndex < entries.size() && count < perTick) {
                    apply(entries.get(pendingIndex));
                    pendingIndex++;
                    count++;
                }
                if (pendingIndex >= entries.size()) {
                    cancel();
                    pending = null;
                    restoreTask = null;
                    done.run();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Restauracion inmediata (apagado del servidor). Tambien termina una restauracion por tandas a medias. */
    public void restoreNow() {
        if (pending != null) {
            for (int i = pendingIndex; i < pending.size(); i++) apply(pending.get(i));
            pending = null;
            if (restoreTask != null) {
                restoreTask.cancel();
                restoreTask = null;
            }
        }
        for (Map.Entry<Key, BlockData> e : original.entrySet()) apply(e);
        original.clear();
        placed.clear();
    }

    private static void apply(Map.Entry<Key, BlockData> e) {
        Key k = e.getKey();
        World w = Bukkit.getWorld(k.world());
        if (w == null) return;
        w.getBlockAt(k.x(), k.y(), k.z()).setBlockData(e.getValue(), false);
    }
}
