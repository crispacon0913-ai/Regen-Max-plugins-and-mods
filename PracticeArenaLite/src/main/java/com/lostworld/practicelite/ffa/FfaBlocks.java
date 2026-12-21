package com.lostworld.practicelite.ffa;

import com.lostworld.practicelite.PracticePlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bloques que cambiaron en una arena FFA: estado ORIGINAL de cada uno (para el reset del mapa)
 * y cuando se puso cada bloque de jugador (para que desaparezca solo al rato).
 */
public class FfaBlocks {

    public record Key(UUID world, int x, int y, int z) {}

    private final Map<Key, BlockData> original = new LinkedHashMap<>();
    private final Map<Key, Long> placedAt = new HashMap<>();
    private boolean restoring = false;
    private List<Map.Entry<Key, BlockData>> pending; // reset por tandas en curso
    private int pendingIndex;

    private static Key key(Block b) {
        return new Key(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ());
    }

    /** Llamar ANTES de que el bloque cambie. Solo se guarda la primera vez. */
    public void recordBefore(Block b) {
        original.putIfAbsent(key(b), b.getBlockData());
    }

    public void recordState(BlockState s) {
        original.putIfAbsent(key(s.getBlock()), s.getBlockData());
    }

    public void markPlaced(Block b) { placedAt.put(key(b), System.currentTimeMillis()); }

    public boolean isPlaced(Block b) { return placedAt.containsKey(key(b)); }

    /** Al romper un bloque puesto por un jugador ya no hace falta que desaparezca. */
    public void unmarkPlaced(Block b) { placedAt.remove(key(b)); }

    public int size() { return original.size(); }

    public boolean restoring() { return restoring; }

    /** Devuelve a su estado original los bloques puestos hace mas de 'seconds' segundos. */
    public int decay(int seconds) {
        if (seconds <= 0 || placedAt.isEmpty() || restoring) return 0;
        long limit = System.currentTimeMillis() - seconds * 1000L;
        int n = 0;
        Iterator<Map.Entry<Key, Long>> it = placedAt.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Long> e = it.next();
            if (e.getValue() > limit) continue;
            it.remove();
            BlockData data = original.remove(e.getKey());
            if (data != null) apply(e.getKey(), data);
            n++;
        }
        return n;
    }

    /** Reset completo por tandas (para no congelar el servidor). */
    public void restore(PracticePlugin plugin, Runnable done) {
        placedAt.clear();
        if (original.isEmpty()) {
            done.run();
            return;
        }
        final List<Map.Entry<Key, BlockData>> entries = new ArrayList<>(original.entrySet());
        original.clear();
        final int perTick = Math.max(100, plugin.getConfig().getInt("match.restore-blocks-per-tick", 1500));
        restoring = true;
        pending = entries;
        pendingIndex = 0;
        new BukkitRunnable() {
            @Override
            public void run() {
                if (pending != entries) { // restoreNow() ya lo termino
                    cancel();
                    return;
                }
                int count = 0;
                while (pendingIndex < entries.size() && count < perTick) {
                    apply(entries.get(pendingIndex).getKey(), entries.get(pendingIndex).getValue());
                    pendingIndex++;
                    count++;
                }
                if (pendingIndex >= entries.size()) {
                    cancel();
                    pending = null;
                    restoring = false;
                    done.run();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Apagado del servidor: todo de golpe. */
    public void restoreNow() {
        if (pending != null) {
            for (int i = pendingIndex; i < pending.size(); i++) apply(pending.get(i).getKey(), pending.get(i).getValue());
            pending = null;
            restoring = false;
        }
        for (Map.Entry<Key, BlockData> e : original.entrySet()) apply(e.getKey(), e.getValue());
        original.clear();
        placedAt.clear();
    }

    private static void apply(Key k, BlockData data) {
        World w = Bukkit.getWorld(k.world());
        if (w == null) return;
        w.getBlockAt(k.x(), k.y(), k.z()).setBlockData(data, false);
    }
}
